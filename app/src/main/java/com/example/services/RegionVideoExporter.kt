package com.example.services

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.BoardItemEntity
import com.example.data.BoardItemType
import com.example.data.BoardLinkEntity
import com.example.data.MediaStorageManager
import com.example.data.fitItemBoundsToAspect
import com.example.ui.theme.AppColorPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ExportedVideoResult(
    val shareUri: Uri,
    val savedDisplayName: String,
    val widthPx: Int,
    val heightPx: Int,
    val durationMs: Long,
    val savedToGallery: Boolean = true
)

data class VideoExportProgress(
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val primaryVideoItemId: String? = null
)

private sealed interface ExportDrawOp {
    data class StaticLayer(val bitmap: Bitmap) : ExportDrawOp
    data class VideoSlot(val item: BoardItemEntity) : ExportDrawOp
    data class AudioSlot(val item: BoardItemEntity) : ExportDrawOp
}

private data class CachedVideoTex(
    val texId: Int,
    val width: Int,
    val height: Int,
    val isBottomOrigin: Boolean
)

/**
 * High-speed 1080p H.264 MP4 region exporter powered by OpenGL ES 2.0 + MediaCodec.
 *
 * Key guarantees:
 * - Static board elements (background, grid, 3D threads, notes/clippings/images/audio, shadows,
 *   and pushpins) are pre-rendered once at full 1080p into z-order-accurate GL layer textures.
 * - Video frames are decoded sequentially through a dedicated MediaExtractor + MediaCodec decoder
 *   bound to a SurfaceTexture (no slow per-frame MediaMetadataRetriever re-seeking).
 * - Uses strictly immutable snapshot copies of items/links/selection captured at export start, so
 *   any user finger drag, pan, zoom, or live playback interaction on the board has zero effect on
 *   the exported video file (no frozen frames, no shifting, no stutter).
 */
class RegionVideoExporter(private val context: Context) {

    private val imageExporter = RegionImageExporter(context)
    private val audioTrackEncoder = RegionAudioExporter(context)
    private val cancelFlag = AtomicBoolean(false)

    fun cancel() {
        cancelFlag.set(true)
    }

    suspend fun exportRegionAsVideo(
        boardTitle: String,
        selectionWorldRect: RectF,
        items: List<BoardItemEntity>,
        links: List<BoardLinkEntity>,
        palette: AppColorPalette,
        isDark: Boolean,
        orderedVideoIds: List<String> = emptyList(),
        cancelToken: AtomicBoolean = cancelFlag,
        onProgress: (Float) -> Unit
    ): Result<ExportedVideoResult> = withContext(Dispatchers.IO) {
        if (cancelToken === cancelFlag) {
            cancelFlag.set(false)
        }
        // Snapshot immutable copies immediately so live UI changes can never affect export
        val frozenRect = RectF(selectionWorldRect)
        val frozenItems = items.toList()
        val frozenLinks = links.toList()

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var inputSurface: android.view.Surface? = null
        var eglSurface: VideoExportEglSurface? = null
        var glRenderer: VideoExportRenderer? = null
        var activeDecoder: SequentialVideoDecoder? = null
        var muxerStarted = false

        val drawOps = mutableListOf<ExportDrawOp>()
        val staticTexIds = mutableListOf<Int>()
        val videoTexById = mutableMapOf<String, CachedVideoTex>()
        var oesTexId = 0
        var outputFile: File? = null

        try {
            val selW = frozenRect.width()
            val selH = frozenRect.height()
            if (selW < 12f || selH < 12f) {
                return@withContext Result.failure(IllegalArgumentException("المنطقة المحددة صغيرة جداً للتصدير"))
            }

            val visibleItems = frozenItems
                .filter { item ->
                    val r = RectF(item.x, item.y, item.x + item.width, item.y + item.height)
                    RectF.intersects(r, frozenRect)
                }
                .sortedBy { it.zIndex }

            val overlappingVideos = visibleItems.filter {
                it.itemType == BoardItemType.VIDEO && !it.mediaPath.isNullOrBlank() && File(it.mediaPath).exists()
            }
            if (overlappingVideos.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("يجب وجود فيديو داخل التحديد"))
            }

            val targetVideoItems = if (orderedVideoIds.isNotEmpty()) {
                val map = overlappingVideos.associateBy { it.id }
                val seen = LinkedHashSet<String>()
                orderedVideoIds.mapNotNull { id -> if (seen.add(id)) map[id] else null }
                    .ifEmpty { overlappingVideos }
            } else {
                overlappingVideos
            }

            onProgress(0.02f)

            // Single-pass probe: gather real duration AND first compatible AAC audio track format per video
            val probedDurations = mutableMapOf<String, Long>()
            val readableVideos = mutableListOf<BoardItemEntity>()
            var primaryAudioFormat: MediaFormat? = null
            var primaryAudioMime = ""
            var primaryAudioSampleRate = -1
            var primaryAudioChannels = -1
            for (vItem in targetVideoItems) {
                val path = vItem.mediaPath ?: continue
                var probedDurMs = 0L
                val probeExtractor = MediaExtractor()
                var openedExtractor = false
                try {
                    probeExtractor.setDataSource(path)
                    openedExtractor = true
                    var maxTrackDurUs = 0L
                    var hasVideoTrack = false
                    for (t in 0 until probeExtractor.trackCount) {
                        val fmt = probeExtractor.getTrackFormat(t)
                        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                            val d = fmt.getLong(MediaFormat.KEY_DURATION)
                            if (d > maxTrackDurUs) maxTrackDurUs = d
                        }
                        if (mime.startsWith("video/")) {
                            hasVideoTrack = true
                        } else if (primaryAudioFormat == null &&
                            mime.startsWith("audio/") &&
                            (mime.contains("mp4a") || mime.contains("aac"))
                        ) {
                            primaryAudioFormat = fmt
                            primaryAudioMime = mime
                            primaryAudioSampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else -1
                            primaryAudioChannels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else -1
                        }
                    }
                    if (hasVideoTrack && maxTrackDurUs > 0L) {
                        probedDurMs = maxTrackDurUs / 1000L
                    }
                } catch (_: Exception) {
                    // Fallback to MediaMetadataRetriever below
                } finally {
                    runCatching { probeExtractor.release() }
                }

                if (probedDurMs <= 0L) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(path)
                        probedDurMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            ?: vItem.audioDurationMs
                        openedExtractor = true
                    } catch (_: Exception) {
                        openedExtractor = false
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
                if (openedExtractor && probedDurMs > 0L) {
                    probedDurations[vItem.id] = probedDurMs.coerceIn(500L, MediaStorageManager.MAX_VIDEO_DURATION_MS)
                    readableVideos.add(vItem)
                }
            }
            val segments = buildVideoTimelineSegments(
                videoItems = readableVideos,
                orderedIds = orderedVideoIds,
                durationResolver = { item -> probedDurations[item.id] ?: item.audioDurationMs }
            )
            if (segments.isEmpty()) {
                return@withContext Result.failure(IOException("تعذر قراءة الفيديو المحدد للتصدير"))
            }
            val totalDurationMs = segments.last().endMs

            // Crisp 30fps for up to 3 minutes; 24fps beyond 3 minutes for smooth & fast multi-video exports
            val fps = if (totalDurationMs <= 180_000L) 30 else 24

            // Strictly lock exported video to exact 1920 x 1080 (1080p) — never downgrade below 1080p
            val (createdEncoder, createdSurface, outWidth, outHeight, hasColorMetadata) = createAndStartExact1080pEncoder(fps)
            encoder = createdEncoder
            inputSurface = createdSurface

            val viewport = computeExact1080pFitTransform(selW, selH, outWidth, outHeight)

            // Pre-render exact z-order-accurate static layers once at full 1920 x 1080 resolution
            val cairoTypeface = ResourcesCompat.getFont(context, R.font.cairo) ?: Typeface.DEFAULT_BOLD
            val bodyTypeface = ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic) ?: Typeface.DEFAULT

            val posterBitmaps = mutableMapOf<String, Bitmap>()
            val visibleVideoItems = visibleItems.filter { it.itemType == BoardItemType.VIDEO }
            val posterHardCap = if (visibleVideoItems.size > 16) 1280 else 1920
            for (vItem in visibleVideoItems) {
                val videoPath = vItem.mediaPath ?: continue
                val thumbPath = MediaStorageManager.thumbnailPathForVideo(videoPath)
                if (File(thumbPath).exists()) {
                    val reqEdge = (max(vItem.width, vItem.height) * viewport.scale * 1.5f)
                        .toInt()
                        .coerceIn(256, posterHardCap)
                    imageExporter.decodeBitmapForExport(thumbPath, reqEdge)?.let { posterBitmaps[vItem.id] = it }
                }
            }

            buildStaticDrawOps(
                viewport = viewport,
                selectionWorldRect = frozenRect,
                allItems = frozenItems,
                visibleItems = visibleItems,
                links = frozenLinks,
                posterBitmaps = posterBitmaps,
                palette = palette,
                isDark = isDark,
                cairoTypeface = cairoTypeface,
                bodyTypeface = bodyTypeface,
                output = drawOps
            )

            // Prepare MP4 output file and muxer
            val safeTitle = boardTitle.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(24)
            val fileName = "GlassBoard_${safeTitle}_${System.currentTimeMillis()}.mp4"
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            outputFile = File(exportDir, fileName)
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // Audio format was already probed in the single pass above (no duplicate file opens)

            // Initialize offscreen EGL + GL renderer attached directly to encoder input Surface
            eglSurface = VideoExportEglSurface(inputSurface)
            eglSurface.makeCurrent()
            glRenderer = VideoExportRenderer(outWidth, outHeight)
            oesTexId = glRenderer.createOesTexture()

            // Upload pre-rendered static layers to GPU textures once and recycle CPU bitmaps immediately
            val staticLayerTexMap = IdentityHashMapCompat()
            for (op in drawOps) {
                if (op is ExportDrawOp.StaticLayer) {
                    val texId = glRenderer.uploadBitmapTexture(op.bitmap)
                    staticTexIds.add(texId)
                    staticLayerTexMap.put(op, texId)
                    if (!op.bitmap.isRecycled) op.bitmap.recycle()
                }
            }
            for ((itemId, bmp) in posterBitmaps) {
                val texId = glRenderer.uploadBitmapTexture(bmp)
                videoTexById[itemId] = CachedVideoTex(texId, bmp.width, bmp.height, isBottomOrigin = false)
                if (!bmp.isRecycled) bmp.recycle()
            }
            posterBitmaps.clear()

            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var verifiedOutWidth = outWidth
            var verifiedOutHeight = outHeight
            val bufferInfo = MediaCodec.BufferInfo()
            val frameIntervalUs = 1_000_000L / fps
            val frameIntervalNs = 1_000_000_000L / fps
            var writtenVideoFrames = 0L

            fun drainEncoder(endOfStream: Boolean) {
                val activeEncoder = encoder ?: return
                val activeMuxer = muxer ?: return
                if (endOfStream) {
                    activeEncoder.signalEndOfInputStream()
                }
                var eosRetries = 0
                while (true) {
                    val outIndex = activeEncoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            eosRetries++
                            if (cancelToken.get() || eosRetries > 180) break
                        }
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("تغيّر تنسيق الفيديو أثناء التصدير")
                            val negotiatedFormat = activeEncoder.outputFormat
                            val negotiatedSize = resolveEncodedVideoDimensions(negotiatedFormat)
                            if (negotiatedSize != null) {
                                if (negotiatedSize.first != EXPORT_VIDEO_WIDTH || negotiatedSize.second != EXPORT_VIDEO_HEIGHT) {
                                    throw IOException(
                                        "دقة المرمّز الفعلية (${negotiatedSize.first}×${negotiatedSize.second}) لا تطابق 1920×1080"
                                    )
                                }
                                verifiedOutWidth = negotiatedSize.first
                                verifiedOutHeight = negotiatedSize.second
                            }
                            if (hasColorMetadata) {
                                ensureOutputColorMetadata(negotiatedFormat)
                            }
                            videoTrackIndex = activeMuxer.addTrack(negotiatedFormat)
                            primaryAudioFormat?.let { fmt ->
                                audioTrackIndex = runCatching { activeMuxer.addTrack(fmt) }.getOrDefault(-1)
                            }
                            activeMuxer.start()
                            muxerStarted = true
                        }
                        outIndex >= 0 -> {
                            val encodedData = activeEncoder.getOutputBuffer(outIndex)
                            if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    bufferInfo.presentationTimeUs = writtenVideoFrames * frameIntervalUs
                                    writtenVideoFrames++
                                    activeMuxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo)
                                }
                            }
                            activeEncoder.releaseOutputBuffer(outIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            // Composite sequential frames directly on the GPU
            val totalFrames = ((totalDurationMs / 1000.0) * fps).roundToInt().coerceAtLeast(1)
            var currentSegIndex = -1
            var lastReportedPercent = -1
            onProgress(0.05f)

            for (frameIdx in 0 until totalFrames) {
                if (cancelToken.get()) {
                    throw InterruptedException("تم إلغاء تصدير الفيديو")
                }

                val ptsUs = (frameIdx.toLong() * 1_000_000L) / fps
                val ptsMs = (ptsUs / 1000L).coerceIn(0L, totalDurationMs)
                // Fast O(log S) segment lookup (segments are strictly monotonic & contiguous)
                var segIdx = segments.lastIndex
                var lo = 0
                var hi = segments.lastIndex
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    val s = segments[mid]
                    when {
                        ptsMs < s.startMs -> hi = mid - 1
                        ptsMs >= s.endMs -> lo = mid + 1
                        else -> {
                            segIdx = mid
                            break
                        }
                    }
                }

                // Transition cleanly to the next segment: capture previous video's exact final frame
                // into a persistent GL_TEXTURE_2D so it holds crisply while subsequent videos play
                if (segIdx != currentSegIndex) {
                    val prevDec = activeDecoder
                    if (prevDec != null && currentSegIndex in segments.indices && prevDec.hasAnyFrame) {
                        val prevItem = segments[currentSegIndex].item
                        val normRot = ((prevDec.rotationDegrees % 360) + 360) % 360
                        val effW = if (normRot == 90 || normRot == 270) prevDec.videoHeight else prevDec.videoWidth
                        val effH = if (normRot == 90 || normRot == 270) prevDec.videoWidth else prevDec.videoHeight
                        if (effW > 0 && effH > 0) {
                            val lastTex = glRenderer.captureOesToTexture2D(oesTexId, prevDec.stMatrix, effW, effH)
                            if (lastTex != 0) {
                                videoTexById.put(
                                    prevItem.id,
                                    CachedVideoTex(lastTex, effW, effH, isBottomOrigin = true)
                                )?.let { old -> glRenderer.deleteTexture(old.texId) }
                            }
                        }
                    }
                    prevDec?.release()
                    activeDecoder = null
                    currentSegIndex = segIdx
                    val segPath = segments[segIdx].item.mediaPath
                    if (!segPath.isNullOrBlank()) {
                        activeDecoder = runCatching { SequentialVideoDecoder(segPath, oesTexId) }.getOrNull()
                    }
                }

                val activeSeg = segments[currentSegIndex]
                val activeVideoId = activeSeg.item.id
                val localPtsUs = (ptsUs - activeSeg.startMs * 1000L).coerceIn(0L, activeSeg.durationMs * 1000L)
                val curDec = activeDecoder
                val hasActiveOesFrame = curDec?.advanceToPtsUs(localPtsUs) { cancelToken.get() } ?: false

                // Render complete 1080p frame on GPU
                glRenderer.beginFrame()
                for (op in drawOps) {
                    when (op) {
                        is ExportDrawOp.StaticLayer -> {
                            val texId = staticLayerTexMap.get(op)
                            if (texId != 0) glRenderer.drawFullScreenTexture2D(texId)
                        }
                        is ExportDrawOp.VideoSlot -> {
                            val vItem = op.item
                            val leftPx = viewport.offsetX + (vItem.x - frozenRect.left) * viewport.scale
                            val topPx = viewport.offsetY + (vItem.y - frozenRect.top) * viewport.scale
                            val rightPx = viewport.offsetX + (vItem.x + vItem.width - frozenRect.left) * viewport.scale
                            val bottomPx = viewport.offsetY + (vItem.y + vItem.height - frozenRect.top) * viewport.scale
                            // Keep cornerRadiusPx = 0f so 100% of the original video frame is preserved
                            // while the GL shader still applies a subtle anti-aliased soft edge.
                            val cornerRadiusPx = 0f

                            glRenderer.beginClip(
                                viewport.contentLeftPx,
                                viewport.contentTopPx,
                                viewport.contentRightPx,
                                viewport.contentBottomPx
                            )
                            if (vItem.id == activeVideoId && hasActiveOesFrame) {
                                glRenderer.drawRoundedRectOesVideo(
                                    oesTexId = oesTexId,
                                    stMatrix = curDec.stMatrix,
                                    leftPx = leftPx,
                                    topPx = topPx,
                                    rightPx = rightPx,
                                    bottomPx = bottomPx,
                                    cornerRadiusPx = cornerRadiusPx,
                                    videoWidth = curDec.videoWidth,
                                    videoHeight = curDec.videoHeight,
                                    rotationDegrees = curDec.rotationDegrees
                                )
                            } else {
                                videoTexById[vItem.id]?.let { cached ->
                                    glRenderer.drawRoundedRectTexture2D(
                                        texId = cached.texId,
                                        leftPx = leftPx,
                                        topPx = topPx,
                                        rightPx = rightPx,
                                        bottomPx = bottomPx,
                                        cornerRadiusPx = cornerRadiusPx,
                                        srcWidth = cached.width,
                                        srcHeight = cached.height,
                                        isBottomOrigin = cached.isBottomOrigin
                                    )
                                }
                            }
                            glRenderer.endClip()
                        }
                        is ExportDrawOp.AudioSlot -> Unit
                    }
                }

                eglSurface.setPresentationTime((frameIdx.toLong() * 1_000_000_000L) / fps)
                eglSurface.swapBuffers()
                drainEncoder(endOfStream = false)

                val pct = (5 + ((frameIdx + 1) * 86) / totalFrames).coerceIn(5, 91)
                if (pct != lastReportedPercent) {
                    lastReportedPercent = pct
                    onProgress(pct / 100f)
                }
            }

            activeDecoder?.release()
            activeDecoder = null
            drainEncoder(endOfStream = true)

            // Sequentially mux original AAC audio across ordered segments with strictly monotonic PTS
            if (muxerStarted && audioTrackIndex >= 0 && primaryAudioFormat != null) {
                val buf = ByteBuffer.allocateDirect(256 * 1024)
                val audioInfo = MediaCodec.BufferInfo()
                var lastAudioPtsUs = -1L
                for (seg in segments) {
                    if (cancelToken.get()) break
                    val segPath = seg.item.mediaPath ?: continue
                    val segExtractor = MediaExtractor()
                    try {
                        segExtractor.setDataSource(segPath)
                        var matchedTrack = -1
                        for (t in 0 until segExtractor.trackCount) {
                            val fmt = segExtractor.getTrackFormat(t)
                            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                            val sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else -1
                            val ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else -1
                            if (mime == primaryAudioMime && sr == primaryAudioSampleRate && ch == primaryAudioChannels) {
                                matchedTrack = t
                                break
                            }
                        }
                        if (matchedTrack >= 0) {
                            segExtractor.selectTrack(matchedTrack)
                            val segStartUs = seg.startMs * 1000L
                            val segMaxLocalUs = seg.durationMs * 1000L
                            var segBaseAudioUs = -1L
                            while (!cancelToken.get()) {
                                buf.clear()
                                val sampleSize = segExtractor.readSampleData(buf, 0)
                                if (sampleSize < 0) break
                                val rawSampleTimeUs = segExtractor.sampleTime
                                if (sampleSize == 0 || rawSampleTimeUs < 0L) {
                                    segExtractor.advance()
                                    continue
                                }
                                if (segBaseAudioUs < 0L) segBaseAudioUs = rawSampleTimeUs
                                val localTimeUs = (rawSampleTimeUs - segBaseAudioUs).coerceAtLeast(0L)
                                if (localTimeUs > segMaxLocalUs) break
                                val offsetPtsUs = segStartUs + localTimeUs
                                val safePts = if (offsetPtsUs <= lastAudioPtsUs) lastAudioPtsUs + 1L else offsetPtsUs
                                lastAudioPtsUs = safePts
                                audioInfo.offset = 0
                                audioInfo.size = sampleSize
                                audioInfo.presentationTimeUs = safePts
                                audioInfo.flags = segExtractor.sampleFlags
                                muxer.writeSampleData(audioTrackIndex, buf, audioInfo)
                                segExtractor.advance()
                            }
                        }
                    } catch (_: Exception) {
                        // Skip audio for an incompatible/corrupted clip rather than failing export
                    } finally {
                        runCatching { segExtractor.release() }
                    }
                }
            }

            if (cancelToken.get()) {
                throw InterruptedException("تم إلغاء تصدير الفيديو")
            }

            if (muxerStarted && writtenVideoFrames > 0L) {
                runCatching { muxer.stop() }
            }
            if (!muxerStarted || writtenVideoFrames <= 0L) {
                throw IOException("لم يتم إنتاج أي إطار فيديو صالح أثناء التصدير")
            }
            runCatching { muxer.release() }
            muxer = null
            muxerStarted = false

            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            encoder = null

            staticTexIds.forEach { glRenderer.deleteTexture(it) }
            staticTexIds.clear()
            videoTexById.values.forEach { glRenderer.deleteTexture(it.texId) }
            videoTexById.clear()
            if (oesTexId != 0) {
                glRenderer.deleteTexture(oesTexId)
                oesTexId = 0
            }
            glRenderer.release()
            glRenderer = null
            eglSurface.release()
            eglSurface = null
            runCatching { inputSurface.release() }
            inputSurface = null

            // Verify the actual muxed MP4 file matches exact 1920 x 1080 before saving to Gallery
            val probedSize = probeExportedVideoDimensions(outputFile)
            if (probedSize != null) {
                if (probedSize.first != EXPORT_VIDEO_WIDTH || probedSize.second != EXPORT_VIDEO_HEIGHT) {
                    throw IOException(
                        "دقة الفيديو النهائية (${probedSize.first}×${probedSize.second}) لا تطابق 1920×1080"
                    )
                }
                verifiedOutWidth = probedSize.first
                verifiedOutHeight = probedSize.second
            }

            onProgress(0.96f)
            val savedToGallery = saveVideoToMediaStore(outputFile, fileName, verifiedOutWidth, verifiedOutHeight)

            val shareUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outputFile
            )
            onProgress(1f)

            Result.success(
                ExportedVideoResult(
                    shareUri = shareUri,
                    savedDisplayName = fileName,
                    widthPx = verifiedOutWidth,
                    heightPx = verifiedOutHeight,
                    durationMs = totalDurationMs,
                    savedToGallery = savedToGallery
                )
            )
        } catch (e: InterruptedException) {
            outputFile?.let { runCatching { it.delete() } }
            Result.failure(IOException("تم إلغاء تصدير الفيديو"))
        } catch (e: OutOfMemoryError) {
            outputFile?.let { runCatching { it.delete() } }
            Result.failure(IOException("المحتوى المحدد كبير جداً على الذاكرة، جرّب تحديد مساحة أصغر", e))
        } catch (e: Exception) {
            outputFile?.let { runCatching { it.delete() } }
            Result.failure(IOException("تعذر تصدير الفيديو: ${e.message ?: ""}", e))
        } finally {
            runCatching { activeDecoder?.release() }
            runCatching {
                glRenderer?.let { renderer ->
                    staticTexIds.forEach { renderer.deleteTexture(it) }
                    videoTexById.values.forEach { renderer.deleteTexture(it.texId) }
                    if (oesTexId != 0) renderer.deleteTexture(oesTexId)
                    renderer.release()
                }
            }
            runCatching { eglSurface?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { inputSurface?.release() }
            drawOps.forEach { op ->
                if (op is ExportDrawOp.StaticLayer && !op.bitmap.isRecycled) op.bitmap.recycle()
            }
        }
    }

    /**
     * Exports one or more selected audio clips as a true 1920 x 1080 H.264/AAC MP4 video file.
     *
     * The audio clips are concatenated in the exact user-chosen order into the MP4's soundtrack,
     * while the board scene renders at Full HD 1080p with each active audio card animating its
     * player UI (pulsing orb / rotating disc, pause icon, live waveform or progress bar, and
     * ticking elapsed time) in exact sync with the audio.
     */
    suspend fun exportRegionAudioAsVideo(
        boardTitle: String,
        selectionWorldRect: RectF,
        items: List<BoardItemEntity>,
        links: List<BoardLinkEntity>,
        palette: AppColorPalette,
        isDark: Boolean,
        orderedAudioIds: List<String> = emptyList(),
        cancelToken: AtomicBoolean = cancelFlag,
        onProgress: (Float) -> Unit
    ): Result<ExportedVideoResult> = withContext(Dispatchers.IO) {
        if (cancelToken === cancelFlag) {
            cancelFlag.set(false)
        }
        val frozenRect = RectF(selectionWorldRect)
        val frozenItems = items.toList()
        val frozenLinks = links.toList()

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var inputSurface: android.view.Surface? = null
        var eglSurface: VideoExportEglSurface? = null
        var glRenderer: VideoExportRenderer? = null
        var muxerStarted = false

        val drawOps = mutableListOf<ExportDrawOp>()
        val staticTexIds = mutableListOf<Int>()
        val audioSlotCache = HashMap<String, AudioSlotRenderState>()
        var outputFile: File? = null
        var preparedAudio: PreparedAudioTrack? = null

        try {
            val selW = frozenRect.width()
            val selH = frozenRect.height()
            if (selW < 12f || selH < 12f) {
                return@withContext Result.failure(IllegalArgumentException("المنطقة المحددة صغيرة جداً للتصدير"))
            }

            val visibleItems = frozenItems
                .filter { item ->
                    val r = RectF(item.x, item.y, item.x + item.width, item.y + item.height)
                    RectF.intersects(r, frozenRect)
                }
                .sortedBy { it.zIndex }

            val overlappingAudios = visibleItems.filter {
                (it.itemType == BoardItemType.AUDIO || it.itemType == BoardItemType.UPLOADED_AUDIO) &&
                    !it.mediaPath.isNullOrBlank() && File(it.mediaPath).exists()
            }
            if (overlappingAudios.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("يجب وجود مقطع صوتي داخل التحديد"))
            }

            val targetIds = if (orderedAudioIds.isNotEmpty()) {
                val validSet = overlappingAudios.mapTo(HashSet()) { it.id }
                val seen = LinkedHashSet<String>()
                orderedAudioIds.filter { it in validSet && seen.add(it) }
                    .ifEmpty { overlappingAudios.map { it.id } }
            } else {
                overlappingAudios.sortedWith(compareBy({ (it.y / 120f).toInt() }, { -it.x })).map { it.id }
            }

            onProgress(0.02f)

            // 1. Pre-encode sequential audio soundtrack into a temporary AAC-LC track for exact A/V sync
            val audioPrepResult = audioTrackEncoder.encodeClipsToTempAudioTrack(
                audioItems = overlappingAudios,
                orderedAudioIds = targetIds,
                cancelToken = cancelToken,
                onProgress = { audioPct ->
                    onProgress((0.02f + audioPct * 0.22f).coerceIn(0.02f, 0.24f))
                }
            )
            preparedAudio = audioPrepResult.getOrElse { err ->
                if (cancelToken.get() || err is InterruptedException) {
                    throw InterruptedException("تم إلغاء تصدير الفيديو")
                }
                return@withContext Result.failure(err)
            }
            val segments = preparedAudio.segments
            val totalDurationMs = preparedAudio.totalDurationMs
            val animatedAudioIds = segments.mapTo(HashSet()) { it.item.id }

            // 2. Lock exported video to exact 1920 x 1080 (Full HD 1080p)
            val fps = if (totalDurationMs <= 180_000L) 30 else 24
            val (createdEncoder, createdSurface, outWidth, outHeight, hasColorMetadata) = createAndStartExact1080pEncoder(fps)
            encoder = createdEncoder
            inputSurface = createdSurface

            val viewport = computeExact1080pFitTransform(selW, selH, outWidth, outHeight)
            val cairoTypeface = ResourcesCompat.getFont(context, R.font.cairo) ?: Typeface.DEFAULT_BOLD
            val bodyTypeface = ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic) ?: Typeface.DEFAULT

            // Decode poster thumbnails for any visible video cards so they appear as crisp still images
            val posterBitmaps = mutableMapOf<String, Bitmap>()
            val visibleVideoItems = visibleItems.filter { it.itemType == BoardItemType.VIDEO }
            val posterHardCap = if (visibleVideoItems.size > 16) 1280 else 1920
            for (vItem in visibleVideoItems) {
                val videoPath = vItem.mediaPath ?: continue
                val thumbPath = MediaStorageManager.thumbnailPathForVideo(videoPath)
                if (File(thumbPath).exists()) {
                    val reqEdge = (max(vItem.width, vItem.height) * viewport.scale * 1.5f)
                        .toInt()
                        .coerceIn(256, posterHardCap)
                    imageExporter.decodeBitmapForExport(thumbPath, reqEdge)?.let { posterBitmaps[vItem.id] = it }
                }
            }

            buildStaticDrawOps(
                viewport = viewport,
                selectionWorldRect = frozenRect,
                allItems = frozenItems,
                visibleItems = visibleItems,
                links = frozenLinks,
                posterBitmaps = posterBitmaps,
                palette = palette,
                isDark = isDark,
                cairoTypeface = cairoTypeface,
                bodyTypeface = bodyTypeface,
                output = drawOps,
                animatedAudioIds = animatedAudioIds,
                renderVideoSlotsAsStatic = true
            )
            posterBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
            posterBitmaps.clear()

            // 3. Prepare MP4 output file and muxer
            val safeTitle = boardTitle.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(24)
            val fileName = "GlassBoard_${safeTitle}_${System.currentTimeMillis()}.mp4"
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            outputFile = File(exportDir, fileName)
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // 4. Initialize EGL + GL renderer attached directly to encoder input Surface
            eglSurface = VideoExportEglSurface(inputSurface)
            eglSurface.makeCurrent()
            glRenderer = VideoExportRenderer(outWidth, outHeight)

            val staticLayerTexMap = IdentityHashMapCompat()
            for (op in drawOps) {
                if (op is ExportDrawOp.StaticLayer) {
                    val texId = glRenderer.uploadBitmapTexture(op.bitmap)
                    staticTexIds.add(texId)
                    staticLayerTexMap.put(op, texId)
                    if (!op.bitmap.isRecycled) op.bitmap.recycle()
                }
            }

            // Helper to render one audio card cleanly into its reusable transparent-padded bitmap
            val cardPadWorld = 24f
            fun renderAudioSlotBitmap(
                state: AudioSlotRenderState,
                isPlaying: Boolean,
                playbackFraction: Float,
                elapsedMs: Long,
                animPhase: Float
            ) {
                state.bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
                val c = state.canvas
                c.save()
                c.scale(state.pxPerWorld, state.pxPerWorld)
                c.translate(-(state.item.x - cardPadWorld), -(state.item.y - cardPadWorld))
                if (state.item.itemType == BoardItemType.AUDIO) {
                    imageExporter.drawAudioItem(
                        canvas = c,
                        item = state.item,
                        palette = palette,
                        isDark = isDark,
                        titleTypeface = cairoTypeface,
                        bodyTypeface = bodyTypeface,
                        isPlaying = isPlaying,
                        playbackFraction = playbackFraction,
                        elapsedMs = elapsedMs,
                        animPhase = animPhase
                    )
                } else {
                    imageExporter.drawUploadedAudioItem(
                        canvas = c,
                        item = state.item,
                        palette = palette,
                        isDark = isDark,
                        titleTypeface = cairoTypeface,
                        bodyTypeface = bodyTypeface,
                        playbackFraction = playbackFraction,
                        isPlaying = isPlaying,
                        elapsedMs = elapsedMs,
                        animPhase = animPhase
                    )
                }
                c.restore()
            }

            for (op in drawOps) {
                if (op is ExportDrawOp.AudioSlot && op.item.id !in audioSlotCache) {
                    val item = op.item
                    val worldW = item.width + cardPadWorld * 2f
                    val worldH = item.height + cardPadWorld * 2f
                    val desiredPxPerWorld = (viewport.scale * 1.5f).coerceAtLeast(0.5f)
                    val maxEdgePx = max(worldW, worldH) * desiredPxPerWorld
                    val clampedPxPerWorld = if (maxEdgePx > 1280f) {
                        desiredPxPerWorld * (1280f / maxEdgePx)
                    } else {
                        desiredPxPerWorld
                    }
                    val bmpW = (worldW * clampedPxPerWorld).roundToInt().coerceIn(32, 1280)
                    val bmpH = (worldH * clampedPxPerWorld).roundToInt().coerceIn(32, 1280)
                    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    val leftPx = viewport.offsetX + (item.x - cardPadWorld - frozenRect.left) * viewport.scale
                    val topPx = viewport.offsetY + (item.y - cardPadWorld - frozenRect.top) * viewport.scale
                    val rightPx = viewport.offsetX + (item.x + item.width + cardPadWorld - frozenRect.left) * viewport.scale
                    val bottomPx = viewport.offsetY + (item.y + item.height + cardPadWorld - frozenRect.top) * viewport.scale
                    val state = AudioSlotRenderState(
                        item = item,
                        bitmap = bmp,
                        canvas = canvas,
                        pxPerWorld = clampedPxPerWorld,
                        texId = 0,
                        leftPx = leftPx,
                        topPx = topPx,
                        rightPx = rightPx,
                        bottomPx = bottomPx
                    )
                    renderAudioSlotBitmap(state, isPlaying = false, playbackFraction = 0f, elapsedMs = 0L, animPhase = 0f)
                    state.texId = glRenderer.uploadBitmapTexture(bmp)
                    audioSlotCache[item.id] = state
                }
            }

            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var verifiedOutWidth = outWidth
            var verifiedOutHeight = outHeight
            val bufferInfo = MediaCodec.BufferInfo()
            val frameIntervalUs = 1_000_000L / fps
            var writtenVideoFrames = 0L

            fun drainEncoder(endOfStream: Boolean) {
                val activeEncoder = encoder ?: return
                val activeMuxer = muxer ?: return
                if (endOfStream) {
                    activeEncoder.signalEndOfInputStream()
                }
                var eosRetries = 0
                while (true) {
                    val outIndex = activeEncoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            eosRetries++
                            if (cancelToken.get() || eosRetries > 180) break
                        }
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("تغيّر تنسيق الفيديو أثناء التصدير")
                            val negotiatedFormat = activeEncoder.outputFormat
                            val negotiatedSize = resolveEncodedVideoDimensions(negotiatedFormat)
                            if (negotiatedSize != null) {
                                if (negotiatedSize.first != EXPORT_VIDEO_WIDTH || negotiatedSize.second != EXPORT_VIDEO_HEIGHT) {
                                    throw IOException(
                                        "دقة المرمّز الفعلية (${negotiatedSize.first}×${negotiatedSize.second}) لا تطابق 1920×1080"
                                    )
                                }
                                verifiedOutWidth = negotiatedSize.first
                                verifiedOutHeight = negotiatedSize.second
                            }
                            if (hasColorMetadata) {
                                ensureOutputColorMetadata(negotiatedFormat)
                            }
                            videoTrackIndex = activeMuxer.addTrack(negotiatedFormat)
                            audioTrackIndex = runCatching { activeMuxer.addTrack(preparedAudio.audioFormat) }.getOrDefault(-1)
                            activeMuxer.start()
                            muxerStarted = true
                        }
                        outIndex >= 0 -> {
                            val encodedData = activeEncoder.getOutputBuffer(outIndex)
                            if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    bufferInfo.presentationTimeUs = writtenVideoFrames * frameIntervalUs
                                    writtenVideoFrames++
                                    activeMuxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo)
                                }
                            }
                            activeEncoder.releaseOutputBuffer(outIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            // 5. Render synchronized 1080p video frames with animated active audio card
            val totalFrames = ((totalDurationMs / 1000.0) * fps).roundToInt().coerceAtLeast(1)
            var currentSegIndex = -1
            var lastReportedPercent = -1
            onProgress(0.25f)

            for (frameIdx in 0 until totalFrames) {
                if (cancelToken.get()) {
                    throw InterruptedException("تم إلغاء تصدير الفيديو")
                }

                val ptsUs = (frameIdx.toLong() * 1_000_000L) / fps
                val ptsMs = (ptsUs / 1000L).coerceIn(0L, totalDurationMs)

                var segIdx = segments.lastIndex
                var lo = 0
                var hi = segments.lastIndex
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    val s = segments[mid]
                    when {
                        ptsMs < s.startMs -> hi = mid - 1
                        ptsMs >= s.endMs -> lo = mid + 1
                        else -> {
                            segIdx = mid
                            break
                        }
                    }
                }

                val segChanged = segIdx != currentSegIndex
                if (segChanged) {
                    if (currentSegIndex in segments.indices) {
                        val prevItemId = segments[currentSegIndex].item.id
                        audioSlotCache[prevItemId]?.let { prevState ->
                            renderAudioSlotBitmap(prevState, isPlaying = false, playbackFraction = 0f, elapsedMs = 0L, animPhase = 0f)
                            glRenderer.updateBitmapTexture(prevState.texId, prevState.bitmap)
                        }
                    }
                    currentSegIndex = segIdx
                }

                // Update active audio card animation at 15Hz (every 2 frames) or on segment change for silky visuals & speed
                if (segChanged || frameIdx % 2 == 0 || frameIdx == totalFrames - 1) {
                    val activeSeg = segments[currentSegIndex]
                    audioSlotCache[activeSeg.item.id]?.let { activeState ->
                        val localMs = (ptsMs - activeSeg.startMs).coerceIn(0L, activeSeg.durationMs)
                        val frac = (localMs.toFloat() / activeSeg.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                        renderAudioSlotBitmap(
                            state = activeState,
                            isPlaying = true,
                            playbackFraction = frac,
                            elapsedMs = localMs,
                            animPhase = ptsUs / 1_000_000f
                        )
                        glRenderer.updateBitmapTexture(activeState.texId, activeState.bitmap)
                    }
                }

                glRenderer.beginFrame()
                for (op in drawOps) {
                    when (op) {
                        is ExportDrawOp.StaticLayer -> {
                            val texId = staticLayerTexMap.get(op)
                            if (texId != 0) glRenderer.drawFullScreenTexture2D(texId)
                        }
                        is ExportDrawOp.AudioSlot -> {
                            audioSlotCache[op.item.id]?.let { state ->
                                glRenderer.beginClip(
                                    viewport.contentLeftPx,
                                    viewport.contentTopPx,
                                    viewport.contentRightPx,
                                    viewport.contentBottomPx
                                )
                                glRenderer.drawRectTexture2D(
                                    texId = state.texId,
                                    leftPx = state.leftPx,
                                    topPx = state.topPx,
                                    rightPx = state.rightPx,
                                    bottomPx = state.bottomPx
                                )
                                glRenderer.endClip()
                            }
                        }
                        is ExportDrawOp.VideoSlot -> Unit
                    }
                }

                eglSurface.setPresentationTime((frameIdx.toLong() * 1_000_000_000L) / fps)
                eglSurface.swapBuffers()
                drainEncoder(endOfStream = false)

                val pct = (25 + ((frameIdx + 1) * 66) / totalFrames).coerceIn(25, 91)
                if (pct != lastReportedPercent) {
                    lastReportedPercent = pct
                    onProgress(pct / 100f)
                }
            }

            drainEncoder(endOfStream = true)

            // 6. Mux the pre-encoded AAC soundtrack directly into the MP4
            if (muxerStarted && audioTrackIndex >= 0) {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(preparedAudio.tempFile.absolutePath)
                    var matchedTrack = -1
                    for (t in 0 until extractor.trackCount) {
                        val fmt = extractor.getTrackFormat(t)
                        if (fmt.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                            matchedTrack = t
                            break
                        }
                    }
                    if (matchedTrack >= 0) {
                        extractor.selectTrack(matchedTrack)
                        val buf = ByteBuffer.allocateDirect(256 * 1024)
                        val audioInfo = MediaCodec.BufferInfo()
                        var lastAudioPtsUs = -1L
                        while (!cancelToken.get()) {
                            buf.clear()
                            val sampleSize = extractor.readSampleData(buf, 0)
                            if (sampleSize < 0) break
                            val rawPtsUs = extractor.sampleTime
                            if (sampleSize == 0 || rawPtsUs < 0L) {
                                extractor.advance()
                                continue
                            }
                            val safePts = if (rawPtsUs <= lastAudioPtsUs) lastAudioPtsUs + 1L else rawPtsUs
                            lastAudioPtsUs = safePts
                            audioInfo.offset = 0
                            audioInfo.size = sampleSize
                            audioInfo.presentationTimeUs = safePts
                            audioInfo.flags = extractor.sampleFlags
                            muxer.writeSampleData(audioTrackIndex, buf, audioInfo)
                            extractor.advance()
                        }
                    }
                } finally {
                    runCatching { extractor.release() }
                }
            }

            if (cancelToken.get()) {
                throw InterruptedException("تم إلغاء تصدير الفيديو")
            }

            if (muxerStarted && writtenVideoFrames > 0L) {
                runCatching { muxer.stop() }
            }
            if (!muxerStarted || writtenVideoFrames <= 0L) {
                throw IOException("لم يتم إنتاج أي إطار فيديو صالح أثناء التصدير")
            }
            runCatching { muxer.release() }
            muxer = null
            muxerStarted = false

            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            encoder = null

            staticTexIds.forEach { glRenderer.deleteTexture(it) }
            staticTexIds.clear()
            audioSlotCache.values.forEach { state ->
                glRenderer.deleteTexture(state.texId)
                if (!state.bitmap.isRecycled) state.bitmap.recycle()
            }
            audioSlotCache.clear()
            glRenderer.release()
            glRenderer = null
            eglSurface.release()
            eglSurface = null
            runCatching { inputSurface.release() }
            inputSurface = null

            val probedSize = probeExportedVideoDimensions(outputFile)
            if (probedSize != null) {
                if (probedSize.first != EXPORT_VIDEO_WIDTH || probedSize.second != EXPORT_VIDEO_HEIGHT) {
                    throw IOException(
                        "دقة الفيديو النهائية (${probedSize.first}×${probedSize.second}) لا تطابق 1920×1080"
                    )
                }
                verifiedOutWidth = probedSize.first
                verifiedOutHeight = probedSize.second
            }

            onProgress(0.96f)
            val savedToGallery = saveVideoToMediaStore(outputFile, fileName, verifiedOutWidth, verifiedOutHeight)

            val shareUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outputFile
            )
            onProgress(1f)

            Result.success(
                ExportedVideoResult(
                    shareUri = shareUri,
                    savedDisplayName = fileName,
                    widthPx = verifiedOutWidth,
                    heightPx = verifiedOutHeight,
                    durationMs = totalDurationMs,
                    savedToGallery = savedToGallery
                )
            )
        } catch (e: InterruptedException) {
            outputFile?.let { runCatching { it.delete() } }
            Result.failure(IOException("تم إلغاء تصدير الفيديو"))
        } catch (e: OutOfMemoryError) {
            outputFile?.let { runCatching { it.delete() } }
            Result.failure(IOException("المحتوى المحدد كبير جداً على الذاكرة، جرّب تحديد مساحة أصغر", e))
        } catch (e: Exception) {
            outputFile?.let { runCatching { it.delete() } }
            Result.failure(IOException("تعذر تصدير الفيديو: ${e.message ?: ""}", e))
        } finally {
            preparedAudio?.tempFile?.let { runCatching { it.delete() } }
            runCatching {
                glRenderer?.let { renderer ->
                    staticTexIds.forEach { renderer.deleteTexture(it) }
                    audioSlotCache.values.forEach { renderer.deleteTexture(it.texId) }
                    renderer.release()
                }
            }
            audioSlotCache.values.forEach { state ->
                if (!state.bitmap.isRecycled) state.bitmap.recycle()
            }
            audioSlotCache.clear()
            runCatching { eglSurface?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { inputSurface?.release() }
            drawOps.forEach { op ->
                if (op is ExportDrawOp.StaticLayer && !op.bitmap.isRecycled) op.bitmap.recycle()
            }
        }
    }

    private class AudioSlotRenderState(
        val item: BoardItemEntity,
        val bitmap: Bitmap,
        val canvas: Canvas,
        val pxPerWorld: Float,
        var texId: Int,
        val leftPx: Float,
        val topPx: Float,
        val rightPx: Float,
        val bottomPx: Float
    )

    private data class StartedEncoder(
        val codec: MediaCodec,
        val inputSurface: android.view.Surface,
        val width: Int,
        val height: Int,
        val hasColorMetadata: Boolean
    )

    /**
     * Strictly configures and starts an exact 1920 x 1080 (Full HD 1080p) H.264 encoder.
     *
     * Never silently downgrades below 1920 x 1080. Tries all surface-capable AVC encoders
     * (hardware encoders reporting 1080p support first, then software encoders reporting
     * 1080p support, then remaining hardware/software encoders in case a ROM misreports
     * [isSizeSupported]), preferring CBR -> VBR -> default bitrate mode and 14 -> 16 -> 12 Mbps
     * (with 10 -> 8 Mbps last-resort fallbacks) so mostly-static board text and sharp edges stay
     * crisp at exact 1920 x 1080 instead of collapsing under VBR.
     */
    private fun createAndStartExact1080pEncoder(fps: Int): StartedEncoder {
        val targetW = EXPORT_VIDEO_WIDTH
        val targetH = EXPORT_VIDEO_HEIGHT
        val candidates = enumerateAvcSurfaceEncoders(targetW, targetH)
        var lastError: Exception? = null

        for (info in candidates) {
            val codecName = info?.name
            val avcCaps = runCatching { info?.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull()
            val videoCaps = avcCaps?.videoCapabilities
            val encoderCaps = avcCaps?.encoderCapabilities

            val supportsCbr = runCatching {
                encoderCaps?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR) == true
            }.getOrDefault(false)
            val supportsVbr = runCatching {
                encoderCaps?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) == true
            }.getOrDefault(false)
            val modeAttempts = selectExportVideoBitrateModes(supportsCbr = supportsCbr, supportsVbr = supportsVbr)

            val bitrateAttempts = selectExportVideoBitrateAttempts(
                lowerBps = videoCaps?.bitrateRange?.lower,
                upperBps = videoCaps?.bitrateRange?.upper
            )

            val levelsByProfile = avcCaps?.profileLevels
                ?.groupBy { it.profile }
                ?.mapValues { (_, list) -> list.maxOfOrNull { it.level } }
                .orEmpty()
            val profileAttempts: List<Pair<Int?, Int?>> = buildList {
                if (levelsByProfile.containsKey(MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)) {
                    add(MediaCodecInfo.CodecProfileLevel.AVCProfileHigh to levelsByProfile[MediaCodecInfo.CodecProfileLevel.AVCProfileHigh])
                }
                if (levelsByProfile.containsKey(MediaCodecInfo.CodecProfileLevel.AVCProfileMain)) {
                    add(MediaCodecInfo.CodecProfileLevel.AVCProfileMain to levelsByProfile[MediaCodecInfo.CodecProfileLevel.AVCProfileMain])
                }
                add(null to null) // Native encoder default profile fallback
            }

            for ((profile, level) in profileAttempts) {
                for (bitrateMode in modeAttempts) {
                    for (bitrate in bitrateAttempts) {
                        var codec: MediaCodec? = null
                        var surface: android.view.Surface? = null
                        try {
                            codec = if (codecName != null) {
                                MediaCodec.createByCodecName(codecName)
                            } else {
                                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                            }
                            fun buildFormat(includePriority: Boolean, includeColorMetadata: Boolean): MediaFormat {
                                return MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, targetW, targetH).apply {
                                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                                    // 1-second GOP keeps fine text/edges crisp and prevents bitrate collapse on static board frames
                                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, EXPORT_VIDEO_I_FRAME_INTERVAL_SEC)
                                    if (bitrateMode != null) {
                                        setInteger(MediaFormat.KEY_BITRATE_MODE, bitrateMode)
                                    }
                                    if (profile != null) {
                                        setInteger(MediaFormat.KEY_PROFILE, profile)
                                        if (level != null) {
                                            setInteger(MediaFormat.KEY_LEVEL, level)
                                        }
                                    }
                                    if (includeColorMetadata) {
                                        applyExportVideoColorMetadata(this)
                                    }
                                    if (includePriority && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                        // Non-realtime (1) lets offline export spend full quality/rate-control budget
                                        setInteger(MediaFormat.KEY_PRIORITY, 1)
                                    }
                                }
                            }
                            val configureAttempts = listOf(
                                true to (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N),
                                false to (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N),
                                false to false
                            ).distinct()
                            var configuredWithColorMetadata = false
                            var lastConfigError: Exception? = null
                            for ((withPriority, withColor) in configureAttempts) {
                                try {
                                    codec.configure(
                                        buildFormat(includePriority = withPriority, includeColorMetadata = withColor),
                                        null,
                                        null,
                                        MediaCodec.CONFIGURE_FLAG_ENCODE
                                    )
                                    configuredWithColorMetadata = withColor
                                    lastConfigError = null
                                    break
                                } catch (e: Exception) {
                                    lastConfigError = e
                                }
                            }
                            if (lastConfigError != null) {
                                throw lastConfigError
                            }
                            surface = codec.createInputSurface()
                            codec.start()
                            // Reinforce target bitrate after start for OEM encoders that reset rate control on surface attach
                            runCatching {
                                codec.setParameters(Bundle().apply {
                                    putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bitrate)
                                })
                            }
                            return StartedEncoder(codec, surface, targetW, targetH, configuredWithColorMetadata)
                        } catch (e: Exception) {
                            runCatching { surface?.release() }
                            runCatching { codec?.release() }
                            lastError = e
                        }
                    }
                }
            }
        }
        throw lastError ?: IOException("تعذر تهيئة مرمّز الفيديو بدقة 1920×1080 على هذا الجهاز")
    }

    private fun enumerateAvcSurfaceEncoders(targetW: Int, targetH: Int): List<MediaCodecInfo?> {
        val hwSupported = mutableListOf<MediaCodecInfo>()
        val swSupported = mutableListOf<MediaCodecInfo>()
        val hwOther = mutableListOf<MediaCodecInfo>()
        val swOther = mutableListOf<MediaCodecInfo>()
        runCatching {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            for (info in infos) {
                if (!info.isEncoder) continue
                val supportsAvc = info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }
                if (!supportsAvc) continue
                val avcCaps = runCatching { info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC) }.getOrNull() ?: continue
                val supportsSurface = avcCaps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                if (!supportsSurface) continue

                val isSoftware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isSoftwareOnly
                } else {
                    val lower = info.name.lowercase()
                    lower.startsWith("omx.google.") || lower.startsWith("c2.android.") || lower.contains(".sw.")
                }
                val reports1080p = runCatching {
                    avcCaps.videoCapabilities?.isSizeSupported(targetW, targetH) == true
                }.getOrDefault(false)
                when {
                    !isSoftware && reports1080p -> hwSupported.add(info)
                    isSoftware && reports1080p -> swSupported.add(info)
                    !isSoftware -> hwOther.add(info)
                    else -> swOther.add(info)
                }
            }
        }
        return (hwSupported + swSupported + hwOther + swOther).ifEmpty { listOf(null) }
    }

    /**
     * Pre-renders all non-video board artwork ONCE at exact output resolution, grouped into
     * alternating static layers around video slots so z-order (including threads behind items,
     * shadows beneath videos, items overlapping videos, and pushpins on top) is 100% preserved.
     */
    private fun buildStaticDrawOps(
        viewport: ExportViewportTransform,
        selectionWorldRect: RectF,
        allItems: List<BoardItemEntity>,
        visibleItems: List<BoardItemEntity>,
        links: List<BoardLinkEntity>,
        posterBitmaps: Map<String, Bitmap>,
        palette: AppColorPalette,
        isDark: Boolean,
        cairoTypeface: Typeface,
        bodyTypeface: Typeface,
        output: MutableList<ExportDrawOp>,
        animatedAudioIds: Set<String> = emptySet(),
        renderVideoSlotsAsStatic: Boolean = false
    ) {
        val outWidth = viewport.outWidth
        val outHeight = viewport.outHeight
        val fullWorldRect = RectF(
            selectionWorldRect.left - viewport.offsetX / viewport.scale,
            selectionWorldRect.top - viewport.offsetY / viewport.scale,
            selectionWorldRect.left + (outWidth - viewport.offsetX) / viewport.scale,
            selectionWorldRect.top + (outHeight - viewport.offsetY) / viewport.scale
        )
        val rawItemMap = allItems.associateBy { it.id }
        val candidateLinks = links.filter { link ->
            val a = rawItemMap[link.fromItemId] ?: return@filter false
            val b = rawItemMap[link.toItemId] ?: return@filter false
            val minX = min(a.x, b.x) - 120f
            val minY = min(a.y, b.y) - 120f
            val maxX = max(a.x + a.width, b.x + b.width) + 120f
            val maxY = max(a.y + a.height, b.y + b.height) + 120f
            RectF.intersects(RectF(minX, minY, maxX, maxY), selectionWorldRect)
        }

        // Tighten IMAGE/VIDEO bounds ONLY for visible items & visible-link endpoints (zero disk I/O offscreen)
        val relevantItems = LinkedHashMap<String, BoardItemEntity>(visibleItems.size + candidateLinks.size)
        for (item in visibleItems) relevantItems[item.id] = item
        for (link in candidateLinks) {
            rawItemMap[link.fromItemId]?.let { relevantItems.putIfAbsent(it.id, it) }
            rawItemMap[link.toItemId]?.let { relevantItems.putIfAbsent(it.id, it) }
        }
        val itemMap = HashMap<String, BoardItemEntity>(relevantItems.size)
        for ((id, item) in relevantItems) {
            val fitted = when (item.itemType) {
                BoardItemType.IMAGE -> {
                    fitItemBoundsToAspect(item, MediaStorageManager.resolveItemNaturalAspect(item))
                }
                BoardItemType.VIDEO -> {
                    val poster = posterBitmaps[id]
                    val aspect = if (poster != null && poster.width > 0 && poster.height > 0) {
                        poster.width.toFloat() / poster.height.toFloat()
                    } else MediaStorageManager.resolveItemNaturalAspect(item)
                    fitItemBoundsToAspect(item, aspect)
                }
                else -> item
            }
            itemMap[id] = fitted
        }
        val effectiveVisibleItems = visibleItems.map { itemMap[it.id] ?: it }

        val visibleLinks = candidateLinks.filter { link ->
            val a = itemMap[link.fromItemId] ?: return@filter false
            val b = itemMap[link.toItemId] ?: return@filter false
            val minX = min(a.x, b.x) - 120f
            val minY = min(a.y, b.y) - 120f
            val maxX = max(a.x + a.width, b.x + b.width) + 120f
            val maxY = max(a.y + a.height, b.y + b.height) + 120f
            RectF.intersects(RectF(minX, minY, maxX, maxY), selectionWorldRect)
        }

        // Supersample static board layers at 1.5x (2880x1620 -> exact 1920x1080) for razor-sharp
        // anti-aliased text, pushpins, and threads matching image export clarity.
        val visibleMediaCount = effectiveVisibleItems.count {
            it.itemType == BoardItemType.IMAGE || it.itemType == BoardItemType.VIDEO
        }
        val ssaaFactor = if (Runtime.getRuntime().maxMemory() >= 192L * 1024L * 1024L && visibleMediaCount <= 48) 1.5f else 1f
        val layerW = (outWidth * ssaaFactor).roundToInt()
        val layerH = (outHeight * ssaaFactor).roundToInt()
        val downsamplePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val imageHardCap = when {
            visibleMediaCount > 60 -> 1280
            visibleMediaCount > 24 -> 2048
            else -> 3072
        }

        // Reuse a single scratch SSAA bitmap across all static layer splits to eliminate
        // repeated 18.7 MB ARGB_8888 allocations and GC pauses during multi-layer exports.
        val reusableSsaaBmp: Bitmap? = if (ssaaFactor != 1f) {
            Bitmap.createBitmap(layerW, layerH, Bitmap.Config.ARGB_8888)
        } else {
            null
        }
        val reusableSsaaCanvas: Canvas? = reusableSsaaBmp?.let(::Canvas)

        try {
        fun createLayerCanvas(withBackground: Boolean): Pair<Bitmap, Canvas> {
            val bmp = reusableSsaaBmp?.also { it.eraseColor(android.graphics.Color.TRANSPARENT) }
                ?: Bitmap.createBitmap(layerW, layerH, Bitmap.Config.ARGB_8888)
            val canvas = reusableSsaaCanvas ?: Canvas(bmp)
            canvas.save()
            if (ssaaFactor != 1f) {
                canvas.scale(ssaaFactor, ssaaFactor)
            }
            if (withBackground) {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, outWidth.toFloat(), outHeight.toFloat(),
                        imageExporter.toAndroidColor(if (isDark) palette.darkCanvasStart else palette.lightCanvasStart),
                        imageExporter.toAndroidColor(if (isDark) palette.darkCanvasEnd else palette.lightCanvasEnd),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, outWidth.toFloat(), outHeight.toFloat(), bgPaint)
            }
            canvas.save()
            canvas.translate(viewport.offsetX, viewport.offsetY)
            canvas.scale(viewport.scale, viewport.scale)
            canvas.translate(-selectionWorldRect.left, -selectionWorldRect.top)
            if (withBackground) {
                // Seamless edge-to-edge adaptive dot grid across the entire 1920 x 1080 board backdrop
                imageExporter.drawGridDots(canvas, fullWorldRect, palette, isDark)
            }
            // Strictly clip all selected board items, threads, shadows, and pushpins to the selection box
            canvas.clipRect(selectionWorldRect)
            if (withBackground) {
                for (link in visibleLinks) {
                    val from = itemMap[link.fromItemId] ?: continue
                    val to = itemMap[link.toItemId] ?: continue
                    imageExporter.drawThreadStrand(canvas, from, to, link)
                }
            }
            return bmp to canvas
        }

        // Batch non-overlapping videos together so dozens of side-by-side videos share minimal GPU layers
        // while preserving exact z-order whenever a higher-z item overlaps a pending video.
        var currentLayer: Pair<Bitmap, Canvas>? = createLayerCanvas(withBackground = true)
        var currentLayerHasContent = true
        val pendingSlots = mutableListOf<ExportDrawOp>()
        val pendingSlotBounds = mutableListOf<RectF>()

        fun flushLayer() {
            val pair = currentLayer ?: return
            pair.second.restore() // world transform + clip
            pair.second.restore() // ssaa scale save
            if (currentLayerHasContent) {
                val finalBmp = if (ssaaFactor != 1f) {
                    val downsampled = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                    val dstCanvas = Canvas(downsampled)
                    dstCanvas.drawBitmap(
                        pair.first,
                        null,
                        RectF(0f, 0f, outWidth.toFloat(), outHeight.toFloat()),
                        downsamplePaint
                    )
                    downsampled
                } else {
                    pair.first
                }
                output.add(ExportDrawOp.StaticLayer(finalBmp))
            } else if (reusableSsaaBmp == null) {
                pair.first.recycle()
            }
            currentLayer = null
            currentLayerHasContent = false
        }

        fun flushPendingSlots() {
            if (pendingSlots.isEmpty()) return
            flushLayer()
            output.addAll(pendingSlots)
            pendingSlots.clear()
            pendingSlotBounds.clear()
        }

        for (item in effectiveVisibleItems) {
            val itemRect = RectF(item.x, item.y, item.x + item.width, item.y + item.height)
            if (item.itemType == BoardItemType.VIDEO && !renderVideoSlotsAsStatic) {
                // Flush pending slots only if this higher-z video overlaps one of them,
                // so its shadow sits cleanly on top of the lower-z slot while non-overlapping items batch.
                if (pendingSlots.isNotEmpty() && pendingSlotBounds.any { RectF.intersects(it, itemRect) }) {
                    flushPendingSlots()
                }
                val poster = posterBitmaps[item.id]
                val shadowBounds = if (poster != null && poster.width > 0 && poster.height > 0) {
                    val fit = computeCenterFitCardRect(
                        videoWidth = poster.width,
                        videoHeight = poster.height,
                        rotationDegrees = 0,
                        leftPx = item.x,
                        topPx = item.y,
                        rightPx = item.x + item.width,
                        bottomPx = item.y + item.height
                    )
                    RectF(fit[0], fit[1], fit[2], fit[3])
                } else {
                    itemRect
                }
                val shadowRadius = min(3f, min(shadowBounds.width(), shadowBounds.height()) * 0.5f)
                val layer = currentLayer ?: createLayerCanvas(withBackground = false).also { currentLayer = it }
                imageExporter.drawCardShadow(layer.second, shadowBounds, shadowRadius)
                currentLayerHasContent = true
                pendingSlots.add(ExportDrawOp.VideoSlot(item))
                pendingSlotBounds.add(itemRect)
            } else if ((item.itemType == BoardItemType.AUDIO || item.itemType == BoardItemType.UPLOADED_AUDIO) &&
                item.id in animatedAudioIds
            ) {
                // Dynamic audio card renders with its own shadow & live animation in GL
                val paddedRect = RectF(itemRect.left - 24f, itemRect.top - 24f, itemRect.right + 24f, itemRect.bottom + 24f)
                if (pendingSlots.isNotEmpty() && pendingSlotBounds.any { RectF.intersects(it, paddedRect) }) {
                    flushPendingSlots()
                }
                pendingSlots.add(ExportDrawOp.AudioSlot(item))
                pendingSlotBounds.add(paddedRect)
            } else {
                // Only flush open dynamic batch if this higher-z static item actually overlaps one of them
                if (pendingSlots.isNotEmpty() && pendingSlotBounds.any { RectF.intersects(it, itemRect) }) {
                    flushPendingSlots()
                }
                val layer = currentLayer ?: createLayerCanvas(withBackground = false).also { currentLayer = it }
                when (item.itemType) {
                    BoardItemType.IMAGE -> {
                        val path = item.mediaPath ?: continue
                        if (!File(path).exists()) continue
                        val reqEdge = (max(item.width, item.height) * viewport.scale * 2.0f)
                            .toInt()
                            .coerceIn(256, imageHardCap)
                        val bmp = imageExporter.decodeBitmapForExport(path, reqEdge) ?: continue
                        try {
                            imageExporter.drawImageItem(layer.second, item, bmp, isDark, cairoTypeface)
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                    BoardItemType.VIDEO -> {
                        // Static poster representation when exporting audio-in-video mode
                        val poster = posterBitmaps[item.id]
                        if (poster != null && !poster.isRecycled) {
                            imageExporter.drawImageItem(layer.second, item, poster, isDark, cairoTypeface)
                        } else {
                            val shadowRadius = min(3f, min(item.width, item.height) * 0.5f)
                            imageExporter.drawCardShadow(layer.second, itemRect, shadowRadius)
                            val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = if (isDark) android.graphics.Color.rgb(24, 34, 44) else android.graphics.Color.rgb(28, 38, 48)
                            }
                            layer.second.drawRect(itemRect, placeholderPaint)
                        }
                    }
                    BoardItemType.AUDIO -> {
                        imageExporter.drawAudioItem(layer.second, item, palette, isDark, cairoTypeface, bodyTypeface)
                    }
                    BoardItemType.UPLOADED_AUDIO -> {
                        imageExporter.drawUploadedAudioItem(layer.second, item, palette, isDark, cairoTypeface, bodyTypeface)
                    }
                    BoardItemType.PAPER_NOTE,
                    BoardItemType.STICKY_NOTE,
                    BoardItemType.CLIPPING -> {
                        imageExporter.drawPaperItem(layer.second, item, isDark, cairoTypeface, bodyTypeface)
                    }
                }
                currentLayerHasContent = true
            }
        }

        // Flush any remaining batched slots before drawing top pushpins
        flushPendingSlots()

        // Draw unoccluded pushpins on top of all items (O(1) spatial check)
        if (visibleLinks.isNotEmpty()) {
            val spatialIndex = SpatialItemIndex(effectiveVisibleItems)
            val layer = currentLayer ?: createLayerCanvas(withBackground = false).also { currentLayer = it }
            for (link in visibleLinks) {
                val from = itemMap[link.fromItemId] ?: continue
                val to = itemMap[link.toItemId] ?: continue
                val start = computeFixedPinAnchor(from, link.fromAnchorX, link.fromAnchorY, to)
                val end = computeFixedPinAnchor(to, link.toAnchorX, link.toAnchorY, from)
                val pinColor = link.colorHex.toInt()
                if (!spatialIndex.isPinOccluded(start, from)) {
                    imageExporter.drawPushpin(layer.second, start.x, start.y, pinColor)
                }
                if (!spatialIndex.isPinOccluded(end, to)) {
                    imageExporter.drawPushpin(layer.second, end.x, end.y, pinColor)
                }
            }
            currentLayerHasContent = true
        }
        flushLayer()
        } finally {
            reusableSsaaBmp?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun probeExportedVideoDimensions(videoFile: File): Pair<Int, Int>? {
        val retriever = MediaMetadataRetriever()
        val fromRetriever = runCatching {
            retriever.setDataSource(videoFile.absolutePath)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = ((retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0) % 360 + 360) % 360
            val effW = if (rot == 90 || rot == 270) h else w
            val effH = if (rot == 90 || rot == 270) w else h
            if (effW > 0 && effH > 0) effW to effH else null
        }.getOrNull()
        runCatching { retriever.release() }
        if (fromRetriever != null) return fromRetriever

        val extractor = MediaExtractor()
        val fromExtractor = runCatching {
            extractor.setDataSource(videoFile.absolutePath)
            for (t in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(t)
                if (fmt.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")) {
                    return@runCatching resolveEncodedVideoDimensions(fmt)
                }
            }
            null
        }.getOrNull()
        runCatching { extractor.release() }
        return fromExtractor
    }

    private fun saveVideoToMediaStore(videoFile: File, fileName: String, widthPx: Int, heightPx: Int): Boolean {
        if (!videoFile.exists() || videoFile.length() == 0L) return false
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.WIDTH, widthPx)
                put(MediaStore.Video.Media.HEIGHT, heightPx)
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/GlassWhiteboard")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        var created: Uri? = null
        return try {
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            created = uri
            val out = resolver.openOutputStream(uri) ?: throw IOException("تعذر فتح ملف المعرض للحفظ")
            out.use { o ->
                FileInputStream(videoFile).use { input ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        o.write(buffer, 0, read)
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            true
        } catch (_: Exception) {
            created?.let { runCatching { resolver.delete(it, null, null) } }
            false
        }
    }

    private class IdentityHashMapCompat {
        private val map = java.util.IdentityHashMap<ExportDrawOp.StaticLayer, Int>()
        fun put(key: ExportDrawOp.StaticLayer, value: Int) {
            map[key] = value
        }
        fun get(key: ExportDrawOp.StaticLayer): Int = map[key] ?: 0
    }
}

internal const val EXPORT_VIDEO_WIDTH = 1920
internal const val EXPORT_VIDEO_HEIGHT = 1080
internal const val EXPORT_VIDEO_TARGET_BITRATE_BPS = 14_000_000
internal const val EXPORT_VIDEO_MIN_TARGET_BITRATE_BPS = 12_000_000
internal const val EXPORT_VIDEO_MAX_TARGET_BITRATE_BPS = 16_000_000
internal const val EXPORT_VIDEO_I_FRAME_INTERVAL_SEC = 1
internal val EXPORT_VIDEO_BITRATE_LADDER_BPS = listOf(
    EXPORT_VIDEO_TARGET_BITRATE_BPS,
    EXPORT_VIDEO_MAX_TARGET_BITRATE_BPS,
    EXPORT_VIDEO_MIN_TARGET_BITRATE_BPS,
    10_000_000,
    8_000_000
)

internal fun selectExportVideoBitrateModes(supportsCbr: Boolean, supportsVbr: Boolean): List<Int?> {
    return buildList {
        // Prefer CBR first so encoders hold 12-16 Mbps on mostly-static board scenes instead of collapsing under VBR
        if (supportsCbr) add(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
        if (supportsVbr) add(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
        add(null) // Native encoder default fallback
    }
}

internal fun selectExportVideoBitrateAttempts(lowerBps: Int? = null, upperBps: Int? = null): List<Int> {
    return EXPORT_VIDEO_BITRATE_LADDER_BPS.map { desired ->
        if (lowerBps != null && upperBps != null && lowerBps <= upperBps) {
            desired.coerceIn(lowerBps, upperBps)
        } else {
            desired
        }
    }.distinct()
}

/**
 * Computes the effective displayed pixel dimensions of an encoded video [MediaFormat],
 * honoring crop metadata (`crop-left/right/top/bottom`) when a codec pads height (for example
 * H.264 macroblock-aligned 1920x1088 buffers cropped to display as exact 1920x1080).
 */
internal fun resolveEncodedVideoDimensions(
    width: Int,
    height: Int,
    cropLeft: Int? = null,
    cropRight: Int? = null,
    cropTop: Int? = null,
    cropBottom: Int? = null
): Pair<Int, Int>? {
    val hasHorizontalCrop = cropLeft != null && cropRight != null && cropRight >= cropLeft
    val hasVerticalCrop = cropTop != null && cropBottom != null && cropBottom >= cropTop
    val displayW = if (hasHorizontalCrop) (cropRight - cropLeft + 1) else width
    val displayH = if (hasVerticalCrop) (cropBottom - cropTop + 1) else height
    return if (displayW > 0 && displayH > 0) displayW to displayH else null
}

internal fun resolveEncodedVideoDimensions(format: MediaFormat): Pair<Int, Int>? {
    val width = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
    val height = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
    val cropLeft = if (format.containsKey("crop-left")) format.getInteger("crop-left") else null
    val cropRight = if (format.containsKey("crop-right")) format.getInteger("crop-right") else null
    val cropTop = if (format.containsKey("crop-top")) format.getInteger("crop-top") else null
    val cropBottom = if (format.containsKey("crop-bottom")) format.getInteger("crop-bottom") else null
    return resolveEncodedVideoDimensions(width, height, cropLeft, cropRight, cropTop, cropBottom)
}

internal data class ExportViewportTransform(
    val outWidth: Int,
    val outHeight: Int,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val contentLeftPx: Float,
    val contentTopPx: Float,
    val contentRightPx: Float,
    val contentBottomPx: Float
)

/**
 * Uniformly aspect-fits any selected board region ([selW] x [selH]) centered inside an exact
 * [outWidth] x [outHeight] (1920 x 1080 Full HD) frame with zero stretching or distortion.
 */
internal fun computeExact1080pFitTransform(
    selW: Float,
    selH: Float,
    outWidth: Int = EXPORT_VIDEO_WIDTH,
    outHeight: Int = EXPORT_VIDEO_HEIGHT
): ExportViewportTransform {
    val safeW = selW.coerceAtLeast(16f)
    val safeH = selH.coerceAtLeast(16f)
    val scale = min(outWidth.toFloat() / safeW, outHeight.toFloat() / safeH)
    val drawnW = safeW * scale
    val drawnH = safeH * scale
    val offsetX = (outWidth.toFloat() - drawnW) * 0.5f
    val offsetY = (outHeight.toFloat() - drawnH) * 0.5f
    return ExportViewportTransform(
        outWidth = outWidth,
        outHeight = outHeight,
        scale = scale,
        offsetX = offsetX,
        offsetY = offsetY,
        contentLeftPx = offsetX,
        contentTopPx = offsetY,
        contentRightPx = offsetX + drawnW,
        contentBottomPx = offsetY + drawnH
    )
}

/**
 * Computes H.264-compatible even width/height dimensions preserving the selected region's
 * aspect ratio at full 1080p+ resolution ([maxLongEdge] = 1920). An optional [maxPixels]
 * cap can be supplied for fallback encoder tiers (e.g. Level 4.1 safe 1920*1088).
 */
internal fun computeEvenVideoDimensions(
    worldWidth: Float,
    worldHeight: Float,
    maxLongEdge: Int = 1920,
    maxPixels: Int = Int.MAX_VALUE
): Pair<Int, Int> {
    return computeAlignedVideoDimensions(
        worldWidth = worldWidth,
        worldHeight = worldHeight,
        maxLongEdge = maxLongEdge,
        maxPixels = maxPixels,
        widthAlignment = 2,
        heightAlignment = 2
    )
}

internal fun computeAlignedVideoDimensions(
    worldWidth: Float,
    worldHeight: Float,
    maxLongEdge: Int = 1920,
    maxPixels: Int = Int.MAX_VALUE,
    widthAlignment: Int = 2,
    heightAlignment: Int = 2
): Pair<Int, Int> {
    val safeW = worldWidth.coerceAtLeast(16f)
    val safeH = worldHeight.coerceAtLeast(16f)
    val edgeScale = maxLongEdge.toFloat() / max(safeW, safeH)
    val areaScale = if (maxPixels in 1 until Int.MAX_VALUE) {
        kotlin.math.sqrt(maxPixels.toDouble() / (safeW.toDouble() * safeH.toDouble())).toFloat()
    } else {
        Float.MAX_VALUE
    }
    val scale = min(edgeScale, areaScale)
    val alignW = max(2, if (widthAlignment % 2 == 0) widthAlignment else widthAlignment * 2)
    val alignH = max(2, if (heightAlignment % 2 == 0) heightAlignment else heightAlignment * 2)

    var w = (safeW * scale).roundToInt().coerceIn(240, maxLongEdge)
    var h = (safeH * scale).roundToInt().coerceIn(240, maxLongEdge)
    w = (w / alignW) * alignW
    h = (h / alignH) * alignH
    return w.coerceAtLeast(240) to h.coerceAtLeast(240)
}

internal data class VideoTimelineSegment(
    val item: BoardItemEntity,
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long
)

/**
 * Builds a strictly sequential timeline for exporting one or more videos in the exact order
 * chosen by the user. If [orderedIds] is empty, videos are ordered naturally RTL top-to-bottom.
 */
internal fun buildVideoTimelineSegments(
    videoItems: List<BoardItemEntity>,
    orderedIds: List<String> = emptyList(),
    durationResolver: (BoardItemEntity) -> Long = { it.audioDurationMs }
): List<VideoTimelineSegment> {
    if (videoItems.isEmpty()) return emptyList()
    val ordered = if (orderedIds.isNotEmpty()) {
        val byId = videoItems.associateBy { it.id }
        val seen = LinkedHashSet<String>()
        orderedIds.mapNotNull { id -> if (seen.add(id)) byId[id] else null }
            .ifEmpty { videoItems }
    } else {
        videoItems.sortedWith(compareBy({ (it.y / 120f).toInt() }, { -it.x }))
    }
    var cursor = 0L
    return ordered.map { item ->
        val dur = durationResolver(item).coerceIn(500L, MediaStorageManager.MAX_VIDEO_DURATION_MS)
        val seg = VideoTimelineSegment(item = item, startMs = cursor, endMs = cursor + dur, durationMs = dur)
        cursor += dur
        seg
    }
}

internal fun applyExportVideoColorMetadata(format: MediaFormat) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
        format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
    }
}

internal fun ensureOutputColorMetadata(format: MediaFormat) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        if (!format.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
            format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
        }
        if (!format.containsKey(MediaFormat.KEY_COLOR_RANGE)) {
            format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }
        if (!format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
            format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }
    }
}

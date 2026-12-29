package com.example.services

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Build
import com.example.data.BoardItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

internal data class AudioTimelineSegment(
    val item: BoardItemEntity,
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long
)

internal data class PreparedAudioTrack(
    val tempFile: File,
    val totalDurationMs: Long,
    val segments: List<AudioTimelineSegment>,
    val audioFormat: MediaFormat,
    val mime: String,
    val sampleRate: Int,
    val channels: Int
)

/**
 * Pure helper computing sequential audio timeline segments in the chosen user order.
 */
internal fun buildAudioTimelineSegments(
    audioItems: List<BoardItemEntity>,
    orderedIds: List<String>,
    durationResolver: (BoardItemEntity) -> Long
): List<AudioTimelineSegment> {
    if (audioItems.isEmpty() || orderedIds.isEmpty()) return emptyList()
    val byId = audioItems.associateBy { it.id }
    val out = ArrayList<AudioTimelineSegment>(orderedIds.size)
    var cursorMs = 0L
    for (id in orderedIds) {
        val item = byId[id] ?: continue
        val dur = durationResolver(item).coerceAtLeast(250L)
        out.add(
            AudioTimelineSegment(
                item = item,
                startMs = cursorMs,
                endMs = cursorMs + dur,
                durationMs = dur
            )
        )
        cursorMs += dur
    }
    return out
}

/**
 * Internal helper that decodes and normalizes one or more recorded/uploaded audio clips into a
 * temporary AAC-LC (.m4a) soundtrack file strictly for muxing into an exported 1080p MP4 video.
 *
 * Never saves an audio-only file to MediaStore or exposes a shareable audio output.
 */
internal class RegionAudioExporter(private val context: Context) {

    companion object {
        private const val TARGET_SAMPLE_RATE = 44_100
        private const val TARGET_CHANNELS = 2
        private const val TARGET_BITRATE = 128_000
        private const val TIMEOUT_US = 2_000L
    }

    suspend fun encodeClipsToTempAudioTrack(
        audioItems: List<BoardItemEntity>,
        orderedAudioIds: List<String>,
        cancelToken: AtomicBoolean = AtomicBoolean(false),
        onProgress: (Float) -> Unit = {}
    ): Result<PreparedAudioTrack> = withContext(Dispatchers.IO) {
        if (orderedAudioIds.isEmpty()) {
            return@withContext Result.failure(IOException("اختر مقطعاً صوتياً واحداً على الأقل"))
        }

        val itemById = audioItems.associateBy { it.id }
        val orderedExisting = orderedAudioIds.mapNotNull { id ->
            val item = itemById[id] ?: return@mapNotNull null
            val path = item.mediaPath ?: return@mapNotNull null
            if (!File(path).exists() || File(path).length() == 0L) null else item
        }
        if (orderedExisting.isEmpty()) {
            return@withContext Result.failure(IOException("تعذر العثور على ملفات الصوت المحددة"))
        }

        val probedDurations = HashMap<String, Long>(orderedExisting.size)
        val readableItems = ArrayList<BoardItemEntity>(orderedExisting.size)
        for (item in orderedExisting) {
            if (cancelToken.get()) {
                return@withContext Result.failure(InterruptedException("تم إلغاء تصدير الفيديو"))
            }
            val path = item.mediaPath ?: continue
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(path)
                val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    ?: item.audioDurationMs
                probedDurations[item.id] = dur.coerceAtLeast(250L)
                readableItems.add(item)
            } catch (_: Exception) {
                // Skip unreadable clip; if all fail we return an error below
            } finally {
                runCatching { retriever.release() }
            }
        }

        val estimatedSegments = buildAudioTimelineSegments(
            audioItems = readableItems,
            orderedIds = orderedAudioIds,
            durationResolver = { probedDurations[it.id] ?: it.audioDurationMs }
        )
        if (estimatedSegments.isEmpty()) {
            return@withContext Result.failure(IOException("تعذر قراءة المقاطع الصوتية المحددة"))
        }

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val tempFile = File(exportDir, ".tmp_audio_track_${System.currentTimeMillis()}_${System.nanoTime()}.m4a")

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        var totalFramesWritten = 0L
        val bufferInfo = MediaCodec.BufferInfo()
        val totalExpectedMs = estimatedSegments.last().endMs.coerceAtLeast(1L)

        fun drainEncoder(endOfStream: Boolean) {
            val activeEncoder = encoder ?: return
            val activeMuxer = muxer ?: return
            if (endOfStream) {
                var queuedEos = false
                for (attempt in 0 until 200) {
                    val inIdx = activeEncoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        activeEncoder.queueInputBuffer(
                            inIdx,
                            0,
                            0,
                            totalFramesWritten * 1_000_000L / TARGET_SAMPLE_RATE,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                        )
                        queuedEos = true
                        break
                    }
                    // Drain output to free input slot
                    val outIdx = activeEncoder.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxerStarted) {
                        trackIndex = activeMuxer.addTrack(activeEncoder.outputFormat)
                        activeMuxer.start()
                        muxerStarted = true
                    } else if (outIdx >= 0) {
                        val outBuf = activeEncoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                            muxerStarted && trackIndex >= 0
                        ) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            activeMuxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        activeEncoder.releaseOutputBuffer(outIdx, false)
                    }
                }
                if (!queuedEos) {
                    // Still drain any already-buffered output so short clips do not drop tail audio
                    drainEncoder(endOfStream = false)
                    return
                }
            }
            var eosRetries = 0
            while (true) {
                val outIdx = activeEncoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) TIMEOUT_US else 0L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream) break
                        eosRetries++
                        if (cancelToken.get() || eosRetries > 600) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = activeMuxer.addTrack(activeEncoder.outputFormat)
                            activeMuxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = activeEncoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                            muxerStarted && trackIndex >= 0
                        ) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            activeMuxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        val sawEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        activeEncoder.releaseOutputBuffer(outIdx, false)
                        if (sawEos) break
                    }
                }
            }
        }

        fun feedStereoPcm(stereoSamples: ShortArray, frameCount: Int) {
            val activeEncoder = encoder ?: return
            var frameOffset = 0
            var nullInputRetries = 0
            while (frameOffset < frameCount && !cancelToken.get()) {
                val inIdx = activeEncoder.dequeueInputBuffer(TIMEOUT_US)
                if (inIdx < 0) {
                    drainEncoder(endOfStream = false)
                    continue
                }
                val inBuf = activeEncoder.getInputBuffer(inIdx)
                if (inBuf == null) {
                    drainEncoder(endOfStream = false)
                    if (++nullInputRetries > 32) break
                    continue
                }
                nullInputRetries = 0
                inBuf.clear()
                val maxFramesInBuf = inBuf.remaining() / (TARGET_CHANNELS * 2)
                val framesToWrite = min(maxFramesInBuf, frameCount - frameOffset)
                val byteView = inBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                byteView.put(stereoSamples, frameOffset * TARGET_CHANNELS, framesToWrite * TARGET_CHANNELS)
                val ptsUs = totalFramesWritten * 1_000_000L / TARGET_SAMPLE_RATE
                activeEncoder.queueInputBuffer(
                    inIdx,
                    0,
                    framesToWrite * TARGET_CHANNELS * 2,
                    ptsUs,
                    0
                )
                frameOffset += framesToWrite
                totalFramesWritten += framesToWrite
                drainEncoder(endOfStream = false)
            }
        }

        try {
            val encFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                TARGET_SAMPLE_RATE,
                TARGET_CHANNELS
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, TARGET_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val exactSegments = ArrayList<AudioTimelineSegment>(estimatedSegments.size)
            for (seg in estimatedSegments) {
                if (cancelToken.get()) {
                    throw InterruptedException("تم إلغاء تصدير الفيديو")
                }
                val clipPath = seg.item.mediaPath ?: continue
                val startFrames = totalFramesWritten
                val ok = decodeClipIntoEncoder(
                    clipPath = clipPath,
                    cancelToken = cancelToken,
                    onStereoPcm = ::feedStereoPcm,
                    onClipProgress = { clipFraction ->
                        val overallMs = seg.startMs + (seg.durationMs * clipFraction)
                        onProgress((overallMs / totalExpectedMs.toFloat()).coerceIn(0f, 1f))
                    }
                )
                val writtenFrames = totalFramesWritten - startFrames
                if (ok && writtenFrames > 0L) {
                    val startMs = (startFrames * 1000L) / TARGET_SAMPLE_RATE
                    val endMs = (totalFramesWritten * 1000L) / TARGET_SAMPLE_RATE
                    exactSegments.add(
                        AudioTimelineSegment(
                            item = seg.item,
                            startMs = startMs,
                            endMs = endMs.coerceAtLeast(startMs + 250L),
                            durationMs = (endMs - startMs).coerceAtLeast(250L)
                        )
                    )
                }
            }

            if (cancelToken.get()) {
                throw InterruptedException("تم إلغاء تصدير الفيديو")
            }
            if (exactSegments.isEmpty() || totalFramesWritten == 0L) {
                throw IOException("تعذر فك تشفير المقاطع الصوتية للتصدير")
            }

            drainEncoder(endOfStream = true)
            onProgress(1f)

            if (muxerStarted) {
                muxer.stop()
                muxerStarted = false
            }
            muxer.release()
            muxer = null

            encoder.stop()
            encoder.release()
            encoder = null

            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw IOException("فشل تجهيز المسار الصوتي للفيديو")
            }

            val probe = MediaExtractor()
            var finalFormat: MediaFormat? = null
            var finalMime = MediaFormat.MIMETYPE_AUDIO_AAC
            var finalSampleRate = TARGET_SAMPLE_RATE
            var finalChannels = TARGET_CHANNELS
            try {
                probe.setDataSource(tempFile.absolutePath)
                for (t in 0 until probe.trackCount) {
                    val fmt = probe.getTrackFormat(t)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        finalFormat = fmt
                        finalMime = mime
                        finalSampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        } else TARGET_SAMPLE_RATE
                        finalChannels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        } else TARGET_CHANNELS
                        break
                    }
                }
            } finally {
                runCatching { probe.release() }
            }

            val resolvedFormat = finalFormat
                ?: throw IOException("تعذر قراءة تنسيق الصوت المجهّز للفيديو")

            val finalDurationMs = ((totalFramesWritten * 1000L) / TARGET_SAMPLE_RATE).coerceAtLeast(500L)
            Result.success(
                PreparedAudioTrack(
                    tempFile = tempFile,
                    totalDurationMs = finalDurationMs,
                    segments = exactSegments,
                    audioFormat = resolvedFormat,
                    mime = finalMime,
                    sampleRate = finalSampleRate,
                    channels = finalChannels
                )
            )
        } catch (e: InterruptedException) {
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            tempFile.delete()
            Result.failure(e)
        } catch (e: Exception) {
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            tempFile.delete()
            Result.failure(
                if (e is IOException) e
                else IOException("تعذر تجهيز الصوت للفيديو: ${e.message ?: ""}", e)
            )
        }
    }

    private fun decodeClipIntoEncoder(
        clipPath: String,
        cancelToken: AtomicBoolean,
        onStereoPcm: (ShortArray, Int) -> Unit,
        onClipProgress: (Float) -> Unit
    ): Boolean {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        return try {
            extractor.setDataSource(clipPath)
            var audioTrack = -1
            var trackFormat: MediaFormat? = null
            for (t in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(t)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = t
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrack < 0 || trackFormat == null) return false

            val mime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val durationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            } else {
                1L
            }
            var srcSampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            } else {
                TARGET_SAMPLE_RATE
            }
            var srcChannels = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else {
                1
            }
            var srcPcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                trackFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)
            ) {
                trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }

            extractor.selectTrack(audioTrack)
            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(trackFormat, null, null, 0)
                start()
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var sawAnyOutput = false
            var stalledCycles = 0

            while (!outputDone && !cancelToken.get()) {
                if (!inputDone) {
                    var fedCount = 0
                    while (!inputDone && fedCount < 4) {
                        val inIdx = decoder.dequeueInputBuffer(0L)
                        if (inIdx < 0) break
                        val inBuf = decoder.getInputBuffer(inIdx) ?: break
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, 0)
                            extractor.advance()
                            fedCount++
                            stalledCycles = 0
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (++stalledCycles > 1_250) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        stalledCycles = 0
                        val fmt = decoder.outputFormat
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                            fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                        ) {
                            srcPcmEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        stalledCycles = 0
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val stereoFrames = convertToTargetStereoPcm(
                                buffer = outBuf,
                                byteSize = info.size,
                                srcSampleRate = srcSampleRate,
                                srcChannels = srcChannels,
                                srcPcmEncoding = srcPcmEncoding
                            )
                            val frameCount = stereoFrames.size / TARGET_CHANNELS
                            if (frameCount > 0) {
                                sawAnyOutput = true
                                onStereoPcm(stereoFrames, frameCount)
                            }
                            if (durationUs > 1L) {
                                onClipProgress((info.presentationTimeUs.toFloat() / durationUs.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                    }
                }
            }
            sawAnyOutput
        } catch (_: Exception) {
            false
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    /**
     * Normalizes decoded PCM (8/16/24/32-bit int or 32-bit float, any channel count, any sample rate)
     * into 44.1 kHz stereo 16-bit PCM using linear interpolation resampling.
     */
    internal fun convertToTargetStereoPcm(
        buffer: ByteBuffer,
        byteSize: Int,
        srcSampleRate: Int,
        srcChannels: Int,
        srcPcmEncoding: Int
    ): ShortArray {
        val safeChannels = srcChannels.coerceIn(1, 8)
        val safeRate = srcSampleRate.coerceAtLeast(8_000)
        val ordered = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)

        val srcStereo: ShortArray = when {
            srcPcmEncoding == AudioFormat.ENCODING_PCM_FLOAT -> {
                val floatCount = byteSize / 4
                val frameCount = floatCount / safeChannels
                if (frameCount <= 0) return ShortArray(0)
                val fb = ordered.asFloatBuffer()
                val out = ShortArray(frameCount * 2)
                for (f in 0 until frameCount) {
                    val base = f * safeChannels
                    val l = fb.get(base).coerceIn(-1f, 1f)
                    val r = if (safeChannels >= 2) fb.get(base + 1).coerceIn(-1f, 1f) else l
                    out[f * 2] = (l * 32767f).toInt().toShort()
                    out[f * 2 + 1] = (r * 32767f).toInt().toShort()
                }
                out
            }
            srcPcmEncoding == AudioFormat.ENCODING_PCM_8BIT -> {
                val frameCount = byteSize / safeChannels
                if (frameCount <= 0) return ShortArray(0)
                val out = ShortArray(frameCount * 2)
                for (f in 0 until frameCount) {
                    val base = f * safeChannels
                    val l = (((ordered.get(base).toInt() and 0xFF) - 128) shl 8).toShort()
                    val r = if (safeChannels >= 2) (((ordered.get(base + 1).toInt() and 0xFF) - 128) shl 8).toShort() else l
                    out[f * 2] = l
                    out[f * 2 + 1] = r
                }
                out
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                srcPcmEncoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val sampleCount = byteSize / 3
                val frameCount = sampleCount / safeChannels
                if (frameCount <= 0) return ShortArray(0)
                val out = ShortArray(frameCount * 2)
                for (f in 0 until frameCount) {
                    val baseBytes = f * safeChannels * 3
                    val l = (((ordered.get(baseBytes + 2).toInt()) shl 8) or (ordered.get(baseBytes + 1).toInt() and 0xFF)).toShort()
                    val r = if (safeChannels >= 2) {
                        (((ordered.get(baseBytes + 5).toInt()) shl 8) or (ordered.get(baseBytes + 4).toInt() and 0xFF)).toShort()
                    } else l
                    out[f * 2] = l
                    out[f * 2 + 1] = r
                }
                out
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                srcPcmEncoding == AudioFormat.ENCODING_PCM_32BIT -> {
                val intCount = byteSize / 4
                val frameCount = intCount / safeChannels
                if (frameCount <= 0) return ShortArray(0)
                val ib = ordered.asIntBuffer()
                val out = ShortArray(frameCount * 2)
                for (f in 0 until frameCount) {
                    val base = f * safeChannels
                    val l = (ib.get(base) shr 16).toShort()
                    val r = if (safeChannels >= 2) (ib.get(base + 1) shr 16).toShort() else l
                    out[f * 2] = l
                    out[f * 2 + 1] = r
                }
                out
            }
            else -> {
                val shortCount = byteSize / 2
                val frameCount = shortCount / safeChannels
                if (frameCount <= 0) return ShortArray(0)
                val sb = ordered.asShortBuffer()
                if (safeChannels == TARGET_CHANNELS && safeRate == TARGET_SAMPLE_RATE) {
                    val out = ShortArray(frameCount * 2)
                    sb.get(out, 0, frameCount * 2)
                    return out
                }
                val out = ShortArray(frameCount * 2)
                for (f in 0 until frameCount) {
                    val base = f * safeChannels
                    val l = sb.get(base)
                    val r = if (safeChannels >= 2) sb.get(base + 1) else l
                    out[f * 2] = l
                    out[f * 2 + 1] = r
                }
                out
            }
        }

        val srcFrames = srcStereo.size / 2
        if (srcFrames <= 0 || safeRate == TARGET_SAMPLE_RATE) {
            return srcStereo
        }

        val dstFrames = ((srcFrames.toLong() * TARGET_SAMPLE_RATE) / safeRate).toInt().coerceAtLeast(1)
        val resampled = ShortArray(dstFrames * 2)
        val ratio = srcFrames.toDouble() / dstFrames.toDouble()
        for (i in 0 until dstFrames) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, srcFrames - 1)
            val idx1 = (idx0 + 1).coerceAtMost(srcFrames - 1)
            val frac = (srcPos - idx0).toFloat()
            val l0 = srcStereo[idx0 * 2].toFloat()
            val l1 = srcStereo[idx1 * 2].toFloat()
            val r0 = srcStereo[idx0 * 2 + 1].toFloat()
            val r1 = srcStereo[idx1 * 2 + 1].toFloat()
            resampled[i * 2] = (l0 + (l1 - l0) * frac).toInt().coerceIn(-32768, 32767).toShort()
            resampled[i * 2 + 1] = (r0 + (r1 - r0) * frac).toInt().coerceIn(-32768, 32767).toShort()
        }
        return resampled
    }
}

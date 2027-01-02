package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class MediaStorageManager(private val context: Context) {

    companion object {
        const val MAX_VIDEO_DURATION_MS = 5 * 60 * 1000L // 5 minutes
        private const val VIDEO_DURATION_TOLERANCE_MS = 1_500L
        private const val STREAM_BUFFER_BYTES = 256 * 1024
        private const val MAX_THUMB_DIM_PX = 1280
        private const val MAX_IMAGE_PREVIEW_DIM_PX = 1280
        private const val PREVIEW_MIN_BYTES = 350L * 1024L
        private const val MIN_HEADROOM_BYTES = 2L * 1024L * 1024L

        private val mediaAspectCache = ConcurrentHashMap<String, Float>()
        private val mediaAspectByPathCache = ConcurrentHashMap<String, Float>()
        private val imagePreviewPathCache = ConcurrentHashMap<String, String>()

        fun thumbnailPathForVideo(videoPath: String): String = "$videoPath.thumb.jpg"

        fun previewPathForImage(imagePath: String): String = "$imagePath.preview.jpg"

        /**
         * Zero-I/O lookup for a pre-generated lightweight image preview path.
         * Returns null if no preview is cached (caller falls back to original file).
         */
        fun peekCachedImagePreviewPath(imagePath: String): String? =
            imagePreviewPathCache[imagePath]?.takeIf { it.isNotEmpty() }

        /**
         * Creates a lightweight max-1280px JPEG display preview alongside large opaque images so
         * entering a board renders high-res photos almost instantaneously while keeping the full-res
         * original untouched for exports and zooming.
         */
        fun ensureImagePreview(imagePath: String): String? {
            imagePreviewPathCache[imagePath]?.let { cached ->
                return cached.takeIf { it.isNotEmpty() }
            }
            return runCatching {
                val src = File(imagePath)
                if (!src.exists() || src.length() == 0L) return null
                val preview = File(previewPathForImage(imagePath))
                if (preview.exists() && preview.length() > 0L) {
                    imagePreviewPathCache[imagePath] = preview.absolutePath
                    return preview.absolutePath
                }

                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(src.absolutePath, boundsOpts)
                val outW = boundsOpts.outWidth
                val outH = boundsOpts.outHeight
                if (outW <= 0 || outH <= 0) return null
                // Small images already decode instantaneously; skip extra sidecar file
                if (maxOf(outW, outH) <= 1600 && src.length() < PREVIEW_MIN_BYTES) {
                    imagePreviewPathCache[imagePath] = ""
                    return null
                }

                var sampleSize = 1
                while (maxOf(outW / sampleSize, outH / sampleSize) > MAX_IMAGE_PREVIEW_DIM_PX * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeFile(src.absolutePath, decodeOpts) ?: return null
                if (decoded.hasAlpha()) {
                    decoded.recycle()
                    imagePreviewPathCache[imagePath] = ""
                    return null
                }
                val maxSide = maxOf(decoded.width, decoded.height)
                val scaled = if (maxSide > MAX_IMAGE_PREVIEW_DIM_PX) {
                    val scale = MAX_IMAGE_PREVIEW_DIM_PX.toFloat() / maxSide.toFloat()
                    val dstW = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val dstH = (decoded.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, dstW, dstH, true).also {
                        if (it !== decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }
                try {
                    val tmp = File(preview.parentFile, "${preview.name}.tmp")
                    FileOutputStream(tmp).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
                        out.fd.sync()
                    }
                    if (!tmp.renameTo(preview)) {
                        tmp.copyTo(preview, overwrite = true)
                        tmp.delete()
                    }
                } finally {
                    if (!scaled.isRecycled) scaled.recycle()
                }
                if (preview.exists() && preview.length() > 0L) {
                    imagePreviewPathCache[imagePath] = preview.absolutePath
                    preview.absolutePath
                } else null
            }.getOrNull()
        }

        /**
         * Zero-I/O lookup for the last resolved natural aspect ratio of an image or video thumbnail.
         * Never touches the filesystem (safe to call on the main thread during Compose composition).
         */
        fun peekCachedItemNaturalAspect(item: BoardItemEntity): Float? {
            val rawPath = item.mediaPath?.takeIf { it.isNotBlank() } ?: return null
            return when (item.itemType) {
                BoardItemType.IMAGE -> peekCachedImageAspect(rawPath, readExif = true)
                BoardItemType.VIDEO -> peekCachedImageAspect(thumbnailPathForVideo(rawPath), readExif = false)
                else -> null
            }
        }

        fun peekCachedImageAspect(filePath: String, readExif: Boolean = true): Float? {
            val key = "$filePath|$readExif"
            val cached = mediaAspectByPathCache[key] ?: return null
            return if (cached > 0f) cached else null
        }

        /**
         * Reads the natural display aspect ratio (width / height) of an image or video thumbnail
         * strictly from headers (no pixel decode) and caches it by path/mtime/size.
         */
        fun resolveItemNaturalAspect(item: BoardItemEntity): Float? {
            val rawPath = item.mediaPath?.takeIf { it.isNotBlank() } ?: return null
            return when (item.itemType) {
                BoardItemType.IMAGE -> resolveImageFileAspect(File(rawPath), readExif = true)
                BoardItemType.VIDEO -> resolveImageFileAspect(File(thumbnailPathForVideo(rawPath)), readExif = false)
                else -> null
            }
        }

        fun resolveImageFileAspect(file: File, readExif: Boolean = true): Float? {
            if (!file.exists()) return null
            val absPath = file.absolutePath
            val cacheKey = "$absPath|${file.lastModified()}|${file.length()}|$readExif"
            mediaAspectCache[cacheKey]?.let { cached ->
                mediaAspectByPathCache["$absPath|$readExif"] = cached
                return if (cached > 0f) cached else null
            }
            val computed = runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(absPath, opts)
                if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
                val rotated = if (readExif) {
                    val orient = runCatching {
                        ExifInterface(absPath).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL
                        )
                    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
                    orient == ExifInterface.ORIENTATION_ROTATE_90 ||
                        orient == ExifInterface.ORIENTATION_ROTATE_270 ||
                        orient == ExifInterface.ORIENTATION_TRANSPOSE ||
                        orient == ExifInterface.ORIENTATION_TRANSVERSE
                } else false
                val effW = if (rotated) opts.outHeight.toFloat() else opts.outWidth.toFloat()
                val effH = if (rotated) opts.outWidth.toFloat() else opts.outHeight.toFloat()
                (effW / effH).takeIf { it.isFinite() && it > 0.05f }
            }.getOrNull()
            val stored = computed ?: -1f
            mediaAspectCache[cacheKey] = stored
            mediaAspectByPathCache["$absPath|$readExif"] = stored
            return computed
        }

        fun formatMediaDuration(durationMs: Long): String {
            val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }

    private val boardsRoot: File
        get() = File(context.filesDir, "boards").apply { mkdirs() }

    fun boardDir(boardId: String): File = File(boardsRoot, boardId).apply { mkdirs() }

    fun createTempAudioFile(boardId: String): File {
        val dir = File(boardDir(boardId), "audio").apply { mkdirs() }
        return File(dir, "aud_${UUID.randomUUID()}.m4a")
    }

    fun queryContentSize(uri: Uri): Long? {
        if (uri.scheme == "file") {
            val p = uri.path
            if (!p.isNullOrBlank()) {
                val f = File(p)
                if (f.exists()) return f.length().takeIf { it > 0L }
            }
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        val size = cursor.getLong(idx)
                        if (size > 0L) return@runCatching size
                    }
                }
                null
            }
        }.getOrNull()
    }

    fun resolveDisplayName(uri: Uri, fallback: String): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val raw = cursor.getString(idx)?.trim().orEmpty()
                        val withoutExt = raw.substringBeforeLast('.').trim()
                        if (withoutExt.isNotEmpty()) return@runCatching withoutExt
                    }
                }
                null
            }
        }.getOrNull() ?: fallback
    }

    suspend fun saveAudioFromUri(
        boardId: String,
        uri: Uri
    ): Result<SavedAudioInfo> = withContext(Dispatchers.IO) {
        var destFile: File? = null
        try {
            val reportedSize = queryContentSize(uri)
            ensureStorageAvailable(
                minBytes = if (reportedSize != null) reportedSize + MIN_HEADROOM_BYTES else 512 * 1024L
            )
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)?.lowercase().orEmpty()
            val ext = when {
                mimeType.contains("mp3") || mimeType.contains("mpeg") -> "mp3"
                mimeType.contains("wav") -> "wav"
                mimeType.contains("ogg") -> "ogg"
                mimeType.contains("flac") -> "flac"
                mimeType.contains("aac") -> "aac"
                else -> "m4a"
            }
            val dir = File(boardDir(boardId), "audio").apply { mkdirs() }
            val file = File(dir, "music_${UUID.randomUUID()}.$ext")
            destFile = file
            copyUriToFile(uri, file, "تعذر قراءة الملف الصوتي المختار")

            if (!file.exists() || file.length() == 0L) {
                file.delete()
                return@withContext Result.failure(IOException("ملف الصوت فارغ"))
            }

            val retriever = MediaMetadataRetriever()
            val durationMs = try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
                file.delete()
                return@withContext Result.failure(IOException("صيغة الملف الصوتي غير مدعومة"))
            } finally {
                runCatching { retriever.release() }
            }

            if (durationMs <= 0L) {
                file.delete()
                return@withContext Result.failure(IOException("تعذر قراءة مدة المقطع الصوتي"))
            }

            destFile = null
            Result.success(
                SavedAudioInfo(
                    path = file.absolutePath,
                    durationMs = durationMs,
                    suggestedTitle = resolveDisplayName(uri, "مقطع صوتي")
                )
            )
        } catch (e: SecurityException) {
            destFile?.delete()
            Result.failure(IOException("لا توجد صلاحية للوصول إلى الملف الصوتي", e))
        } catch (_: OutOfMemoryError) {
            destFile?.delete()
            Result.failure(IOException("حجم الملف الصوتي كبير جداً على الذاكرة المتاحة"))
        } catch (e: Exception) {
            destFile?.delete()
            Result.failure(IOException("تعذر إضافة المقطع الصوتي: ${e.message ?: ""}", e))
        }
    }

    suspend fun saveVideoFromUri(
        boardId: String,
        uri: Uri
    ): Result<SavedVideoInfo> = withContext(Dispatchers.IO) {
        var destFile: File? = null
        try {
            val reportedSize = queryContentSize(uri)
            ensureStorageAvailable(
                minBytes = if (reportedSize != null) reportedSize + MIN_HEADROOM_BYTES else 2 * 1024 * 1024L
            )
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)?.lowercase().orEmpty()
            val ext = when {
                mimeType.contains("webm") -> "webm"
                mimeType.contains("3gpp") -> "3gp"
                mimeType.contains("mkv") -> "mkv"
                else -> "mp4"
            }
            val dir = File(boardDir(boardId), "video").apply { mkdirs() }
            val file = File(dir, "vid_${UUID.randomUUID()}.$ext")
            destFile = file
            copyUriToFile(uri, file, "تعذر قراءة الفيديو المختار")

            if (!file.exists() || file.length() == 0L) {
                file.delete()
                return@withContext Result.failure(IOException("ملف الفيديو فارغ"))
            }

            val retriever = MediaMetadataRetriever()
            val durationMs: Long
            val width: Int
            val height: Int
            val firstFrame: Bitmap?
            try {
                retriever.setDataSource(file.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val normRotation = ((rotation % 360) + 360) % 360
                if (normRotation == 90 || normRotation == 270) {
                    width = rawH
                    height = rawW
                } else {
                    width = rawW
                    height = rawH
                }
                if (durationMs <= 0L) {
                    file.delete()
                    return@withContext Result.failure(IOException("صيغة الفيديو غير مدعومة"))
                }
                if (durationMs > MAX_VIDEO_DURATION_MS + VIDEO_DURATION_TOLERANCE_MS) {
                    file.delete()
                    return@withContext Result.failure(IllegalArgumentException("الحد الأقصى للفيديو 5 دقائق"))
                }
                firstFrame = extractBoundedVideoFrame(retriever, width, height)
            } catch (e: Exception) {
                file.delete()
                return@withContext Result.failure(IOException("تعذر قراءة ملف الفيديو المختار", e))
            } finally {
                runCatching { retriever.release() }
            }

            val thumbPath = thumbnailPathForVideo(file.absolutePath)
            var finalW = width
            var finalH = height
            if (firstFrame != null) {
                if (finalW <= 0 || finalH <= 0) {
                    finalW = firstFrame.width
                    finalH = firstFrame.height
                }
                runCatching {
                    saveThumbnailBitmap(firstFrame, File(thumbPath))
                }
                firstFrame.recycle()
            }

            destFile = null
            Result.success(
                SavedVideoInfo(
                    path = file.absolutePath,
                    thumbnailPath = if (File(thumbPath).exists()) thumbPath else null,
                    durationMs = durationMs.coerceAtMost(MAX_VIDEO_DURATION_MS),
                    width = if (finalW > 0) finalW else 1280,
                    height = if (finalH > 0) finalH else 720
                )
            )
        } catch (e: SecurityException) {
            destFile?.delete()
            Result.failure(IOException("لا توجد صلاحية للوصول إلى الفيديو المختار", e))
        } catch (e: OutOfMemoryError) {
            destFile?.delete()
            Result.failure(IOException("حجم الفيديو كبير جداً على الذاكرة المتاحة", e))
        } catch (e: Exception) {
            destFile?.delete()
            Result.failure(IOException("تعذر إضافة الفيديو: ${e.message ?: ""}", e))
        }
    }

    fun ensureVideoThumbnail(videoPath: String): String? {
        val thumbFile = File(thumbnailPathForVideo(videoPath))
        if (thumbFile.exists() && thumbFile.length() > 0L) return thumbFile.absolutePath
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoPath)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val normRotation = ((rotation % 360) + 360) % 360
            val rotatedW = if (normRotation == 90 || normRotation == 270) rawH else rawW
            val rotatedH = if (normRotation == 90 || normRotation == 270) rawW else rawH
            val frame = extractBoundedVideoFrame(retriever, rotatedW, rotatedH) ?: return null
            saveThumbnailBitmap(frame, thumbFile)
            frame.recycle()
            if (thumbFile.exists()) thumbFile.absolutePath else null
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun saveImageFromUri(
        boardId: String,
        uri: Uri,
        prefix: String = "img"
    ): Result<SavedImageInfo> = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "img_stage_${UUID.randomUUID()}.tmp")
        var destFile: File? = null
        try {
            val reportedSize = queryContentSize(uri)
            ensureStorageAvailable(
                minBytes = if (reportedSize != null) reportedSize + MIN_HEADROOM_BYTES else 512 * 1024L
            )
            // Stream directly to cache file instead of reading the whole image into a ByteArray
            copyUriToFile(uri, tempFile, "تعذر قراءة الصورة المختارة")

            if (!tempFile.exists() || tempFile.length() == 0L) {
                return@withContext Result.failure(IOException("ملف الصورة فارغ"))
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return@withContext Result.failure(IOException("صيغة الصورة غير مدعومة"))
            }

            val exifOrientation = runCatching {
                ExifInterface(tempFile.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val needsTransform = exifOrientation != ExifInterface.ORIENTATION_NORMAL &&
                exifOrientation != ExifInterface.ORIENTATION_UNDEFINED
            val mimeType = boundsOpts.outMimeType?.lowercase().orEmpty()
            val dir = File(boardDir(boardId), "images").apply { mkdirs() }

            // Preserve original file verbatim for sharp, full-resolution images when no EXIF transform is needed
            if (!needsTransform &&
                maxOf(boundsOpts.outWidth, boundsOpts.outHeight) <= 8192 &&
                mimeType in setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
            ) {
                val ext = when (mimeType) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    else -> "jpg"
                }
                val dst = File(dir, "${prefix}_${UUID.randomUUID()}.$ext")
                destFile = dst
                moveFileOrCopy(tempFile, dst)
                if (!dst.exists() || dst.length() == 0L) {
                    dst.delete()
                    return@withContext Result.failure(IOException("لم يتم التحقق من حفظ الصورة"))
                }
                ensureImagePreview(dst.absolutePath)
                destFile = null
                return@withContext Result.success(
                    SavedImageInfo(
                        path = dst.absolutePath,
                        width = boundsOpts.outWidth,
                        height = boundsOpts.outHeight
                    )
                )
            }

            // Only guard against extreme >6K bitmaps; decode normal/4K photos at full resolution (sampleSize = 1)
            val maxDim = 6144
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(tempFile.absolutePath, decodeOpts)
                ?: return@withContext Result.failure(IOException("فشل فك تشفير الصورة"))

            val rotated = applyExifOrientationFromFile(tempFile, decoded)
            val usePng = mimeType == "image/png" || rotated.hasAlpha()
            val dst = File(dir, "${prefix}_${UUID.randomUUID()}.${if (usePng) "png" else "jpg"}")
            destFile = dst

            FileOutputStream(dst).use { out ->
                val ok = if (usePng) {
                    rotated.compress(Bitmap.CompressFormat.PNG, 100, out)
                } else {
                    rotated.compress(Bitmap.CompressFormat.JPEG, 100, out)
                }
                out.fd.sync()
                if (!ok) {
                    if (rotated !== decoded) decoded.recycle()
                    rotated.recycle()
                    dst.delete()
                    return@withContext Result.failure(IOException("فشل حفظ ملف الصورة على الجهاز"))
                }
            }

            val finalWidth = rotated.width
            val finalHeight = rotated.height
            if (rotated !== decoded) decoded.recycle()
            rotated.recycle()

            if (!dst.exists() || dst.length() == 0L) {
                dst.delete()
                return@withContext Result.failure(IOException("لم يتم التحقق من حفظ الصورة"))
            }

            destFile = null
            Result.success(
                SavedImageInfo(
                    path = dst.absolutePath,
                    width = finalWidth,
                    height = finalHeight
                )
            )
        } catch (e: SecurityException) {
            destFile?.delete()
            Result.failure(IOException("لا توجد صلاحية للوصول إلى الصورة المختارة", e))
        } catch (e: OutOfMemoryError) {
            destFile?.delete()
            Result.failure(IOException("الصورة كبيرة جداً على الذاكرة المتاحة", e))
        } catch (e: Exception) {
            destFile?.delete()
            Result.failure(IOException("حدث خطأ أثناء حفظ الصورة: ${e.message ?: ""}", e))
        } finally {
            tempFile.delete()
        }
    }

    fun deleteFileIfOwned(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.absolutePath.startsWith(boardsRoot.absolutePath)) {
                file.delete()
            }
            val thumb = File(thumbnailPathForVideo(path))
            if (thumb.exists() && thumb.absolutePath.startsWith(boardsRoot.absolutePath)) {
                thumb.delete()
            }
        }
    }

    fun deleteBoardMedia(boardId: String) {
        runCatching {
            val dir = File(boardsRoot, boardId)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
    }

    fun ensureStorageAvailable(minBytes: Long) {
        val stat = StatFs(context.filesDir.absolutePath)
        val total = stat.totalBytes
        val available = stat.availableBytes
        if (total > 0L && available < minBytes) {
            throw IOException("المساحة التخزينية على الجهاز ممتلئة")
        }
    }

    suspend fun loadExifPreviewBitmap(uri: Uri, maxDim: Int = 1280): Result<Bitmap> = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "preview_stage_${UUID.randomUUID()}.tmp")
        try {
            copyUriToFile(uri, tempFile, "تعذر قراءة الصورة المختارة")
            if (!tempFile.exists() || tempFile.length() == 0L) {
                return@withContext Result.failure(IOException("ملف الصورة فارغ"))
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return@withContext Result.failure(IOException("صيغة الصورة غير مدعومة"))
            }

            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decoded = BitmapFactory.decodeFile(
                tempFile.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            ) ?: return@withContext Result.failure(IOException("فشل فتح الصورة"))

            val rotated = applyExifOrientationFromFile(tempFile, decoded)
            if (rotated !== decoded) decoded.recycle()
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) {
                if (!rotated.isRecycled) rotated.recycle()
                throw kotlinx.coroutines.CancellationException("Preview load cancelled")
            }
            Result.success(rotated)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            Result.failure(IOException("الصورة كبيرة جداً على الذاكرة المتاحة", e))
        } catch (e: Exception) {
            Result.failure(IOException("تعذر معاينة الصورة: ${e.message ?: ""}", e))
        } finally {
            tempFile.delete()
        }
    }

    suspend fun saveCroppedCoverToCache(
        uri: Uri,
        normLeft: Float,
        normTop: Float,
        normRight: Float,
        normBottom: Float
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "cover_stage_${UUID.randomUUID()}.tmp")
        var cacheOut: File? = null
        try {
            val reportedSize = queryContentSize(uri)
            ensureStorageAvailable(
                minBytes = if (reportedSize != null) reportedSize + 512 * 1024L else 512 * 1024L
            )
            copyUriToFile(uri, tempFile, "تعذر قراءة الصورة المختارة")
            if (!tempFile.exists() || tempFile.length() == 0L) {
                return@withContext Result.failure(IOException("ملف الصورة فارغ"))
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return@withContext Result.failure(IOException("صيغة الصورة غير مدعومة"))
            }

            var sampleSize = 1
            val maxDim = 4096
            while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decoded = BitmapFactory.decodeFile(
                tempFile.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            ) ?: return@withContext Result.failure(IOException("فشل فك تشفير الصورة"))

            val rotated = applyExifOrientationFromFile(tempFile, decoded)
            if (rotated !== decoded) decoded.recycle()

            val w = rotated.width
            val h = rotated.height
            if (w < 2 || h < 2) {
                rotated.recycle()
                return@withContext Result.failure(IOException("أبعاد الصورة صغيرة جداً للقص"))
            }
            val leftPx = (normLeft.coerceIn(0f, 0.99f) * w).toInt().coerceIn(0, w - 2)
            val topPx = (normTop.coerceIn(0f, 0.99f) * h).toInt().coerceIn(0, h - 2)
            val rightPx = (normRight.coerceIn(0.01f, 1f) * w).toInt().coerceIn(leftPx + 2, w)
            val bottomPx = (normBottom.coerceIn(0.01f, 1f) * h).toInt().coerceIn(topPx + 2, h)

            val cropped = Bitmap.createBitmap(
                rotated,
                leftPx,
                topPx,
                (rightPx - leftPx).coerceAtLeast(2),
                (bottomPx - topPx).coerceAtLeast(2)
            )
            if (cropped !== rotated) rotated.recycle()

            val outFile = File(context.cacheDir, "cropped_cover_${UUID.randomUUID()}.jpg")
            cacheOut = outFile
            FileOutputStream(outFile).use { out ->
                val ok = cropped.compress(Bitmap.CompressFormat.JPEG, 96, out)
                out.fd.sync()
                if (!ok) {
                    cropped.recycle()
                    outFile.delete()
                    return@withContext Result.failure(IOException("فشل حفظ الصورة المقصوصة"))
                }
            }
            cropped.recycle()
            cacheOut = null
            Result.success(Uri.fromFile(outFile))
        } catch (e: OutOfMemoryError) {
            cacheOut?.delete()
            Result.failure(IOException("الصورة كبيرة جداً على الذاكرة المتاحة", e))
        } catch (e: Exception) {
            cacheOut?.delete()
            Result.failure(IOException("تعذر قص صورة الغلاف: ${e.message ?: ""}", e))
        } finally {
            tempFile.delete()
        }
    }

    private fun copyUriToFile(uri: Uri, destFile: File, openErrorMessage: String) {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException(openErrorMessage)
        val buf = ByteArray(STREAM_BUFFER_BYTES)
        stream.use { input ->
            FileOutputStream(destFile).use { output ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                }
                output.fd.sync()
            }
        }
    }

    private fun moveFileOrCopy(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return
        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { output ->
                val buf = ByteArray(STREAM_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                }
                output.fd.sync()
            }
        }
        src.delete()
    }

    private fun extractBoundedVideoFrame(
        retriever: MediaMetadataRetriever,
        videoWidth: Int,
        videoHeight: Int
    ): Bitmap? {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1 &&
            videoWidth > 0 && videoHeight > 0 && maxOf(videoWidth, videoHeight) > MAX_THUMB_DIM_PX
        ) {
            val scale = MAX_THUMB_DIM_PX.toFloat() / maxOf(videoWidth, videoHeight).toFloat()
            val dstW = (videoWidth * scale).toInt().coerceAtLeast(1)
            val dstH = (videoHeight * scale).toInt().coerceAtLeast(1)
            val scaled = runCatching {
                retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, dstW, dstH)
            }.getOrNull()
            if (scaled != null) return scaled
        }
        val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
        val maxSide = maxOf(frame.width, frame.height)
        if (maxSide <= MAX_THUMB_DIM_PX) return frame
        val scale = MAX_THUMB_DIM_PX.toFloat() / maxSide.toFloat()
        val dstW = (frame.width * scale).toInt().coerceAtLeast(1)
        val dstH = (frame.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(frame, dstW, dstH, true)
        if (scaled !== frame) frame.recycle()
        return scaled
    }

    private fun saveThumbnailBitmap(bitmap: Bitmap, thumbFile: File) {
        FileOutputStream(thumbFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
            out.fd.sync()
        }
    }

    private fun applyExifOrientationFromFile(file: File, bitmap: Bitmap): Bitmap {
        return runCatching {
            val exif = ExifInterface(file.absolutePath)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
                else -> return bitmap
            }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }
}

data class SavedImageInfo(
    val path: String,
    val width: Int,
    val height: Int
)

data class SavedAudioInfo(
    val path: String,
    val durationMs: Long,
    val suggestedTitle: String
)

data class SavedVideoInfo(
    val path: String,
    val thumbnailPath: String?,
    val durationMs: Long,
    val width: Int,
    val height: Int
)

/**
 * Fits an IMAGE or VIDEO item's bounding box tightly around its centered natural aspect ratio
 * so zero invisible margin surrounds the visible media (pins, occlusion, borders, and hit-tests
 * attach directly onto the rendered image or video edge).
 */
internal fun fitItemBoundsToAspect(
    item: BoardItemEntity,
    naturalAspect: Float?
): BoardItemEntity {
    if (item.itemType != BoardItemType.IMAGE && item.itemType != BoardItemType.VIDEO) return item
    if (naturalAspect == null || !naturalAspect.isFinite() || naturalAspect <= 0.05f) return item
    if (item.width <= 0f || item.height <= 0f) return item

    val boxAspect = item.width / item.height
    val fitW: Float
    val fitH: Float
    if (naturalAspect > boxAspect) {
        fitW = item.width
        fitH = item.width / naturalAspect
    } else {
        fitH = item.height
        fitW = item.height * naturalAspect
    }
    if (abs(fitW - item.width) < 0.5f && abs(fitH - item.height) < 0.5f) {
        return item
    }
    return item.copy(
        x = item.x + (item.width - fitW) / 2f,
        y = item.y + (item.height - fitH) / 2f,
        width = fitW,
        height = fitH
    )
}

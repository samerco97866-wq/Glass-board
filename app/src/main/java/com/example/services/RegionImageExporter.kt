package com.example.services

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.BoardItemEntity
import com.example.data.BoardItemType
import com.example.data.BoardLinkEntity
import com.example.data.MediaStorageManager
import com.example.data.fitItemBoundsToAspect
import com.example.ui.theme.AppColorPalette
import com.example.ui.theme.ClippingColorOrnament
import com.example.ui.theme.ExtraPlainThreadColors
import com.example.ui.theme.NoteCornerStyle
import com.example.ui.theme.NoteDecorationType
import com.example.ui.theme.designForItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class ExportedRegionResult(
    val shareUri: Uri,
    val savedDisplayName: String,
    val widthPx: Int,
    val heightPx: Int,
    val savedToGallery: Boolean = true
)

class RegionImageExporter(private val context: Context) {

    suspend fun exportRegion(
        boardTitle: String,
        selectionWorldRect: RectF,
        items: List<BoardItemEntity>,
        links: List<BoardLinkEntity>,
        palette: AppColorPalette,
        isDark: Boolean
    ): Result<ExportedRegionResult> = withContext(Dispatchers.IO) {
        try {
            val selW = selectionWorldRect.width()
            val selH = selectionWorldRect.height()
            if (selW < 12f || selH < 12f) {
                return@withContext Result.failure(IllegalArgumentException("المنطقة المحددة صغيرة جداً للتصدير"))
            }

            // Load fonts before rendering
            val cairoTypeface = ResourcesCompat.getFont(context, R.font.cairo) ?: Typeface.DEFAULT_BOLD
            val bodyTypeface = ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic) ?: Typeface.DEFAULT

            // Find only items overlapping the selected region
            val rawItemMap = items.associateBy { it.id }
            val visibleItems = items
                .filter { item ->
                    val r = RectF(item.x, item.y, item.x + item.width, item.y + item.height)
                    RectF.intersects(r, selectionWorldRect)
                }
                .sortedBy { it.zIndex }

            // Pre-filter candidate links strictly by world AABB before touching disk for any aspect headers
            val candidateLinks = links.filter { link ->
                val a = rawItemMap[link.fromItemId] ?: return@filter false
                val b = rawItemMap[link.toItemId] ?: return@filter false
                val minX = min(a.x, b.x) - 120f
                val minY = min(a.y, b.y) - 120f
                val maxX = max(a.x + a.width, b.x + b.width) + 120f
                val maxY = max(a.y + a.height, b.y + b.height) + 120f
                RectF.intersects(RectF(minX, minY, maxX, maxY), selectionWorldRect)
            }

            // Validate image headers and resolve natural aspects ONLY for visible items & visible-link endpoints
            val videoThumbPaths = HashMap<String, String>()
            val headerAspects = HashMap<String, Float>()
            val relevantItems = LinkedHashMap<String, BoardItemEntity>(visibleItems.size + candidateLinks.size)
            for (item in visibleItems) relevantItems[item.id] = item
            for (link in candidateLinks) {
                rawItemMap[link.fromItemId]?.let { relevantItems.putIfAbsent(it.id, it) }
                rawItemMap[link.toItemId]?.let { relevantItems.putIfAbsent(it.id, it) }
            }

            val visibleIdSet = visibleItems.mapTo(HashSet()) { it.id }
            var mediaStorageHelper: MediaStorageManager? = null
            for (item in relevantItems.values) {
                when (item.itemType) {
                    BoardItemType.IMAGE -> {
                        val path = item.mediaPath
                        if (item.id in visibleIdSet) {
                            if (path.isNullOrBlank() || !File(path).exists()) {
                                return@withContext Result.failure(
                                    IOException("تعذر العثور على ملف الصورة: ${item.title}")
                                )
                            }
                            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(path, opts)
                            if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                                return@withContext Result.failure(
                                    IOException("تعذر تحميل الصورة للتصدير: ${item.title}")
                                )
                            }
                        }
                        MediaStorageManager.resolveItemNaturalAspect(item)?.let { headerAspects[item.id] = it }
                    }
                    BoardItemType.VIDEO -> {
                        val videoPath = item.mediaPath
                        if (!videoPath.isNullOrBlank() && File(videoPath).exists()) {
                            val thumbPath = MediaStorageManager.thumbnailPathForVideo(videoPath)
                            val resolvedThumb = if (File(thumbPath).exists()) {
                                thumbPath
                            } else if (item.id in visibleIdSet) {
                                val helper = mediaStorageHelper ?: MediaStorageManager(context).also { mediaStorageHelper = it }
                                helper.ensureVideoThumbnail(videoPath)
                            } else {
                                null
                            }
                            if (!resolvedThumb.isNullOrBlank() && File(resolvedThumb).exists()) {
                                videoThumbPaths[item.id] = resolvedThumb
                                MediaStorageManager.resolveImageFileAspect(File(resolvedThumb), readExif = false)
                                    ?.let { headerAspects[item.id] = it }
                            }
                        }
                    }
                    else -> Unit
                }
            }

            // Tighten relevant IMAGE/VIDEO bounds to exact visible media dimensions so threads,
            // pushpins, and occlusion checks match rounded card edges with zero gap
            val effectiveItemMap = HashMap<String, BoardItemEntity>(relevantItems.size)
            for ((id, item) in relevantItems) {
                val fitted = if (item.itemType == BoardItemType.IMAGE || item.itemType == BoardItemType.VIDEO) {
                    fitItemBoundsToAspect(item, headerAspects[id])
                } else {
                    item
                }
                effectiveItemMap[id] = fitted
            }
            val effectiveVisibleItems = visibleItems.map { effectiveItemMap[it.id] ?: it }
            val visibleLinks = candidateLinks.filter { link ->
                val a = effectiveItemMap[link.fromItemId] ?: return@filter false
                val b = effectiveItemMap[link.toItemId] ?: return@filter false
                val minX = min(a.x, b.x) - 120f
                val minY = min(a.y, b.y) - 120f
                val maxX = max(a.x + a.width, b.x + b.width) + 120f
                val maxY = max(a.y + a.height, b.y + b.height) + 120f
                RectF.intersects(RectF(minX, minY, maxX, maxY), selectionWorldRect)
            }

            // Compute ultra-crisp high-res pixel scale with graceful OOM fallback cascade
            val pixelCaps = listOf(32_000_000f, 20_000_000f, 12_000_000f)
            val longEdge = max(selW, selH).coerceAtLeast(1f)
            val baseScale = if (longEdge * 4.5f < 2000f) {
                (2000f / longEdge).coerceAtMost(6.0f)
            } else {
                4.5f
            }

            var allocatedBitmap: Bitmap? = null
            var renderScale = baseScale
            var outWidth = 240
            var outHeight = 240
            for (maxPixels in pixelCaps) {
                var candidateScale = baseScale
                val estimatedPixels = (selW * candidateScale) * (selH * candidateScale)
                if (estimatedPixels > maxPixels) {
                    candidateScale = sqrt(maxPixels / (selW * selH))
                }
                candidateScale = candidateScale
                    .coerceAtMost(16_384f / longEdge)
                    .coerceIn(0.05f, 6.0f)
                val w = max(240, (selW * candidateScale).toInt())
                val h = max(240, (selH * candidateScale).toInt())
                try {
                    allocatedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    renderScale = candidateScale
                    outWidth = w
                    outHeight = h
                    break
                } catch (_: OutOfMemoryError) {
                    allocatedBitmap = null
                }
            }
            val bitmap = allocatedBitmap
                ?: return@withContext Result.failure(
                    IOException("المنطقة المحددة كبيرة جداً على الذاكرة، جرّب تحديد مساحة أصغر")
                )
            try {
                val canvas = Canvas(bitmap)

                // 1. Background gradient
                val bgStart = toAndroidColor(if (isDark) palette.darkCanvasStart else palette.lightCanvasStart)
                val bgEnd = toAndroidColor(if (isDark) palette.darkCanvasEnd else palette.lightCanvasEnd)
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, outWidth.toFloat(), outHeight.toFloat(),
                        bgStart, bgEnd, Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, outWidth.toFloat(), outHeight.toFloat(), bgPaint)

                // Map world coordinates into export bitmap canvas
                canvas.save()
                canvas.scale(renderScale, renderScale)
                canvas.translate(-selectionWorldRect.left, -selectionWorldRect.top)

                // 2. Adaptive world-aligned dot grid (never explodes on huge zoomed-out regions)
                drawGridDots(canvas, selectionWorldRect, palette, isDark)

                // 3. Thread strands drawn BEHIND items so any item in between sits naturally on top of the string
                for (link in visibleLinks) {
                    val from = effectiveItemMap[link.fromItemId] ?: continue
                    val to = effectiveItemMap[link.toItemId] ?: continue
                    drawThreadStrand(canvas, from, to, link)
                }

                // 4. Streaming item render: decode -> draw -> recycle ONE media bitmap at a time
                //    so even a region with hundreds of high-res photos uses constant RAM.
                val visibleMediaCount = effectiveVisibleItems.count {
                    it.itemType == BoardItemType.IMAGE || it.itemType == BoardItemType.VIDEO
                }
                val perImageHardCap = when {
                    visibleMediaCount > 60 -> 2048
                    visibleMediaCount > 24 -> 3072
                    else -> 4096
                }
                for (item in effectiveVisibleItems) {
                    when (item.itemType) {
                        BoardItemType.IMAGE,
                        BoardItemType.VIDEO -> {
                            val srcPath = if (item.itemType == BoardItemType.IMAGE) {
                                item.mediaPath
                            } else {
                                videoThumbPaths[item.id]
                            }
                            if (srcPath.isNullOrBlank()) continue
                            val targetEdgePx = (max(item.width, item.height) * renderScale * 2.0f)
                                .toInt()
                                .coerceIn(256, perImageHardCap)
                            val bmp = decodeBitmapForExport(srcPath, targetEdgePx)
                            if (bmp == null) {
                                if (item.itemType == BoardItemType.IMAGE) {
                                    return@withContext Result.failure(
                                        IOException("تعذر تحميل الصورة للتصدير: ${item.title}")
                                    )
                                }
                                continue
                            }
                            try {
                                drawImageItem(
                                    canvas = canvas,
                                    item = item,
                                    bitmap = bmp,
                                    isDark = isDark,
                                    titleTypeface = cairoTypeface
                                )
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                        BoardItemType.AUDIO -> drawAudioItem(
                            canvas = canvas,
                            item = item,
                            palette = palette,
                            isDark = isDark,
                            titleTypeface = cairoTypeface,
                            bodyTypeface = bodyTypeface
                        )
                        BoardItemType.UPLOADED_AUDIO -> drawUploadedAudioItem(
                            canvas = canvas,
                            item = item,
                            palette = palette,
                            isDark = isDark,
                            titleTypeface = cairoTypeface,
                            bodyTypeface = bodyTypeface
                        )
                        BoardItemType.PAPER_NOTE,
                        BoardItemType.STICKY_NOTE,
                        BoardItemType.CLIPPING -> drawPaperItem(
                            canvas = canvas,
                            item = item,
                            isDark = isDark,
                            titleTypeface = cairoTypeface,
                            bodyTypeface = bodyTypeface
                        )
                    }
                }

                // 5. Small 3D matte-glass pushpins on top of unoccluded endpoint cards (O(1) spatial check)
                if (visibleLinks.isNotEmpty()) {
                    val spatialIndex = SpatialItemIndex(effectiveVisibleItems)
                    for (link in visibleLinks) {
                        val from = effectiveItemMap[link.fromItemId] ?: continue
                        val to = effectiveItemMap[link.toItemId] ?: continue
                        val start = computeFixedPinAnchor(from, link.fromAnchorX, link.fromAnchorY, to)
                        val end = computeFixedPinAnchor(to, link.toAnchorX, link.toAnchorY, from)
                        val pinColor = link.colorHex.toInt()
                        if (!spatialIndex.isPinOccluded(start, from)) {
                            drawPushpin(canvas, start.x, start.y, pinColor)
                        }
                        if (!spatialIndex.isPinOccluded(end, to)) {
                            drawPushpin(canvas, end.x, end.y, pinColor)
                        }
                    }
                }

                canvas.restore()

                // Save to cache for FileProvider sharing, then copy raw file bytes to MediaStore (no double PNG encode)
                val safeTitle = boardTitle.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(24)
                val fileName = "GlassBoard_${safeTitle}_${System.currentTimeMillis()}.png"

                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val shareFile = File(exportDir, fileName)
                FileOutputStream(shareFile).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        return@withContext Result.failure(IOException("فشل حفظ الصورة المصدرة"))
                    }
                    out.fd.sync()
                }

                val savedToGallery = saveFileToMediaStore(shareFile, fileName)

                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    shareFile
                )

                Result.success(
                    ExportedRegionResult(
                        shareUri = shareUri,
                        savedDisplayName = fileName,
                        widthPx = outWidth,
                        heightPx = outHeight,
                        savedToGallery = savedToGallery
                    )
                )
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        } catch (e: OutOfMemoryError) {
            Result.failure(IOException("المنطقة المحددة كبيرة جداً على الذاكرة، جرّب تحديد مساحة أصغر", e))
        } catch (e: Exception) {
            Result.failure(IOException("حدث خطأ أثناء تصدير الصورة: ${e.message ?: ""}", e))
        }
    }

    internal fun decodeBitmapForExport(path: String, maxEdgePx: Int = 6144): Bitmap? {
        val safeMax = maxEdgePx.coerceIn(128, 6144)
        val hardCap = if (safeMax >= 4096) 6144 else 4096
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        val maxSrc = max(opts.outWidth, opts.outHeight)
        var sample = 1
        // Floor-safe supersampling: never halve below safeMax so zoomed exports stay razor-sharp
        while ((maxSrc / (sample * 2)) >= safeMax) {
            sample *= 2
        }
        // Keep giant multi-dozen-megapixel originals within safe decode memory
        while ((maxSrc / sample) > hardCap) {
            sample *= 2
        }
        var decoded: Bitmap? = null
        var attemptSample = sample
        while (attemptSample <= 32) {
            try {
                decoded = BitmapFactory.decodeFile(
                    path,
                    BitmapFactory.Options().apply {
                        inSampleSize = attemptSample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                )
                break
            } catch (_: OutOfMemoryError) {
                attemptSample *= 2
            }
        }
        val safeDecoded = decoded ?: return null

        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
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
            else -> return safeDecoded
        }
        val rotated = try {
            Bitmap.createBitmap(safeDecoded, 0, 0, safeDecoded.width, safeDecoded.height, matrix, true)
        } catch (_: OutOfMemoryError) {
            return safeDecoded
        }
        if (rotated !== safeDecoded) safeDecoded.recycle()
        return rotated
    }

    private fun saveFileToMediaStore(sourceFile: File, fileName: String): Boolean {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return false
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/GlassWhiteboard")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        var created: Uri? = null
        return try {
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            created = uri
            val out = resolver.openOutputStream(uri) ?: throw IOException("Cannot open gallery file")
            out.use { o -> sourceFile.inputStream().use { it.copyTo(o) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            true
        } catch (_: Exception) {
            created?.let { runCatching { resolver.delete(it, null, null) } }
            false
        }
    }

    internal fun drawGridDots(
        canvas: Canvas,
        rect: RectF,
        palette: AppColorPalette,
        isDark: Boolean
    ) {
        val dotColor = toAndroidColor(palette.primary.copy(alpha = if (isDark) 0.25f else 0.18f))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
        var step = 36f
        val maxDots = 4_000f
        while (((rect.width() / step) + 1f) * ((rect.height() / step) + 1f) > maxDots && step < 1024f) {
            step *= 2f
        }
        val radius = (1.8f * (step / 36f).coerceAtMost(2.2f))
        val startX = (kotlin.math.floor(rect.left / step) * step)
        val startY = (kotlin.math.floor(rect.top / step) * step)
        var x = startX
        while (x <= rect.right) {
            var y = startY
            while (y <= rect.bottom) {
                canvas.drawCircle(x, y, radius, paint)
                y += step
            }
            x += step
        }
    }

    internal fun drawThreadStrand(
        canvas: Canvas,
        from: BoardItemEntity,
        to: BoardItemEntity,
        link: BoardLinkEntity
    ) {
        val start = computeFixedPinAnchor(from, link.fromAnchorX, link.fromAnchorY, to)
        val end = computeFixedPinAnchor(to, link.toAnchorX, link.toAnchorY, from)
        val dx = end.x - start.x
        val dy = end.y - start.y
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        val nx = -dy / dist
        val ny = dx / dist
        val mid = computeThreadControlPoint(start, end, link.curveOffset, link.styleIndex, scalePx = 1f)
        val style = link.styleIndex.coerceAtLeast(0) % 10

        val baseWidth = when (style) {
            2 -> 1.4f
            5 -> 1.05f
            8 -> 2.15f
            else -> 1.65f
        }
        val threadColor = link.colorHex.toInt()
        val r = Color.red(threadColor)
        val g = Color.green(threadColor)
        val b = Color.blue(threadColor)
        val deepMatteColor = Color.argb(214, (r * 0.56f).toInt(), (g * 0.56f).toInt(), (b * 0.56f).toInt())
        val frostedBodyColor = Color.argb(218, ((r * 0.90f) + 22).toInt().coerceAtMost(255), ((g * 0.90f) + 22).toInt().coerceAtMost(255), ((b * 0.90f) + 22).toInt().coerceAtMost(255))
        val frostedRimColor = Color.argb(115, (r + (255 - r) * 0.45f).toInt(), (g + (255 - g) * 0.45f).toInt(), (b + (255 - b) * 0.45f).toInt())
        val auraColor = Color.argb(38, r, g, b)

        fun strokePaint(w: Float, c: Int, eff: DashPathEffect? = null) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            this.strokeWidth = w
            this.strokeCap = Paint.Cap.ROUND
            this.strokeJoin = Paint.Join.ROUND
            this.color = c
            if (eff != null) this.pathEffect = eff
        }

        fun draw3DMatteGlassPath(path: Path, eff: DashPathEffect? = null, widthMult: Float = 1f) {
            val w = baseWidth * widthMult
            // 1. Soft suspended 3D shadow below
            val shadowPath = Path(path).apply { offset(1.8f, 3.2f) }
            canvas.drawPath(shadowPath, strokePaint(w * 1.9f, Color.argb(28, 18, 34, 42), eff))
            canvas.drawPath(shadowPath, strokePaint(w * 1.25f, Color.argb(42, 18, 34, 42), eff))
            // 2. Frosted glass light scatter halo
            canvas.drawPath(path, strokePaint(w * 1.55f, auraColor, eff))
            // 3. Lower-right 3D cylindrical shaded underside
            val shadePath = Path(path).apply { offset(0.38f * w, 0.46f * w) }
            canvas.drawPath(shadePath, strokePaint(w * 0.92f, deepMatteColor, eff))
            // 4. Main translucent frosted-matte core
            canvas.drawPath(path, strokePaint(w, frostedBodyColor, eff))
            // 5. Soft upper-left matte frosted bevel edge (non-glossy)
            val rimPath = Path(path).apply { offset(-0.24f * w, -0.30f * w) }
            canvas.drawPath(rimPath, strokePaint(w * 0.44f, frostedRimColor, eff))
        }

        val mainPath = Path().apply {
            moveTo(start.x, start.y)
            quadTo(mid.x, mid.y, end.x, end.y)
        }

        when (style) {
            1 -> draw3DMatteGlassPath(mainPath, eff = DashPathEffect(floatArrayOf(10f, 6f), 0f))
            4 -> {
                draw3DMatteGlassPath(mainPath, widthMult = 0.94f)
                val beadCount = (dist / 52f).toInt().coerceIn(3, 9)
                for (i in 1 until beadCount) {
                    val t = i.toFloat() / beadCount
                    val bx = (1 - t) * (1 - t) * start.x + 2 * (1 - t) * t * mid.x + t * t * end.x
                    val by = (1 - t) * (1 - t) * start.y + 2 * (1 - t) * t * mid.y + t * t * end.y
                    drawMatteGlassSphere(canvas, bx, by, 2.5f, threadColor)
                }
            }
            5 -> {
                // Smooth dual-filament frosted glass strands (no zigzag/spiral distortion)
                val sep = 1.6f
                val strandA = Path().apply {
                    moveTo(start.x + nx * sep, start.y + ny * sep)
                    quadTo(mid.x + nx * sep, mid.y + ny * sep, end.x + nx * sep, end.y + ny * sep)
                }
                val strandB = Path().apply {
                    moveTo(start.x - nx * sep, start.y - ny * sep)
                    quadTo(mid.x - nx * sep, mid.y - ny * sep, end.x - nx * sep, end.y - ny * sep)
                }
                draw3DMatteGlassPath(strandA)
                draw3DMatteGlassPath(strandB)
            }
            6 -> draw3DMatteGlassPath(mainPath, eff = DashPathEffect(floatArrayOf(7f, 6f), 0f), widthMult = 1.04f)
            7 -> draw3DMatteGlassPath(mainPath, eff = DashPathEffect(floatArrayOf(13f, 5.5f, 2.5f, 5.5f), 0f))
            else -> draw3DMatteGlassPath(mainPath)
        }
    }

    private fun drawMatteGlassSphere(canvas: Canvas, x: Float, y: Float, radius: Float, baseColor: Int) {
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)
        val lightTone = Color.argb(236, (r + (255 - r) * 0.36f).toInt(), (g + (255 - g) * 0.36f).toInt(), (b + (255 - b) * 0.36f).toInt())
        val midTone = Color.argb(226, r, g, b)
        val shadeTone = Color.argb(235, (r * 0.56f).toInt(), (g * 0.56f).toInt(), (b * 0.56f).toInt())

        canvas.drawCircle(
            x + radius * 0.28f,
            y + radius * 0.45f,
            radius * 1.18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(56, 16, 30, 38) }
        )
        canvas.drawCircle(
            x,
            y + radius * 0.14f,
            radius * 1.02f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shadeTone }
        )
        val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                x - radius * 0.30f,
                y - radius * 0.30f,
                radius * 1.35f,
                intArrayOf(lightTone, midTone, shadeTone),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(x, y, radius, gradPaint)
        canvas.drawCircle(
            x,
            y,
            radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 0.65f
                color = Color.argb(86, 255, 255, 255)
            }
        )
    }

    internal fun drawPushpin(canvas: Canvas, x: Float, y: Float, pinColor: Int) {
        drawMatteGlassSphere(canvas, x, y, 4.1f, pinColor)
    }

    internal fun drawImageItem(
        canvas: Canvas,
        item: BoardItemEntity,
        bitmap: Bitmap,
        isDark: Boolean,
        titleTypeface: Typeface
    ) {
        val rect = RectF(item.x, item.y, item.x + item.width, item.y + item.height)
        val scale = min(rect.width() / bitmap.width, rect.height() / bitmap.height)
        val drawW = bitmap.width * scale
        val drawH = bitmap.height * scale
        val left = rect.centerX() - drawW / 2f
        val top = rect.centerY() - drawH / 2f
        val fitRect = RectF(left, top, left + drawW, top + drawH)
        val cornerRadius = min(14f, min(drawW, drawH) * 0.5f)

        drawCardShadow(canvas, fitRect, cornerRadius)

        val clipPath = Path().apply { addRoundRect(fitRect, cornerRadius, cornerRadius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(
            bitmap,
            null,
            fitRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        )
        canvas.restore()
    }

    internal fun drawAudioItem(
        canvas: Canvas,
        item: BoardItemEntity,
        palette: AppColorPalette,
        isDark: Boolean,
        titleTypeface: Typeface,
        bodyTypeface: Typeface,
        isPlaying: Boolean = false,
        playbackFraction: Float = 0f,
        elapsedMs: Long = 0L,
        animPhase: Float = 0f
    ) {
        val rect = RectF(item.x, item.y, item.x + item.width, item.y + item.height)
        val radius = 22f
        val primaryColor = toAndroidColor(palette.primary)
        val secondaryColor = toAndroidColor(palette.secondary)

        // Dual soft 3D drop shadow
        drawCardShadow(canvas, rect, radius)
        val accentShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (isDark) 52 else 30, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor))
        }
        val shadowRect = RectF(rect.left + 1f, rect.top + 4f, rect.right - 1f, rect.bottom + 5f)
        canvas.drawRoundRect(shadowRect, radius, radius, accentShadow)

        // Sculpted 3D frosted glass card base
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                if (isDark) Color.argb(242, 32, 54, 68) else Color.argb(248, 255, 255, 255),
                if (isDark) Color.argb(240, 18, 34, 46) else Color.argb(242, 237, 245, 250),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        // Ambient internal radial glow behind the 3D orb + top specular bevel sheen
        val cardPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        val orbCx = rect.right - 34f
        val orbCy = rect.centerY()
        canvas.save()
        canvas.clipPath(cardPath)
        canvas.drawCircle(
            orbCx, orbCy, 46f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    orbCx, orbCy, 46f,
                    intArrayOf(
                        Color.argb(if (isDark) 76 else 44, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor)),
                        Color.argb(if (isDark) 26 else 14, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        val sheenRect = RectF(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.46f)
        canvas.drawRect(
            sheenRect,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, sheenRect.top, 0f, sheenRect.bottom,
                    Color.argb(if (isDark) 38 else 140, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
        )
        // Subtle bottom inner thickness lip
        canvas.drawRect(
            RectF(rect.left, rect.bottom - 5f, rect.right, rect.bottom),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isDark) 52 else 22, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor))
            }
        )
        canvas.restore()

        // Luminous double-tone rim border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                Color.argb(if (isDark) 105 else 245, 255, 255, 255),
                Color.argb(if (isDark) 118 else 96, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor)),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        // 3D Sculpted Recording-Dialog-Style Play/Pause Orb
        val pulse = if (isPlaying) (0.5f + 0.5f * kotlin.math.sin(animPhase * 4.2f)) else 0f
        // Outer radial aura halo (pulses softly when playing inside exported video)
        val haloRadius = if (isPlaying) 27f + pulse * 5f else 27f
        canvas.drawCircle(
            orbCx, orbCy, haloRadius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    orbCx, orbCy, haloRadius,
                    intArrayOf(
                        Color.argb(if (isPlaying) 128 else 92, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor)),
                        Color.argb(if (isPlaying) 52 else 32, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        // Concentric delicate ring
        canvas.drawCircle(
            orbCx, orbCy, if (isPlaying) 22.5f + pulse * 2.5f else 22.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = if (isPlaying) 1.5f else 1.15f
                color = Color.argb(if (isPlaying) 140 else if (isDark) 96 else 72, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor))
            }
        )
        // Elevated orb contact shadow
        canvas.drawCircle(
            orbCx, orbCy + 3.2f, 18.2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(86, Color.red(secondaryColor) / 2, Color.green(secondaryColor) / 2, Color.blue(secondaryColor) / 2)
            }
        )
        // Main glossy 3D diagonal gradient sphere
        val orbR = 18.5f
        canvas.drawCircle(
            orbCx, orbCy, orbR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    orbCx - orbR * 0.7f, orbCy - orbR * 0.7f,
                    orbCx + orbR * 0.8f, orbCy + orbR * 0.8f,
                    secondaryColor, primaryColor,
                    Shader.TileMode.CLAMP
                )
            }
        )
        // Top-left glossy crescent specular highlight
        val specRect = RectF(orbCx - orbR * 0.62f, orbCy - orbR * 0.82f, orbCx + orbR * 0.62f, orbCy - orbR * 0.02f)
        canvas.drawOval(
            specRect,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, specRect.top, 0f, specRect.bottom,
                    Color.argb(142, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
        )
        // Crisp glass rim on orb
        canvas.drawCircle(
            orbCx, orbCy, orbR - 0.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.1f
                color = Color.argb(150, 255, 255, 255)
            }
        )
        if (isPlaying) {
            val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawRoundRect(RectF(orbCx - 5.2f, orbCy - 6.0f, orbCx - 1.5f, orbCy + 6.0f), 1.6f, 1.6f, iconPaint)
            canvas.drawRoundRect(RectF(orbCx + 1.5f, orbCy - 6.0f, orbCx + 5.2f, orbCy + 6.0f), 1.6f, 1.6f, iconPaint)
        } else {
            val tri = Path().apply {
                moveTo(orbCx - 3.8f, orbCy - 6.2f)
                lineTo(orbCx + 7.2f, orbCy)
                lineTo(orbCx - 3.8f, orbCy + 6.2f)
                close()
            }
            canvas.drawPath(tri, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }

        // Duration pill chip on left side of header row (ticks live when playing inside exported video)
        val shownMs = if (isPlaying) elapsedMs.coerceAtLeast(0L) else item.audioDurationMs
        val secs = (shownMs / 1000L).coerceIn(0L, 599L)
        val durText = String.format(Locale("ar"), "%02d:%02d", secs / 60L, secs % 60L)
        val durPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = bodyTypeface
            textSize = 9.5f
            color = secondaryColor
        }
        val durW = durPaint.measureText(durText)
        val pillRect = RectF(rect.left + 12f, rect.top + 10f, rect.left + 22f + durW, rect.top + 26f)
        canvas.drawRoundRect(
            pillRect, 8f, 8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isDark) 58 else 28, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor))
            }
        )
        canvas.drawText(durText, pillRect.left + 5f, pillRect.centerY() + 3.4f, durPaint)

        // Title
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = titleTypeface
            textSize = 12f
            color = if (isDark) Color.rgb(238, 246, 250) else Color.rgb(20, 40, 50)
        }
        val titleLeft = pillRect.right + 6f
        val titleWidth = (rect.right - 66f - titleLeft).toInt().coerceAtLeast(24)
        val wellTop = rect.bottom - 29f
        if (rect.right - 66f > titleLeft + 4f) {
            canvas.save()
            canvas.clipPath(cardPath)
            drawRtlStaticText(
                canvas = canvas,
                text = item.title,
                paint = titlePaint,
                x = titleLeft,
                y = rect.top + 10f,
                width = titleWidth,
                maxLines = 1,
                maxHeight = (wellTop - (rect.top + 10f) - 4f).coerceAtLeast(16f)
            )
            canvas.restore()
        }

        // Recessed 3D frosted waveform well
        val wellRect = RectF(rect.left + 12f, wellTop, rect.right - 64f, rect.bottom - 10f)
        canvas.drawRoundRect(
            wellRect, 9.5f, 9.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isDark) Color.argb(72, 10, 20, 28) else Color.argb(26, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor))
            }
        )
        canvas.drawRoundRect(
            wellRect, 9.5f, 9.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
                color = if (isDark) Color.argb(56, 255, 255, 255) else Color.argb(120, 255, 255, 255)
            }
        )
        val barHeights = floatArrayOf(5f, 9f, 12f, 7f, 13f, 10f, 14f, 8f, 11f, 6f, 10f, 13f, 7f, 5f)
        val barCount = barHeights.size
        val usableW = (wellRect.width() - 12f).coerceAtLeast(20f)
        val stepX = usableW / barCount
        val centerY = wellRect.centerY()
        val strokeW = (stepX * 0.48f).coerceIn(2.2f, 3.8f)
        val activeBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, wellRect.top + 2f, 0f, wellRect.bottom - 2f,
                secondaryColor, primaryColor,
                Shader.TileMode.CLAMP
            )
            strokeCap = Paint.Cap.ROUND
            strokeWidth = strokeW
        }
        val inactiveBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (isDark) 78 else 62, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor))
            strokeCap = Paint.Cap.ROUND
            strokeWidth = strokeW
        }
        val safeFraction = playbackFraction.coerceIn(0f, 1f)
        for (i in 0 until barCount) {
            val bx = wellRect.left + 6f + i * stepX + stepX * 0.5f
            val baseH = barHeights[i]
            val animatedH = if (isPlaying) {
                val wave = 0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(animPhase * 5.2f + i * 0.65f))
                (baseH * (0.45f + wave * 0.8f)).coerceIn(4f, wellRect.height() - 4f)
            } else {
                baseH
            }
            val halfH = animatedH * 0.42f
            val barFrac = (i + 0.5f) / barCount.toFloat()
            val paintToUse = if (isPlaying && barFrac > safeFraction) inactiveBarPaint else activeBarPaint
            canvas.drawLine(bx, centerY - halfH, bx, centerY + halfH, paintToUse)
        }
    }

    internal fun drawUploadedAudioItem(
        canvas: Canvas,
        item: BoardItemEntity,
        palette: AppColorPalette,
        isDark: Boolean,
        titleTypeface: Typeface,
        bodyTypeface: Typeface,
        playbackFraction: Float = 0f,
        isPlaying: Boolean = false,
        elapsedMs: Long = 0L,
        animPhase: Float = 0f
    ) {
        val rect = RectF(item.x, item.y, item.x + item.width, item.y + item.height)
        val radius = 22f
        val primaryColor = toAndroidColor(palette.primary)
        val tertiaryColor = toAndroidColor(palette.tertiary)

        // Dual soft 3D shadow
        drawCardShadow(canvas, rect, radius)
        canvas.drawRoundRect(
            RectF(rect.left + 1f, rect.top + 4f, rect.right - 1f, rect.bottom + 5f),
            radius, radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isDark) 58 else 32, Color.red(tertiaryColor), Color.green(tertiaryColor), Color.blue(tertiaryColor))
            }
        )

        // Aurora frosted 3D glass card surface
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                if (isDark) Color.argb(244, 24, 52, 58) else Color.argb(248, 248, 255, 253),
                if (isDark) Color.argb(242, 16, 32, 42) else Color.argb(240, 231, 245, 242),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        val discCx = rect.right - 38f
        val discCy = rect.centerY()
        val cardPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(cardPath)
        canvas.drawCircle(
            discCx, discCy, 54f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    discCx, discCy, 54f,
                    intArrayOf(
                        Color.argb(if (isDark) 82 else 46, Color.red(tertiaryColor), Color.green(tertiaryColor), Color.blue(tertiaryColor)),
                        Color.argb(if (isDark) 32 else 18, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.56f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        val sheenRect = RectF(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.45f)
        canvas.drawRect(
            sheenRect,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, sheenRect.top, 0f, sheenRect.bottom,
                    Color.argb(if (isDark) 38 else 148, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawRect(
            RectF(rect.left, rect.bottom - 5f, rect.right, rect.bottom),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isDark) 58 else 26, Color.red(tertiaryColor), Color.green(tertiaryColor), Color.blue(tertiaryColor))
            }
        )
        canvas.restore()

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                Color.argb(if (isDark) 115 else 245, 255, 255, 255),
                Color.argb(if (isDark) 130 else 110, Color.red(tertiaryColor), Color.green(tertiaryColor), Color.blue(tertiaryColor)),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        // 3D Glossy Vinyl/Glass Disc Orb
        val pulse = if (isPlaying) (0.5f + 0.5f * kotlin.math.sin(animPhase * 3.8f)) else 0f
        val haloR = if (isPlaying) 31f + pulse * 5f else 31f
        canvas.drawCircle(
            discCx, discCy, haloR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    discCx, discCy, haloR,
                    intArrayOf(
                        Color.argb(if (isPlaying) 132 else 96, Color.red(tertiaryColor), Color.green(tertiaryColor), Color.blue(tertiaryColor)),
                        Color.argb(if (isPlaying) 54 else 30, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.56f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawCircle(
            discCx, discCy, if (isPlaying) 26.5f + pulse * 2.5f else 26.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = if (isPlaying) 1.5f else 1.15f
                color = Color.argb(if (isPlaying) 142 else 90, Color.red(tertiaryColor), Color.green(tertiaryColor), Color.blue(tertiaryColor))
            }
        )
        // Elevated disc shadow
        canvas.drawCircle(
            discCx, discCy + 3.8f, 22.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(92, Color.red(tertiaryColor) / 2, Color.green(tertiaryColor) / 2, Color.blue(tertiaryColor) / 2)
            }
        )
        val discR = 23f
        canvas.save()
        if (isPlaying) {
            canvas.rotate((animPhase * 55f) % 360f, discCx, discCy)
        }
        canvas.drawCircle(
            discCx, discCy, discR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    discCx - discR, discCy - discR, discCx + discR, discCy + discR,
                    tertiaryColor, primaryColor,
                    Shader.TileMode.CLAMP
                )
            }
        )
        // Subtle vinyl concentric grooves
        canvas.drawCircle(discCx, discCy, discR * 0.80f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            color = Color.argb(72, 255, 255, 255)
        })
        canvas.drawCircle(discCx, discCy, discR * 0.62f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
            color = Color.argb(54, 255, 255, 255)
        })
        // Raised glossy center hub
        canvas.drawCircle(
            discCx, discCy, discR * 0.46f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    discCx - 3f, discCy - 3f, discR * 0.56f,
                    intArrayOf(primaryColor, tertiaryColor),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        // Top specular glint on disc
        val glintRect = RectF(discCx - discR * 0.68f, discCy - discR * 0.84f, discCx + discR * 0.68f, discCy - discR * 0.08f)
        canvas.drawOval(
            glintRect,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, glintRect.top, 0f, glintRect.bottom,
                    Color.argb(122, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.restore()
        canvas.drawCircle(discCx, discCy, discR - 0.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.argb(150, 255, 255, 255)
        })
        if (isPlaying) {
            val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawRoundRect(RectF(discCx - 5.2f, discCy - 6.0f, discCx - 1.5f, discCy + 6.0f), 1.6f, 1.6f, iconPaint)
            canvas.drawRoundRect(RectF(discCx + 1.5f, discCy - 6.0f, discCx + 5.2f, discCy + 6.0f), 1.6f, 1.6f, iconPaint)
        } else {
            val tri = Path().apply {
                moveTo(discCx - 3.6f, discCy - 6f)
                lineTo(discCx + 6.8f, discCy)
                lineTo(discCx - 3.6f, discCy + 6f)
                close()
            }
            canvas.drawPath(tri, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }

        // Title strictly bounded above the duration pill and left of the play disc
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = titleTypeface
            textSize = 12.2f
            color = if (isDark) Color.rgb(238, 246, 250) else Color.rgb(20, 40, 50)
        }
        val titleLeft = rect.left + 14f
        val titleTop = rect.top + 14f
        val titleWidth = (rect.width() - 86f).toInt().coerceAtLeast(24)
        val pillTop = rect.top + 38f
        canvas.save()
        canvas.clipPath(cardPath)
        drawRtlStaticText(
            canvas = canvas,
            text = item.title,
            paint = titlePaint,
            x = titleLeft,
            y = titleTop,
            width = titleWidth,
            maxLines = 1,
            maxHeight = (pillTop - titleTop - 2f).coerceAtLeast(16f)
        )
        canvas.restore()

        // Duration pill (ticks elapsed / total while playing inside exported video)
        val durText = if (isPlaying) {
            MediaStorageManager.formatMediaDuration(elapsedMs.coerceAtLeast(0L))
        } else {
            MediaStorageManager.formatMediaDuration(item.audioDurationMs)
        }
        val durPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = bodyTypeface
            textSize = 9.8f
            color = tertiaryColor
        }
        val durW = durPaint.measureText(durText)
        val pillRect = RectF(rect.left + 14f, pillTop, rect.left + 26f + durW, pillTop + 16f)
        canvas.drawRoundRect(
            pillRect, 8f, 8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isDark) 58 else 28, Color.red(tertiaryColor), Color.green(tertiaryColor), Color.blue(tertiaryColor))
            }
        )
        canvas.drawText(durText, pillRect.left + 6f, pillRect.centerY() + 3.4f, durPaint)

        // Recessed 3D capsule progress track with glowing scrubber bead starting at 0%
        val trackLeft = rect.left + 14f
        val trackRight = rect.right - 72f
        val trackCy = rect.bottom - 18f
        if (trackRight > trackLeft) {
            val trackRect = RectF(trackLeft, trackCy - 3.5f, trackRight, trackCy + 3.5f)
            canvas.drawRoundRect(
                trackRect, 3.5f, 3.5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(if (isDark) 82 else 36, Color.red(tertiaryColor), Color.green(tertiaryColor), Color.blue(tertiaryColor))
                }
            )
            val fillFrac = playbackFraction.coerceIn(0f, 1f)
            val thumbRadius = 4.8f
            val beadCenterMin = (trackLeft + thumbRadius).coerceAtMost(trackRight)
            val beadCenterMax = (trackRight - thumbRadius).coerceAtLeast(beadCenterMin)
            val beadCx = beadCenterMin + (beadCenterMax - beadCenterMin) * fillFrac
            if (fillFrac > 0.005f) {
                val fillRight = (trackLeft + (trackRight - trackLeft) * fillFrac).coerceAtMost(trackRight)
                if (fillRight > trackLeft + 0.5f) {
                    canvas.drawRoundRect(
                        RectF(trackLeft, trackCy - 3.5f, fillRight, trackCy + 3.5f),
                        3.5f, 3.5f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = LinearGradient(
                                trackLeft, 0f, fillRight, 0f,
                                primaryColor, tertiaryColor,
                                Shader.TileMode.CLAMP
                            )
                        }
                    )
                }
            }
            // Glowing scrubber bead
            canvas.drawCircle(beadCx, trackCy + 1f, 5.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(60, 10, 28, 36)
            })
            canvas.drawCircle(beadCx, trackCy, thumbRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
            })
            canvas.drawCircle(beadCx, trackCy, 2.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tertiaryColor
            })
        }
    }

    private fun buildPaperItemPath(rect: RectF, cornerStyle: NoteCornerStyle): Path {
        val l = rect.left
        val t = rect.top
        val r = rect.right
        val b = rect.bottom
        val w = rect.width()
        val h = rect.height()
        return when (cornerStyle) {
            NoteCornerStyle.CLIPPING_SHARP_SQUARE -> Path().apply {
                addRect(rect, Path.Direction.CW)
            }
            NoteCornerStyle.CLIPPING_ROUNDED_SQUARE -> Path().apply {
                addRoundRect(rect, 18f, 18f, Path.Direction.CW)
            }
            NoteCornerStyle.CLIPPING_CIRCULAR_EDGE -> Path().apply {
                addRoundRect(rect, 36f, 36f, Path.Direction.CW)
            }
            NoteCornerStyle.CLIPPING_LEAF_MIX -> Path().apply {
                // topStart=32, topEnd=2, bottomEnd=32, bottomStart=2
                addRoundRect(
                    rect,
                    floatArrayOf(32f, 32f, 2f, 2f, 32f, 32f, 2f, 2f),
                    Path.Direction.CW
                )
            }
            NoteCornerStyle.CLIPPING_FACET_SHARP -> Path().apply {
                val c = 20f.coerceAtMost(min(w, h) * 0.3f)
                moveTo(l + c, t)
                lineTo(r, t)
                lineTo(r, b - c)
                lineTo(r - c, b)
                lineTo(l, b)
                lineTo(l, t + c)
                close()
            }
            NoteCornerStyle.NOTE_PEEL_CURL -> Path().apply {
                // topStart=6, topEnd=6, bottomEnd=10, bottomStart=34
                addRoundRect(
                    rect,
                    floatArrayOf(6f, 6f, 6f, 6f, 10f, 10f, 34f, 34f),
                    Path.Direction.CW
                )
            }
            NoteCornerStyle.NOTE_PILLOW_SQUIRCLE -> Path().apply {
                addRoundRect(rect, 28f, 28f, Path.Direction.CW)
            }
            NoteCornerStyle.NOTE_TAPED_TOP -> Path().apply {
                // topStart=18, topEnd=4, bottomEnd=22, bottomStart=10
                addRoundRect(
                    rect,
                    floatArrayOf(18f, 18f, 4f, 4f, 22f, 22f, 10f, 10f),
                    Path.Direction.CW
                )
            }
            NoteCornerStyle.NOTE_SIDE_PULL_TAB -> Path().apply {
                val tabW = w * 0.055f
                val rad = min(w, h) * 0.08f
                moveTo(l + tabW, t + rad)
                quadTo(l + tabW, t, l + tabW + rad, t)
                lineTo(r - rad, t)
                quadTo(r, t, r, t + rad)
                lineTo(r, b - rad)
                quadTo(r, b, r - rad, b)
                lineTo(l + tabW + rad, b)
                quadTo(l + tabW, b, l + tabW, b - rad)
                lineTo(l + tabW, t + h * 0.62f)
                quadTo(l, t + h * 0.56f, l, t + h * 0.44f)
                quadTo(l, t + h * 0.32f, l + tabW, t + h * 0.28f)
                close()
            }
            NoteCornerStyle.NOTE_DOME_TWIN_TAPE -> Path().apply {
                val arch = h * 0.07f
                val rad = min(w, h) * 0.09f
                moveTo(l, t + arch + rad)
                quadTo(l + w * 0.5f, t - arch * 0.8f, r, t + arch + rad)
                lineTo(r, b - rad)
                quadTo(r, b, r - rad, b)
                lineTo(l + rad, b)
                quadTo(l, b, l, b - rad)
                close()
            }
        }
    }

    internal fun drawPaperItem(
        canvas: Canvas,
        item: BoardItemEntity,
        isDark: Boolean,
        titleTypeface: Typeface,
        bodyTypeface: Typeface
    ) {
        val design = designForItem(item.itemType, item.designIndex)
        val rect = RectF(item.x, item.y, item.x + item.width, item.y + item.height)
        val shapePath = buildPaperItemPath(rect, design.cornerStyle)

        // Exact-silhouette 3D drop shadow
        val shadowRect = RectF(rect.left + 3f, rect.top + 6f, rect.right + 3f, rect.bottom + 8f)
        val shadowPath = buildPaperItemPath(shadowRect, design.cornerStyle)
        canvas.drawPath(shadowPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(42, 15, 34, 46) })

        val paperTopColor = toAndroidColor(if (isDark) design.paperDark else design.paperLight)
        val paperBottomColor = Color.argb(
            Color.alpha(paperTopColor),
            (Color.red(paperTopColor) * 0.89f).toInt(),
            (Color.green(paperTopColor) * 0.89f).toInt(),
            (Color.blue(paperTopColor) * 0.89f).toInt()
        )
        val lineColor = toAndroidColor(if (isDark) design.lineDark else design.lineLight)
        val accentColor = toAndroidColor(design.accent)
        val textColor = toAndroidColor(if (isDark) design.textDark else design.textLight)
        val hasTitle = item.itemType == BoardItemType.CLIPPING || item.title.isNotBlank()

        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                paperTopColor, paperBottomColor, Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(shapePath, paperPaint)

        // Clip interior to exact shape for sheen, ruled lines, and margin decorations
        canvas.save()
        canvas.clipPath(shapePath)

        val textLeftPad = if (design.cornerStyle == NoteCornerStyle.NOTE_SIDE_PULL_TAB) 24f else 20f
        val textWidth = (rect.width() - textLeftPad - 20f).toInt().coerceAtLeast(20)
        val bodyTop = if (hasTitle) 48f else 22f
        val bodyBottomY = rect.bottom - 14f
        val availBodyHeight = (bodyBottomY - (rect.top + bodyTop)).coerceAtLeast(24f)

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = bodyTypeface
            textSize = 13.5f
            color = textColor
        }
        val bodyText = item.content
        val probeLayout = if (bodyText.isNotEmpty()) {
            StaticLayout.Builder
                .obtain(bodyText, 0, bodyText.length, bodyPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setLineSpacing(7f, 1.0f)
                .setIncludePad(true)
                .build()
        } else null

        val lineStep = when {
            probeLayout != null && probeLayout.lineCount >= 2 ->
                (probeLayout.getLineBottom(1) - probeLayout.getLineBottom(0)).toFloat().coerceAtLeast(22f)
            probeLayout != null && probeLayout.lineCount == 1 ->
                (probeLayout.getLineBottom(0) + 7f).coerceAtLeast(22f)
            else -> 25f
        }
        val maxFitLines = (availBodyHeight / lineStep).toInt().coerceAtLeast(1)
        val bodyLayout = if (bodyText.isNotEmpty()) {
            StaticLayout.Builder
                .obtain(bodyText, 0, bodyText.length, bodyPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setLineSpacing(7f, 1.0f)
                .setIncludePad(true)
                .setMaxLines(maxFitLines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
        } else null

        // Ruled lines strictly aligned to StaticLayout line bottoms so Arabic text sits cleanly between lines
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineColor
            strokeWidth = 1.05f
        }
        val sideInset = if (design.cornerStyle == NoteCornerStyle.NOTE_SIDE_PULL_TAB) 22f else 18f
        var lastRuleY = rect.top + bodyTop
        if (bodyLayout != null && bodyLayout.lineCount > 0) {
            for (i in 0 until bodyLayout.lineCount) {
                val trailingPad = if (i == bodyLayout.lineCount - 1) 4.5f else -1.5f
                val ruleY = (rect.top + bodyTop + bodyLayout.getLineBottom(i) + trailingPad)
                    .coerceAtMost(bodyBottomY)
                canvas.drawLine(rect.left + sideInset, ruleY, rect.right - 18f, ruleY, linePaint)
                lastRuleY = ruleY
            }
        } else {
            val firstY = rect.top + bodyTop + lineStep - 1.5f
            if (firstY < bodyBottomY) {
                canvas.drawLine(rect.left + sideInset, firstY, rect.right - 18f, firstY, linePaint)
                lastRuleY = firstY
            }
        }
        var extraY = lastRuleY + lineStep
        while (extraY < bodyBottomY) {
            canvas.drawLine(rect.left + sideInset, extraY, rect.right - 18f, extraY, linePaint)
            extraY += lineStep
        }

        // Exact margin-only decorations matching NoteRenderer.kt
        val decorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        when (design.decorationType) {
            NoteDecorationType.CLIPPING_CORNER_BRACKETS -> {
                val m = 6f
                val bLen = 10f
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(184, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                    strokeWidth = 1.8f
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawLine(rect.left + m, rect.top + m, rect.left + m + bLen, rect.top + m, p)
                canvas.drawLine(rect.left + m, rect.top + m, rect.left + m, rect.top + m + bLen, p)
                canvas.drawLine(rect.right - m, rect.top + m, rect.right - m - bLen, rect.top + m, p)
                canvas.drawLine(rect.right - m, rect.top + m, rect.right - m, rect.top + m + bLen, p)
                canvas.drawLine(rect.left + m, rect.bottom - m, rect.left + m + bLen, rect.bottom - m, p)
                canvas.drawLine(rect.left + m, rect.bottom - m, rect.left + m, rect.bottom - m - bLen, p)
                canvas.drawLine(rect.right - m, rect.bottom - m, rect.right - m - bLen, rect.bottom - m, p)
                canvas.drawLine(rect.right - m, rect.bottom - m, rect.right - m, rect.bottom - m - bLen, p)
            }
            NoteDecorationType.CLIPPING_DOUBLE_RIM -> {
                val inset = 6.5f
                val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.3f
                    color = Color.argb(90, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                }
                canvas.drawRoundRect(
                    RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset),
                    13f, 13f, rim
                )
            }
            NoteDecorationType.CLIPPING_TOP_DOTS -> {
                val cy = rect.top + 9f
                val startX = rect.left + 28f
                val endX = rect.right - 28f
                val count = 7
                val span = (endX - startX).coerceAtLeast(10f)
                val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(166, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                }
                for (i in 0 until count) {
                    val dx = startX + span * (i.toFloat() / (count - 1))
                    canvas.drawCircle(dx, cy, 2.1f, dotP)
                }
            }
            NoteDecorationType.CLIPPING_SIDE_BAR -> {
                val barP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(184, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                }
                canvas.drawRoundRect(
                    RectF(rect.right - 9f, rect.top + 18f, rect.right - 5f, rect.bottom - 34f),
                    2f, 2f, barP
                )
                val lineBottom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(115, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                    strokeWidth = 2f
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawLine(rect.left + 22f, rect.bottom - 8f, rect.right - 36f, rect.bottom - 8f, lineBottom)
            }
            NoteDecorationType.CLIPPING_DIAGONAL_ACCENT -> {
                val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentColor
                    strokeWidth = 4.5f
                }
                val p2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(190, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                    strokeWidth = 4.5f
                }
                canvas.drawLine(rect.left, rect.top + 20f, rect.left + 20f, rect.top, p1)
                canvas.drawLine(rect.right - 22f, rect.bottom, rect.right, rect.bottom - 22f, p2)
            }
            NoteDecorationType.PEEL_BOTTOM_LEFT -> {
                val curl = 26f
                val curlPath = Path().apply {
                    moveTo(rect.left, rect.bottom - curl)
                    lineTo(rect.left + curl, rect.bottom - curl * 0.5f)
                    lineTo(rect.left + curl * 0.5f, rect.bottom)
                    close()
                }
                val curlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(98, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                }
                canvas.drawPath(curlPath, curlPaint)
            }
            NoteDecorationType.FRIDGE_MAGNET_DOT -> {
                canvas.drawCircle(rect.centerX() + 1.5f, rect.top + 13.5f, 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 16, 32, 40) })
                canvas.drawCircle(rect.centerX(), rect.top + 11f, 6.2f, decorPaint)
                canvas.drawCircle(rect.centerX() - 1.8f, rect.top + 9.2f, 2.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 255, 255, 255) })
            }
            NoteDecorationType.TOP_CENTER_MASKING_TAPE -> {
                val tapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(94, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                }
                canvas.drawRoundRect(
                    RectF(rect.centerX() - 29f, rect.top + 2f, rect.centerX() + 29f, rect.top + 14f),
                    3f, 3f, tapePaint
                )
            }
            NoteDecorationType.SIDE_PEEL_TAB -> {
                val tabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(166, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                }
                canvas.drawRoundRect(
                    RectF(rect.left + 3f, rect.top + rect.height() * 0.32f, rect.left + 8f, rect.top + rect.height() * 0.60f),
                    2.5f, 2.5f, tabPaint
                )
            }
            NoteDecorationType.DUAL_TOP_CORNER_TAPE -> {
                val tapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(112, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                }
                canvas.drawRoundRect(RectF(rect.left + 10f, rect.top + 10f, rect.left + 36f, rect.top + 17f), 3f, 3f, tapePaint)
                canvas.drawRoundRect(RectF(rect.right - 36f, rect.top + 10f, rect.right - 10f, rect.top + 17f), 3f, 3f, tapePaint)
            }
        }

        // Subtle color-variant minor ornaments strictly in outer margins (matching NoteRenderer.kt)
        if (item.itemType == BoardItemType.CLIPPING) {
            val ornAlpha = if (isDark) 158 else 122
            val ornFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(ornAlpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            }
            val ornStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(ornAlpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                strokeCap = Paint.Cap.ROUND
            }
            when (design.colorOrnament) {
                ClippingColorOrnament.DEFAULT_NONE -> Unit
                ClippingColorOrnament.CORNER_DIAMONDS -> {
                    val d = 3f
                    val inset = 9.5f
                    val corners = listOf(
                        rect.left + inset to rect.bottom - inset,
                        rect.right - inset to rect.bottom - inset
                    )
                    corners.forEach { (cx, cy) ->
                        val diamond = Path().apply {
                            moveTo(cx, cy - d)
                            lineTo(cx + d, cy)
                            lineTo(cx, cy + d)
                            lineTo(cx - d, cy)
                            close()
                        }
                        canvas.drawPath(diamond, ornFill)
                    }
                }
                ClippingColorOrnament.TOP_TICK_DASHES -> {
                    val y = rect.top + 6.5f
                    val cx = rect.centerX()
                    val seg = 11f
                    ornStroke.strokeWidth = 1.8f
                    canvas.drawLine(cx - seg * 1.9f, y, cx - seg * 0.9f, y, ornStroke)
                    canvas.drawCircle(cx, y, 1.8f, ornFill)
                    canvas.drawLine(cx + seg * 0.9f, y, cx + seg * 1.9f, y, ornStroke)
                }
                ClippingColorOrnament.SIDE_MINI_DOTS -> {
                    val lx = rect.left + 7.5f
                    val baseY = rect.centerY()
                    for (k in -1..1) {
                        canvas.drawCircle(lx, baseY + k * 10f, 1.9f, ornFill)
                    }
                }
                ClippingColorOrnament.CORNER_SPARKLES -> {
                    val cx = rect.right - 11f
                    val cy = rect.top + 10f
                    val arm = 3.8f
                    ornStroke.strokeWidth = 1.4f
                    canvas.drawLine(cx - arm, cy, cx + arm, cy, ornStroke)
                    canvas.drawLine(cx, cy - arm, cx, cy + arm, ornStroke)
                    canvas.drawCircle(rect.left + 11f, rect.bottom - 9f, 1.4f, ornFill)
                }
                ClippingColorOrnament.BOTTOM_FLOURISH -> {
                    val y = rect.bottom - 6.5f
                    val cx = rect.centerX()
                    val arm = 18f
                    ornStroke.strokeWidth = 1.6f
                    canvas.drawLine(cx - arm, y, cx + arm, y, ornStroke)
                    canvas.drawCircle(cx, y, 2.2f, ornFill)
                }
            }
        }

        canvas.restore()

        // Outer luminous rim border matching exact shape path
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            color = Color.argb(108, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        }
        canvas.drawPath(shapePath, borderPaint)

        // Title & body text strictly inside safe margins & clipped to fixed card bounds and shape
        canvas.save()
        canvas.clipPath(shapePath)
        if (hasTitle) {
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
                typeface = titleTypeface
                textSize = 15.5f
                color = accentColor
            }
            drawRtlStaticText(
                canvas = canvas,
                text = item.title,
                paint = titlePaint,
                x = rect.left + textLeftPad,
                y = rect.top + 18f,
                width = textWidth,
                maxLines = 1,
                maxHeight = (bodyTop - 18f - 4f).coerceAtLeast(18f)
            )
        }

        if (bodyLayout != null) {
            canvas.save()
            canvas.clipRect(rect.left + textLeftPad, rect.top + bodyTop, rect.right - 20f, bodyBottomY)
            canvas.translate(rect.left + textLeftPad, rect.top + bodyTop)
            bodyLayout.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }

    internal fun drawCardShadow(canvas: Canvas, rect: RectF, radius: Float) {
        val s1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(36, 15, 34, 46) }
        canvas.drawRoundRect(
            RectF(rect.left + 2f, rect.top + 6f, rect.right + 2f, rect.bottom + 8f),
            radius, radius, s1
        )
    }

    private fun drawRtlStaticText(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        y: Float,
        width: Int,
        maxLines: Int,
        maxHeight: Float = Float.MAX_VALUE
    ) {
        if (text.isEmpty() || width <= 0 || maxLines <= 0) return
        val preparedText = if (maxLines == 1) {
            val singleLine = text.replace('\n', ' ').replace('\r', ' ').trim()
            if (singleLine.isEmpty()) return
            TextUtils.ellipsize(
                singleLine,
                paint,
                (width - 2f).coerceAtLeast(1f),
                TextUtils.TruncateAt.END
            ).toString()
        } else {
            text
        }
        val layout = StaticLayout.Builder
            .obtain(preparedText, 0, preparedText.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()
        val fontLineHeight = paint.fontMetrics.let { (it.descent - it.ascent) + 2f }
        val lineBoundHeight = if (layout.lineCount > 0) {
            val lastLine = (maxLines - 1).coerceAtMost(layout.lineCount - 1)
            maxOf(layout.getLineBottom(lastLine).toFloat() + 2f, if (maxLines == 1) fontLineHeight else 0f)
        } else {
            fontLineHeight
        }
        val clipHeight = minOf(maxHeight, lineBoundHeight).coerceAtLeast(1f)
        canvas.save()
        canvas.clipRect(x, y, x + width.toFloat(), y + clipHeight)
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    internal fun toAndroidColor(c: androidx.compose.ui.graphics.Color): Int {
        return Color.argb(
            (c.alpha * 255f).toInt(),
            (c.red * 255f).toInt(),
            (c.green * 255f).toInt(),
            (c.blue * 255f).toInt()
        )
    }
}

data class Point2D(val x: Float, val y: Float)

/**
 * Resolves the fixed pin position on [item] using its stored normalized anchor (0..1) so
 * dragging [item] never causes its pushpin to slide or drift around its edges.
 * Falls back to boundary computation only for legacy links created prior to schema v2.
 */
fun computeFixedPinAnchor(
    item: BoardItemEntity,
    anchorX: Float,
    anchorY: Float,
    fallbackOther: BoardItemEntity
): Point2D {
    return if (anchorX in 0f..1f && anchorY in 0f..1f) {
        Point2D(
            x = item.x + item.width * anchorX,
            y = item.y + item.height * anchorY
        )
    } else {
        computeBoundaryAnchor(item, fallbackOther)
    }
}

/**
 * Computes a tilted quadratic Bezier control point perpendicular to the line connecting [start] and [end],
 * so moving either connected item at any diagonal or vertical angle naturally tilts the curve without distortion.
 */
fun computeThreadControlPoint(
    start: Point2D,
    end: Point2D,
    curveOffset: Float,
    styleIndex: Int,
    scalePx: Float = 1f
): Point2D {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val dist = hypot(dx, dy).coerceAtLeast(1f)
    val nx = -dy / dist
    val ny = dx / dist
    val style = styleIndex.coerceAtLeast(0) % 10
    val rawPerp = when (style) {
        2 -> curveOffset * 0.26f
        4 -> if (curveOffset < 0f) -36f else 36f
        else -> curveOffset * 0.72f
    }
    val minPerp = if (style == 2) 6f else 14f
    val signedPerp = if (abs(rawPerp) < minPerp) {
        if (rawPerp < 0f) -minPerp else minPerp
    } else {
        rawPerp
    }
    val perpPx = signedPerp * scalePx
    val gravityBiasPx = (abs(dx) / dist) * (signedPerp * 0.18f) * scalePx
    return Point2D(
        x = (start.x + end.x) / 2f + nx * perpPx,
        y = (start.y + end.y) / 2f + ny * perpPx + gravityBiasPx
    )
}

internal class SpatialItemIndex(
    items: Collection<BoardItemEntity>,
    private val cellSize: Float = 256f
) {
    private val cells = HashMap<Long, MutableList<BoardItemEntity>>()
    private val giantItems = ArrayList<BoardItemEntity>()

    init {
        for (item in items) {
            val minCx = kotlin.math.floor(item.x / cellSize).toInt()
            val maxCx = kotlin.math.floor((item.x + item.width) / cellSize).toInt()
            val minCy = kotlin.math.floor(item.y / cellSize).toInt()
            val maxCy = kotlin.math.floor((item.y + item.height) / cellSize).toInt()
            // Store huge spanning items in a tiny overflow list instead of filling millions of cells
            if ((maxCx - minCx).toLong() * (maxCy - minCy).toLong() > 10_000L) {
                giantItems.add(item)
                continue
            }
            for (cy in minCy..maxCy) {
                for (cx in minCx..maxCx) {
                    val key = cellKey(cx, cy)
                    cells.getOrPut(key) { ArrayList(4) }.add(item)
                }
            }
        }
    }

    fun isPinOccluded(pinWorld: Point2D, hostItem: BoardItemEntity): Boolean {
        val cx = kotlin.math.floor(pinWorld.x / cellSize).toInt()
        val cy = kotlin.math.floor(pinWorld.y / cellSize).toInt()
        val bucket = cells[cellKey(cx, cy)]
        if (bucket != null) {
            for (i in bucket.indices) {
                val other = bucket[i]
                if (other.id != hostItem.id &&
                    other.zIndex > hostItem.zIndex &&
                    pinWorld.x in other.x..(other.x + other.width) &&
                    pinWorld.y in other.y..(other.y + other.height)
                ) {
                    return true
                }
            }
        }
        for (i in giantItems.indices) {
            val other = giantItems[i]
            if (other.id != hostItem.id &&
                other.zIndex > hostItem.zIndex &&
                pinWorld.x in other.x..(other.x + other.width) &&
                pinWorld.y in other.y..(other.y + other.height)
            ) {
                return true
            }
        }
        return false
    }

    private fun cellKey(cx: Int, cy: Int): Long = (cx.toLong() shl 32) or (cy.toLong() and 0xFFFF_FFFFL)
}

fun isPinOccludedByOtherItem(
    pinWorld: Point2D,
    hostItem: BoardItemEntity,
    allItems: List<BoardItemEntity>
): Boolean {
    return allItems.any { other ->
        other.id != hostItem.id &&
            other.zIndex > hostItem.zIndex &&
            pinWorld.x in other.x..(other.x + other.width) &&
            pinWorld.y in other.y..(other.y + other.height)
    }
}

/**
 * Computes the exact attachment point on [from]'s visible bounds along the ray toward [to]'s center.
 */
fun computeBoundaryAnchor(from: BoardItemEntity, to: BoardItemEntity): Point2D {
    val cx1 = from.x + from.width / 2f
    val cy1 = from.y + from.height / 2f
    val cx2 = to.x + to.width / 2f
    val cy2 = to.y + to.height / 2f
    val dx = cx2 - cx1
    val dy = cy2 - cy1
    val dist = hypot(dx, dy)
    val inset = if (
        from.itemType == BoardItemType.IMAGE ||
        from.itemType == BoardItemType.VIDEO ||
        from.itemType == BoardItemType.AUDIO ||
        from.itemType == BoardItemType.UPLOADED_AUDIO
    ) 8f else 5f
    if (dist < 1f) return Point2D(from.x + inset, cy1)

    val halfW = (from.width / 2f - inset).coerceAtLeast(8f)
    val halfH = (from.height / 2f - inset).coerceAtLeast(8f)
    val tx = if (abs(dx) > 0.001f) halfW / abs(dx) else Float.MAX_VALUE
    val ty = if (abs(dy) > 0.001f) halfH / abs(dy) else Float.MAX_VALUE
    val t = min(tx, ty)
    return Point2D(cx1 + dx * t, cy1 + dy * t)
}

/**
 * Generates perimeter points strictly along [item]'s outer margin ([inset] from card edges)
 * ordered symmetrically outward from the ray toward [other], so repeated connections between
 * the same two items attach to non-overlapping outer-margin pins and never cover written text.
 */
fun computeDistinctPinAnchors(
    fromItem: BoardItemEntity,
    toItem: BoardItemEntity,
    existingLinksBetween: List<BoardLinkEntity>
): Pair<Pair<Float, Float>, Pair<Float, Float>> {
    fun existingPinsOn(item: BoardItemEntity): List<Point2D> = existingLinksBetween.mapNotNull { link ->
        when {
            link.fromItemId == item.id && link.fromAnchorX in 0f..1f && link.fromAnchorY in 0f..1f ->
                Point2D(item.x + item.width * link.fromAnchorX, item.y + item.height * link.fromAnchorY)
            link.toItemId == item.id && link.toAnchorX in 0f..1f && link.toAnchorY in 0f..1f ->
                Point2D(item.x + item.width * link.toAnchorX, item.y + item.height * link.toAnchorY)
            else -> null
        }
    }

    fun perimeterPointAtAngle(item: BoardItemEntity, angleRad: Double): Point2D {
        val inset = if (
            item.itemType == BoardItemType.IMAGE ||
            item.itemType == BoardItemType.VIDEO ||
            item.itemType == BoardItemType.AUDIO ||
            item.itemType == BoardItemType.UPLOADED_AUDIO
        ) 8f else 5f
        val cx = item.x + item.width / 2f
        val cy = item.y + item.height / 2f
        val dx = kotlin.math.cos(angleRad).toFloat()
        val dy = kotlin.math.sin(angleRad).toFloat()
        val halfW = (item.width / 2f - inset).coerceAtLeast(8f)
        val halfH = (item.height / 2f - inset).coerceAtLeast(8f)
        val tx = if (abs(dx) > 0.001f) halfW / abs(dx) else Float.MAX_VALUE
        val ty = if (abs(dy) > 0.001f) halfH / abs(dy) else Float.MAX_VALUE
        val t = min(tx, ty)
        return Point2D(cx + dx * t, cy + dy * t)
    }

    fun toNormalized(item: BoardItemEntity, p: Point2D): Pair<Float, Float> {
        val nx = ((p.x - item.x) / item.width.coerceAtLeast(1f)).coerceIn(0.02f, 0.98f)
        val ny = ((p.y - item.y) / item.height.coerceAtLeast(1f)).coerceIn(0.02f, 0.98f)
        return nx to ny
    }

    fun pickCandidatePoint(item: BoardItemEntity, other: BoardItemEntity, existingPins: List<Point2D>, attemptBias: Int): Point2D {
        val cx1 = item.x + item.width / 2f
        val cy1 = item.y + item.height / 2f
        val cx2 = other.x + other.width / 2f
        val cy2 = other.y + other.height / 2f
        val baseAngle = kotlin.math.atan2((cy2 - cy1).toDouble(), (cx2 - cx1).toDouble())
        if (existingPins.isEmpty()) {
            return perimeterPointAtAngle(item, baseAngle)
        }
        val minSeparation = 28f
        val stepRad = Math.toRadians(14.0)
        var bestPt = perimeterPointAtAngle(item, baseAngle)
        var bestMinDist = -1f
        val signStart = if (attemptBias % 2 == 0) 1 else -1
        for (step in 1..24) {
            val idx = (step + 1) / 2
            val sign = if (step % 2 == 1) signStart else -signStart
            val candidate = perimeterPointAtAngle(item, baseAngle + sign * idx * stepRad)
            val minDist = existingPins.minOf { ep -> hypot(candidate.x - ep.x, candidate.y - ep.y) }
            if (minDist >= minSeparation) {
                return candidate
            }
            if (minDist > bestMinDist) {
                bestMinDist = minDist
                bestPt = candidate
            }
        }
        return bestPt
    }

    val existingA = existingPinsOn(fromItem)
    val existingB = existingPinsOn(toItem)
    val pA = pickCandidatePoint(fromItem, toItem, existingA, existingLinksBetween.size)
    val pB = pickCandidatePoint(toItem, fromItem, existingB, existingLinksBetween.size + 1)
    return toNormalized(fromItem, pA) to toNormalized(toItem, pB)
}

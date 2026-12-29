package com.example.data

import android.database.sqlite.SQLiteException
import android.net.Uri
import com.example.services.computeDistinctPinAnchors
import com.example.ui.theme.ExtraPlainThreadColors
import com.example.ui.theme.MAX_CLIPPING_DESIGN_INDEX
import com.example.ui.theme.ThreadColorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.random.Random

class BoardRepository(
    private val dao: BoardDao,
    val mediaStorage: MediaStorageManager
) {
    fun observeBoardSummaries(): Flow<List<BoardSummary>> = dao.observeBoardSummaries()

    fun observeBoard(boardId: String): Flow<BoardEntity?> = dao.observeBoard(boardId)

    fun observeBoardItems(boardId: String): Flow<List<BoardItemEntity>> = dao.observeBoardItems(boardId)

    fun observeBoardLinks(boardId: String): Flow<List<BoardLinkEntity>> = dao.observeBoardLinks(boardId)

    suspend fun createBoard(
        title: String,
        coverUri: Uri?,
        description: String = ""
    ): Result<BoardEntity> {
        return runCatching {
            val trimmed = title.trim()
            require(trimmed.isNotEmpty()) { "يرجى إدخال عنوان للسبورة" }
            mediaStorage.ensureStorageAvailable(256 * 1024L)

            val boardId = UUID.randomUUID().toString()
            var coverPath: String? = null
            if (coverUri != null) {
                val saved = mediaStorage.saveImageFromUri(boardId, coverUri, prefix = "cover").getOrThrow()
                coverPath = saved.path
            }

            val now = System.currentTimeMillis()
            val board = BoardEntity(
                id = boardId,
                title = trimmed,
                description = description.trim(),
                coverImagePath = coverPath,
                createdAt = now,
                updatedAt = now
            )
            dao.insertBoard(board)
            board
        }.mapFailureToArabic("تعذر حفظ السبورة على الجهاز")
    }

    suspend fun renameBoard(boardId: String, newTitle: String): Result<Unit> {
        return runCatching {
            val trimmed = newTitle.trim()
            require(trimmed.isNotEmpty()) { "يرجى إدخال عنوان للسبورة" }
            dao.updateBoardTitle(boardId, trimmed, System.currentTimeMillis())
        }.mapFailureToArabic("تعذر تعديل اسم السبورة")
    }

    suspend fun updateBoardDetails(boardId: String, newTitle: String, newDescription: String): Result<Unit> {
        return runCatching {
            val trimmed = newTitle.trim()
            require(trimmed.isNotEmpty()) { "يرجى إدخال عنوان للسبورة" }
            dao.updateBoardDetails(boardId, trimmed, newDescription.trim(), System.currentTimeMillis())
        }.mapFailureToArabic("تعذر تحديث بيانات السبورة")
    }

    suspend fun updateBoardCover(boardId: String, coverUri: Uri?): Result<Unit> {
        return runCatching {
            val existing = dao.getBoardById(boardId)
                ?: throw IllegalStateException("السبورة غير موجودة")
            val oldPath = existing.coverImagePath
            val newPath = if (coverUri != null) {
                mediaStorage.saveImageFromUri(boardId, coverUri, prefix = "cover").getOrThrow().path
            } else {
                null
            }
            dao.updateBoardCover(boardId, newPath, System.currentTimeMillis())
            if (oldPath != null && oldPath != newPath) {
                mediaStorage.deleteFileIfOwned(oldPath)
            }
        }.mapFailureToArabic("تعذر تحديث صورة الغلاف")
    }

    suspend fun deleteBoard(boardId: String): Result<Unit> {
        return runCatching {
            dao.deleteBoard(boardId)
            mediaStorage.deleteBoardMedia(boardId)
        }.mapFailureToArabic("تعذر حذف السبورة")
    }

    suspend fun addNoteItem(
        boardId: String,
        type: BoardItemType,
        title: String,
        content: String,
        designIndex: Int,
        x: Float,
        y: Float,
        zIndex: Int
    ): Result<BoardItemEntity> {
        return runCatching {
            val trimmedTitle = title.trim()
            val trimmedContent = content.trim()
            if (type == BoardItemType.CLIPPING) {
                require(trimmedTitle.isNotEmpty()) { "يرجى إدخال عنوان للقصاصة قبل الحفظ" }
            } else {
                require(trimmedContent.isNotEmpty() || trimmedTitle.isNotEmpty()) { "يرجى كتابة نص الملاحظة قبل الحفظ" }
            }
            mediaStorage.ensureStorageAvailable(64 * 1024L)
            val normalizedType = if (type == BoardItemType.CLIPPING) BoardItemType.CLIPPING else BoardItemType.STICKY_NOTE
            val now = System.currentTimeMillis()
            val item = BoardItemEntity(
                id = UUID.randomUUID().toString(),
                boardId = boardId,
                type = normalizedType.name,
                title = if (normalizedType == BoardItemType.CLIPPING) trimmedTitle else "",
                content = content,
                designIndex = if (normalizedType == BoardItemType.CLIPPING) {
                    designIndex.coerceIn(0, MAX_CLIPPING_DESIGN_INDEX)
                } else {
                    designIndex.coerceIn(0, 4)
                },
                x = x,
                y = y,
                width = if (normalizedType == BoardItemType.STICKY_NOTE) 220f else 216f,
                height = if (normalizedType == BoardItemType.STICKY_NOTE) 210f else 212f,
                zIndex = zIndex,
                createdAt = now,
                updatedAt = now
            )
            dao.insertItem(item)
            dao.touchBoard(boardId, now)
            item
        }.mapFailureToArabic("تعذر حفظ الملاحظة")
    }

    suspend fun updateNoteItem(
        item: BoardItemEntity,
        title: String,
        content: String,
        type: BoardItemType,
        designIndex: Int
    ): Result<BoardItemEntity> {
        return runCatching {
            val trimmedTitle = title.trim()
            val trimmedContent = content.trim()
            val normalizedType = if (type == BoardItemType.CLIPPING) BoardItemType.CLIPPING else BoardItemType.STICKY_NOTE
            if (normalizedType == BoardItemType.CLIPPING) {
                require(trimmedTitle.isNotEmpty()) { "يرجى إدخال عنوان للقصاصة" }
            } else {
                require(trimmedContent.isNotEmpty() || trimmedTitle.isNotEmpty()) { "يرجى كتابة نص الملاحظة" }
            }
            val now = System.currentTimeMillis()
            val updated = item.copy(
                title = if (normalizedType == BoardItemType.CLIPPING) trimmedTitle else "",
                content = content,
                type = normalizedType.name,
                designIndex = if (normalizedType == BoardItemType.CLIPPING) {
                    designIndex.coerceIn(0, MAX_CLIPPING_DESIGN_INDEX)
                } else {
                    designIndex.coerceIn(0, 4)
                },
                updatedAt = now
            )
            dao.updateItem(updated)
            dao.touchBoard(item.boardId, now)
            updated
        }.mapFailureToArabic("تعذر تحديث الملاحظة")
    }

    suspend fun addImageItem(
        boardId: String,
        uri: Uri,
        title: String,
        x: Float,
        y: Float,
        zIndex: Int
    ): Result<BoardItemEntity> {
        return runCatching {
            val saved = mediaStorage.saveImageFromUri(boardId, uri, prefix = "img").getOrThrow()
            val (cardWidth, cardHeight) = computeAspectPreservingCardSize(
                mediaWidth = saved.width,
                mediaHeight = saved.height,
                targetWidth = 236f,
                maxHeight = 360f,
                minHeight = 96f,
                maxWidth = 340f
            )
            val now = System.currentTimeMillis()
            val item = BoardItemEntity(
                id = UUID.randomUUID().toString(),
                boardId = boardId,
                type = BoardItemType.IMAGE.name,
                title = title.trim().ifEmpty { "صورة مضافة" },
                mediaPath = saved.path,
                x = x,
                y = y,
                width = cardWidth,
                height = cardHeight,
                zIndex = zIndex,
                createdAt = now,
                updatedAt = now
            )
            dao.insertItem(item)
            dao.touchBoard(boardId, now)
            item
        }.mapFailureToArabic("تعذر حفظ الصورة في السبورة")
    }

    suspend fun addAudioItem(
        boardId: String,
        audioFilePath: String,
        durationMs: Long,
        title: String,
        x: Float,
        y: Float,
        zIndex: Int
    ): Result<BoardItemEntity> {
        return runCatching {
            val trimmedTitle = title.trim()
            require(trimmedTitle.isNotEmpty()) { "يرجى إدخال عنوان للتسجيل الصوتي" }
            val now = System.currentTimeMillis()
            val item = BoardItemEntity(
                id = UUID.randomUUID().toString(),
                boardId = boardId,
                type = BoardItemType.AUDIO.name,
                title = trimmedTitle,
                mediaPath = audioFilePath,
                audioDurationMs = durationMs.coerceIn(0L, 30_000L),
                x = x,
                y = y,
                width = 232f,
                height = 78f,
                zIndex = zIndex,
                createdAt = now,
                updatedAt = now
            )
            dao.insertItem(item)
            dao.touchBoard(boardId, now)
            item
        }.mapFailureToArabic("تعذر حفظ التسجيل الصوتي")
    }

    suspend fun addUploadedAudioItem(
        boardId: String,
        audioFilePath: String,
        durationMs: Long,
        title: String,
        x: Float,
        y: Float,
        zIndex: Int
    ): Result<BoardItemEntity> {
        return runCatching {
            val trimmedTitle = title.trim()
            require(trimmedTitle.isNotEmpty()) { "يرجى إدخال عنوان للمقطع الصوتي" }
            val now = System.currentTimeMillis()
            val item = BoardItemEntity(
                id = UUID.randomUUID().toString(),
                boardId = boardId,
                type = BoardItemType.UPLOADED_AUDIO.name,
                title = trimmedTitle,
                mediaPath = audioFilePath,
                audioDurationMs = durationMs.coerceAtLeast(0L),
                x = x,
                y = y,
                width = 248f,
                height = 96f,
                zIndex = zIndex,
                createdAt = now,
                updatedAt = now
            )
            dao.insertItem(item)
            dao.touchBoard(boardId, now)
            item
        }.mapFailureToArabic("تعذر حفظ المقطع الصوتي")
    }

    suspend fun addVideoItem(
        boardId: String,
        uri: Uri,
        x: Float,
        y: Float,
        zIndex: Int
    ): Result<BoardItemEntity> {
        return runCatching {
            val saved = mediaStorage.saveVideoFromUri(boardId, uri).getOrThrow()
            val (cardWidth, cardHeight) = computeAspectPreservingCardSize(
                mediaWidth = saved.width,
                mediaHeight = saved.height,
                targetWidth = 246f,
                maxHeight = 380f,
                minHeight = 96f,
                maxWidth = 360f
            )
            val now = System.currentTimeMillis()
            val item = BoardItemEntity(
                id = UUID.randomUUID().toString(),
                boardId = boardId,
                type = BoardItemType.VIDEO.name,
                title = "",
                mediaPath = saved.path,
                audioDurationMs = saved.durationMs,
                x = x,
                y = y,
                width = cardWidth,
                height = cardHeight,
                zIndex = zIndex,
                createdAt = now,
                updatedAt = now
            )
            dao.insertItem(item)
            dao.touchBoard(boardId, now)
            item
        }.mapFailureToArabic("تعذر إضافة الفيديو")
    }

    suspend fun updateItemTitle(item: BoardItemEntity, newTitle: String): Result<BoardItemEntity> {
        return runCatching {
            val trimmed = newTitle.trim()
            require(trimmed.isNotEmpty()) { "يرجى إدخال عنوان" }
            val now = System.currentTimeMillis()
            val updated = item.copy(title = trimmed, updatedAt = now)
            dao.updateItem(updated)
            dao.touchBoard(item.boardId, now)
            updated
        }.mapFailureToArabic("تعذر تعديل العنوان")
    }

    suspend fun updateItemPosition(
        boardId: String,
        itemId: String,
        x: Float,
        y: Float,
        zIndex: Int
    ): Result<Unit> {
        return runCatching {
            val now = System.currentTimeMillis()
            dao.updateItemPosition(itemId, x, y, zIndex, now)
            dao.touchBoard(boardId, now)
        }.mapFailureToArabic("تعذر حفظ موضع العنصر")
    }

    suspend fun duplicateItem(
        item: BoardItemEntity,
        nextZIndex: Int
    ): Result<BoardItemEntity> = withContext(Dispatchers.IO) {
        runCatching {
            mediaStorage.ensureStorageAvailable(128 * 1024L)
            var newMediaPath: String? = null
            if (!item.mediaPath.isNullOrBlank()) {
                val src = File(item.mediaPath)
                require(src.isFile && src.length() > 0L) { "تعذر اللصق: ملف العنصر الأصلي لم يعد موجوداً" }
                run {
                    val ext = src.extension.ifBlank { "dat" }
                    val subDir = when (item.itemType) {
                        BoardItemType.AUDIO, BoardItemType.UPLOADED_AUDIO -> "audio"
                        BoardItemType.VIDEO -> "video"
                        else -> "images"
                    }
                    val dir = File(mediaStorage.boardDir(item.boardId), subDir).apply { mkdirs() }
                    val dst = File(dir, "dup_${UUID.randomUUID()}.$ext")
                    copyFileBuffered(src, dst)
                    if (item.itemType == BoardItemType.VIDEO) {
                        val srcThumb = File(MediaStorageManager.thumbnailPathForVideo(src.absolutePath))
                        if (srcThumb.exists()) {
                            copyFileBuffered(
                                srcThumb,
                                File(MediaStorageManager.thumbnailPathForVideo(dst.absolutePath))
                            )
                        }
                    }
                    newMediaPath = dst.absolutePath
                }
            }
            val now = System.currentTimeMillis()
            val copy = item.copy(
                id = UUID.randomUUID().toString(),
                title = if (item.title.isNotBlank()) "${item.title} (نسخة)" else "",
                mediaPath = newMediaPath,
                x = item.x + 36f,
                y = item.y + 36f,
                zIndex = nextZIndex,
                createdAt = now,
                updatedAt = now
            )
            dao.insertItem(copy)
            dao.touchBoard(item.boardId, now)
            copy
        }.mapFailureToArabic("تعذر تكرار العنصر")
    }

    private fun copyFileBuffered(src: File, dst: File) {
        val buf = ByteArray(DUPLICATE_COPY_BUFFER_BYTES)
        try {
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                    }
                }
            }
        } catch (e: Exception) {
            runCatching { dst.delete() }
            throw e
        }
    }

    private companion object {
        const val DUPLICATE_COPY_BUFFER_BYTES = 256 * 1024
    }

    suspend fun deleteItem(item: BoardItemEntity, deleteMediaFile: Boolean = false): Result<Unit> {
        return runCatching {
            dao.deleteItemAndLinks(item.id, item.boardId, System.currentTimeMillis())
            if (deleteMediaFile) {
                mediaStorage.deleteFileIfOwned(item.mediaPath)
            }
        }.mapFailureToArabic("تعذر حذف العنصر")
    }

    suspend fun restoreBoardSnapshot(
        boardId: String,
        items: List<BoardItemEntity>,
        links: List<BoardLinkEntity>
    ): Result<Unit> {
        return runCatching {
            dao.restoreBoardSnapshot(boardId, items, links, System.currentTimeMillis())
        }.mapFailureToArabic("تعذر التراجع أو الإعادة")
    }

    suspend fun createLink(
        boardId: String,
        fromItemId: String,
        toItemId: String
    ): Result<BoardLinkEntity> {
        return runCatching {
            require(fromItemId != toItemId) { "لا يمكن ربط العنصر بنفسه" }
            val fromItem = dao.getItemById(fromItemId)
            val toItem = dao.getItemById(toItemId)
            require(fromItem?.boardId == boardId && toItem?.boardId == boardId) {
                "أحد العنصرين لم يعد موجوداً"
            }
            val existingBetween = dao.getLinksBetween(boardId, fromItemId, toItemId)

            val fittedFrom = fitItemBoundsToAspect(fromItem, MediaStorageManager.resolveItemNaturalAspect(fromItem))
            val fittedTo = fitItemBoundsToAspect(toItem, MediaStorageManager.resolveItemNaturalAspect(toItem))
            val (aNorm, bNorm) = computeDistinctPinAnchors(fittedFrom, fittedTo, existingBetween)
            val fAx = aNorm.first
            val fAy = aNorm.second
            val tAx = bNorm.first
            val tAy = bNorm.second

            val style = Random.nextInt(10)
            val colorPool = if (style == 3 || style == 9) ExtraPlainThreadColors else ThreadColorOptions
            val color = colorPool[Random.nextInt(colorPool.size)]
            val baseCurve = (Random.nextFloat() * 72f) - 24f
            val fanSpread = if (existingBetween.isEmpty()) 0f
            else ((existingBetween.size + 1) / 2) * 34f * if (existingBetween.size % 2 == 1) -1f else 1f
            val curve = (baseCurve + fanSpread).coerceIn(-120f, 140f)

            val link = BoardLinkEntity(
                id = UUID.randomUUID().toString(),
                boardId = boardId,
                fromItemId = fromItemId,
                toItemId = toItemId,
                colorHex = color,
                curveOffset = curve,
                styleIndex = style,
                fromAnchorX = fAx,
                fromAnchorY = fAy,
                toAnchorX = tAx,
                toAnchorY = tAy
            )
            dao.insertLink(link)
            dao.touchBoard(boardId, System.currentTimeMillis())
            link
        }.mapFailureToArabic("تعذر إنشاء الرابط")
    }

    suspend fun randomizeLinkStyle(boardId: String, linkId: String): Result<BoardLinkEntity> {
        return runCatching {
            val existing = dao.getLinkById(linkId)
                ?: throw IllegalStateException("تعذر العثور على هذا الرابط")
            val candidates = (0 until 10).filter { it != existing.styleIndex % 10 }
            val newStyle = candidates[Random.nextInt(candidates.size)]
            val rawPool = if (newStyle == 3 || newStyle == 9) ExtraPlainThreadColors else ThreadColorOptions
            val colorCandidates = rawPool.filter { it != existing.colorHex }.ifEmpty { rawPool }
            val newColor = colorCandidates[Random.nextInt(colorCandidates.size)]
            val newCurve = (Random.nextFloat() * 96f) - 34f
            dao.updateLinkStyle(linkId, newColor, newCurve, newStyle)
            dao.touchBoard(boardId, System.currentTimeMillis())
            existing.copy(colorHex = newColor, curveOffset = newCurve, styleIndex = newStyle)
        }.mapFailureToArabic("تعذر تغيير نمط الخيط")
    }

    suspend fun deleteLink(boardId: String, linkId: String): Result<Unit> {
        return runCatching {
            dao.deleteLink(linkId)
            dao.touchBoard(boardId, System.currentTimeMillis())
        }.mapFailureToArabic("تعذر حذف الرابط")
    }

    suspend fun getBoardForExport(boardId: String): Triple<BoardEntity, List<BoardItemEntity>, List<BoardLinkEntity>>? {
        val board = dao.getBoardById(boardId) ?: return null
        val items = dao.getBoardItems(boardId)
        val links = dao.getBoardLinks(boardId)
        return Triple(board, items, links)
    }

    suspend fun commitImportedBoard(
        board: BoardEntity,
        items: List<BoardItemEntity>,
        links: List<BoardLinkEntity>
    ): Result<Unit> {
        return runCatching {
            dao.importBoardTransaction(board, items, links)
        }.mapFailureToArabic("تعذر حفظ السبورة المستوردة")
    }

    /**
     * Tightens stored IMAGE and VIDEO bounding boxes to their exact natural aspect ratio so
     * pushpins, occlusion checks, and selection borders attach directly onto visible media edges.
     */
    suspend fun normalizeMediaItemBounds(boardId: String) {
        val items = runCatching { dao.getBoardItems(boardId) }.getOrNull() ?: return
        val updates = ArrayList<BoardItemEntity>()
        for (item in items) {
            if (item.itemType != BoardItemType.IMAGE && item.itemType != BoardItemType.VIDEO) continue
            val aspect = MediaStorageManager.resolveItemNaturalAspect(item) ?: continue
            val fitted = fitItemBoundsToAspect(item, aspect)
            if (fitted !== item) {
                updates.add(fitted)
            }
        }
        if (updates.isNotEmpty()) {
            runCatching { dao.batchUpdateItemGeometries(updates) }
        }
    }

    private fun <T> Result<T>.mapFailureToArabic(fallback: String): Result<T> {
        return recoverCatching { throwable ->
            val msg = when (throwable) {
                is IllegalArgumentException -> throwable.message ?: fallback
                is IOException -> throwable.message ?: fallback
                is SQLiteException -> "تعذر الكتابة في قاعدة البيانات المحلية (تحقق من المساحة المتاحة)"
                else -> throwable.message?.takeIf { it.isNotBlank() } ?: fallback
            }
            throw IllegalStateException(msg, throwable)
        }
    }
}

/**
 * Computes card dimensions that preserve the exact aspect ratio of [mediaWidth] x [mediaHeight]
 * while keeping the card within comfortable whiteboard bounds (never clamping only one axis).
 */
internal fun computeAspectPreservingCardSize(
    mediaWidth: Int,
    mediaHeight: Int,
    targetWidth: Float,
    maxHeight: Float,
    minHeight: Float,
    maxWidth: Float = 360f
): Pair<Float, Float> {
    if (mediaWidth <= 0 || mediaHeight <= 0) {
        return targetWidth to (targetWidth * 0.75f).coerceIn(minHeight, maxHeight)
    }
    val aspect = mediaHeight.toFloat() / mediaWidth.toFloat()
    var w = targetWidth
    var h = w * aspect
    if (h > maxHeight) {
        val factor = maxHeight / h
        w *= factor
        h = maxHeight
    } else if (h < minHeight) {
        val factor = minHeight / h
        w *= factor
        h = minHeight
    }
    if (w > maxWidth) {
        val factor = maxWidth / w
        w = maxWidth
        h *= factor
    }
    return w.coerceAtLeast(80f) to h.coerceAtLeast(60f)
}

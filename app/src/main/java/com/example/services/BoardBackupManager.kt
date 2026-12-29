package com.example.services

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import com.example.data.BoardEntity
import com.example.data.BoardItemEntity
import com.example.data.BoardLinkEntity
import com.example.data.BoardRepository
import com.example.ui.theme.MAX_CLIPPING_DESIGN_INDEX
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted, streaming board backup manager (.gwb package).
 *
 * Current format (GWB2 — single-pass constant ~2 MB RAM for arbitrarily large boards/videos):
 * [4 bytes Magic "GWB2"] [16 bytes PBKDF2 Salt] [12 bytes Base Nonce]
 * Followed by independently authenticated AES-256-GCM frames:
 * [1 byte isLast] [4 bytes BE ciphertextLen] [AES-256-GCM(chunk, nonce^idx, aad=magic+idx+isLast)]
 *
 * Also remains fully backward-compatible with legacy GWB1 single-shot archives:
 * [4 bytes Magic "GWB1"] [16 bytes PBKDF2 Salt] [12 bytes GCM IV] [AES-256-GCM Ciphertext]
 *
 * Inside the decrypted ZIP:
 * - manifest.json (stream-written / stream-parsed board metadata, items, links, schema version)
 * - media/<uniqueEntryName> (cover image, item images, item audio recordings, item videos)
 */
class BoardBackupManager(
    private val context: Context,
    private val repository: BoardRepository
) {
    companion object {
        private val MAGIC_V1 = byteArrayOf('G'.code.toByte(), 'W'.code.toByte(), 'B'.code.toByte(), '1'.code.toByte())
        private val MAGIC_V2 = byteArrayOf('G'.code.toByte(), 'W'.code.toByte(), 'B'.code.toByte(), '2'.code.toByte())
        private const val SALT_LEN = 16
        private const val IV_LEN = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = 16
        private const val PBKDF2_ITERATIONS = 120_000
        private const val KEY_BITS = 256
        private const val SCHEMA_VERSION = 1
        private const val STREAM_BUFFER_BYTES = 128 * 1024
        internal const val CHUNK_SIZE_BYTES = 1024 * 1024 // 1 MB constant-memory streaming chunks
        private const val MAX_MANIFEST_BYTES = 64L * 1024L * 1024L // 64 MB safety guard
        private const val MIN_IO_HEADROOM_BYTES = 16L * 1024L * 1024L
        private const val MAX_BACKUP_ENTRIES = 50_000
    }

    suspend fun exportBoardToUri(
        boardId: String,
        password: String,
        destUri: Uri
    ): Result<String> = withContext(Dispatchers.IO) {
        var wroteToDest = false
        var missingMedia = 0
        fun discardPartial() {
            if (wroteToDest) runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, destUri)
            }
        }
        try {
            if (password.length < 4) {
                return@withContext Result.failure(
                    IllegalArgumentException("يرجى إدخال كلمة مرور للنسخة الاحتياطية لا تقل عن 4 أحرف")
                )
            }
            val data = repository.getBoardForExport(boardId)
                ?: return@withContext Result.failure(IllegalStateException("تعذر العثور على السبورة"))
            val (board, items, links) = data

            // 1. Collect readable media files with strictly unique ZIP entry names
            val mediaFilesToPack = ArrayList<Pair<String, File>>(items.size + 1)
            val usedEntryNames = HashSet<String>(items.size + 1)
            fun registerMedia(prefix: String, rawPath: String?): String? {
                if (rawPath.isNullOrBlank()) return null
                val f = File(rawPath)
                if (!f.isFile || !f.canRead() || f.length() <= 0L) {
                    missingMedia++
                    return null
                }
                val sanitizedName = sanitizeEntryFileName(f.name)
                var candidate = "media/${prefix}_$sanitizedName"
                var suffix = 1
                while (!usedEntryNames.add(candidate)) {
                    candidate = "media/${prefix}_${suffix}_$sanitizedName"
                    suffix++
                }
                mediaFilesToPack += candidate to f
                return candidate
            }

            val coverRel = registerMedia("cover", board.coverImagePath)
            val itemMediaRels = Array<String?>(items.size) { idx ->
                val item = items[idx]
                registerMedia(item.id, item.mediaPath)
            }

            // 2. Derive AES-256 key and stream ZIP directly through chunked AES-256-GCM to SAF Uri
            val random = SecureRandom()
            val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
            val baseNonce = ByteArray(IV_LEN).also { random.nextBytes(it) }
            val secretKey = deriveAesKey(password, salt)

            val rawOut = runCatching { context.contentResolver.openOutputStream(destUri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(destUri)
                ?: return@withContext Result.failure(IOException("تعذر فتح مسار الحفظ المختار"))
            wroteToDest = true

            rawOut.use { stream ->
                val bufferedOut = BufferedOutputStream(stream, STREAM_BUFFER_BYTES)
                bufferedOut.write(MAGIC_V2)
                bufferedOut.write(salt)
                bufferedOut.write(baseNonce)

                val encryptingOut = ChunkedGcmOutputStream(
                    out = bufferedOut,
                    secretKey = secretKey,
                    baseNonce = baseNonce,
                    chunkSize = CHUNK_SIZE_BYTES
                )
                val copyBuf = ByteArray(STREAM_BUFFER_BYTES)
                ZipOutputStream(encryptingOut).use { zos ->
                    // Stream manifest.json directly via JsonWriter (near-zero peak RAM even for thousands of items)
                    zos.setLevel(Deflater.DEFAULT_COMPRESSION)
                    zos.putNextEntry(ZipEntry("manifest.json"))
                    val writer = JsonWriter(BufferedWriter(OutputStreamWriter(zos, Charsets.UTF_8), 32 * 1024))
                    writeManifestStreaming(
                        writer = writer,
                        board = board,
                        coverRel = coverRel,
                        items = items,
                        itemMediaRels = itemMediaRels,
                        links = links
                    )
                    writer.flush()
                    zos.closeEntry()

                    // Media files (video/audio/images) are already compressed — store directly for speed & low CPU
                    zos.setLevel(Deflater.NO_COMPRESSION)
                    for ((relPath, file) in mediaFilesToPack) {
                        zos.putNextEntry(ZipEntry(relPath))
                        FileInputStream(file).use { fis ->
                            while (true) {
                                val read = fis.read(copyBuf)
                                if (read <= 0) break
                                zos.write(copyBuf, 0, read)
                            }
                        }
                        zos.closeEntry()
                    }
                    zos.finish()
                }
                encryptingOut.finish()
                bufferedOut.flush()
            }

            Result.success(
                if (missingMedia == 0) board.title
                else "${board.title} (تنبيه: تعذر تضمين $missingMedia من ملفات الوسائط)"
            )
        } catch (e: CancellationException) {
            discardPartial()
            throw e
        } catch (_: OutOfMemoryError) {
            discardPartial()
            Result.failure(IOException("الذاكرة المتاحة غير كافية لإنشاء النسخة الاحتياطية"))
        } catch (e: Exception) {
            discardPartial()
            Result.failure(IOException("فشل إنشاء النسخة الاحتياطية المشفرة: ${e.message ?: ""}", e))
        }
    }

    suspend fun importBoardFromUri(
        sourceUri: Uri,
        password: String
    ): Result<BoardEntity> = withContext(Dispatchers.IO) {
        val stagingDir = File(context.cacheDir, "import_stage_${UUID.randomUUID()}")
        var createdBoardId: String? = null
        try {
            if (password.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("يرجى إدخال كلمة مرور النسخة الاحتياطية"))
            }

            val reportedSize = repository.mediaStorage.queryContentSize(sourceUri)
            if (reportedSize != null && reportedSize > 0L) {
                val required = reportedSize.coerceAtMost(Long.MAX_VALUE / 2) + MIN_IO_HEADROOM_BYTES
                repository.mediaStorage.ensureStorageAvailable(required)
            } else {
                repository.mediaStorage.ensureStorageAvailable(MIN_IO_HEADROOM_BYTES)
            }

            stagingDir.mkdirs()
            val stagedFiles = HashMap<String, File>()
            val manifestFile = File(stagingDir, "manifest.json")
            var manifestFound = false
            val copyBuf = ByteArray(STREAM_BUFFER_BYTES)

            val rawIn = context.contentResolver.openInputStream(sourceUri)
                ?: return@withContext Result.failure(IOException("تعذر قراءة ملف النسخة الاحتياطية"))

            rawIn.use { stream ->
                val bufferedIn = BufferedInputStream(stream, STREAM_BUFFER_BYTES)
                val magic = ByteArray(4)
                val magicRead = readFullyOrLess(bufferedIn, magic, 0, magic.size)
                if (magicRead < magic.size) {
                    return@withContext Result.failure(IOException("الملف المختار تالف أو غير مكتمل"))
                }

                val isV2 = magic.contentEquals(MAGIC_V2)
                val isV1 = magic.contentEquals(MAGIC_V1)
                if (!isV2 && !isV1) {
                    return@withContext Result.failure(
                        IOException("صيغة الملف غير مدعومة، يرجى اختيار ملف نسخة احتياطية خاص بالتطبيق")
                    )
                }

                val salt = ByteArray(SALT_LEN)
                val iv = ByteArray(IV_LEN)
                if (readFullyOrLess(bufferedIn, salt, 0, SALT_LEN) < SALT_LEN ||
                    readFullyOrLess(bufferedIn, iv, 0, IV_LEN) < IV_LEN
                ) {
                    return@withContext Result.failure(IOException("الملف المختار تالف أو غير مكتمل"))
                }

                val secretKey = deriveAesKey(password, salt)
                try {
                    if (isV2) {
                        // Single-pass GWB2 streaming decrypt + unzip (cuts peak disk usage & copy time in half)
                        val gwb2In = Gwb2DecryptingInputStream(
                            input = bufferedIn,
                            secretKey = secretKey,
                            baseNonce = iv
                        )
                        ZipInputStream(BufferedInputStream(gwb2In, STREAM_BUFFER_BYTES)).use { zis ->
                            manifestFound = unpackZipEntriesStreaming(
                                zis = zis,
                                stagingDir = stagingDir,
                                manifestFile = manifestFile,
                                stagedFiles = stagedFiles,
                                copyBuf = copyBuf
                            )
                        }
                        // Ensure every frame (including isLast=true) is authenticated & no trailing bytes exist
                        gwb2In.verifyCompletedAndAuthenticated()
                    } else {
                        // Legacy GWB1: authenticate full ciphertext to temp ZIP before parsing entries
                        val decryptedZipFile = File(stagingDir, "decrypted.zip")
                        try {
                            BufferedOutputStream(FileOutputStream(decryptedZipFile), STREAM_BUFFER_BYTES).use { zipOut ->
                                decryptLegacyGwb1Streaming(
                                    input = bufferedIn,
                                    output = zipOut,
                                    secretKey = secretKey,
                                    iv = iv
                                )
                                zipOut.flush()
                            }
                            ZipInputStream(
                                BufferedInputStream(FileInputStream(decryptedZipFile), STREAM_BUFFER_BYTES)
                            ).use { zis ->
                                manifestFound = unpackZipEntriesStreaming(
                                    zis = zis,
                                    stagingDir = stagingDir,
                                    manifestFile = manifestFile,
                                    stagedFiles = stagedFiles,
                                    copyBuf = copyBuf
                                )
                            }
                        } finally {
                            decryptedZipFile.delete()
                        }
                    }
                } catch (_: AEADBadTagException) {
                    return@withContext Result.failure(
                        IOException("كلمة المرور غير صحيحة أو أن الملف تالف")
                    )
                }
            }

            if (!manifestFound || !manifestFile.isFile) {
                return@withContext Result.failure(IOException("النسخة الاحتياطية تفتقر إلى بيانات السبورة الأساسية"))
            }

            // Stream-parse manifest.json from disk without loading full JSON DOM/String into memory
            val parsed = parseManifestStreaming(manifestFile)
            manifestFile.delete()

            if (parsed.schemaVersion != SCHEMA_VERSION) {
                return@withContext Result.failure(IOException("إصدار النسخة الاحتياطية غير مدعوم"))
            }
            val title = parsed.boardTitle.trim()
            if (title.isEmpty()) {
                return@withContext Result.failure(IOException("بيانات اسم السبورة مفقودة داخل النسخة"))
            }

            val newBoardId = UUID.randomUUID().toString()
            createdBoardId = newBoardId
            val boardMediaDir = repository.mediaStorage.boardDir(newBoardId)
            val imagesDir = File(boardMediaDir, "images").apply { mkdirs() }
            val audioDir = File(boardMediaDir, "audio").apply { mkdirs() }
            val videoDir = File(boardMediaDir, "video")

            val coverRel = parsed.coverMediaRel
            val newCoverPath = if (!coverRel.isNullOrBlank()) {
                val staged = stagedFiles[coverRel]
                    ?: return@withContext Result.failure(IOException("صورة غلاف السبورة مفقودة داخل النسخة"))
                val dst = File(imagesDir, "cover_${UUID.randomUUID()}.jpg")
                moveFileOrStreamCopy(staged, dst, copyBuf)
                dst.absolutePath
            } else null

            val now = System.currentTimeMillis()
            val newBoard = BoardEntity(
                id = newBoardId,
                title = title,
                description = parsed.boardDescription.trim(),
                coverImagePath = newCoverPath,
                createdAt = now,
                updatedAt = now
            )

            val idMapping = HashMap<String, String>(parsed.items.size * 2)
            val newItems = ArrayList<BoardItemEntity>(parsed.items.size)

            for ((i, rec) in parsed.items.withIndex()) {
                val newItemId = UUID.randomUUID().toString()
                idMapping[rec.oldId] = newItemId

                val type = rec.type
                val mediaRel = rec.mediaRel
                val newMediaPath = if (!mediaRel.isNullOrBlank()) {
                    val staged = stagedFiles[mediaRel]
                        ?: return@withContext Result.failure(IOException("أحد ملفات الوسائط مفقود في النسخة"))
                    val isAudio = type == "AUDIO" || type == "UPLOADED_AUDIO"
                    val isVideo = type == "VIDEO"
                    if (isVideo && !videoDir.exists()) videoDir.mkdirs()
                    val ext = staged.extension.ifBlank {
                        when {
                            isVideo -> "mp4"
                            isAudio -> "m4a"
                            else -> "jpg"
                        }
                    }
                    val targetDir = when {
                        isVideo -> videoDir
                        isAudio -> audioDir
                        else -> imagesDir
                    }
                    val dst = File(targetDir, "imp_${UUID.randomUUID()}.$ext")
                    moveFileOrStreamCopy(staged, dst, copyBuf)
                    if (isVideo) {
                        // Never abort an entire heavy-board import if one video's thumbnail extraction fails
                        runCatching { repository.mediaStorage.ensureVideoThumbnail(dst.absolutePath) }
                    }
                    dst.absolutePath
                } else null

                val defaultTitle = if (type == "VIDEO" || type == "STICKY_NOTE") "" else "عنصر مستورد"
                newItems += BoardItemEntity(
                    id = newItemId,
                    boardId = newBoardId,
                    type = type,
                    title = rec.title ?: defaultTitle,
                    content = rec.content,
                    mediaPath = newMediaPath,
                    audioDurationMs = rec.audioDurationMs.coerceAtLeast(0L),
                    designIndex = if (type == "CLIPPING") {
                        rec.designIndex.coerceIn(0, MAX_CLIPPING_DESIGN_INDEX)
                    } else {
                        rec.designIndex.coerceIn(0, 4)
                    },
                    x = finiteOr(rec.x, 0f),
                    y = finiteOr(rec.y, 0f),
                    width = finiteOr(rec.width, 240f).coerceAtLeast(16f),
                    height = finiteOr(rec.height, 200f).coerceAtLeast(16f),
                    zIndex = rec.zIndex ?: i,
                    createdAt = now,
                    updatedAt = now
                )
            }

            val newLinks = ArrayList<BoardLinkEntity>(parsed.links.size)
            for (rec in parsed.links) {
                val fromNew = idMapping[rec.fromOldId] ?: continue
                val toNew = idMapping[rec.toOldId] ?: continue
                newLinks += BoardLinkEntity(
                    id = UUID.randomUUID().toString(),
                    boardId = newBoardId,
                    fromItemId = fromNew,
                    toItemId = toNew,
                    colorHex = rec.colorHex,
                    curveOffset = finiteOr(rec.curveOffset, 0f),
                    styleIndex = rec.styleIndex.coerceIn(0, 9),
                    fromAnchorX = finiteOr(rec.fromAnchorX, -1f),
                    fromAnchorY = finiteOr(rec.fromAnchorY, -1f),
                    toAnchorX = finiteOr(rec.toAnchorX, -1f),
                    toAnchorY = finiteOr(rec.toAnchorY, -1f),
                    createdAt = now
                )
            }

            val commitRes = repository.commitImportedBoard(newBoard, newItems, newLinks)
            if (commitRes.isFailure) {
                repository.mediaStorage.deleteBoardMedia(newBoardId)
                return@withContext Result.failure(
                    commitRes.exceptionOrNull() ?: IOException("تعذر حفظ السبورة المستوردة")
                )
            }

            createdBoardId = null // Committed successfully; do not clean up media
            Result.success(newBoard)
        } catch (_: OutOfMemoryError) {
            createdBoardId?.let { repository.mediaStorage.deleteBoardMedia(it) }
            Result.failure(IOException("الذاكرة المتاحة غير كافية لاستيراد هذا الملف"))
        } catch (e: IOException) {
            createdBoardId?.let { repository.mediaStorage.deleteBoardMedia(it) }
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "ملف النسخة الاحتياطية غير صالح أو تالف"
            Result.failure(IOException(msg, e))
        } catch (e: Exception) {
            createdBoardId?.let { repository.mediaStorage.deleteBoardMedia(it) }
            Result.failure(IOException("ملف النسخة الاحتياطية غير صالح أو تالف: ${e.message ?: ""}", e))
        } finally {
            createdBoardId?.let { repository.mediaStorage.deleteBoardMedia(it) }
            stagingDir.deleteRecursively()
        }
    }

    private fun unpackZipEntriesStreaming(
        zis: ZipInputStream,
        stagingDir: File,
        manifestFile: File,
        stagedFiles: MutableMap<String, File>,
        copyBuf: ByteArray
    ): Boolean {
        var manifestFound = false
        var entryCount = 0
        var entry = zis.nextEntry
        while (entry != null) {
            if (++entryCount > MAX_BACKUP_ENTRIES) {
                throw IOException("النسخة الاحتياطية تحتوي على عدد عناصر غير صالح")
            }
            val name = entry.name
            if (!entry.isDirectory) {
                if (name == "manifest.json") {
                    var total = 0L
                    BufferedOutputStream(FileOutputStream(manifestFile), 32 * 1024).use { out ->
                        while (true) {
                            val read = zis.read(copyBuf)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_MANIFEST_BYTES) {
                                throw IOException("بيانات فهرس السبورة ضخمة جداً أو غير صالحة")
                            }
                            out.write(copyBuf, 0, read)
                        }
                        out.flush()
                    }
                    manifestFound = true
                } else if (name.startsWith("media/") && !name.contains("..")) {
                    val safeName = sanitizeEntryFileName(File(name).name)
                    if (safeName.isNotBlank()) {
                        // Prefix with entryCount so two distinct media entries can never overwrite each other
                        val target = File(stagingDir, "s_${entryCount}_$safeName")
                        BufferedOutputStream(FileOutputStream(target), STREAM_BUFFER_BYTES).use { out ->
                            while (true) {
                                val read = zis.read(copyBuf)
                                if (read <= 0) break
                                out.write(copyBuf, 0, read)
                            }
                            out.flush()
                        }
                        stagedFiles[name] = target
                    }
                }
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
        return manifestFound
    }

    private fun writeManifestStreaming(
        writer: JsonWriter,
        board: BoardEntity,
        coverRel: String?,
        items: List<BoardItemEntity>,
        itemMediaRels: Array<String?>,
        links: List<BoardLinkEntity>
    ) {
        writer.beginObject()
        writer.name("schemaVersion").value(SCHEMA_VERSION.toLong())
        writer.name("exportedAt").value(System.currentTimeMillis())

        writer.name("board")
        writer.beginObject()
        writer.name("title").value(board.title)
        writer.name("description").value(board.description)
        writer.name("coverMedia")
        if (coverRel != null) writer.value(coverRel) else writer.nullValue()
        writer.endObject()

        writer.name("items")
        writer.beginArray()
        for (i in items.indices) {
            val item = items[i]
            val mediaRel = itemMediaRels[i]
            writer.beginObject()
            writer.name("oldId").value(item.id)
            writer.name("type").value(item.type)
            writer.name("title").value(item.title)
            writer.name("content").value(item.content)
            writer.name("mediaRel")
            if (mediaRel != null) writer.value(mediaRel) else writer.nullValue()
            writer.name("audioDurationMs").value(item.audioDurationMs)
            writer.name("designIndex").value(item.designIndex.toLong())
            writer.name("x").value(finiteOr(item.x, 0f).toDouble())
            writer.name("y").value(finiteOr(item.y, 0f).toDouble())
            writer.name("width").value(finiteOr(item.width, 240f).toDouble())
            writer.name("height").value(finiteOr(item.height, 200f).toDouble())
            writer.name("zIndex").value(item.zIndex.toLong())
            writer.endObject()
        }
        writer.endArray()

        writer.name("links")
        writer.beginArray()
        for (link in links) {
            writer.beginObject()
            writer.name("fromOldId").value(link.fromItemId)
            writer.name("toOldId").value(link.toItemId)
            writer.name("colorHex").value(link.colorHex)
            writer.name("curveOffset").value(finiteOr(link.curveOffset, 0f).toDouble())
            writer.name("styleIndex").value(link.styleIndex.toLong())
            writer.name("fromAnchorX").value(finiteOr(link.fromAnchorX, -1f).toDouble())
            writer.name("fromAnchorY").value(finiteOr(link.fromAnchorY, -1f).toDouble())
            writer.name("toAnchorX").value(finiteOr(link.toAnchorX, -1f).toDouble())
            writer.name("toAnchorY").value(finiteOr(link.toAnchorY, -1f).toDouble())
            writer.endObject()
        }
        writer.endArray()

        writer.endObject()
    }

    private fun parseManifestStreaming(manifestFile: File): ParsedManifest {
        var schemaVersion = -1
        var boardTitle = ""
        var boardDescription = ""
        var coverMediaRel: String? = null
        val items = ArrayList<ParsedItem>()
        val links = ArrayList<ParsedLink>()

        JsonReader(BufferedReader(InputStreamReader(FileInputStream(manifestFile), Charsets.UTF_8), 32 * 1024)).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "schemaVersion" -> schemaVersion = reader.nextInt()
                    "board" -> {
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "title" -> boardTitle = nextNullableString(reader).orEmpty()
                                "description" -> boardDescription = nextNullableString(reader).orEmpty()
                                "coverMedia" -> coverMediaRel = nextNullableString(reader)
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                    }
                    "items" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            var oldId: String? = null
                            var type: String? = null
                            var title: String? = null
                            var content = ""
                            var mediaRel: String? = null
                            var audioDurationMs = 0L
                            var designIndex = 0
                            var x = 0f
                            var y = 0f
                            var width = 240f
                            var height = 200f
                            var zIndex: Int? = null
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "oldId" -> oldId = nextNullableString(reader)
                                    "type" -> type = nextNullableString(reader)
                                    "title" -> title = nextNullableString(reader)
                                    "content" -> content = nextNullableString(reader).orEmpty()
                                    "mediaRel" -> mediaRel = nextNullableString(reader)
                                    "audioDurationMs" -> audioDurationMs = reader.nextLong()
                                    "designIndex" -> designIndex = reader.nextInt()
                                    "x" -> x = reader.nextDouble().toFloat()
                                    "y" -> y = reader.nextDouble().toFloat()
                                    "width" -> width = reader.nextDouble().toFloat()
                                    "height" -> height = reader.nextDouble().toFloat()
                                    "zIndex" -> zIndex = reader.nextInt()
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                            if (oldId != null && type != null) {
                                items += ParsedItem(
                                    oldId = oldId,
                                    type = type,
                                    title = title,
                                    content = content,
                                    mediaRel = mediaRel,
                                    audioDurationMs = audioDurationMs,
                                    designIndex = designIndex,
                                    x = x,
                                    y = y,
                                    width = width,
                                    height = height,
                                    zIndex = zIndex
                                )
                            } else {
                                throw IOException("بيانات عنصر غير مكتملة داخل النسخة الاحتياطية")
                            }
                        }
                        reader.endArray()
                    }
                    "links" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            var fromOldId: String? = null
                            var toOldId: String? = null
                            var colorHex = 0xFFE53935L
                            var curveOffset = 0f
                            var styleIndex = 0
                            var fromAnchorX = -1f
                            var fromAnchorY = -1f
                            var toAnchorX = -1f
                            var toAnchorY = -1f
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "fromOldId" -> fromOldId = nextNullableString(reader)
                                    "toOldId" -> toOldId = nextNullableString(reader)
                                    "colorHex" -> colorHex = reader.nextLong()
                                    "curveOffset" -> curveOffset = reader.nextDouble().toFloat()
                                    "styleIndex" -> styleIndex = reader.nextInt()
                                    "fromAnchorX" -> fromAnchorX = reader.nextDouble().toFloat()
                                    "fromAnchorY" -> fromAnchorY = reader.nextDouble().toFloat()
                                    "toAnchorX" -> toAnchorX = reader.nextDouble().toFloat()
                                    "toAnchorY" -> toAnchorY = reader.nextDouble().toFloat()
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                            if (fromOldId != null && toOldId != null) {
                                links += ParsedLink(
                                    fromOldId = fromOldId,
                                    toOldId = toOldId,
                                    colorHex = colorHex,
                                    curveOffset = curveOffset,
                                    styleIndex = styleIndex,
                                    fromAnchorX = fromAnchorX,
                                    fromAnchorY = fromAnchorY,
                                    toAnchorX = toAnchorX,
                                    toAnchorY = toAnchorY
                                )
                            }
                        }
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }

        return ParsedManifest(
            schemaVersion = schemaVersion,
            boardTitle = boardTitle,
            boardDescription = boardDescription,
            coverMediaRel = coverMediaRel,
            items = items,
            links = links
        )
    }

    private fun nextNullableString(reader: JsonReader): String? {
        return if (reader.peek() == JsonToken.NULL) {
            reader.nextNull()
            null
        } else {
            reader.nextString()
        }
    }

    private fun decryptLegacyGwb1Streaming(
        input: InputStream,
        output: OutputStream,
        secretKey: SecretKeySpec,
        iv: ByteArray
    ) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))

        val inBuf = ByteArray(STREAM_BUFFER_BYTES)
        var totalRead = 0L
        while (true) {
            val read = input.read(inBuf)
            if (read <= 0) break
            totalRead += read
            val outChunk = cipher.update(inBuf, 0, read)
            if (outChunk != null && outChunk.isNotEmpty()) {
                output.write(outChunk)
            }
        }
        if (totalRead <= GCM_TAG_BYTES) {
            throw IOException("الملف المختار تالف أو غير مكتمل")
        }
        val finalChunk = cipher.doFinal()
        if (finalChunk != null && finalChunk.isNotEmpty()) {
            output.write(finalChunk)
        }
    }

    private fun readFullyOrLess(input: InputStream, buffer: ByteArray, offset: Int, length: Int): Int {
        var total = 0
        while (total < length) {
            val read = input.read(buffer, offset + total, length - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun moveFileOrStreamCopy(src: File, dst: File, copyBuf: ByteArray) {
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return
        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { output ->
                while (true) {
                    val read = input.read(copyBuf)
                    if (read <= 0) break
                    output.write(copyBuf, 0, read)
                }
                output.fd.sync()
            }
        }
        src.delete()
    }

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            val secret = factory.generateSecret(spec)
            SecretKeySpec(secret.encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun sanitizeEntryFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (cleaned.length > 96) {
            val ext = File(cleaned).extension.take(10)
            val base = cleaned.take(96 - if (ext.isNotEmpty()) ext.length + 1 else 0)
            if (ext.isNotEmpty()) "$base.$ext" else base
        } else {
            cleaned
        }
    }

    private fun finiteOr(value: Float, fallback: Float): Float = if (value.isFinite()) value else fallback

    private data class ParsedManifest(
        val schemaVersion: Int,
        val boardTitle: String,
        val boardDescription: String,
        val coverMediaRel: String?,
        val items: List<ParsedItem>,
        val links: List<ParsedLink>
    )

    private data class ParsedItem(
        val oldId: String,
        val type: String,
        val title: String?,
        val content: String,
        val mediaRel: String?,
        val audioDurationMs: Long,
        val designIndex: Int,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val zIndex: Int?
    )

    private data class ParsedLink(
        val fromOldId: String,
        val toOldId: String,
        val colorHex: Long,
        val curveOffset: Float,
        val styleIndex: Int,
        val fromAnchorX: Float,
        val fromAnchorY: Float,
        val toAnchorX: Float,
        val toAnchorY: Float
    )

    /**
     * Streams authenticated GWB2 AES-256-GCM frames directly into [ZipInputStream] with
     * pre-allocated reusable buffers (eliminating per-MB heap allocations & temp zip files).
     */
    private class Gwb2DecryptingInputStream(
        input: InputStream,
        private val secretKey: SecretKeySpec,
        private val baseNonce: ByteArray
    ) : InputStream() {
        private val dataIn = DataInputStream(input)
        private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        private val maxFrameBytes = CHUNK_SIZE_BYTES + GCM_TAG_BYTES
        private val cipherBuf = ByteArray(maxFrameBytes)
        private val plainBuf = ByteArray(CHUNK_SIZE_BYTES)
        private var plainPos = 0
        private var plainLen = 0
        private var chunkIndex = 0L
        private var seenLast = false

        override fun read(): Int {
            while (plainPos >= plainLen) {
                if (seenLast) return -1
                if (!readNextChunk()) return -1
            }
            return plainBuf[plainPos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len <= 0) return 0
            while (plainPos >= plainLen) {
                if (seenLast) return -1
                if (!readNextChunk()) return -1
            }
            val avail = minOf(len, plainLen - plainPos)
            System.arraycopy(plainBuf, plainPos, b, off, avail)
            plainPos += avail
            return avail
        }

        fun verifyCompletedAndAuthenticated() {
            while (!seenLast) {
                if (!readNextChunk()) {
                    throw IOException("الملف المختار تالف أو غير مكتمل")
                }
            }
        }

        private fun readNextChunk(): Boolean {
            val isLastByte = try {
                dataIn.readUnsignedByte()
            } catch (_: EOFException) {
                throw IOException("الملف المختار تالف أو غير مكتمل")
            }
            if (isLastByte != 0 && isLastByte != 1) {
                throw IOException("ملف النسخة الاحتياطية تالف أو غير صالح")
            }
            val isLast = isLastByte == 1

            val frameLen = try {
                dataIn.readInt()
            } catch (_: EOFException) {
                throw IOException("الملف المختار تالف أو غير مكتمل")
            }
            if (frameLen < GCM_TAG_BYTES || frameLen > maxFrameBytes) {
                throw IOException("ملف النسخة الاحتياطية تالف أو غير صالح")
            }

            try {
                dataIn.readFully(cipherBuf, 0, frameLen)
            } catch (_: EOFException) {
                throw IOException("الملف المختار تالف أو غير مكتمل")
            }

            val nonce = deriveChunkNonce(baseNonce, chunkIndex)
            val aad = buildChunkAad(chunkIndex, isLast)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.updateAAD(aad)
            plainLen = cipher.doFinal(cipherBuf, 0, frameLen, plainBuf, 0)
            plainPos = 0
            chunkIndex++

            if (isLast) {
                seenLast = true
                // Reject unexpected trailing bytes appended after the authenticated end frame
                if (dataIn.read() != -1) {
                    throw IOException("ملف النسخة الاحتياطية تالف أو تم تعديله")
                }
            }
            return plainLen > 0 || !isLast
        }
    }

    /**
     * Streams plaintext bytes into independently authenticated AES-256-GCM frames using
     * pre-allocated lookahead & output buffers so multi-GB exports stay in ~2 MB RAM with minimal GC.
     */
    private class ChunkedGcmOutputStream(
        out: OutputStream,
        private val secretKey: SecretKeySpec,
        private val baseNonce: ByteArray,
        private val chunkSize: Int
    ) : OutputStream() {
        private val dataOut = DataOutputStream(out)
        private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        private val buffer = ByteArray(chunkSize)
        private val cipherOut = ByteArray(chunkSize + GCM_TAG_BYTES)
        private var pos = 0
        private var chunkIndex = 0L
        private var finished = false

        override fun write(b: Int) {
            if (finished) return
            if (pos == chunkSize) {
                emitChunk(isLast = false)
            }
            buffer[pos++] = b.toByte()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (finished || len <= 0) return
            var offset = off
            var remaining = len
            while (remaining > 0) {
                if (pos == chunkSize) {
                    emitChunk(isLast = false)
                }
                val toCopy = minOf(remaining, chunkSize - pos)
                System.arraycopy(b, offset, buffer, pos, toCopy)
                pos += toCopy
                offset += toCopy
                remaining -= toCopy
            }
        }

        fun finish() {
            if (finished) return
            finished = true
            emitChunk(isLast = true)
            dataOut.flush()
        }

        override fun close() {
            finish()
        }

        private fun emitChunk(isLast: Boolean) {
            val nonce = deriveChunkNonce(baseNonce, chunkIndex)
            val aad = buildChunkAad(chunkIndex, isLast)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.updateAAD(aad)
            val outLen = cipher.doFinal(buffer, 0, pos, cipherOut, 0)
            dataOut.writeByte(if (isLast) 1 else 0)
            dataOut.writeInt(outLen)
            dataOut.write(cipherOut, 0, outLen)
            chunkIndex++
            pos = 0
        }
    }
}

private fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
    val nonce = baseNonce.copyOf()
    // XOR chunkIndex into the trailing 8 bytes so every chunk gets a strictly unique 96-bit nonce
    for (i in 0 until 8) {
        val shift = (7 - i) * 8
        nonce[4 + i] = (nonce[4 + i].toInt() xor ((chunkIndex ushr shift) and 0xFFL).toInt()).toByte()
    }
    return nonce
}

private fun buildChunkAad(chunkIndex: Long, isLast: Boolean): ByteArray {
    return ByteBuffer.allocate(13)
        .put('G'.code.toByte())
        .put('W'.code.toByte())
        .put('B'.code.toByte())
        .put('2'.code.toByte())
        .putLong(chunkIndex)
        .put(if (isLast) 1.toByte() else 0.toByte())
        .array()
}

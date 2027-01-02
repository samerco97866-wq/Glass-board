package com.example.services

import android.content.Context
import com.example.data.BoardDao
import java.io.File

object StorageJanitor {
    private const val DAY_MS = 24L * 60 * 60 * 1000

    suspend fun clean(context: Context, dao: BoardDao) {
        val now = System.currentTimeMillis()

        File(context.cacheDir, "exports").listFiles()
            ?.filter { now - it.lastModified() > DAY_MS }
            ?.forEach { it.delete() }

        context.cacheDir.listFiles()
            ?.filter {
                (it.name.startsWith("cropped_cover_") || it.name.contains("_stage_")) &&
                    now - it.lastModified() > DAY_MS
            }
            ?.forEach { it.deleteRecursively() }

        // If either query throws, nothing below runs.
        val used = (dao.getAllItemMediaPaths() + dao.getAllCoverPaths())
            .mapTo(HashSet()) { File(it).name }

        File(context.filesDir, "boards").walkBottomUp()
            .filter { it.isFile && now - it.lastModified() > 7 * DAY_MS }
            .filter {
                val baseName = it.name.removeSuffix(".thumb.jpg").removeSuffix(".preview.jpg")
                baseName !in used
            }
            .forEach { it.delete() }
    }
}

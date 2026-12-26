package com.example.services

import android.content.Context
import android.media.MediaPlayer
import com.example.R
import com.example.data.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed interface MusicCacheState {
    data object Checking : MusicCacheState
    data object Ready : MusicCacheState
    data class Error(val message: String) : MusicCacheState
}

/**
 * Background music controller using the bundled track (R.raw.samer_bg_music).
 * Extracts the track into local internal storage and plays completely offline.
 */
class BackgroundMusicManager(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository
) {
    private val cacheDir = File(context.filesDir, "music_cache").apply { mkdirs() }
    private val cacheFile = File(cacheDir, "samer_bg_music.mp3")

    private var mediaPlayer: MediaPlayer? = null
    private var currentVolume: Float = 0.65f
    private var isMuted: Boolean = false

    private val _cacheState = MutableStateFlow<MusicCacheState>(MusicCacheState.Checking)
    val cacheState: StateFlow<MusicCacheState> = _cacheState.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    suspend fun ensureCached() = withContext(Dispatchers.IO) {
        if (cacheFile.exists() && cacheFile.length() > 1024L) {
            _cacheState.value = MusicCacheState.Ready
            preferencesRepository.setMusicCached(true)
            return@withContext
        }

        try {
            val tempFile = File(cacheDir, "samer_bg_music.tmp")
            context.resources.openRawResource(R.raw.samer_bg_music).use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            if (!tempFile.exists() || tempFile.length() <= 1024L) {
                tempFile.delete()
                _cacheState.value = MusicCacheState.Error("تعذر تجهيز المقطع الموسيقي في الذاكرة المحلية")
                return@withContext
            }
            if (cacheFile.exists()) cacheFile.delete()
            if (!tempFile.renameTo(cacheFile)) {
                tempFile.copyTo(cacheFile, overwrite = true)
                tempFile.delete()
            }
            preferencesRepository.setMusicCached(true)
            _cacheState.value = MusicCacheState.Ready
            _lastError.value = null
        } catch (e: Exception) {
            _cacheState.value = MusicCacheState.Error("فشل تجهيز الموسيقى محلياً: ${e.message ?: "خطأ غير معروف"}")
        }
    }

    suspend fun prepareAndTogglePlay(): String? {
        if (_isPlaying.value) {
            pause()
            return null
        }
        if (!cacheFile.exists() || cacheFile.length() <= 1024L) {
            ensureCached()
        }
        return play()
    }

    fun togglePlayPause(): String? {
        return if (_isPlaying.value) {
            pause()
            null
        } else {
            play()
        }
    }

    @Synchronized
    fun play(): String? {
        if (!cacheFile.exists() || cacheFile.length() <= 1024L) {
            val msg = "جارٍ تجهيز الملف الصوتي محلياً، حاول مرة أخرى بعد لحظات"
            _lastError.value = msg
            return msg
        }

        return try {
            val effectiveVol = if (isMuted) 0f else currentVolume
            val player = mediaPlayer ?: MediaPlayer().apply {
                setDataSource(cacheFile.absolutePath)
                isLooping = true
                setVolume(effectiveVol, effectiveVol)
                prepare()
            }.also { mediaPlayer = it }

            player.setVolume(effectiveVol, effectiveVol)
            if (!player.isPlaying) {
                player.start()
            }
            _isPlaying.value = true
            _lastError.value = null
            null
        } catch (e: Exception) {
            releasePlayer()
            val msg = "تعذر تشغيل الموسيقى المخزنة محلياً"
            _lastError.value = msg
            msg
        }
    }

    @Synchronized
    fun pause() {
        runCatching {
            mediaPlayer?.let {
                if (it.isPlaying) it.pause()
            }
        }
        _isPlaying.value = false
    }

    @Synchronized
    fun setVolume(volume: Float, muted: Boolean = isMuted) {
        currentVolume = volume.coerceIn(0f, 1f)
        isMuted = muted
        val effectiveVol = if (isMuted) 0f else currentVolume
        runCatching {
            mediaPlayer?.setVolume(effectiveVol, effectiveVol)
        }
    }

    @Synchronized
    fun releasePlayer() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _isPlaying.value = false
    }
}

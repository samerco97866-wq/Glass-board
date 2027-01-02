package com.example.services

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

enum class RecordingPhase {
    IDLE,
    RECORDING,
    RECORDED
}

data class AudioRecorderState(
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val elapsedMs: Long = 0L,
    val maxDurationMs: Long = 30_000L,
    val filePath: String? = null,
    val isPreviewPlaying: Boolean = false,
    val previewPositionMs: Long = 0L,
    val previewDurationMs: Long = 0L,
    val error: String? = null
)

data class CanvasAudioPlaybackState(
    val playingItemId: String? = null,
    val isPlaying: Boolean = false,
    val currentMs: Long = 0L,
    val durationMs: Long = 0L
)

class AudioRecorderPlayer(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        const val MAX_RECORDING_MS = 30_000L
        const val AUDIO_PAUSE_GRACE_MS = 3_000L
    }

    private val recorderLock = Any()
    private var recorder: MediaRecorder? = null
    private var previewPlayer: MediaPlayer? = null
    private var canvasPlayer: MediaPlayer? = null
    private var timerJob: Job? = null
    private var previewJob: Job? = null
    private var playbackJob: Job? = null
    private val resumePositionsMs = mutableMapOf<String, Long>()
    private val graceResetJobs = mutableMapOf<String, Job>()
    @Volatile
    private var recordStartTimeMs: Long = 0L

    private val _recorderState = MutableStateFlow(AudioRecorderState())
    val recorderState: StateFlow<AudioRecorderState> = _recorderState.asStateFlow()

    private val _canvasPlayback = MutableStateFlow(CanvasAudioPlaybackState())
    val canvasPlayback: StateFlow<CanvasAudioPlaybackState> = _canvasPlayback.asStateFlow()

    fun startRecording(outputFile: File) {
        stopCanvasAudio()
        stopPreview()
        releaseRecorder()

        try {
            outputFile.parentFile?.mkdirs()
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(96000)
                setMaxDuration(MAX_RECORDING_MS.toInt())
                setOutputFile(outputFile.absolutePath)
                setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                        scope.launch {
                            stopRecording(reachedMax = true)
                        }
                    }
                }
                prepare()
                start()
            }
            synchronized(recorderLock) {
                recorder = mr
            }
            recordStartTimeMs = System.currentTimeMillis()
            _recorderState.value = AudioRecorderState(
                phase = RecordingPhase.RECORDING,
                elapsedMs = 0L,
                filePath = outputFile.absolutePath
            )

            timerJob?.cancel()
            timerJob = scope.launch {
                while (isActive && _recorderState.value.phase == RecordingPhase.RECORDING) {
                    val elapsed = (System.currentTimeMillis() - recordStartTimeMs)
                        .coerceIn(0L, MAX_RECORDING_MS)
                    val snapshot = _recorderState.value
                    if (snapshot.phase == RecordingPhase.RECORDING) {
                        _recorderState.value = snapshot.copy(elapsedMs = elapsed)
                    }
                    if (elapsed >= MAX_RECORDING_MS) {
                        stopRecording(reachedMax = true)
                        break
                    }
                    delay(80L)
                }
            }
        } catch (e: Exception) {
            releaseRecorder()
            runCatching { outputFile.delete() }
            _recorderState.value = AudioRecorderState(
                phase = RecordingPhase.IDLE,
                error = "تعذر بدء التسجيل الصوتي: تأكد من صلاحية الميكروفون"
            )
        }
    }

    fun stopRecording(reachedMax: Boolean = false) {
        val current: AudioRecorderState
        val activeRecorder: MediaRecorder?
        synchronized(recorderLock) {
            current = _recorderState.value
            if (current.phase != RecordingPhase.RECORDING) return
            timerJob?.cancel()
            timerJob = null
            activeRecorder = recorder
            recorder = null
        }

        val finalElapsed = if (reachedMax) {
            MAX_RECORDING_MS
        } else {
            (System.currentTimeMillis() - recordStartTimeMs).coerceIn(500L, MAX_RECORDING_MS)
        }

        val stoppedCleanly = activeRecorder != null && runCatching {
            activeRecorder.stop()
        }.isSuccess
        runCatching { activeRecorder?.reset() }
        runCatching { activeRecorder?.release() }

        val file = current.filePath?.let(::File)
        if (!stoppedCleanly || file == null || !file.exists() || file.length() == 0L) {
            runCatching { file?.delete() }
            _recorderState.value = AudioRecorderState(
                phase = RecordingPhase.IDLE,
                error = "التسجيل قصير جداً أو تعذر حفظه، يرجى المحاولة مرة أخرى"
            )
        } else {
            _recorderState.value = AudioRecorderState(
                phase = RecordingPhase.RECORDED,
                elapsedMs = finalElapsed,
                previewDurationMs = finalElapsed,
                filePath = file.absolutePath
            )
        }
    }

    fun togglePreview() {
        val state = _recorderState.value
        val path = state.filePath ?: return
        if (state.isPreviewPlaying) {
            stopPreview(resetPosition = false)
            return
        }
        stopCanvasAudio()
        stopPreview(resetPosition = false)
        try {
            val mp = MediaPlayer().apply {
                setDataSource(path)
                prepare()
                val safeMax = (duration - 1).coerceAtLeast(0)
                val startPos = state.previewPositionMs.toInt().coerceIn(0, safeMax)
                if (startPos > 0) seekTo(startPos)
                setOnCompletionListener { completedPlayer ->
                    scope.launch {
                        if (previewPlayer === completedPlayer) {
                            stopPreview(resetPosition = true)
                        }
                    }
                }
                start()
            }
            previewPlayer = mp
            val dur = mp.duration.toLong().coerceAtLeast(state.elapsedMs).coerceAtLeast(1L)
            _recorderState.value = _recorderState.value.copy(
                isPreviewPlaying = true,
                previewDurationMs = dur,
                error = null
            )
            previewJob?.cancel()
            previewJob = scope.launch {
                while (isActive && _recorderState.value.isPreviewPlaying) {
                    val pos = runCatching { previewPlayer?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
                    val cur = _recorderState.value
                    if (cur.isPreviewPlaying && cur.phase == RecordingPhase.RECORDED) {
                        _recorderState.value = cur.copy(previewPositionMs = pos)
                    }
                    delay(80L)
                }
            }
        } catch (e: Exception) {
            stopPreview(resetPosition = true)
            _recorderState.value = _recorderState.value.copy(
                isPreviewPlaying = false,
                error = "تعذر تشغيل معاينة التسجيل"
            )
        }
    }

    fun seekPreview(positionMs: Long) {
        val state = _recorderState.value
        if (state.phase != RecordingPhase.RECORDED) return
        val maxDur = state.previewDurationMs.coerceAtLeast(state.elapsedMs).coerceAtLeast(1L)
        val target = positionMs.coerceIn(0L, maxDur)
        runCatching {
            previewPlayer?.seekTo(target.toInt())
        }
        _recorderState.value = state.copy(previewPositionMs = target)
    }

    fun stopPreview(resetPosition: Boolean = true) {
        previewJob?.cancel()
        previewJob = null
        val player = previewPlayer
        previewPlayer = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        val cur = _recorderState.value
        if (cur.isPreviewPlaying || (resetPosition && cur.previewPositionMs > 0L)) {
            _recorderState.value = cur.copy(
                isPreviewPlaying = false,
                previewPositionMs = if (resetPosition) 0L else cur.previewPositionMs
            )
        }
    }

    fun discardCurrentRecording() {
        timerJob?.cancel()
        timerJob = null
        stopPreview()
        releaseRecorder()
        val path = _recorderState.value.filePath
        if (!path.isNullOrBlank()) {
            runCatching { File(path).delete() }
        }
        _recorderState.value = AudioRecorderState()
    }

    fun resetStateWithoutDeletingFile() {
        timerJob?.cancel()
        timerJob = null
        stopPreview()
        releaseRecorder()
        _recorderState.value = AudioRecorderState()
    }

    fun toggleCanvasAudio(itemId: String, filePath: String?): String? {
        if (filePath.isNullOrBlank() || !File(filePath).exists()) {
            return "ملف التسجيل الصوتي غير موجود"
        }
        val current = _canvasPlayback.value
        if (current.playingItemId == itemId && current.isPlaying) {
            pauseCanvasAudioWithGrace()
            return null
        }

        // If another audio clip is active, pause it with its own silent 3s grace window
        if (current.playingItemId != null && current.isPlaying && current.playingItemId != itemId) {
            pauseCanvasAudioWithGrace()
        } else {
            releaseCanvasPlayerOnly()
        }
        stopPreview()

        // Resuming within 3s cancels the reset timer and restores the saved position
        graceResetJobs.remove(itemId)?.cancel()
        val startPosMs = resumePositionsMs.remove(itemId) ?: 0L

        return try {
            val mp = MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
                if (startPosMs > 0L) {
                    val durMs = runCatching { duration.toLong() }.getOrDefault(0L)
                    val safeSeek = if (durMs > 500L) startPosMs.coerceIn(0L, durMs - 250L) else startPosMs
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            seekTo(safeSeek, MediaPlayer.SEEK_CLOSEST)
                        } else {
                            seekTo(safeSeek.toInt())
                        }
                    }
                }
                setOnCompletionListener {
                    scope.launch {
                        clearAudioGraceState(itemId)
                        if (_canvasPlayback.value.playingItemId == itemId) {
                            releaseCanvasPlayerOnly()
                        }
                    }
                }
                start()
            }
            val durMs = mp.duration.toLong().coerceAtLeast(1L)
            val effectiveStartMs = if (startPosMs > 0L && durMs > 500L) {
                startPosMs.coerceIn(0L, durMs - 250L)
            } else {
                startPosMs.coerceAtLeast(0L)
            }
            canvasPlayer = mp
            _canvasPlayback.value = CanvasAudioPlaybackState(
                playingItemId = itemId,
                isPlaying = true,
                currentMs = effectiveStartMs,
                durationMs = durMs
            )
            playbackJob?.cancel()
            playbackJob = scope.launch {
                while (isActive && _canvasPlayback.value.isPlaying) {
                    val pos = runCatching { canvasPlayer?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
                    val cur = _canvasPlayback.value
                    if (cur.isPlaying && cur.playingItemId == itemId) {
                        _canvasPlayback.value = cur.copy(currentMs = pos)
                    }
                    delay(120L)
                }
            }
            null
        } catch (e: Exception) {
            clearAudioGraceState(itemId)
            releaseCanvasPlayerOnly()
            "تعذر تشغيل التسجيل الصوتي"
        }
    }

    /**
     * Pauses the active canvas audio clip and starts a silent 3-second grace window.
     * Pressing play again within 3s resumes from the paused position; otherwise it resets to 0.
     */
    fun pauseCanvasAudioWithGrace() {
        val current = _canvasPlayback.value
        val activeId = current.playingItemId
        val activePosMs = runCatching { canvasPlayer?.currentPosition?.toLong() }.getOrNull()
            ?.takeIf { it > 0L }
            ?: current.currentMs
        releaseCanvasPlayerOnly()

        if (activeId != null && current.isPlaying && activePosMs > 0L) {
            startSilentAudioGracePeriod(activeId, activePosMs)
        }
    }

    internal fun startSilentAudioGracePeriod(itemId: String, pausedPosMs: Long) {
        graceResetJobs.remove(itemId)?.cancel()
        if (pausedPosMs <= 0L) {
            resumePositionsMs.remove(itemId)
            return
        }
        resumePositionsMs[itemId] = pausedPosMs
        graceResetJobs[itemId] = scope.launch {
            delay(AUDIO_PAUSE_GRACE_MS)
            clearAudioGraceState(itemId)
        }
    }

    internal fun getSavedResumePositionMs(itemId: String): Long? = resumePositionsMs[itemId]

    fun stopCanvasAudioForItem(itemId: String) {
        clearAudioGraceState(itemId)
        if (_canvasPlayback.value.playingItemId == itemId) {
            releaseCanvasPlayerOnly()
        }
    }

    fun stopCanvasAudio() {
        clearAllAudioGraceState()
        releaseCanvasPlayerOnly()
    }

    private fun releaseCanvasPlayerOnly() {
        playbackJob?.cancel()
        playbackJob = null
        val player = canvasPlayer
        canvasPlayer = null
        if (player != null) {
            kotlin.concurrent.thread(name = "audio-canvas-release") {
                runCatching { player.stop() }
                runCatching { player.release() }
            }
        }
        _canvasPlayback.value = CanvasAudioPlaybackState()
    }

    private fun clearAudioGraceState(itemId: String) {
        graceResetJobs.remove(itemId)?.cancel()
        resumePositionsMs.remove(itemId)
    }

    private fun clearAllAudioGraceState() {
        graceResetJobs.values.forEach { it.cancel() }
        graceResetJobs.clear()
        resumePositionsMs.clear()
    }

    private fun releaseRecorder() {
        val activeRecorder = synchronized(recorderLock) {
            recorder.also { recorder = null }
        }
        runCatching { activeRecorder?.reset() }
        runCatching { activeRecorder?.release() }
    }

    fun releaseAll() {
        timerJob?.cancel()
        previewJob?.cancel()
        playbackJob?.cancel()
        stopPreview()
        stopCanvasAudio()
        releaseRecorder()
    }
}

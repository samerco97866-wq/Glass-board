package com.example.ui

import android.app.Application
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.BoardEntity
import com.example.data.BoardItemEntity
import com.example.data.BoardItemType
import com.example.data.BoardLinkEntity
import com.example.data.BoardRepository
import com.example.data.BoardSummary
import com.example.data.MediaStorageManager
import com.example.data.PreferencesRepository
import com.example.data.SavedAudioInfo
import com.example.data.UserPreferences
import com.example.services.AudioRecorderPlayer
import com.example.services.AudioRecorderState
import com.example.services.BackgroundMusicManager
import com.example.services.BoardBackupManager
import com.example.services.CanvasAudioPlaybackState
import com.example.services.ExportedRegionResult
import com.example.services.ExportedVideoResult
import com.example.services.MusicCacheState
import com.example.services.RecordingPhase
import com.example.services.RegionImageExporter
import com.example.services.RegionVideoExporter
import com.example.services.StorageJanitor
import com.example.services.VideoExportProgress
import com.example.ui.theme.AppPalettes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

sealed interface AppDestination {
    data object Welcome : AppDestination
    data object BoardList : AppDestination
    data class Canvas(val boardId: String) : AppDestination
    data object Settings : AppDestination
}

private data class BoardSnapshot(
    val items: List<BoardItemEntity>,
    val links: List<BoardLinkEntity>
)

data class PendingVideoOrderRequest(
    val selectionWorldRect: RectF,
    val videos: List<BoardItemEntity>
)

data class PendingAudioOrderRequest(
    val selectionWorldRect: RectF,
    val audios: List<BoardItemEntity>
)

data class PendingMediaExportChoice(
    val selectionWorldRect: RectF,
    val videos: List<BoardItemEntity>,
    val audios: List<BoardItemEntity>
)

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val mediaStorage = MediaStorageManager(application)
    private val repository = BoardRepository(database.boardDao(), mediaStorage)
    private val preferencesRepo = PreferencesRepository(application)
    private val musicManager = BackgroundMusicManager(application, preferencesRepo)
    private val audioRecorderPlayer = AudioRecorderPlayer(application, viewModelScope)
    private val regionExporter = RegionImageExporter(application)
    private val videoExporter = RegionVideoExporter(application)
    private val backupManager = BoardBackupManager(application, repository)

    val preferences: StateFlow<UserPreferences> = preferencesRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val musicCacheState: StateFlow<MusicCacheState> = musicManager.cacheState
    val isMusicPlaying: StateFlow<Boolean> = musicManager.isPlaying
    val recorderState: StateFlow<AudioRecorderState> = audioRecorderPlayer.recorderState
    val canvasAudioPlayback: StateFlow<CanvasAudioPlaybackState> = audioRecorderPlayer.canvasPlayback

    private val _currentDestination = MutableStateFlow<AppDestination>(AppDestination.Welcome)
    val currentDestination: StateFlow<AppDestination> = _currentDestination.asStateFlow()

    private val _previousDestination = MutableStateFlow<AppDestination>(AppDestination.BoardList)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeBoardId = MutableStateFlow<String?>(null)

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _copiedItemTemplate = MutableStateFlow<BoardItemEntity?>(null)
    val copiedItemTemplate: StateFlow<BoardItemEntity?> = _copiedItemTemplate.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages = _uiMessages.asSharedFlow()

    private val _exportedImageResult = MutableStateFlow<ExportedRegionResult?>(null)
    val exportedImageResult: StateFlow<ExportedRegionResult?> = _exportedImageResult.asStateFlow()

    private val _videoExportProgress = MutableStateFlow(VideoExportProgress())
    val videoExportProgress: StateFlow<VideoExportProgress> = _videoExportProgress.asStateFlow()

    private val _exportedVideoResult = MutableStateFlow<ExportedVideoResult?>(null)
    val exportedVideoResult: StateFlow<ExportedVideoResult?> = _exportedVideoResult.asStateFlow()

    private val _activeVideoPlaybackIds = MutableStateFlow<Set<String>>(emptySet())
    val activeVideoPlaybackIds: StateFlow<Set<String>> = _activeVideoPlaybackIds.asStateFlow()
    private val _videoResumePositions = MutableStateFlow<Map<String, Long>>(emptyMap())
    val videoResumePositions: StateFlow<Map<String, Long>> = _videoResumePositions.asStateFlow()
    private val liveVideoPositions = ConcurrentHashMap<String, Long>()
    private val videoGraceResetJobs = mutableMapOf<String, Job>()
    private val _pendingVideoOrderRequest = MutableStateFlow<PendingVideoOrderRequest?>(null)
    val pendingVideoOrderRequest: StateFlow<PendingVideoOrderRequest?> = _pendingVideoOrderRequest.asStateFlow()
    private var videoPlaybackQueue: List<String> = emptyList()
    private var videoExportToken = 0L
    private var activeVideoCancelToken: AtomicBoolean? = null
    private var activeVideoExportJob: Job? = null

    private val _pendingAudioOrderRequest = MutableStateFlow<PendingAudioOrderRequest?>(null)
    val pendingAudioOrderRequest: StateFlow<PendingAudioOrderRequest?> = _pendingAudioOrderRequest.asStateFlow()

    private val _pendingMediaExportChoice = MutableStateFlow<PendingMediaExportChoice?>(null)
    val pendingMediaExportChoice: StateFlow<PendingMediaExportChoice?> = _pendingMediaExportChoice.asStateFlow()

    // In-session Undo/Redo snapshot stacks per active board
    private val undoStack = mutableListOf<BoardSnapshot>()
    private val redoStack = mutableListOf<BoardSnapshot>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    val allBoards: StateFlow<List<BoardSummary>> = repository.observeBoardSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredBoards: StateFlow<List<BoardSummary>> = combine(allBoards, _searchQuery) { boards, query ->
        val normQuery = normalizeArabic(query)
        if (normQuery.isEmpty()) boards
        else boards.filter { normalizeArabic(it.board.title).contains(normQuery) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeBoard: StateFlow<BoardEntity?> = _activeBoardId
        .flatMapLatest { id -> if (id == null) flowOf(null) else repository.observeBoard(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeBoardItems: StateFlow<List<BoardItemEntity>> = _activeBoardId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.observeBoardItems(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeBoardLinks: StateFlow<List<BoardLinkEntity>> = _activeBoardId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.observeBoardLinks(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        // Sync volume/mute and prepare bundled background music locally so everything works offline
        viewModelScope.launch {
            preferences.collect { prefs ->
                musicManager.setVolume(prefs.musicVolume, prefs.isMusicMuted)
            }
        }
        viewModelScope.launch {
            musicManager.ensureCached()
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { StorageJanitor.clean(getApplication<Application>(), database.boardDao()) }
        }
        // Keep welcome/splash screen visible for ~2.35s minimum before transitioning smoothly
        viewModelScope.launch {
            delay(2350L)
            if (_currentDestination.value == AppDestination.Welcome) {
                preferencesRepo.markWelcomeSeen()
                _currentDestination.value = AppDestination.BoardList
            }
        }
    }

    private fun clearHistory() {
        undoStack.clear()
        redoStack.clear()
        _canUndo.value = false
        _canRedo.value = false
    }

    private fun recordSnapshotBeforeMutation(boardId: String) {
        if (_activeBoardId.value != boardId) return
        val itemsCopy = activeBoardItems.value.toList()
        val linksCopy = activeBoardLinks.value.toList()
        val snapshot = BoardSnapshot(items = itemsCopy, links = linksCopy)
        val cap = maxHistorySnapshotsForSize(itemsCopy.size)
        undoStack.add(snapshot)
        while (undoStack.size > cap) undoStack.removeAt(0)
        redoStack.clear()
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = false
    }

    private var resumeMusicOnForeground = false

    fun onAppBackgrounded() {
        if (isMusicPlaying.value) {
            resumeMusicOnForeground = true
            musicManager.pause()
        }
        audioRecorderPlayer.stopRecording()
        audioRecorderPlayer.stopPreview(resetPosition = false)
        audioRecorderPlayer.pauseCanvasAudioWithGrace()
        stopAllVideos()
    }

    fun onAppForegrounded() {
        if (!resumeMusicOnForeground) return
        resumeMusicOnForeground = false
        musicManager.play()?.let { emitMessage(it) }
    }

    fun dismissWelcome() {
        viewModelScope.launch {
            preferencesRepo.markWelcomeSeen()
            if (_currentDestination.value == AppDestination.Welcome) {
                _currentDestination.value = AppDestination.BoardList
            }
        }
    }

    private var normalizeBoundsJob: Job? = null

    fun openBoard(boardId: String) {
        audioRecorderPlayer.stopCanvasAudio()
        stopAllVideos()
        if (_activeBoardId.value != boardId) {
            clearHistory()
        }
        _activeBoardId.value = boardId
        _previousDestination.value = AppDestination.BoardList
        _currentDestination.value = AppDestination.Canvas(boardId)
        normalizeBoundsJob?.cancel()
        normalizeBoundsJob = viewModelScope.launch(Dispatchers.IO) {
            delay(1800L)
            if (_activeBoardId.value != boardId) return@launch
            repository.normalizeMediaItemBounds(boardId)
        }
    }

    fun openSettings() {
        val curr = _currentDestination.value
        if (curr !is AppDestination.Settings && curr !is AppDestination.Welcome) {
            _previousDestination.value = curr
        }
        _currentDestination.value = AppDestination.Settings
    }

    fun navigateBack() {
        when (_currentDestination.value) {
            is AppDestination.Canvas -> {
                normalizeBoundsJob?.cancel()
                normalizeBoundsJob = null
                audioRecorderPlayer.stopCanvasAudio()
                stopAllVideos()
                _pendingVideoOrderRequest.value = null
                _pendingAudioOrderRequest.value = null
                _pendingMediaExportChoice.value = null
                _activeBoardId.value = null
                _currentDestination.value = AppDestination.BoardList
            }
            is AppDestination.Settings -> {
                val prev = _previousDestination.value
                _currentDestination.value = if (prev is AppDestination.Settings) AppDestination.BoardList else prev
            }
            else -> Unit
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSearchQuery() {
        _searchQuery.value = ""
    }

    // --- Theme & Music Settings ---
    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepo.setDarkMode(enabled) }
    }

    fun setPalette(index: Int) {
        viewModelScope.launch { preferencesRepo.setPaletteIndex(index) }
    }

    fun toggleMusic() {
        viewModelScope.launch {
            val err = musicManager.prepareAndTogglePlay()
            if (err != null) emitMessage(err)
        }
    }

    fun toggleMusicMute() {
        val nextMuted = !preferences.value.isMusicMuted
        musicManager.setVolume(preferences.value.musicVolume, nextMuted)
        viewModelScope.launch { preferencesRepo.setMusicMuted(nextMuted) }
    }

    fun setMusicVolume(volume: Float) {
        val unmuted = volume > 0.01f
        val muted = !unmuted
        musicManager.setVolume(volume, muted)
        viewModelScope.launch {
            preferencesRepo.setMusicVolume(volume)
            preferencesRepo.setMusicMuted(muted)
        }
    }

    // --- Board CRUD (100% Offline-Capable) ---
    fun createBoard(title: String, coverUri: Uri?, description: String = "", onSuccess: (BoardEntity) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.createBoard(title, coverUri, description)
            _isBusy.value = false
            res.onSuccess { board ->
                onSuccess(board)
            }.onFailure { err ->
                emitMessage(err.message ?: "تعذر إنشاء السبورة")
            }
        }
    }

    fun renameBoard(boardId: String, title: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            repository.renameBoard(boardId, title)
                .onSuccess {
                    emitMessage("تم تحديث اسم السبورة")
                    onSuccess()
                }
                .onFailure { emitMessage(it.message ?: "تعذر تعديل الاسم") }
        }
    }

    fun updateBoardDetails(boardId: String, title: String, description: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            repository.updateBoardDetails(boardId, title, description)
                .onSuccess {
                    emitMessage("تم تحديث بيانات السبورة")
                    onSuccess()
                }
                .onFailure { emitMessage(it.message ?: "تعذر تعديل البيانات") }
        }
    }

    fun updateBoardCover(boardId: String, coverUri: Uri?) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateBoardCover(boardId, coverUri)
                .onSuccess {
                    emitMessage(if (coverUri == null) "تمت إزالة صورة الغلاف" else "تم تحديث صورة الغلاف")
                }
                .onFailure { emitMessage(it.message ?: "تعذر تحديث الغلاف") }
            _isBusy.value = false
        }
    }

    fun deleteBoard(boardId: String) {
        viewModelScope.launch {
            repository.deleteBoard(boardId)
                .onSuccess { emitMessage("تم حذف السبورة") }
                .onFailure { emitMessage(it.message ?: "تعذر حذف السبورة") }
        }
    }

    // --- Canvas Items ---
    fun addNoteItem(
        boardId: String,
        type: BoardItemType,
        title: String,
        content: String,
        designIndex: Int,
        x: Float,
        y: Float,
        onSuccess: (BoardItemEntity) -> Unit
    ) {
        recordSnapshotBeforeMutation(boardId)
        val nextZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        viewModelScope.launch {
            repository.addNoteItem(boardId, type, title, content, designIndex, x, y, nextZ)
                .onSuccess {
                    onSuccess(it)
                }
                .onFailure { emitMessage(it.message ?: "تعذر حفظ الملاحظة") }
        }
    }

    fun updateNoteItem(
        item: BoardItemEntity,
        title: String,
        content: String,
        type: BoardItemType,
        designIndex: Int,
        onSuccess: () -> Unit
    ) {
        recordSnapshotBeforeMutation(item.boardId)
        viewModelScope.launch {
            repository.updateNoteItem(item, title, content, type, designIndex)
                .onSuccess { onSuccess() }
                .onFailure { emitMessage(it.message ?: "تعذر تحديث الملاحظة") }
        }
    }

    fun addImageItem(boardId: String, uri: Uri, title: String, x: Float, y: Float) {
        if (_isBusy.value) return
        recordSnapshotBeforeMutation(boardId)
        val nextZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.addImageItem(boardId, uri, title, x, y, nextZ)
                    .onFailure { emitMessage(it.message ?: "تعذر إضافة الصورة") }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun addImageItems(boardId: String, uris: List<Uri>, baseX: Float, baseY: Float) {
        val limited = uris.take(MAX_BATCH_IMAGES)
        if (limited.isEmpty() || _isBusy.value) return
        if (limited.size == 1) {
            addImageItem(boardId, limited.first(), "صورة", baseX, baseY)
            return
        }
        recordSnapshotBeforeMutation(boardId)
        val baseZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        val mid = (limited.size - 1) / 2f
        viewModelScope.launch {
            _isBusy.value = true
            var failedCount = 0
            try {
                limited.forEachIndexed { idx, uri ->
                    val offsetIdx = idx - mid
                    val itemX = baseX + offsetIdx * 52f
                    val itemY = baseY + offsetIdx * 40f
                    val res = repository.addImageItem(boardId, uri, "صورة", itemX, itemY, baseZ + idx)
                    if (res.isFailure) failedCount++
                }
                if (failedCount > 0) {
                    emitMessage(
                        if (failedCount == 1) "تعذر إضافة صورة واحدة"
                        else "تعذر إضافة $failedCount صور"
                    )
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    // --- Audio Recording & Playback ---
    fun startAudioRecording(boardId: String) {
        if (recorderState.value.phase == RecordingPhase.RECORDED) {
            audioRecorderPlayer.discardCurrentRecording()
        }
        stopAllVideos()
        musicManager.pause()
        val file = mediaStorage.createTempAudioFile(boardId)
        audioRecorderPlayer.startRecording(file)
    }

    fun stopAudioRecording() = audioRecorderPlayer.stopRecording()

    fun toggleAudioPreview() = audioRecorderPlayer.togglePreview()

    fun seekAudioPreview(positionMs: Long) = audioRecorderPlayer.seekPreview(positionMs)

    fun discardAudioRecording() = audioRecorderPlayer.discardCurrentRecording()

    fun saveRecordedAudio(
        boardId: String,
        title: String,
        x: Float,
        y: Float,
        onSuccess: () -> Unit
    ) {
        val rec = recorderState.value
        val path = rec.filePath
        if (path.isNullOrBlank() || !File(path).exists()) {
            emitMessage("لا يوجد تسجيل صوتي صالح للحفظ")
            return
        }
        recordSnapshotBeforeMutation(boardId)
        val nextZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        viewModelScope.launch {
            repository.addAudioItem(boardId, path, rec.elapsedMs, title, x, y, nextZ)
                .onSuccess {
                    audioRecorderPlayer.resetStateWithoutDeletingFile()
                    onSuccess()
                }
                .onFailure { emitMessage(it.message ?: "تعذر حفظ التسجيل") }
        }
    }

    fun toggleCanvasAudio(item: BoardItemEntity) {
        stopAllVideos()
        val err = audioRecorderPlayer.toggleCanvasAudio(item.id, item.mediaPath)
        if (err != null) emitMessage(err)
    }

    fun renameItemTitle(item: BoardItemEntity, newTitle: String, onSuccess: () -> Unit) {
        recordSnapshotBeforeMutation(item.boardId)
        viewModelScope.launch {
            repository.updateItemTitle(item, newTitle)
                .onSuccess { onSuccess() }
                .onFailure { emitMessage(it.message ?: "تعذر تعديل العنوان") }
        }
    }

    fun stageUploadedAudio(boardId: String, uri: Uri, onReady: (SavedAudioInfo) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = mediaStorage.saveAudioFromUri(boardId, uri)
            _isBusy.value = false
            res.onSuccess { info -> onReady(info) }
                .onFailure { emitMessage(it.message ?: "تعذر إضافة المقطع الصوتي") }
        }
    }

    fun confirmUploadedAudio(
        boardId: String,
        info: SavedAudioInfo,
        title: String,
        x: Float,
        y: Float,
        onSuccess: (BoardItemEntity) -> Unit
    ) {
        recordSnapshotBeforeMutation(boardId)
        val nextZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        viewModelScope.launch {
            repository.addUploadedAudioItem(boardId, info.path, info.durationMs, title, x, y, nextZ)
                .onSuccess { onSuccess(it) }
                .onFailure { emitMessage(it.message ?: "تعذر حفظ المقطع الصوتي") }
        }
    }

    fun discardStagedAudio(path: String) {
        mediaStorage.deleteFileIfOwned(path)
    }

    fun addVideoItem(boardId: String, uri: Uri, x: Float, y: Float) {
        if (_isBusy.value) return
        recordSnapshotBeforeMutation(boardId)
        val nextZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.addVideoItem(boardId, uri, x, y, nextZ)
                    .onFailure { emitMessage(it.message ?: "تعذر إضافة الفيديو") }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun addVideoItems(boardId: String, uris: List<Uri>, baseX: Float, baseY: Float) {
        val limited = uris.take(MAX_BATCH_VIDEOS)
        if (limited.isEmpty() || _isBusy.value) return
        if (limited.size == 1) {
            addVideoItem(boardId, limited.first(), baseX, baseY)
            return
        }
        recordSnapshotBeforeMutation(boardId)
        val baseZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        val mid = (limited.size - 1) / 2f
        viewModelScope.launch {
            _isBusy.value = true
            var failedCount = 0
            try {
                limited.forEachIndexed { idx, uri ->
                    val offsetIdx = idx - mid
                    val itemX = baseX + offsetIdx * 56f
                    val itemY = baseY + offsetIdx * 42f
                    val res = repository.addVideoItem(boardId, uri, itemX, itemY, baseZ + idx)
                    if (res.isFailure) failedCount++
                }
                if (failedCount > 0) {
                    emitMessage(
                        if (failedCount == 1) "تعذر إضافة فيديو واحد"
                        else "تعذر إضافة $failedCount فيديوهات"
                    )
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun updateVideoPlaybackPosition(itemId: String, positionMs: Long) {
        if (positionMs < 0L) return
        liveVideoPositions[itemId] = positionMs
        // If this video just entered its silent 3s grace window (final dispose read), refine the saved resume point
        if (videoGraceResetJobs.containsKey(itemId) && positionMs > 0L) {
            _videoResumePositions.value = _videoResumePositions.value + (itemId to positionMs)
        }
    }

    private fun startSilentVideoGracePeriod(itemId: String) {
        videoGraceResetJobs.remove(itemId)?.cancel()
        val pausedPosMs = liveVideoPositions[itemId] ?: 0L
        if (pausedPosMs > 0L) {
            _videoResumePositions.value = _videoResumePositions.value + (itemId to pausedPosMs)
        }
        // Silently clear saved position after 3 seconds so next play restarts from the beginning
        videoGraceResetJobs[itemId] = viewModelScope.launch {
            delay(VIDEO_PAUSE_GRACE_MS)
            clearVideoGraceState(itemId)
        }
    }

    private fun clearVideoGraceState(itemId: String) {
        videoGraceResetJobs.remove(itemId)?.cancel()
        liveVideoPositions.remove(itemId)
        if (_videoResumePositions.value.containsKey(itemId)) {
            _videoResumePositions.value = _videoResumePositions.value - itemId
        }
    }

    private fun clearAllVideoGraceState() {
        videoGraceResetJobs.values.forEach { it.cancel() }
        videoGraceResetJobs.clear()
        liveVideoPositions.clear()
        if (_videoResumePositions.value.isNotEmpty()) {
            _videoResumePositions.value = emptyMap()
        }
    }

    fun toggleVideoPlayback(itemId: String) {
        // Manual tap on a video clears any active export queue and plays/pauses just that video
        videoPlaybackQueue = emptyList()
        val current = _activeVideoPlaybackIds.value
        if (current.contains(itemId)) {
            startSilentVideoGracePeriod(itemId)
            _activeVideoPlaybackIds.value = current - itemId
        } else {
            // Any video auto-paused by starting this new one gets the same silent 3s grace window
            current.forEach { otherId ->
                if (otherId != itemId) {
                    startSilentVideoGracePeriod(otherId)
                }
            }
            // Resuming within 3s cancels the reset timer while preserving _videoResumePositions[itemId]
            videoGraceResetJobs.remove(itemId)?.cancel()
            audioRecorderPlayer.pauseCanvasAudioWithGrace()
            _activeVideoPlaybackIds.value = setOf(itemId)
        }
    }

    fun stopVideoPlayback(itemId: String) {
        clearVideoGraceState(itemId)
        val current = _activeVideoPlaybackIds.value
        val remaining = if (current.contains(itemId)) current - itemId else current
        if (videoPlaybackQueue.isNotEmpty() && videoPlaybackQueue.first() == itemId) {
            val existingIds = activeBoardItems.value.mapTo(HashSet()) { it.id }
            val nextQueue = videoPlaybackQueue.drop(1).filter { it in existingIds }
            videoPlaybackQueue = nextQueue
            if (nextQueue.isNotEmpty()) {
                audioRecorderPlayer.pauseCanvasAudioWithGrace()
                _activeVideoPlaybackIds.value = remaining + nextQueue.first()
                return
            }
        }
        if (remaining != current) {
            _activeVideoPlaybackIds.value = remaining
        }
    }

    fun stopAllVideos() {
        videoPlaybackQueue = emptyList()
        clearAllVideoGraceState()
        if (_activeVideoPlaybackIds.value.isNotEmpty()) {
            _activeVideoPlaybackIds.value = emptySet()
        }
    }

    fun pauseAllPlaybackForPreview() {
        audioRecorderPlayer.pauseCanvasAudioWithGrace()
        stopAllVideos()
    }

    fun persistItemPosition(boardId: String, itemId: String, x: Float, y: Float) {
        recordSnapshotBeforeMutation(boardId)
        val nextZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        viewModelScope.launch {
            repository.updateItemPosition(boardId, itemId, x, y, nextZ)
                .onFailure { emitMessage(it.message ?: "تعذر حفظ موضع العنصر") }
        }
    }

    fun copyItemToClipboard(item: BoardItemEntity) {
        _copiedItemTemplate.value = item
        emitMessage("تم النسخ")
    }

    fun pasteCopiedItem(boardId: String, x: Float, y: Float) {
        val template = _copiedItemTemplate.value ?: return
        recordSnapshotBeforeMutation(boardId)
        val nextZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        viewModelScope.launch {
            repository.duplicateItem(template.copy(boardId = boardId, x = x - 36f, y = y - 36f), nextZ)
                .onSuccess { emitMessage("تم اللصق") }
                .onFailure { emitMessage(it.message ?: "تعذر لصق العنصر") }
        }
    }

    fun duplicateItem(item: BoardItemEntity) {
        recordSnapshotBeforeMutation(item.boardId)
        val nextZ = (activeBoardItems.value.maxOfOrNull { it.zIndex } ?: 0) + 1
        viewModelScope.launch {
            repository.duplicateItem(item, nextZ)
                .onSuccess { emitMessage("تم التكرار") }
                .onFailure { emitMessage(it.message ?: "تعذر تكرار العنصر") }
        }
    }

    fun deleteItem(item: BoardItemEntity) {
        recordSnapshotBeforeMutation(item.boardId)
        audioRecorderPlayer.stopCanvasAudioForItem(item.id)
        stopVideoPlayback(item.id)
        if (videoPlaybackQueue.contains(item.id)) {
            videoPlaybackQueue = videoPlaybackQueue.filterNot { it == item.id }
        }
        viewModelScope.launch {
            repository.deleteItem(item, deleteMediaFile = false)
                .onSuccess { emitMessage("تم حذف العنصر") }
                .onFailure { emitMessage(it.message ?: "تعذر حذف العنصر") }
        }
    }

    // --- Detective Board Links ---
    fun createLink(boardId: String, fromItemId: String, toItemId: String) {
        recordSnapshotBeforeMutation(boardId)
        viewModelScope.launch {
            repository.createLink(boardId, fromItemId, toItemId)
                .onFailure { emitMessage(it.message ?: "تعذر إنشاء الرابط") }
        }
    }

    fun randomizeLinkStyle(boardId: String, linkId: String) {
        recordSnapshotBeforeMutation(boardId)
        viewModelScope.launch {
            repository.randomizeLinkStyle(boardId, linkId)
                .onSuccess { emitMessage("تم تغيير شكل ولون الخيط") }
                .onFailure { emitMessage(it.message ?: "تعذر تغيير شكل الخيط") }
        }
    }

    fun deleteLink(boardId: String, linkId: String) {
        recordSnapshotBeforeMutation(boardId)
        viewModelScope.launch {
            repository.deleteLink(boardId, linkId)
                .onFailure { emitMessage(it.message ?: "تعذر حذف الرابط") }
        }
    }

    // --- Undo / Redo ---
    private val historyMutex = Mutex()

    fun undo(boardId: String) = moveHistory(boardId, undoStack, redoStack, "تعذر التراجع")

    fun redo(boardId: String) = moveHistory(boardId, redoStack, undoStack, "تعذر الإعادة")

    private fun moveHistory(
        boardId: String,
        from: MutableList<BoardSnapshot>,
        to: MutableList<BoardSnapshot>,
        errorText: String
    ) {
        viewModelScope.launch {
            historyMutex.withLock {
                if (_activeBoardId.value != boardId || from.isEmpty()) return@withLock
                val data = repository.getBoardForExport(boardId) ?: return@withLock
                if (_activeBoardId.value != boardId || from.isEmpty()) return@withLock

                val current = BoardSnapshot(items = data.second, links = data.third)
                val target = from.removeAt(from.lastIndex)
                to.add(current)
                val cap = maxHistorySnapshotsForSize(current.items.size)
                while (to.size > cap) to.removeAt(0)
                refreshHistoryFlags()
                prunePlaybackStateForRetainedIds(target.items.mapTo(HashSet()) { it.id })

                repository.restoreBoardSnapshot(boardId, target.items, target.links).onFailure {
                    if (_activeBoardId.value == boardId && to.lastOrNull() === current) {
                        to.removeAt(to.lastIndex)
                        from.add(target)
                        refreshHistoryFlags()
                    }
                    emitMessage(it.message ?: errorText)
                }
            }
        }
    }

    private fun refreshHistoryFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun prunePlaybackStateForRetainedIds(retainedIds: Set<String>) {
        val curAudioId = canvasAudioPlayback.value.playingItemId
        if (curAudioId != null && curAudioId !in retainedIds) {
            audioRecorderPlayer.stopCanvasAudio()
        }
        val curVideos = _activeVideoPlaybackIds.value
        if (curVideos.any { it !in retainedIds }) {
            _activeVideoPlaybackIds.value = curVideos.filterTo(HashSet()) { it in retainedIds }
        }
        if (videoPlaybackQueue.isNotEmpty()) {
            videoPlaybackQueue = videoPlaybackQueue.filter { it in retainedIds }
        }
        val staleGraceIds = videoGraceResetJobs.keys.filter { it !in retainedIds }
        for (staleId in staleGraceIds) {
            videoGraceResetJobs.remove(staleId)?.cancel()
        }
        liveVideoPositions.keys.removeAll { it !in retainedIds }
        val curResume = _videoResumePositions.value
        if (curResume.keys.any { it !in retainedIds }) {
            _videoResumePositions.value = curResume.filterKeys { it in retainedIds }
        }
    }

    // --- Selected Region Image Export ---
    fun exportSelectedRegion(selectionWorldRect: RectF) {
        val board = activeBoard.value ?: return
        if (_isBusy.value) return
        val prefs = preferences.value
        val palette = AppPalettes[prefs.paletteIndex.coerceIn(0, AppPalettes.lastIndex)]
        viewModelScope.launch {
            _isBusy.value = true
            val res = regionExporter.exportRegion(
                boardTitle = board.title,
                selectionWorldRect = selectionWorldRect,
                items = activeBoardItems.value,
                links = activeBoardLinks.value,
                palette = palette,
                isDark = prefs.isDarkMode
            )
            _isBusy.value = false
            res.onSuccess { result ->
                _exportedImageResult.value = result
                emitMessage(
                    if (result.savedToGallery) "تم الحفظ في المعرض"
                    else "تعذر الحفظ في المعرض، استخدم زر المشاركة"
                )
            }.onFailure { err ->
                emitMessage(err.message ?: "فشل تصدير المنطقة المحددة")
            }
        }
    }

    fun clearExportedImageResult() {
        _exportedImageResult.value = null
    }

    // --- Selected Region Video / Audio Smart Export ---
    fun exportSelectedRegionAsVideo(
        selectionWorldRect: RectF,
        itemsSnapshot: List<BoardItemEntity>? = null
    ) {
        if (activeBoard.value == null) {
            emitMessage("تعذر العثور على السبورة النشطة")
            return
        }
        if (_videoExportProgress.value.isExporting) {
            emitMessage("يوجد تصدير قيد التنفيذ حالياً")
            return
        }

        val sourceItems = itemsSnapshot ?: activeBoardItems.value
        val expandedSelection = RectF(
            selectionWorldRect.left - 4f,
            selectionWorldRect.top - 4f,
            selectionWorldRect.right + 4f,
            selectionWorldRect.bottom + 4f
        )
        val overlappingVideos = sourceItems.filter { item ->
            item.itemType == BoardItemType.VIDEO &&
                !item.mediaPath.isNullOrBlank() &&
                RectF.intersects(
                    RectF(item.x, item.y, item.x + item.width, item.y + item.height),
                    expandedSelection
                ) &&
                File(item.mediaPath).exists()
        }
        val overlappingAudios = sourceItems.filter { item ->
            (item.itemType == BoardItemType.AUDIO || item.itemType == BoardItemType.UPLOADED_AUDIO) &&
                !item.mediaPath.isNullOrBlank() &&
                RectF.intersects(
                    RectF(item.x, item.y, item.x + item.width, item.y + item.height),
                    expandedSelection
                ) &&
                File(item.mediaPath).exists()
        }

        val sortedVideos = overlappingVideos.sortedWith(
            compareBy({ (it.y / 120f).toInt() }, { -it.x })
        )
        val sortedAudios = overlappingAudios.sortedWith(
            compareBy({ (it.y / 120f).toInt() }, { -it.x })
        )

        when {
            sortedVideos.isEmpty() && sortedAudios.isEmpty() -> {
                emitMessage("يجب وجود فيديو أو مقطع صوتي داخل التحديد")
            }
            sortedVideos.isNotEmpty() && sortedAudios.isNotEmpty() -> {
                _pendingMediaExportChoice.value = PendingMediaExportChoice(
                    selectionWorldRect = selectionWorldRect,
                    videos = sortedVideos,
                    audios = sortedAudios
                )
            }
            sortedVideos.isNotEmpty() -> {
                proceedToVideoExportFlow(selectionWorldRect, sortedVideos, sourceItems)
            }
            else -> {
                proceedToAudioExportFlow(selectionWorldRect, sortedAudios, sourceItems)
            }
        }
    }

    fun chooseMediaExportType(exportVideo: Boolean) {
        val choice = _pendingMediaExportChoice.value ?: return
        _pendingMediaExportChoice.value = null
        if (exportVideo) {
            val liveById = choice.videos.associateBy { it.id }
            val mergedItems = activeBoardItems.value.map { item -> liveById[item.id] ?: item }
            proceedToVideoExportFlow(choice.selectionWorldRect, choice.videos, mergedItems)
        } else {
            val liveById = choice.audios.associateBy { it.id }
            val mergedItems = activeBoardItems.value.map { item -> liveById[item.id] ?: item }
            proceedToAudioExportFlow(choice.selectionWorldRect, choice.audios, mergedItems)
        }
    }

    fun dismissMediaExportChoice() {
        _pendingMediaExportChoice.value = null
    }

    private fun proceedToVideoExportFlow(
        selectionWorldRect: RectF,
        sortedVideos: List<BoardItemEntity>,
        sourceItems: List<BoardItemEntity>
    ) {
        if (sortedVideos.size == 1) {
            beginOrderedVideoExport(selectionWorldRect, listOf(sortedVideos.first().id), sourceItems)
        } else {
            _pendingVideoOrderRequest.value = PendingVideoOrderRequest(selectionWorldRect, sortedVideos)
        }
    }

    private fun proceedToAudioExportFlow(
        selectionWorldRect: RectF,
        sortedAudios: List<BoardItemEntity>,
        sourceItems: List<BoardItemEntity>
    ) {
        if (sortedAudios.size == 1) {
            beginOrderedAudioAsVideoExport(selectionWorldRect, listOf(sortedAudios.first().id), sourceItems)
        } else {
            _pendingAudioOrderRequest.value = PendingAudioOrderRequest(selectionWorldRect, sortedAudios)
        }
    }

    fun confirmAudioExportOrder(orderedIds: List<String>) {
        val req = _pendingAudioOrderRequest.value ?: return
        _pendingAudioOrderRequest.value = null
        val validIds = orderedIds.filter { id ->
            req.audios.any { it.id == id }
        }
        if (validIds.isEmpty()) {
            emitMessage("اختر مقطعاً صوتياً واحداً على الأقل")
            return
        }
        val liveById = req.audios.associateBy { it.id }
        val mergedItems = activeBoardItems.value.map { item -> liveById[item.id] ?: item }
        beginOrderedAudioAsVideoExport(req.selectionWorldRect, validIds, mergedItems)
    }

    fun dismissAudioExportOrder() {
        _pendingAudioOrderRequest.value = null
    }

    private fun beginOrderedAudioAsVideoExport(
        selectionWorldRect: RectF,
        orderedIds: List<String>,
        sourceItems: List<BoardItemEntity>
    ) {
        val board = activeBoard.value ?: return
        if (_videoExportProgress.value.isExporting) {
            emitMessage("يوجد تصدير قيد التنفيذ حالياً")
            return
        }
        val liveById = sourceItems.associateBy { it.id }
        val mergedItems = activeBoardItems.value.map { item -> liveById[item.id] ?: item }
        val itemMap = mergedItems.associateBy { it.id }
        val validIds = orderedIds.filter { id ->
            val item = itemMap[id]
            item != null &&
                (item.itemType == BoardItemType.AUDIO || item.itemType == BoardItemType.UPLOADED_AUDIO) &&
                !item.mediaPath.isNullOrBlank() && File(item.mediaPath).exists()
        }
        if (validIds.isEmpty()) {
            emitMessage("يجب وجود مقطع صوتي داخل التحديد")
            return
        }

        stopAllVideos()
        audioRecorderPlayer.stopCanvasAudio()

        val prefs = preferences.value
        val palette = AppPalettes[prefs.paletteIndex.coerceIn(0, AppPalettes.lastIndex)]
        val itemsSnapshot = mergedItems.toList()
        val linksSnapshot = activeBoardLinks.value.toList()

        val myToken = ++videoExportToken
        val myCancelToken = AtomicBoolean(false)
        activeVideoCancelToken = myCancelToken
        _videoExportProgress.value = VideoExportProgress(
            isExporting = true,
            progress = 0.01f,
            primaryVideoItemId = validIds.first()
        )

        activeVideoExportJob = viewModelScope.launch {
            try {
                val res = videoExporter.exportRegionAudioAsVideo(
                    boardTitle = board.title,
                    selectionWorldRect = selectionWorldRect,
                    items = itemsSnapshot,
                    links = linksSnapshot,
                    palette = palette,
                    isDark = prefs.isDarkMode,
                    orderedAudioIds = validIds,
                    cancelToken = myCancelToken,
                    onProgress = { pct ->
                        if (videoExportToken == myToken && !myCancelToken.get()) {
                            _videoExportProgress.value = _videoExportProgress.value.copy(progress = pct)
                        }
                    }
                )
                if (videoExportToken != myToken || myCancelToken.get()) return@launch
                res.onSuccess { result ->
                    _exportedVideoResult.value = result
                    emitMessage(
                        if (result.savedToGallery) "تم الحفظ في المعرض"
                        else "تعذر الحفظ في المعرض، استخدم زر المشاركة"
                    )
                }.onFailure { err ->
                    val msg = err.message ?: "تعذر تصدير الفيديو"
                    if (msg.contains("إلغاء")) {
                        emitMessage("تم إلغاء تصدير الفيديو")
                    } else {
                        emitMessage(msg)
                    }
                }
            } finally {
                if (videoExportToken == myToken) {
                    _videoExportProgress.value = VideoExportProgress()
                    activeVideoCancelToken = null
                    activeVideoExportJob = null
                }
            }
        }
    }

    fun confirmVideoExportOrder(orderedIds: List<String>) {
        val req = _pendingVideoOrderRequest.value ?: return
        _pendingVideoOrderRequest.value = null
        val validIds = orderedIds.filter { id ->
            req.videos.any { it.id == id }
        }
        if (validIds.isEmpty()) {
            emitMessage("اختر فيديو واحداً على الأقل")
            return
        }
        val liveById = req.videos.associateBy { it.id }
        val mergedItems = activeBoardItems.value.map { item -> liveById[item.id] ?: item }
        beginOrderedVideoExport(req.selectionWorldRect, validIds, mergedItems)
    }

    fun dismissVideoExportOrder() {
        _pendingVideoOrderRequest.value = null
    }

    private fun beginOrderedVideoExport(
        selectionWorldRect: RectF,
        orderedIds: List<String>,
        sourceItems: List<BoardItemEntity>
    ) {
        val board = activeBoard.value ?: return
        if (_videoExportProgress.value.isExporting) {
            emitMessage("يوجد تصدير فيديو قيد التنفيذ حالياً")
            return
        }
        // Merge live positions from sourceItems into full board items list so no item lags behind Room
        val liveById = sourceItems.associateBy { it.id }
        val mergedItems = activeBoardItems.value.map { item -> liveById[item.id] ?: item }
        val itemMap = mergedItems.associateBy { it.id }
        val validIds = orderedIds.filter { id ->
            val item = itemMap[id]
            item != null && item.itemType == BoardItemType.VIDEO &&
                !item.mediaPath.isNullOrBlank() && File(item.mediaPath).exists()
        }
        if (validIds.isEmpty()) {
            emitMessage("يجب وجود فيديو داخل التحديد")
            return
        }

        // Start sequential live playback on the board immediately (first video plays, then next...)
        audioRecorderPlayer.stopCanvasAudio()
        videoPlaybackQueue = validIds
        _activeVideoPlaybackIds.value = setOf(validIds.first())

        val prefs = preferences.value
        val palette = AppPalettes[prefs.paletteIndex.coerceIn(0, AppPalettes.lastIndex)]
        val itemsSnapshot = mergedItems.toList()
        val linksSnapshot = activeBoardLinks.value.toList()

        val myToken = ++videoExportToken
        val myCancelToken = AtomicBoolean(false)
        activeVideoCancelToken = myCancelToken
        _videoExportProgress.value = VideoExportProgress(
            isExporting = true,
            progress = 0.01f,
            primaryVideoItemId = validIds.first()
        )

        activeVideoExportJob = viewModelScope.launch {
            try {
                val res = videoExporter.exportRegionAsVideo(
                    boardTitle = board.title,
                    selectionWorldRect = selectionWorldRect,
                    items = itemsSnapshot,
                    links = linksSnapshot,
                    palette = palette,
                    isDark = prefs.isDarkMode,
                    orderedVideoIds = validIds,
                    cancelToken = myCancelToken,
                    onProgress = { pct ->
                        if (videoExportToken == myToken && !myCancelToken.get()) {
                            _videoExportProgress.value = _videoExportProgress.value.copy(progress = pct)
                        }
                    }
                )
                if (videoExportToken != myToken || myCancelToken.get()) return@launch
                res.onSuccess { result ->
                    _exportedVideoResult.value = result
                    emitMessage(
                        if (result.savedToGallery) "تم الحفظ في المعرض"
                        else "تعذر الحفظ في المعرض، استخدم زر المشاركة"
                    )
                }.onFailure { err ->
                    val msg = err.message ?: "تعذر تصدير الفيديو"
                    if (msg.contains("إلغاء")) {
                        emitMessage("تم إلغاء تصدير الفيديو")
                    } else {
                        emitMessage(msg)
                    }
                }
            } finally {
                if (videoExportToken == myToken) {
                    _videoExportProgress.value = VideoExportProgress()
                    activeVideoCancelToken = null
                    activeVideoExportJob = null
                }
            }
        }
    }

    fun cancelVideoExport() {
        videoExportToken++
        activeVideoCancelToken?.set(true)
        activeVideoCancelToken = null
        activeVideoExportJob?.cancel()
        activeVideoExportJob = null
        stopAllVideos()
        _videoExportProgress.value = VideoExportProgress()
    }

    fun clearExportedVideoResult() {
        _exportedVideoResult.value = null
    }

    // --- Board Encrypted Backup Export & Import ---
    fun exportBoardBackup(boardId: String, password: String, destUri: Uri, onComplete: () -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = backupManager.exportBoardToUri(boardId, password, destUri)
                res.onSuccess { title ->
                    emitMessage("تم تصدير النسخة الاحتياطية المشفرة للسبورة: $title")
                    onComplete()
                }.onFailure { err ->
                    emitMessage(err.message ?: "تعذر تصدير النسخة الاحتياطية")
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun importBoardBackup(sourceUri: Uri, password: String, onSuccess: (BoardEntity) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = backupManager.importBoardFromUri(sourceUri, password)
                res.onSuccess { imported ->
                    emitMessage("تم استيراد السبورة بنجاح: ${imported.title}")
                    onSuccess(imported)
                }.onFailure { err ->
                    emitMessage(err.message ?: "تعذر استيراد النسخة الاحتياطية")
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun emitMessage(message: String) {
        _uiMessages.tryEmit(message)
    }

    override fun onCleared() {
        super.onCleared()
        clearAllVideoGraceState()
        videoExporter.cancel()
        activeVideoCancelToken?.set(true)
        musicManager.releasePlayer()
        audioRecorderPlayer.releaseAll()
    }

    companion object {
        const val MAX_BATCH_IMAGES = 5
        const val MAX_BATCH_VIDEOS = 5
        const val VIDEO_PAUSE_GRACE_MS = 3_000L
        private val ARABIC_DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670]")

        internal fun maxHistorySnapshotsForSize(itemCount: Int): Int = when {
            itemCount <= 200 -> 30
            itemCount <= 1_000 -> 15
            itemCount <= 3_000 -> 8
            else -> 5
        }

        fun normalizeArabic(input: String): String {
            return input.trim()
                .replace(ARABIC_DIACRITICS_REGEX, "")
                .replace('أ', 'ا')
                .replace('إ', 'ا')
                .replace('آ', 'ا')
                .replace('ة', 'ه')
                .replace('ى', 'ي')
                .lowercase()
        }
    }
}

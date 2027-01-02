package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppDestination
import com.example.ui.AppViewModel
import com.example.ui.screens.BoardListScreen
import com.example.ui.screens.CanvasScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.GlassWhiteboardTheme
import com.example.ui.theme.LocalAdaptiveSpec
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val appViewModel: AppViewModel by viewModels()

    override fun onStart() {
        super.onStart()
        appViewModel.onAppForegrounded()
    }

    override fun onStop() {
        if (!isChangingConfigurations) appViewModel.onAppBackgrounded()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1001)
        }
        // Tuned Coil ImageLoader keeps more board media hot in RAM and uses RGB_565 for opaque photos (2x faster upload, half RAM)
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(applicationContext)
                .memoryCache {
                    coil.memory.MemoryCache.Builder(applicationContext)
                        .maxSizePercent(0.30)
                        .build()
                }
                .allowRgb565(true)
                .crossfade(false)
                .build()
        )
        enableEdgeToEdge()
        setContent {
            val vm: AppViewModel = viewModel()
            val prefs by vm.preferences.collectAsStateWithLifecycle()
            val destination by vm.currentDestination.collectAsStateWithLifecycle()
            val isBusy by vm.isBusy.collectAsStateWithLifecycle()
            val musicCacheState by vm.musicCacheState.collectAsStateWithLifecycle()
            val isMusicPlaying by vm.isMusicPlaying.collectAsStateWithLifecycle()
            val allBoards by vm.allBoards.collectAsStateWithLifecycle()
            val filteredBoards by vm.filteredBoards.collectAsStateWithLifecycle()
            val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
            val activeBoard by vm.activeBoard.collectAsStateWithLifecycle()
            val activeBoardItems by vm.activeBoardItems.collectAsStateWithLifecycle()
            val activeBoardLinks by vm.activeBoardLinks.collectAsStateWithLifecycle()
            val canUndo by vm.canUndo.collectAsStateWithLifecycle()
            val canRedo by vm.canRedo.collectAsStateWithLifecycle()
            val recorderState by vm.recorderState.collectAsStateWithLifecycle()
            val canvasAudioPlayback by vm.canvasAudioPlayback.collectAsStateWithLifecycle()
            val copiedItemTemplate by vm.copiedItemTemplate.collectAsStateWithLifecycle()
            val exportedImageResult by vm.exportedImageResult.collectAsStateWithLifecycle()
            val videoExportProgress by vm.videoExportProgress.collectAsStateWithLifecycle()
            val exportedVideoResult by vm.exportedVideoResult.collectAsStateWithLifecycle()
            val activeVideoPlaybackIds by vm.activeVideoPlaybackIds.collectAsStateWithLifecycle()
            val videoResumePositions by vm.videoResumePositions.collectAsStateWithLifecycle()
            val pendingVideoOrderRequest by vm.pendingVideoOrderRequest.collectAsStateWithLifecycle()
            val pendingAudioOrderRequest by vm.pendingAudioOrderRequest.collectAsStateWithLifecycle()
            val pendingMediaExportChoice by vm.pendingMediaExportChoice.collectAsStateWithLifecycle()

            var activeToastMessage by remember { mutableStateOf<String?>(null) }
            var activeToastId by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                vm.uiMessages.collect { message ->
                    activeToastMessage = message
                    activeToastId++
                }
            }
            LaunchedEffect(activeToastId) {
                val msg = activeToastMessage ?: return@LaunchedEffect
                val isError = msg.contains("تعذر") ||
                    msg.contains("فشل") ||
                    msg.contains("غير") ||
                    msg.contains("لا يوجد") ||
                    msg.contains("يلزم") ||
                    msg.contains("يجب ") ||
                    msg.contains("الحد الأقصى")
                delay(if (isError) 2500L else 1550L)
                activeToastMessage = null
            }

            GlassWhiteboardTheme(
                darkTheme = prefs.isDarkMode,
                paletteIndex = prefs.paletteIndex
            ) {
                val tokens = LocalGlassTokens.current
                val adaptive = LocalAdaptiveSpec.current
                Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = destination,
                        transitionSpec = {
                            (fadeIn(animationSpec = tween(140)) togetherWith fadeOut(animationSpec = tween(100)))
                                .using(androidx.compose.animation.SizeTransform(clip = false))
                        },
                        label = "app_navigation"
                    ) { dest ->
                        when (dest) {
                            AppDestination.Welcome -> {
                                WelcomeScreen()
                            }

                            AppDestination.BoardList -> {
                                BoardListScreen(
                                    boards = filteredBoards,
                                    totalBoardsCount = allBoards.size,
                                    searchQuery = searchQuery,
                                    isBusy = isBusy,
                                    isMusicPlaying = isMusicPlaying,
                                    isMusicMuted = prefs.isMusicMuted,
                                    onSearchChange = vm::updateSearchQuery,
                                    onClearSearch = vm::clearSearchQuery,
                                    onOpenBoard = vm::openBoard,
                                    onOpenSettings = vm::openSettings,
                                    onToggleMusic = vm::toggleMusic,
                                    onToggleMusicMute = vm::toggleMusicMute,
                                    onCreateBoard = vm::createBoard,
                                    onUpdateBoardDetails = vm::updateBoardDetails,
                                    onUpdateCover = vm::updateBoardCover,
                                    onDeleteBoard = vm::deleteBoard,
                                    onExportBackup = vm::exportBoardBackup,
                                    onImportBackup = { uri, password, onDone ->
                                        vm.importBoardBackup(uri, password) { imported ->
                                            onDone(imported)
                                            vm.openBoard(imported.id)
                                        }
                                    },
                                    onNotify = vm::emitMessage
                                )
                            }

                            is AppDestination.Canvas -> {
                                CanvasScreen(
                                    board = activeBoard,
                                    items = activeBoardItems,
                                    links = activeBoardLinks,
                                    isBusy = isBusy,
                                    isMusicPlaying = isMusicPlaying,
                                    isMusicMuted = prefs.isMusicMuted,
                                    canUndo = canUndo,
                                    canRedo = canRedo,
                                    recorderState = recorderState,
                                    canvasAudioPlayback = canvasAudioPlayback,
                                    copiedItemTemplate = copiedItemTemplate,
                                    exportedImageResult = exportedImageResult,
                                    onBack = vm::navigateBack,
                                    onOpenSettings = vm::openSettings,
                                    onToggleMusic = vm::toggleMusic,
                                    onToggleMusicMute = vm::toggleMusicMute,
                                    onUndo = { vm.undo(dest.boardId) },
                                    onRedo = { vm.redo(dest.boardId) },
                                    onAddNote = { type, title, body, designIdx, x, y, onSuccess ->
                                        vm.addNoteItem(dest.boardId, type, title, body, designIdx, x, y, onSuccess)
                                    },
                                    onUpdateNote = vm::updateNoteItem,
                                    onAddImage = { uri, title, x, y ->
                                        vm.addImageItem(dest.boardId, uri, title, x, y)
                                    },
                                    onAddImages = { uris, x, y ->
                                        vm.addImageItems(dest.boardId, uris, x, y)
                                    },
                                    onStartAudioRecord = { vm.startAudioRecording(dest.boardId) },
                                    onStopAudioRecord = vm::stopAudioRecording,
                                    onToggleAudioPreview = vm::toggleAudioPreview,
                                    onSeekAudioPreview = vm::seekAudioPreview,
                                    onReRecordAudio = vm::discardAudioRecording,
                                    onDiscardAudioRecord = vm::discardAudioRecording,
                                    onSaveAudioRecord = { title, x, y, onSuccess ->
                                        vm.saveRecordedAudio(dest.boardId, title, x, y, onSuccess)
                                    },
                                    onToggleCanvasAudio = vm::toggleCanvasAudio,
                                    onPersistPosition = { itemId, x, y ->
                                        vm.persistItemPosition(dest.boardId, itemId, x, y)
                                    },
                                    onCopyItem = vm::copyItemToClipboard,
                                    onPasteItem = { x, y -> vm.pasteCopiedItem(dest.boardId, x, y) },
                                    onDuplicateItem = vm::duplicateItem,
                                    onDeleteItem = vm::deleteItem,
                                    onCreateLink = { fromId, toId ->
                                        vm.createLink(dest.boardId, fromId, toId)
                                    },
                                    onRandomizeLinkStyle = { linkId ->
                                        vm.randomizeLinkStyle(dest.boardId, linkId)
                                    },
                                    onDeleteLink = { linkId -> vm.deleteLink(dest.boardId, linkId) },
                                    onExportRegion = vm::exportSelectedRegion,
                                    onClearExportResult = vm::clearExportedImageResult,
                                    onNotify = vm::emitMessage,
                                    videoExportProgress = videoExportProgress,
                                    exportedVideoResult = exportedVideoResult,
                                    activeVideoPlaybackIds = activeVideoPlaybackIds,
                                    videoResumePositions = videoResumePositions,
                                    onRenameItemTitle = vm::renameItemTitle,
                                    onStageUploadedAudio = { uri, onReady ->
                                        vm.stageUploadedAudio(dest.boardId, uri, onReady)
                                    },
                                    onConfirmUploadedAudio = { info, title, x, y, onSuccess ->
                                        vm.confirmUploadedAudio(dest.boardId, info, title, x, y, onSuccess)
                                    },
                                    onDiscardStagedAudio = vm::discardStagedAudio,
                                    onAddVideo = { uri, x, y ->
                                        vm.addVideoItem(dest.boardId, uri, x, y)
                                    },
                                    onAddVideos = { uris, x, y ->
                                        vm.addVideoItems(dest.boardId, uris, x, y)
                                    },
                                    onToggleVideoPlayback = vm::toggleVideoPlayback,
                                    onStopVideoPlayback = vm::stopVideoPlayback,
                                    onUpdateVideoPosition = vm::updateVideoPlaybackPosition,
                                    onExportRegionAsVideo = vm::exportSelectedRegionAsVideo,
                                    onExportRegionAsVideoWithItems = vm::exportSelectedRegionAsVideo,
                                    onCancelVideoExport = vm::cancelVideoExport,
                                    onClearExportVideoResult = vm::clearExportedVideoResult,
                                    pendingVideoOrderRequest = pendingVideoOrderRequest,
                                    onConfirmVideoExportOrder = vm::confirmVideoExportOrder,
                                    onDismissVideoExportOrder = vm::dismissVideoExportOrder,
                                    onPauseAllPlaybackForPreview = vm::pauseAllPlaybackForPreview,
                                    pendingAudioOrderRequest = pendingAudioOrderRequest,
                                    pendingMediaExportChoice = pendingMediaExportChoice,
                                    onChooseMediaExportType = vm::chooseMediaExportType,
                                    onDismissMediaExportChoice = vm::dismissMediaExportChoice,
                                    onConfirmAudioExportOrder = vm::confirmAudioExportOrder,
                                    onDismissAudioExportOrder = vm::dismissAudioExportOrder
                                )
                            }

                            AppDestination.Settings -> {
                                SettingsScreen(
                                    preferences = prefs,
                                    musicCacheState = musicCacheState,
                                    isMusicPlaying = isMusicPlaying,
                                    isMusicMuted = prefs.isMusicMuted,
                                    onToggleDarkMode = vm::setDarkMode,
                                    onSelectPalette = vm::setPalette,
                                    onToggleMusic = vm::toggleMusic,
                                    onToggleMusicMute = vm::toggleMusicMute,
                                    onVolumeChange = vm::setMusicVolume,
                                    onNotify = vm::emitMessage,
                                    onBack = vm::navigateBack
                                )
                            }
                        }
                    }

                    // Compact frosted-glass floating notification pill at top center (never blocks bottom dock)
                    AnimatedVisibility(
                        visible = activeToastMessage != null,
                        enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { -it },
                        exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 12.dp, start = 20.dp, end = 20.dp)
                    ) {
                        val msg = activeToastMessage.orEmpty()
                        val isError = msg.contains("تعذر") ||
                            msg.contains("فشل") ||
                            msg.contains("غير") ||
                            msg.contains("لا يوجد") ||
                            msg.contains("يلزم") ||
                            msg.contains("يجب ") ||
                            msg.contains("الحد الأقصى")
                        val isInfo = msg.contains("وضع التحديد") ||
                            msg.contains("أضف عنصر") ||
                            msg.contains("اختر ") ||
                            msg.contains("اسحب ")
                        val accentColor = when {
                            isError -> MaterialTheme.colorScheme.error
                            isInfo -> tokens.palette.secondary
                            else -> tokens.palette.primary
                        }
                        val icon = when {
                            isError -> Icons.Rounded.ErrorOutline
                            isInfo -> Icons.Rounded.Info
                            else -> Icons.Rounded.CheckCircle
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = tokens.glassSurfaceElevated.copy(alpha = 0.96f),
                                border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.45f)),
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .widthIn(max = adaptive.toastMaxWidth)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { activeToastMessage = null }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = tokens.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

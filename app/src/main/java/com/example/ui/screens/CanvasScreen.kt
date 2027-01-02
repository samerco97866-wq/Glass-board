package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.RectF
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.data.BoardEntity
import com.example.data.BoardItemEntity
import com.example.data.BoardItemType
import com.example.data.BoardLinkEntity
import com.example.data.MediaStorageManager
import com.example.data.SavedAudioInfo
import com.example.data.fitItemBoundsToAspect
import com.example.services.AudioRecorderState
import com.example.services.CanvasAudioPlaybackState
import com.example.services.ExportedRegionResult
import com.example.services.ExportedVideoResult
import com.example.services.Point2D
import com.example.services.SpatialItemIndex
import com.example.services.VideoExportProgress
import com.example.services.computeFixedPinAnchor
import com.example.services.computeThreadControlPoint
import com.example.services.isPinOccludedByOtherItem
import com.example.ui.AppViewModel
import com.example.ui.PendingAudioOrderRequest
import com.example.ui.PendingMediaExportChoice
import com.example.ui.PendingVideoOrderRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import com.example.ui.components.FloatingMusicControls
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.GlassButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassCircleIconButton
import com.example.ui.components.PaperNoteCard
import com.example.ui.components.VideoItemView
import com.example.ui.theme.LocalAdaptiveSpec
import com.example.ui.theme.LocalGlassTokens
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun CanvasScreen(
    board: BoardEntity?,
    items: List<BoardItemEntity>,
    links: List<BoardLinkEntity>,
    isBusy: Boolean,
    isMusicPlaying: Boolean,
    isMusicMuted: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    recorderState: AudioRecorderState,
    canvasAudioPlayback: CanvasAudioPlaybackState,
    copiedItemTemplate: BoardItemEntity?,
    exportedImageResult: ExportedRegionResult?,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleMusic: () -> Unit,
    onToggleMusicMute: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onAddNote: (BoardItemType, String, String, Int, Float, Float, (BoardItemEntity) -> Unit) -> Unit,
    onUpdateNote: (BoardItemEntity, String, String, BoardItemType, Int, () -> Unit) -> Unit,
    onAddImage: (Uri, String, Float, Float) -> Unit,
    onAddImages: (List<Uri>, Float, Float) -> Unit = { _, _, _ -> },
    onStartAudioRecord: () -> Unit,
    onStopAudioRecord: () -> Unit,
    onToggleAudioPreview: () -> Unit,
    onSeekAudioPreview: (Long) -> Unit,
    onReRecordAudio: () -> Unit,
    onDiscardAudioRecord: () -> Unit,
    onSaveAudioRecord: (String, Float, Float, () -> Unit) -> Unit,
    onToggleCanvasAudio: (BoardItemEntity) -> Unit,
    onPersistPosition: (String, Float, Float) -> Unit,
    onCopyItem: (BoardItemEntity) -> Unit,
    onPasteItem: (Float, Float) -> Unit,
    onDuplicateItem: (BoardItemEntity) -> Unit,
    onDeleteItem: (BoardItemEntity) -> Unit,
    onCreateLink: (String, String) -> Unit,
    onRandomizeLinkStyle: (String) -> Unit,
    onDeleteLink: (String) -> Unit,
    onExportRegion: (RectF) -> Unit,
    onClearExportResult: () -> Unit,
    onNotify: (String) -> Unit,
    videoExportProgress: VideoExportProgress = VideoExportProgress(),
    exportedVideoResult: ExportedVideoResult? = null,
    activeVideoPlaybackIds: Set<String> = emptySet(),
    videoResumePositions: Map<String, Long> = emptyMap(),
    onRenameItemTitle: (BoardItemEntity, String, () -> Unit) -> Unit = { _, _, _ -> },
    onStageUploadedAudio: (Uri, (SavedAudioInfo) -> Unit) -> Unit = { _, _ -> },
    onConfirmUploadedAudio: (SavedAudioInfo, String, Float, Float, (BoardItemEntity) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onDiscardStagedAudio: (String) -> Unit = {},
    onAddVideo: (Uri, Float, Float) -> Unit = { _, _, _ -> },
    onAddVideos: (List<Uri>, Float, Float) -> Unit = { _, _, _ -> },
    onToggleVideoPlayback: (String) -> Unit = {},
    onStopVideoPlayback: (String) -> Unit = {},
    onUpdateVideoPosition: (String, Long) -> Unit = { _, _ -> },
    onExportRegionAsVideo: (RectF) -> Unit = {},
    onExportRegionAsVideoWithItems: ((RectF, List<BoardItemEntity>) -> Unit)? = null,
    onCancelVideoExport: () -> Unit = {},
    onClearExportVideoResult: () -> Unit = {},
    pendingVideoOrderRequest: PendingVideoOrderRequest? = null,
    onConfirmVideoExportOrder: (List<String>) -> Unit = {},
    onDismissVideoExportOrder: () -> Unit = {},
    onPauseAllPlaybackForPreview: () -> Unit = {},
    pendingAudioOrderRequest: PendingAudioOrderRequest? = null,
    pendingMediaExportChoice: PendingMediaExportChoice? = null,
    onChooseMediaExportType: (Boolean) -> Unit = {},
    onDismissMediaExportChoice: () -> Unit = {},
    onConfirmAudioExportOrder: (List<String>) -> Unit = {},
    onDismissAudioExportOrder: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val tokens = LocalGlassTokens.current
    val adaptive = LocalAdaptiveSpec.current
    val density = LocalDensity.current
    val densityPx = density.density
    val config = LocalConfiguration.current
    val hasPhysicalKeyboard = config.keyboard != Configuration.KEYBOARD_NOKEYS
    val hostView = LocalView.current
    val keepAwakeForVideo = activeVideoPlaybackIds.isNotEmpty() ||
        videoExportProgress.isExporting
    DisposableEffect(hostView, keepAwakeForVideo) {
        val window = hostView.context.findHostActivity()?.window
        if (keepAwakeForVideo) {
            hostView.keepScreenOn = true
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            hostView.keepScreenOn = false
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (keepAwakeForVideo) {
                hostView.keepScreenOn = false
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var isSearchFocused by remember { mutableStateOf(false) }
    val allowKeyboardShortcuts = hasPhysicalKeyboard &&
        viewportSize.width > 0 &&
        with(density) { viewportSize.width.toDp() >= 840.dp }

    // Camera state: panOffset (physical screen px from Top-Left) & zoomScale
    var panOffset by remember(board?.id) { mutableStateOf(Offset.Zero) }
    var zoomScale by remember(board?.id) { mutableFloatStateOf(1f) }
    var hasAutoFocusedCluster by remember(board?.id) { mutableStateOf(false) }
    var userInteractedCamera by remember(board?.id) { mutableStateOf(false) }

    // Quantized buffered world viewport rect (480 world-unit grid) so panning smoothly doesn't
    // re-filter large item lists often while keeping a generous off-screen preload margin.
    val quantizedWorldRect by remember(board?.id, densityPx) {
        derivedStateOf {
            if (viewportSize.width <= 0 || viewportSize.height <= 0) {
                null
            } else {
                val scalePx = (densityPx * zoomScale).coerceAtLeast(0.01f)
                val pad = 480f
                val step = 480f
                val qLeft = floor((-panOffset.x / scalePx - pad) / step) * step
                val qTop = floor((-panOffset.y / scalePx - pad) / step) * step
                val qRight = ceil(((viewportSize.width - panOffset.x) / scalePx + pad) / step) * step
                val qBottom = ceil(((viewportSize.height - panOffset.y) / scalePx + pad) / step) * step
                RectF(qLeft, qTop, qRight, qBottom)
            }
        }
    }

    // Fit IMAGE/VIDEO bounding boxes tightly to their natural aspect ratio without blocking the main thread.
    // Reads strictly from the zero-I/O memory cache during composition, then resolves any uncached headers on IO.
    val resolvedAspectMap = remember(board?.id) { mutableStateMapOf<String, Float>() }
    val rawItemMap = remember(items) { items.associateBy { it.id } }
    val effectiveItems by remember(board?.id, items) {
        derivedStateOf {
            var changed = false
            val mapped = ArrayList<BoardItemEntity>(items.size)
            for (i in items.indices) {
                val item = items[i]
                val fitted = if (item.itemType == BoardItemType.IMAGE || item.itemType == BoardItemType.VIDEO) {
                    val aspect = resolvedAspectMap[item.id] ?: MediaStorageManager.peekCachedItemNaturalAspect(item)
                    if (aspect != null) fitItemBoundsToAspect(item, aspect) else item
                } else {
                    item
                }
                if (fitted !== item) changed = true
                mapped.add(fitted)
            }
            if (changed) mapped else items
        }
    }

    val latestActiveVideoPlaybackIds by rememberUpdatedState(activeVideoPlaybackIds)
    LaunchedEffect(board?.id, items) {
        val pending = items.filter {
            (it.itemType == BoardItemType.IMAGE || it.itemType == BoardItemType.VIDEO) &&
                !resolvedAspectMap.containsKey(it.id)
        }
        if (pending.isEmpty()) return@LaunchedEffect

        // Prioritize items inside the current viewport so visible media pins snap immediately
        // while batching off-screen items into a single update to avoid recomposition storms.
        val viewRect = quantizedWorldRect
        if (viewRect != null && pending.size > 32) {
            val inView = ArrayList<BoardItemEntity>()
            val offView = ArrayList<BoardItemEntity>(pending.size)
            for (item in pending) {
                val intersects = item.x <= viewRect.right &&
                    (item.x + item.width) >= viewRect.left &&
                    item.y <= viewRect.bottom &&
                    (item.y + item.height) >= viewRect.top
                if (intersects) inView.add(item) else offView.add(item)
            }
            if (inView.isNotEmpty()) {
                val inViewResolved = withContext(Dispatchers.IO) {
                    buildMap<String, Float>(inView.size) {
                        for (item in inView) {
                            val aspect = MediaStorageManager.resolveItemNaturalAspect(item)
                            if (aspect != null) put(item.id, aspect)
                        }
                    }
                }
                if (inViewResolved.isNotEmpty()) {
                    resolvedAspectMap.putAll(inViewResolved)
                }
            }
            if (offView.isNotEmpty()) {
                delay(600L)
                val chunks = offView.chunked(24)
                for (chunk in chunks) {
                    while (currentCoroutineContext().isActive && latestActiveVideoPlaybackIds.isNotEmpty()) {
                        delay(250L)
                    }
                    if (!currentCoroutineContext().isActive) return@LaunchedEffect
                    val chunkResolved = withContext(Dispatchers.IO) {
                        buildMap<String, Float>(chunk.size) {
                            for (item in chunk) {
                                val aspect = MediaStorageManager.resolveItemNaturalAspect(item)
                                if (aspect != null) put(item.id, aspect)
                            }
                        }
                    }
                    if (chunkResolved.isNotEmpty()) {
                        resolvedAspectMap.putAll(chunkResolved)
                    }
                    delay(24L)
                }
            }
        } else {
            val newlyResolved = withContext(Dispatchers.IO) {
                buildMap<String, Float>(pending.size) {
                    for (item in pending) {
                        val aspect = MediaStorageManager.resolveItemNaturalAspect(item)
                        if (aspect != null) put(item.id, aspect)
                    }
                }
            }
            if (newlyResolved.isNotEmpty()) {
                resolvedAspectMap.putAll(newlyResolved)
            }
        }
    }

    // Optimistic immediate deletion backed by immutable Set so deleting an item recomposes
    // and disappears on the very first frame without stale nested derivedStateOf caches.
    var optimisticDeletedIds by remember(board?.id) { mutableStateOf<Set<String>>(emptySet()) }
    val visibleItems = remember(effectiveItems, optimisticDeletedIds) {
        if (optimisticDeletedIds.isEmpty()) effectiveItems
        else effectiveItems.filterNot { it.id in optimisticDeletedIds }
    }

    // In-canvas search state
    var canvasSearchQuery by remember(board?.id) { mutableStateOf("") }
    var searchMatchCursor by remember(board?.id) { mutableIntStateOf(0) }
    var showCompactSearchBar by remember(board?.id) { mutableStateOf(false) }

    val matchingItems = remember(visibleItems, canvasSearchQuery) {
        val norm = AppViewModel.normalizeArabic(canvasSearchQuery)
        if (norm.isEmpty()) emptyList()
        else visibleItems.filter {
            AppViewModel.normalizeArabic(it.title).contains(norm) ||
                AppViewModel.normalizeArabic(it.content).contains(norm)
        }
    }
    val matchingIdSet = remember(matchingItems) { matchingItems.map { it.id }.toSet() }

    fun focusOnItem(item: BoardItemEntity) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return
        userInteractedCamera = true
        val targetScale = zoomScale.coerceIn(0.8f, 1.15f)
        val cx = item.x + item.width / 2f
        val cy = item.y + item.height / 2f
        zoomScale = targetScale
        panOffset = Offset(
            viewportSize.width / 2f - cx * densityPx * targetScale,
            viewportSize.height / 2f - cy * densityPx * targetScale
        )
    }

    fun focusOnNearestCluster(boardItems: List<BoardItemEntity>) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return
        if (boardItems.isEmpty()) {
            zoomScale = 1f
            panOffset = Offset(viewportSize.width * 0.5f, viewportSize.height * 0.5f)
            return
        }
        val anchor = boardItems.maxByOrNull { it.updatedAt } ?: boardItems.first()
        val anchorCx = anchor.x + anchor.width / 2f
        val anchorCy = anchor.y + anchor.height / 2f
        val cluster = boardItems.filter { item ->
            val cx = item.x + item.width / 2f
            val cy = item.y + item.height / 2f
            hypot(cx - anchorCx, cy - anchorCy) <= 1150f
        }.ifEmpty { listOf(anchor) }

        val minX = cluster.minOf { it.x }
        val minY = cluster.minOf { it.y }
        val maxX = cluster.maxOf { it.x + it.width }
        val maxY = cluster.maxOf { it.y + it.height }

        val groupW = (maxX - minX + 120f).coerceAtLeast(280f)
        val groupH = (maxY - minY + 140f).coerceAtLeast(260f)
        val availW = (viewportSize.width * adaptive.autoFocusAvailWidthFraction).coerceAtLeast(200f)
        val availH = (viewportSize.height * adaptive.autoFocusAvailHeightFraction).coerceAtLeast(200f)

        val targetScale = if (cluster.size == 1) {
            if (adaptive.isTablet) 1.15f else 1.0f
        } else {
            min(availW / (groupW * densityPx), availH / (groupH * densityPx))
                .coerceIn(0.55f, adaptive.autoFocusMaxScale)
        }
        val groupCenterX = (minX + maxX) / 2f
        val groupCenterY = (minY + maxY) / 2f

        zoomScale = targetScale
        panOffset = Offset(
            viewportSize.width / 2f - groupCenterX * densityPx * targetScale,
            viewportSize.height / 2f - groupCenterY * densityPx * targetScale
        )
    }

    // Auto-focus nearest group of items when entering or returning to a board
    LaunchedEffect(board?.id, viewportSize, items) {
        if (viewportSize.width > 0 && viewportSize.height > 0 && !userInteractedCamera) {
            if (items.isNotEmpty() && !hasAutoFocusedCluster) {
                focusOnNearestCluster(items)
                hasAutoFocusedCluster = true
            } else if (items.isEmpty() && !hasAutoFocusedCluster) {
                panOffset = Offset(viewportSize.width * 0.5f, viewportSize.height * 0.5f)
            }
        }
    }

    // Pan smoothly to first search match whenever query yields a hit
    LaunchedEffect(canvasSearchQuery, matchingItems.size) {
        if (canvasSearchQuery.isNotBlank() && matchingItems.isNotEmpty()) {
            val safeIdx = searchMatchCursor.coerceIn(0, matchingItems.lastIndex)
            searchMatchCursor = safeIdx
            focusOnItem(matchingItems[safeIdx])
        } else {
            searchMatchCursor = 0
        }
    }

    // Transient GPU-accelerated drag deltas & optimistic drop positions in world units (avoids jitter & snap-back)
    val dragOffsets = remember(board?.id) { mutableStateMapOf<String, Offset>() }
    val optimisticPositions = remember(board?.id) { mutableStateMapOf<String, Offset>() }

    LaunchedEffect(items, effectiveItems) {
        if (optimisticPositions.isNotEmpty()) {
            for (i in items.indices) {
                val item = items[i]
                val opt = optimisticPositions[item.id]
                if (opt != null && abs(opt.x - item.x) < 1.5f && abs(opt.y - item.y) < 1.5f) {
                    optimisticPositions.remove(item.id)
                }
            }
        }
        if (optimisticDeletedIds.isNotEmpty()) {
            val activeIds = items.mapTo(HashSet(items.size)) { it.id }
            val remaining = optimisticDeletedIds.filterTo(HashSet()) { it in activeIds }
            if (remaining.size != optimisticDeletedIds.size) {
                optimisticDeletedIds = remaining
            }
        }
    }

    fun liveItemWorldPos(item: BoardItemEntity): Offset {
        if (dragOffsets.isEmpty() && optimisticPositions.isEmpty()) {
            return Offset(item.x, item.y)
        }
        val opt = optimisticPositions[item.id]
        val delta = dragOffsets[item.id]
        if (opt == null && delta == null) {
            return Offset(item.x, item.y)
        }
        val base = if (opt != null) {
            val raw = rawItemMap[item.id]
            if (raw != null) Offset(opt.x + (item.x - raw.x), opt.y + (item.y - raw.y)) else opt
        } else {
            Offset(item.x, item.y)
        }
        return if (delta != null) base + delta else base
    }

    // Selection, Linking, Thread Tap, and Region Export states
    var selectedItemId by remember(board?.id) { mutableStateOf<String?>(null) }
    var isLinkingMode by remember(board?.id) { mutableStateOf(false) }
    var pendingLinkSourceId by remember(board?.id) { mutableStateOf<String?>(null) }
    var tappedLinkId by remember(board?.id) { mutableStateOf<String?>(null) }

    // Buffered viewport-culled items for Compose node instantiation, hit-testing, and pin occlusion.
    // Plain remember avoids stale nested derivedStateOf reads when an item is deleted.
    // Force-includes active selection/playback items so media never cuts out when panning.
    val renderedItems = remember(
        visibleItems,
        quantizedWorldRect,
        selectedItemId,
        pendingLinkSourceId,
        canvasAudioPlayback.playingItemId,
        activeVideoPlaybackIds
    ) {
        val viewRect = quantizedWorldRect
        if (viewRect == null || visibleItems.size <= 32) {
            visibleItems
        } else {
            val playingAudioId = canvasAudioPlayback.playingItemId
            val kept = ArrayList<BoardItemEntity>(min(visibleItems.size, 128))
            for (i in visibleItems.indices) {
                val item = visibleItems[i]
                val id = item.id
                if (id == selectedItemId ||
                    id == pendingLinkSourceId ||
                    id == playingAudioId ||
                    activeVideoPlaybackIds.contains(id)
                ) {
                    kept.add(item)
                    continue
                }
                if (item.x <= viewRect.right &&
                    (item.x + item.width) >= viewRect.left &&
                    item.y <= viewRect.bottom &&
                    (item.y + item.height) >= viewRect.top
                ) {
                    kept.add(item)
                }
            }
            kept
        }
    }

    var isRegionSelectMode by remember(board?.id) { mutableStateOf(false) }
    var isVideoExportMode by remember(board?.id) { mutableStateOf(false) }
    var regionRectScreen by remember(board?.id) { mutableStateOf<RectF?>(null) }

    var topHeaderHeightPx by remember { mutableIntStateOf(0) }
    var bottomDockHeightPx by remember { mutableIntStateOf(0) }

    // Dialog states
    var showNoteCreator by remember { mutableStateOf<BoardItemType?>(null) }
    var editingItem by remember { mutableStateOf<BoardItemEntity?>(null) }
    var editingAudioItem by remember { mutableStateOf<BoardItemEntity?>(null) }
    var pendingAudioUpload by remember { mutableStateOf<SavedAudioInfo?>(null) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var inspectLinksItem by remember { mutableStateOf<BoardItemEntity?>(null) }
    var showShortcutHelp by remember { mutableStateOf(false) }

    val tappedLink = remember(links, tappedLinkId) {
        tappedLinkId?.let { id -> links.firstOrNull { it.id == id } }
    }

    val isAnyDialogOpen = showNoteCreator != null ||
        editingItem != null ||
        editingAudioItem != null ||
        pendingAudioUpload != null ||
        showAudioDialog ||
        inspectLinksItem != null ||
        tappedLink != null ||
        showShortcutHelp ||
        exportedImageResult != null ||
        exportedVideoResult != null ||
        pendingVideoOrderRequest != null ||
        pendingAudioOrderRequest != null ||
        pendingMediaExportChoice != null

    fun deleteItemImmediately(target: BoardItemEntity) {
        val targetId = target.id
        dragOffsets.remove(targetId)
        optimisticPositions.remove(targetId)
        optimisticDeletedIds = optimisticDeletedIds + targetId
        if (selectedItemId == targetId) selectedItemId = null
        if (pendingLinkSourceId == targetId) {
            pendingLinkSourceId = null
            isLinkingMode = false
        }
        if (editingItem?.id == targetId) editingItem = null
        if (editingAudioItem?.id == targetId) editingAudioItem = null
        if (inspectLinksItem?.id == targetId) inspectLinksItem = null
        tappedLinkId?.let { linkId ->
            val link = links.firstOrNull { it.id == linkId }
            if (link != null && (link.fromItemId == targetId || link.toItemId == targetId)) {
                tappedLinkId = null
            }
        }
        // Force an immediate HWUI redraw so RenderThread compositors never retain a ghost frame
        // after removing a graphicsLayer-backed child inside the canvas Box.
        hostView.postInvalidateOnAnimation()
        onDeleteItem(target)
    }

    /**
     * Computes an open spot centered right in front of the user's current screen view,
     * applying a gentle spiral offset only if another item occupies the exact same center.
     */
    fun findOpenSpotInCurrentView(itemWidth: Float = 240f, itemHeight: Float = 200f): Offset {
        val sx = (if (viewportSize.width > 0) viewportSize.width else 1080) / 2f
        val sy = (if (viewportSize.height > 0) viewportSize.height else 1920) / 2f
        val scalePx = zoomScale * densityPx
        val baseX = (sx - panOffset.x) / scalePx - itemWidth / 2f
        val baseY = (sy - panOffset.y) / scalePx - itemHeight / 2f

        val spiralOffsets = listOf(
            Offset(0f, 0f),
            Offset(28f, 24f),
            Offset(-28f, 24f),
            Offset(28f, -24f),
            Offset(-28f, -24f),
            Offset(56f, 0f),
            Offset(-56f, 0f),
            Offset(0f, 48f),
            Offset(0f, -48f)
        )
        for (delta in spiralOffsets) {
            val candX = baseX + delta.x
            val candY = baseY + delta.y
            val collides = items.any { existing ->
                abs(existing.x - candX) < 24f && abs(existing.y - candY) < 24f
            }
            if (!collides) return Offset(candX, candY)
        }
        val extra = (items.size % 6) * 20f
        return Offset(baseX + extra, baseY + extra)
    }

    // Images are added directly without any caption/title dialog (up to 5 images per selection)
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        val limited = uris.take(5)
        if (limited.size == 1) {
            val spot = findOpenSpotInCurrentView(236f, 200f)
            onAddImage(limited.first(), "صورة", spot.x, spot.y)
        } else if (limited.size > 1) {
            val spot = findOpenSpotInCurrentView(236f, 200f)
            onAddImages(limited, spot.x, spot.y)
        }
    }

    // Uploaded audio (>30s) prompts user for editable track title
    val audioFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onStageUploadedAudio(uri) { savedInfo ->
                pendingAudioUpload = savedInfo
            }
        }
    }

    // Videos (<= 5 min) are added directly frameless with NO naming dialog or extra clutter (up to 5 per selection)
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        val limited = uris.take(5)
        if (limited.size == 1) {
            val spot = findOpenSpotInCurrentView(246f, 180f)
            onAddVideo(limited.first(), spot.x, spot.y)
        } else if (limited.size > 1) {
            val spot = findOpenSpotInCurrentView(246f, 180f)
            onAddVideos(limited, spot.x, spot.y)
        }
    }

    fun applyButtonZoom(factor: Float) {
        userInteractedCamera = true
        val oldScale = zoomScale
        val newScale = (oldScale * factor).coerceIn(0.25f, 3.0f)
        val effective = newScale / oldScale
        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
        panOffset = center - (center - panOffset) * effective
        zoomScale = newScale
    }

    val selectedItem = remember(visibleItems, selectedItemId) {
        visibleItems.firstOrNull { it.id == selectedItemId }
    }

    GlassBackdrop(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (!allowKeyboardShortcuts || isAnyDialogOpen || isSearchFocused || event.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                val ctrlOrMeta = event.isCtrlPressed || event.isMetaPressed
                when {
                    ctrlOrMeta && event.isShiftPressed && event.key == Key.Z -> {
                        optimisticDeletedIds = emptySet()
                        onRedo()
                        true
                    }
                    ctrlOrMeta && event.key == Key.Z -> {
                        optimisticDeletedIds = emptySet()
                        onUndo()
                        true
                    }
                    ctrlOrMeta && event.key == Key.Y -> {
                        optimisticDeletedIds = emptySet()
                        onRedo()
                        true
                    }
                    ctrlOrMeta && event.key == Key.C -> {
                        selectedItem?.let { onCopyItem(it) }
                        true
                    }
                    ctrlOrMeta && event.key == Key.V -> {
                        val c = findOpenSpotInCurrentView()
                        onPasteItem(c.x, c.y)
                        true
                    }
                    ctrlOrMeta && event.key == Key.D -> {
                        selectedItem?.let { onDuplicateItem(it) }
                        true
                    }
                    event.key == Key.Delete || event.key == Key.Backspace -> {
                        selectedItem?.let { deleteItemImmediately(it) }
                        true
                    }
                    (ctrlOrMeta && event.key == Key.Equals) || event.key == Key.Plus -> {
                        applyButtonZoom(1.2f)
                        true
                    }
                    event.key == Key.Minus -> {
                        applyButtonZoom(0.83f)
                        true
                    }
                    ctrlOrMeta && event.key == Key.Zero -> {
                        focusOnNearestCluster(items)
                        true
                    }
                    event.key == Key.DirectionLeft -> {
                        if (event.isShiftPressed && selectedItem != null) {
                            val raw = rawItemMap[selectedItem.id] ?: selectedItem
                            onPersistPosition(raw.id, raw.x - 16f, raw.y)
                        } else {
                            userInteractedCamera = true
                            panOffset += Offset(48f, 0f)
                        }
                        true
                    }
                    event.key == Key.DirectionRight -> {
                        if (event.isShiftPressed && selectedItem != null) {
                            val raw = rawItemMap[selectedItem.id] ?: selectedItem
                            onPersistPosition(raw.id, raw.x + 16f, raw.y)
                        } else {
                            userInteractedCamera = true
                            panOffset += Offset(-48f, 0f)
                        }
                        true
                    }
                    event.key == Key.DirectionUp -> {
                        if (event.isShiftPressed && selectedItem != null) {
                            val raw = rawItemMap[selectedItem.id] ?: selectedItem
                            onPersistPosition(raw.id, raw.x, raw.y - 16f)
                        } else {
                            userInteractedCamera = true
                            panOffset += Offset(0f, 48f)
                        }
                        true
                    }
                    event.key == Key.DirectionDown -> {
                        if (event.isShiftPressed && selectedItem != null) {
                            val raw = rawItemMap[selectedItem.id] ?: selectedItem
                            onPersistPosition(raw.id, raw.x, raw.y + 16f)
                        } else {
                            userInteractedCamera = true
                            panOffset += Offset(0f, -48f)
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompactPhone = adaptive.useCompactCanvasChrome

            // 1. Infinite 2D Canvas World Layer strictly in LTR physical coordinates
            val allVisibleItemMap = remember(visibleItems, items, rawItemMap) {
                if (visibleItems === items) rawItemMap else visibleItems.associateBy { it.id }
            }
            val latestItems by rememberUpdatedState(visibleItems)
            val latestRenderedItems by rememberUpdatedState(renderedItems)
            val latestAllVisibleItemMap by rememberUpdatedState(allVisibleItemMap)
            val latestRawItemMap by rememberUpdatedState(rawItemMap)
            val latestLinks by rememberUpdatedState(links)
            val latestDensityPx by rememberUpdatedState(densityPx)
            val latestIsLinkingMode by rememberUpdatedState(isLinkingMode)
            val latestIsRegionSelectMode by rememberUpdatedState(isRegionSelectMode)
            val latestSelectedItemId by rememberUpdatedState(selectedItemId)
            val latestPendingLinkSourceId by rememberUpdatedState(pendingLinkSourceId)
            val latestOnPersistPosition by rememberUpdatedState(onPersistPosition)
            val latestOnCreateLink by rememberUpdatedState(onCreateLink)
            val latestOnToggleVideoPlayback by rememberUpdatedState(onToggleVideoPlayback)
            val latestOnNotify by rememberUpdatedState(onNotify)
            val hapticFeedback = LocalHapticFeedback.current
            val latestHaptic by rememberUpdatedState(hapticFeedback)
            val threadHitThresholdPx = with(density) { 26.dp.toPx() }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(board?.id) {
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = true)
                                if (latestIsRegionSelectMode) return@awaitEachGesture

                                val downScalePx = latestDensityPx * zoomScale
                                val worldDown = (firstDown.position - panOffset) / downScalePx
                                var hitItem: BoardItemEntity? = null
                                var bestZ = Int.MIN_VALUE
                                for (i in latestRenderedItems.indices) {
                                    val candidate = latestRenderedItems[i]
                                    if (candidate.zIndex >= bestZ) {
                                        val pos = liveItemWorldPos(candidate)
                                        if (worldDown.x in pos.x..(pos.x + candidate.width) &&
                                            worldDown.y in pos.y..(pos.y + candidate.height)
                                        ) {
                                            bestZ = candidate.zIndex
                                            hitItem = candidate
                                        }
                                    }
                                }

                                var draggedItemId: String? = hitItem?.id
                                var itemDragStarted = false
                                var panStarted = false
                                var consumedByChildDuringGesture = false
                                var wasPinching = false
                                var hadMultiTouch = false
                                var pinchStableFrames = 0
                                var activePinchPair: Pair<PointerId, PointerId>? = null
                                var prevPinchSpan = 0f
                                var prevPinchCentroid = Offset.Zero
                                var singlePointerMoved = 0f
                                var lastSingleId: PointerId = firstDown.id
                                var lastSinglePos: Offset = firstDown.position
                                var singleAnchorPos: Offset = firstDown.position
                                val downTimeMs = firstDown.uptimeMillis
                                var lastEventTimeMs = downTimeMs
                                val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                                val dragStartThresholdPx = (viewConfiguration.touchSlop * 0.40f).coerceIn(4f, 8f)
                                val tapThresholdPx = maxOf(14f, dragStartThresholdPx + 4f)
                                var longPressTriggered = false

                                fun commitItemDragIfNeeded() {
                                    val id = draggedItemId ?: return
                                    val delta = dragOffsets.remove(id)
                                    if (itemDragStarted && delta != null && (delta.x != 0f || delta.y != 0f)) {
                                        val rawItem = latestRawItemMap[id] ?: latestItems.firstOrNull { it.id == id }
                                        if (rawItem != null) {
                                            val base = optimisticPositions[id] ?: Offset(rawItem.x, rawItem.y)
                                            val finalX = base.x + delta.x
                                            val finalY = base.y + delta.y
                                            optimisticPositions[id] = Offset(finalX, finalY)
                                            latestOnPersistPosition(id, finalX, finalY)
                                        }
                                    }
                                    draggedItemId = null
                                    itemDragStarted = false
                                }

                                while (true) {
                                    val eligibleForLongPress = !longPressTriggered &&
                                        hitItem != null &&
                                        draggedItemId != null &&
                                        !itemDragStarted &&
                                        !hadMultiTouch &&
                                        !consumedByChildDuringGesture &&
                                        singlePointerMoved < tapThresholdPx &&
                                        !latestIsLinkingMode
                                    val event = if (eligibleForLongPress) {
                                        val remainingMs = (longPressTimeoutMs - (lastEventTimeMs - downTimeMs)).coerceAtLeast(1L)
                                        withTimeoutOrNull(remainingMs) { awaitPointerEvent() }
                                    } else {
                                        awaitPointerEvent()
                                    }
                                    if (event == null) {
                                        // Long-press fired cleanly without releasing or dragging
                                        longPressTriggered = true
                                        tappedLinkId = null
                                        selectedItemId = hitItem?.id
                                        latestHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        continue
                                    }
                                    event.changes.firstOrNull()?.uptimeMillis?.let { lastEventTimeMs = it }
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) {
                                        val consumedByChild = consumedByChildDuringGesture || event.changes.any { it.isConsumed }
                                        if (draggedItemId != null) {
                                            if (itemDragStarted) {
                                                commitItemDragIfNeeded()
                                            } else if (longPressTriggered) {
                                                // Selection toolbar already opened on long-press; keep it open on release
                                            } else if (!consumedByChild && !hadMultiTouch && singlePointerMoved < tapThresholdPx && hitItem != null) {
                                                if (latestIsLinkingMode) {
                                                    val src = latestPendingLinkSourceId
                                                    if (src == null) {
                                                        pendingLinkSourceId = hitItem.id
                                                    } else if (src == hitItem.id) {
                                                        latestOnNotify("اختر عنصراً مختلفاً لإتمام الربط")
                                                    } else {
                                                        latestOnCreateLink(src, hitItem.id)
                                                        pendingLinkSourceId = null
                                                        isLinkingMode = false
                                                    }
                                                } else {
                                                    tappedLinkId = null
                                                    if (hitItem.itemType == BoardItemType.VIDEO) {
                                                        // Short tap plays/pauses frameless video without popping up the toolbar
                                                        selectedItemId = null
                                                        latestOnToggleVideoPlayback(hitItem.id)
                                                    } else {
                                                        selectedItemId = if (latestSelectedItemId == hitItem.id) null else hitItem.id
                                                    }
                                                }
                                            }
                                        } else if (!hadMultiTouch && singlePointerMoved < tapThresholdPx && !latestIsRegionSelectMode) {
                                            val hitLink = if (!latestIsLinkingMode) {
                                                findHitLink(
                                                    tapScreen = firstDown.position,
                                                    itemMap = latestAllVisibleItemMap,
                                                    links = latestLinks,
                                                    panOffset = panOffset,
                                                    zoomScale = zoomScale,
                                                    densityPx = latestDensityPx,
                                                    hitThresholdPx = threadHitThresholdPx,
                                                    livePosProvider = ::liveItemWorldPos
                                                )
                                            } else {
                                                null
                                            }
                                            if (hitLink != null) {
                                                tappedLinkId = hitLink.id
                                                selectedItemId = null
                                            } else if (!latestIsLinkingMode) {
                                                selectedItemId = null
                                                tappedLinkId = null
                                            }
                                        }
                                        break
                                    }

                                    if (pressed.size >= 2) {
                                        commitItemDragIfNeeded()
                                        hadMultiTouch = true
                                        panStarted = false
                                        userInteractedCamera = true
                                        val p0 = pressed[0]
                                        val p1 = pressed[1]
                                        val pair = Pair(p0.id, p1.id)
                                        val c0 = p0.position
                                        val c1 = p1.position
                                        val currentCentroid = (c0 + c1) / 2f
                                        val currentSpan = hypot(c0.x - c1.x, c0.y - c1.y)

                                        if (!currentCentroid.x.isFinite() || !currentCentroid.y.isFinite() || !currentSpan.isFinite()) {
                                            pressed.forEach { change -> change.consume() }
                                        } else {
                                            if (!wasPinching || activePinchPair != pair) {
                                                wasPinching = true
                                                activePinchPair = pair
                                                pinchStableFrames = 0
                                                prevPinchSpan = currentSpan
                                                prevPinchCentroid = currentCentroid
                                            } else {
                                                pinchStableFrames++
                                                val minSpanPx = 32f
                                                val centroidDelta = currentCentroid - prevPinchCentroid
                                                var effectiveZoom = 1f

                                                if (pinchStableFrames >= 2 &&
                                                    prevPinchSpan > minSpanPx &&
                                                    currentSpan > minSpanPx &&
                                                    abs(currentSpan - prevPinchSpan) > 1.2f
                                                ) {
                                                    val rawRatio = (currentSpan / prevPinchSpan).coerceIn(0.91f, 1.10f)
                                                    val targetScale = (zoomScale * rawRatio).coerceIn(0.25f, 3.0f)
                                                    if (zoomScale > 0f && targetScale.isFinite()) {
                                                        effectiveZoom = targetScale / zoomScale
                                                        zoomScale = targetScale
                                                    }
                                                }

                                                val nextPan = currentCentroid - (currentCentroid - panOffset) * effectiveZoom + centroidDelta
                                                if (nextPan.x.isFinite() && nextPan.y.isFinite()) {
                                                    panOffset = nextPan
                                                }
                                                prevPinchSpan = currentSpan
                                                prevPinchCentroid = currentCentroid
                                            }

                                            pressed.forEach { change -> change.consume() }
                                        }
                                    } else {
                                        val single = pressed.first()
                                        if (hadMultiTouch) {
                                            // Once a gesture enters multi-touch pinch, lock out single-finger pan/drag
                                            // until all fingers lift so releasing the second finger never teleports the view.
                                            wasPinching = false
                                            panStarted = false
                                            activePinchPair = null
                                            pinchStableFrames = 0
                                            singlePointerMoved = 0f
                                            lastSingleId = single.id
                                            lastSinglePos = single.position
                                            singleAnchorPos = single.position
                                            single.consume()
                                        } else {
                                            val delta = if (single.id == lastSingleId) {
                                                single.position - lastSinglePos
                                            } else {
                                                // Clean pointer handoff: re-anchor to avoid stale total displacement jumps.
                                                singleAnchorPos = single.position
                                                singlePointerMoved = 0f
                                                panStarted = false
                                                Offset.Zero
                                            }
                                            lastSingleId = single.id
                                            lastSinglePos = single.position
                                            val totalDisp = single.position - singleAnchorPos
                                            val totalDispDist = hypot(totalDisp.x, totalDisp.y)
                                            val dist = hypot(delta.x, delta.y)
                                            singlePointerMoved = maxOf(singlePointerMoved + dist, totalDispDist)

                                            val targetId = draggedItemId
                                            if (targetId != null) {
                                                if (single.isConsumed || consumedByChildDuringGesture) {
                                                    // Child scrollable clipping text owns this vertical scroll gesture
                                                    consumedByChildDuringGesture = true
                                                    lastSingleId = single.id
                                                    lastSinglePos = single.position
                                                } else if (!itemDragStarted && singlePointerMoved >= dragStartThresholdPx) {
                                                    // Apply full initial displacement on first drag frame (zero sticky dead zone)
                                                    itemDragStarted = true
                                                    val worldDisp = totalDisp / (zoomScale * latestDensityPx)
                                                    dragOffsets[targetId] = (dragOffsets[targetId] ?: Offset.Zero) + worldDisp
                                                    single.consume()
                                                } else if (itemDragStarted) {
                                                    val worldDelta = delta / (zoomScale * latestDensityPx)
                                                    dragOffsets[targetId] = (dragOffsets[targetId] ?: Offset.Zero) + worldDelta
                                                    single.consume()
                                                }
                                            } else if (!single.isConsumed) {
                                                if (!panStarted && singlePointerMoved >= dragStartThresholdPx) {
                                                    panStarted = true
                                                    userInteractedCamera = true
                                                    panOffset += totalDisp
                                                    single.consume()
                                                } else if (panStarted && dist > 0.1f) {
                                                    userInteractedCamera = true
                                                    panOffset += delta
                                                    single.consume()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    // Pre-cull links against quantizedWorldRect so Layers 1 & 3 never scan hundreds of off-screen links per frame
                    val isAnyVideoPlaying = activeVideoPlaybackIds.isNotEmpty()
                    val visibleLinks = remember(
                        links,
                        allVisibleItemMap,
                        quantizedWorldRect,
                        tappedLinkId,
                        selectedItemId,
                        dragOffsets.size,
                        optimisticPositions.size
                    ) {
                        val viewRect = quantizedWorldRect
                        if (viewRect == null || links.size <= 24 || dragOffsets.isNotEmpty() || optimisticPositions.isNotEmpty()) {
                            links
                        } else {
                            val kept = ArrayList<BoardLinkEntity>(min(links.size, 64))
                            for (i in links.indices) {
                                val link = links[i]
                                if (link.id == tappedLinkId ||
                                    link.fromItemId == selectedItemId ||
                                    link.toItemId == selectedItemId
                                ) {
                                    kept.add(link)
                                    continue
                                }
                                val a = allVisibleItemMap[link.fromItemId] ?: continue
                                val b = allVisibleItemMap[link.toItemId] ?: continue
                                val pad = max(abs(link.curveOffset) * 0.9f, 120f)
                                val minX = min(a.x, b.x) - pad
                                val maxX = max(a.x + a.width, b.x + b.width) + pad
                                if (maxX < viewRect.left || minX > viewRect.right) continue
                                val minY = min(a.y, b.y) - pad
                                val maxY = max(a.y + a.height, b.y + b.height) + pad
                                if (maxY < viewRect.top || minY > viewRect.bottom) continue
                                kept.add(link)
                            }
                            kept
                        }
                    }
                    val renderedPinSpatialIndex = remember(renderedItems, dragOffsets.size, optimisticPositions.size) {
                        if (renderedItems.size > 24 && dragOffsets.isEmpty() && optimisticPositions.isEmpty()) {
                            SpatialItemIndex(renderedItems)
                        } else {
                            null
                        }
                    }
                    val reusableMainPath = remember { Path() }
                    val reusableStrandBPath = remember { Path() }
                    val dashEffectCache = remember { HashMap<Long, PathEffect>() }

                    // World Dot Grid Layer (adaptive step doubling avoids thousands of drawCircle calls zoomed out)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        var stepPx = 36f * densityPx * zoomScale
                        if (stepPx >= 2f) {
                            val minStepPx = (if (isAnyVideoPlaying) 40f else 32f) * densityPx
                            while (stepPx < minStepPx) {
                                stepPx *= 2f
                            }
                            val offsetX = ((panOffset.x % stepPx) + stepPx) % stepPx
                            val offsetY = ((panOffset.y % stepPx) + stepPx) % stepPx
                            val dotRadius = (1.8f * zoomScale).coerceIn(1f, 3.5f)
                            var x = offsetX
                            while (x <= size.width) {
                                var y = offsetY
                                while (y <= size.height) {
                                    drawCircle(
                                        color = tokens.gridDotColor,
                                        radius = dotRadius,
                                        center = Offset(x, y)
                                    )
                                    y += stepPx
                                }
                                x += stepPx
                            }
                        }
                    }

                    // Layer 1: 3D Matte-Glass Threads BEHIND items so any item placed in between sits over the thread
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (visibleLinks.isEmpty()) return@Canvas
                        val scalePx = densityPx * zoomScale
                        val viewW = size.width
                        val viewH = size.height
                        val hasLiveOffsets = dragOffsets.isNotEmpty() || optimisticPositions.isNotEmpty()
                        val simplifiedPass = zoomScale < 0.60f || (isAnyVideoPlaying && visibleLinks.size > 16)

                        for (i in visibleLinks.indices) {
                            val link = visibleLinks[i]
                            val rawFrom = allVisibleItemMap[link.fromItemId] ?: continue
                            val rawTo = allVisibleItemMap[link.toItemId] ?: continue

                            val posFrom = if (hasLiveOffsets) liveItemWorldPos(rawFrom) else Offset(rawFrom.x, rawFrom.y)
                            val posTo = if (hasLiveOffsets) liveItemWorldPos(rawTo) else Offset(rawTo.x, rawTo.y)

                            // Fast screen-space AABB cull before computing pin anchors or curves
                            val curvePadPx = max(abs(link.curveOffset) * 0.9f, 120f) * scalePx
                            val minSX = panOffset.x + min(posFrom.x, posTo.x) * scalePx - curvePadPx
                            val maxSX = panOffset.x + max(posFrom.x + rawFrom.width, posTo.x + rawTo.width) * scalePx + curvePadPx
                            if (maxSX < 0f || minSX > viewW) continue
                            val minSY = panOffset.y + min(posFrom.y, posTo.y) * scalePx - curvePadPx
                            val maxSY = panOffset.y + max(posFrom.y + rawFrom.height, posTo.y + rawTo.height) * scalePx + curvePadPx
                            if (maxSY < 0f || minSY > viewH) continue

                            val liveFrom = if (posFrom.x == rawFrom.x && posFrom.y == rawFrom.y) rawFrom else rawFrom.copy(x = posFrom.x, y = posFrom.y)
                            val liveTo = if (posTo.x == rawTo.x && posTo.y == rawTo.y) rawTo else rawTo.copy(x = posTo.x, y = posTo.y)

                            val anchorAWorld = computeFixedPinAnchor(liveFrom, link.fromAnchorX, link.fromAnchorY, liveTo)
                            val anchorBWorld = computeFixedPinAnchor(liveTo, link.toAnchorX, link.toAnchorY, liveFrom)

                            val start = Offset(
                                panOffset.x + anchorAWorld.x * scalePx,
                                panOffset.y + anchorAWorld.y * scalePx
                            )
                            val end = Offset(
                                panOffset.x + anchorBWorld.x * scalePx,
                                panOffset.y + anchorBWorld.y * scalePx
                            )

                            drawDetectiveThreadStrand(
                                start = start,
                                end = end,
                                link = link,
                                zoomScale = zoomScale,
                                densityPx = densityPx,
                                shadowColor = tokens.glassShadow,
                                isHighlighted = tappedLinkId == link.id,
                                mainPath = reusableMainPath,
                                secondaryPath = reusableStrandBPath,
                                dashEffectCache = dashEffectCache,
                                simplifiedPass = simplifiedPass
                            )
                        }
                    }

                    // Layer 2: Viewport-culled Items Layer (pan/zoom/drag read strictly in graphicsLayer -> zero sibling recompositions)
                    val isCrowdedViewport = renderedItems.size > 16
                    val imageDecodeCapCache = remember(board?.id) { mutableMapOf<String, Int>() }
                    renderedItems.forEach { item ->
                        key(item.id) {
                            val isSelected = selectedItemId == item.id
                            val isPendingSource = pendingLinkSourceId == item.id
                            val isSearchMatch = canvasSearchQuery.isNotBlank() && matchingIdSet.contains(item.id)

                            val isThisAudioPlaying = canvasAudioPlayback.playingItemId == item.id && canvasAudioPlayback.isPlaying
                            val thisAudioPosMs = if (canvasAudioPlayback.playingItemId == item.id) canvasAudioPlayback.currentMs else 0L
                            val imageDecodeCapPx = computeCanvasMediaDecodeCapPx(
                                item = item,
                                densityPx = densityPx,
                                isSelected = isSelected,
                                isCrowdedViewport = isCrowdedViewport,
                                isAnyVideoPlaying = isAnyVideoPlaying,
                                cache = imageDecodeCapCache
                            )
                            CanvasBoardItemNode(
                                item = item,
                                livePosProvider = ::liveItemWorldPos,
                                panOffsetProvider = { panOffset },
                                zoomScaleProvider = { zoomScale },
                                densityPx = densityPx,
                                isSelected = isSelected,
                                isPendingLinkSource = isPendingSource,
                                isSearchHighlighted = isSearchMatch,
                                isAudioPlaying = isThisAudioPlaying,
                                audioPositionMs = thisAudioPosMs,
                                isVideoPlaying = activeVideoPlaybackIds.contains(item.id),
                                videoResumePositionMs = videoResumePositions[item.id] ?: 0L,
                                imageDecodeCapPx = imageDecodeCapPx,
                                onToggleAudio = { onToggleCanvasAudio(item) },
                                onVideoPlaybackEnded = { onStopVideoPlayback(item.id) },
                                onVideoPositionChanged = { posMs -> onUpdateVideoPosition(item.id, posMs) }
                            )
                        }
                    }

                    // Layer 3: Small 3D Matte-Glass Pushpin Heads on visible endpoint item corners
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (visibleLinks.isEmpty()) return@Canvas
                        val scalePx = densityPx * zoomScale
                        val viewW = size.width
                        val viewH = size.height
                        val pinPadPx = 28f * scalePx.coerceAtLeast(0.5f)
                        val hasLiveOffsets = dragOffsets.isNotEmpty() || optimisticPositions.isNotEmpty()

                        val maxRenderedZ = renderedItems.maxOfOrNull { it.zIndex } ?: Int.MIN_VALUE
                        fun isPinOccludedLive(pinWorld: Point2D, host: BoardItemEntity): Boolean {
                            if (host.zIndex >= maxRenderedZ) return false
                            val spatial = renderedPinSpatialIndex
                            if (spatial != null) {
                                return spatial.isPinOccluded(pinWorld, host)
                            }
                            val px = pinWorld.x
                            val py = pinWorld.y
                            for (j in renderedItems.indices) {
                                val other = renderedItems[j]
                                if (other.id == host.id || other.zIndex <= host.zIndex) continue
                                val op = if (hasLiveOffsets) liveItemWorldPos(other) else Offset(other.x, other.y)
                                if (px >= op.x && px <= op.x + other.width &&
                                    py >= op.y && py <= op.y + other.height
                                ) {
                                    return true
                                }
                            }
                            return false
                        }

                        for (i in visibleLinks.indices) {
                            val link = visibleLinks[i]
                            val rawFrom = allVisibleItemMap[link.fromItemId] ?: continue
                            val rawTo = allVisibleItemMap[link.toItemId] ?: continue
                            val posFrom = if (hasLiveOffsets) liveItemWorldPos(rawFrom) else Offset(rawFrom.x, rawFrom.y)
                            val posTo = if (hasLiveOffsets) liveItemWorldPos(rawTo) else Offset(rawTo.x, rawTo.y)

                            val fromVisible = panOffset.x + (posFrom.x + rawFrom.width) * scalePx >= -pinPadPx &&
                                panOffset.x + posFrom.x * scalePx <= viewW + pinPadPx &&
                                panOffset.y + (posFrom.y + rawFrom.height) * scalePx >= -pinPadPx &&
                                panOffset.y + posFrom.y * scalePx <= viewH + pinPadPx
                            val toVisible = panOffset.x + (posTo.x + rawTo.width) * scalePx >= -pinPadPx &&
                                panOffset.x + posTo.x * scalePx <= viewW + pinPadPx &&
                                panOffset.y + (posTo.y + rawTo.height) * scalePx >= -pinPadPx &&
                                panOffset.y + posTo.y * scalePx <= viewH + pinPadPx
                            if (!fromVisible && !toVisible) continue

                            val liveFrom = if (posFrom.x == rawFrom.x && posFrom.y == rawFrom.y) rawFrom else rawFrom.copy(x = posFrom.x, y = posFrom.y)
                            val liveTo = if (posTo.x == rawTo.x && posTo.y == rawTo.y) rawTo else rawTo.copy(x = posTo.x, y = posTo.y)
                            val pinColor = Color(link.colorHex)

                            if (fromVisible) {
                                val anchorAWorld = computeFixedPinAnchor(liveFrom, link.fromAnchorX, link.fromAnchorY, liveTo)
                                val ax = panOffset.x + anchorAWorld.x * scalePx
                                val ay = panOffset.y + anchorAWorld.y * scalePx
                                if (ax >= -pinPadPx && ax <= viewW + pinPadPx &&
                                    ay >= -pinPadPx && ay <= viewH + pinPadPx &&
                                    !isPinOccludedLive(anchorAWorld, liveFrom)
                                ) {
                                    drawDetectivePin(
                                        center = Offset(ax, ay),
                                        pinColor = pinColor,
                                        zoomScale = zoomScale,
                                        densityPx = densityPx,
                                        shadowColor = tokens.glassShadow
                                    )
                                }
                            }
                            if (toVisible) {
                                val anchorBWorld = computeFixedPinAnchor(liveTo, link.toAnchorX, link.toAnchorY, liveFrom)
                                val bx = panOffset.x + anchorBWorld.x * scalePx
                                val by = panOffset.y + anchorBWorld.y * scalePx
                                if (bx >= -pinPadPx && bx <= viewW + pinPadPx &&
                                    by >= -pinPadPx && by <= viewH + pinPadPx &&
                                    !isPinOccludedLive(anchorBWorld, liveTo)
                                ) {
                                    drawDetectivePin(
                                        center = Offset(bx, by),
                                        pinColor = pinColor,
                                        zoomScale = zoomScale,
                                        densityPx = densityPx,
                                        shadowColor = tokens.glassShadow
                                    )
                                }
                            }
                        }
                    }

                    // Freeform Finger-Driven Drag-to-Draw Region Export Overlay
                    if (isRegionSelectMode) {
                        RegionSelectionOverlay(
                            rectScreen = regionRectScreen,
                            viewportSize = viewportSize,
                            onUpdateRect = { regionRectScreen = it },
                            onFinishDraw = { drawnScreenRect ->
                                val scalePx = densityPx * zoomScale
                                val worldRect = RectF(
                                    (drawnScreenRect.left - panOffset.x) / scalePx,
                                    (drawnScreenRect.top - panOffset.y) / scalePx,
                                    (drawnScreenRect.right - panOffset.x) / scalePx,
                                    (drawnScreenRect.bottom - panOffset.y) / scalePx
                                )
                                val exportVideo = isVideoExportMode
                                regionRectScreen = null
                                if (exportVideo) {
                                    val liveItemsSnapshot = visibleItems.map { item ->
                                        val lp = liveItemWorldPos(item)
                                        if (lp.x == item.x && lp.y == item.y) item else item.copy(x = lp.x, y = lp.y)
                                    }
                                    val hasVideoInRect = hasOverlappingVideoItem(liveItemsSnapshot, worldRect, checkFileExists = false)
                                    val hasAudioInRect = hasOverlappingAudioItem(liveItemsSnapshot, worldRect, checkFileExists = false)
                                    if (!hasVideoInRect && !hasAudioInRect) {
                                        // Stay in selection mode so user can immediately redraw over a video or audio clip
                                        onNotify("يجب وجود فيديو أو مقطع صوتي داخل التحديد")
                                    } else {
                                        isRegionSelectMode = false
                                        isVideoExportMode = false
                                        if (onExportRegionAsVideoWithItems != null) {
                                            onExportRegionAsVideoWithItems(worldRect, liveItemsSnapshot)
                                        } else {
                                            onExportRegionAsVideo(worldRect)
                                        }
                                    }
                                } else {
                                    isRegionSelectMode = false
                                    isVideoExportMode = false
                                    onExportRegion(worldRect)
                                }
                            },
                            onTooSmall = {
                                regionRectScreen = null
                                onNotify("اسحب بإصبعك لتحديد مساحة أكبر للتصدير")
                            }
                        )
                    }
                }
            }

            // 2. Top Floating Glass Header Bar (matches Screenshot_20261216_183707)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { topHeaderHeightPx = it.height }
                    .statusBarsPadding()
                    .padding(horizontal = adaptive.canvasHeaderPaddingH, vertical = adaptive.canvasHeaderPaddingV)
            ) {
                GlassCard(
                    elevated = true,
                    shape = RoundedCornerShape(adaptive.headerCornerRadius),
                    elevation = 14.dp,
                    modifier = Modifier
                        .widthIn(max = adaptive.canvasHeaderMaxWidth)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (adaptive.isTablet) 14.dp else 10.dp,
                                    vertical = if (adaptive.isTablet) 8.dp else 6.dp
                                )
                        ) {
                            GlassCircleIconButton(
                                onClick = onBack,
                                visualSize = adaptive.canvasHeaderIconVisualSize + 2.dp,
                                modifier = Modifier.testTag("canvas_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "العودة للسبورات",
                                    tint = tokens.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = board?.title ?: "السبورة",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${visibleItems.size} عنصر — ${links.size} خيط",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textSecondary,
                                    maxLines = 1
                                )
                            }

                            val useTwoRowTabletHeader = !isCompactPhone && adaptive.windowWidth < 960.dp
                            // Inline Search Pill on wide tablets (>= 960dp); Toggle Search Button on compact phones
                            if (!isCompactPhone && !useTwoRowTabletHeader) {
                                CanvasSearchFieldPill(
                                    query = canvasSearchQuery,
                                    matchCount = matchingItems.size,
                                    onQueryChange = { canvasSearchQuery = it },
                                    onNextMatch = {
                                        if (matchingItems.isNotEmpty()) {
                                            val next = (searchMatchCursor + 1) % matchingItems.size
                                            searchMatchCursor = next
                                            focusOnItem(matchingItems[next])
                                        }
                                    },
                                    onClear = { canvasSearchQuery = "" },
                                    onFocusChange = { isSearchFocused = it },
                                    modifier = Modifier.widthIn(min = 140.dp, max = adaptive.canvasSearchWidth)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else if (isCompactPhone) {
                                GlassCircleIconButton(
                                    onClick = { showCompactSearchBar = !showCompactSearchBar },
                                    active = showCompactSearchBar || canvasSearchQuery.isNotBlank(),
                                    visualSize = 36.dp,
                                    modifier = Modifier.testTag("toggle_canvas_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = "بحث في السبورة",
                                        tint = if (showCompactSearchBar || canvasSearchQuery.isNotBlank()) Color.White else tokens.textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Undo & Redo
                            GlassCircleIconButton(
                                onClick = {
                                    optimisticDeletedIds = emptySet()
                                    onUndo()
                                },
                                enabled = canUndo,
                                visualSize = adaptive.canvasHeaderIconVisualSize,
                                modifier = Modifier.testTag("canvas_undo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                                    contentDescription = "تراجع",
                                    tint = if (canUndo) tokens.textPrimary else tokens.textSecondary.copy(alpha = 0.35f),
                                    modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                )
                            }

                            GlassCircleIconButton(
                                onClick = {
                                    optimisticDeletedIds = emptySet()
                                    onRedo()
                                },
                                enabled = canRedo,
                                visualSize = adaptive.canvasHeaderIconVisualSize,
                                modifier = Modifier.testTag("canvas_redo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Redo,
                                    contentDescription = "إعادة",
                                    tint = if (canRedo) tokens.textPrimary else tokens.textSecondary.copy(alpha = 0.35f),
                                    modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                )
                            }

                            if (!isCompactPhone && adaptive.windowWidth >= 960.dp) {
                                // Zoom -, %, +, Focus Cluster inline
                                GlassCircleIconButton(
                                    onClick = { applyButtonZoom(0.82f) },
                                    visualSize = adaptive.canvasHeaderIconVisualSize,
                                    modifier = Modifier.testTag("zoom_out_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Remove,
                                        contentDescription = "تصغير",
                                        tint = tokens.textPrimary,
                                        modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                    )
                                }

                                ZoomPercentText(
                                    zoomScaleProvider = { zoomScale },
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.textPrimary,
                                    modifier = Modifier.padding(horizontal = if (adaptive.isTablet) 6.dp else 2.dp)
                                )

                                GlassCircleIconButton(
                                    onClick = { applyButtonZoom(1.22f) },
                                    visualSize = adaptive.canvasHeaderIconVisualSize,
                                    modifier = Modifier.testTag("zoom_in_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "تكبير",
                                        tint = tokens.textPrimary,
                                        modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                    )
                                }

                                GlassCircleIconButton(
                                    onClick = {
                                        userInteractedCamera = false
                                        focusOnNearestCluster(items)
                                    },
                                    visualSize = adaptive.canvasHeaderIconVisualSize,
                                    modifier = Modifier.testTag("reset_view_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CenterFocusStrong,
                                        contentDescription = "تركيز على العناصر",
                                        tint = tokens.textPrimary,
                                        modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                    )
                                }
                            }

                            if (allowKeyboardShortcuts) {
                                IconButton(onClick = { showShortcutHelp = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Keyboard,
                                        contentDescription = "اختصارات لوحة المفاتيح",
                                        tint = tokens.textPrimary
                                    )
                                }
                            }

                            GlassCircleIconButton(
                                onClick = onOpenSettings,
                                visualSize = adaptive.canvasHeaderIconVisualSize,
                                modifier = Modifier.testTag("canvas_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "الإعدادات",
                                    tint = tokens.textPrimary,
                                    modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                )
                            }
                        }

                        // Two-row clean Search & Zoom bar on medium/narrow tablets (< 960dp) so titles & buttons never crowd
                        if (!isCompactPhone && adaptive.windowWidth < 960.dp) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (adaptive.isTablet) 14.dp else 10.dp,
                                        end = if (adaptive.isTablet) 14.dp else 10.dp,
                                        bottom = 8.dp
                                    )
                            ) {
                                CanvasSearchFieldPill(
                                    query = canvasSearchQuery,
                                    matchCount = matchingItems.size,
                                    onQueryChange = { canvasSearchQuery = it },
                                    onNextMatch = {
                                        if (matchingItems.isNotEmpty()) {
                                            val next = (searchMatchCursor + 1) % matchingItems.size
                                            searchMatchCursor = next
                                            focusOnItem(matchingItems[next])
                                        }
                                    },
                                    onClear = { canvasSearchQuery = "" },
                                    onFocusChange = { isSearchFocused = it },
                                    modifier = Modifier.weight(1f)
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GlassCircleIconButton(
                                        onClick = { applyButtonZoom(0.82f) },
                                        visualSize = adaptive.canvasHeaderIconVisualSize,
                                        modifier = Modifier.testTag("zoom_out_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Remove,
                                            contentDescription = "تصغير",
                                            tint = tokens.textPrimary,
                                            modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                        )
                                    }

                                    ZoomPercentText(
                                        zoomScaleProvider = { zoomScale },
                                        fontWeight = FontWeight.SemiBold,
                                        color = tokens.textPrimary,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )

                                    GlassCircleIconButton(
                                        onClick = { applyButtonZoom(1.22f) },
                                        visualSize = adaptive.canvasHeaderIconVisualSize,
                                        modifier = Modifier.testTag("zoom_in_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "تكبير",
                                            tint = tokens.textPrimary,
                                            modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                        )
                                    }

                                    GlassCircleIconButton(
                                        onClick = {
                                            userInteractedCamera = false
                                            focusOnNearestCluster(items)
                                        },
                                        visualSize = adaptive.canvasHeaderIconVisualSize,
                                        modifier = Modifier.testTag("reset_view_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CenterFocusStrong,
                                            contentDescription = "تركيز على العناصر",
                                            tint = tokens.textPrimary,
                                            modifier = Modifier.size(if (adaptive.isTablet) 20.dp else 18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Compact-Phone expandable Search & Zoom bar row
                        if (isCompactPhone && (showCompactSearchBar || canvasSearchQuery.isNotBlank())) {
                            CanvasSearchFieldPill(
                                query = canvasSearchQuery,
                                matchCount = matchingItems.size,
                                onQueryChange = { canvasSearchQuery = it },
                                onNextMatch = {
                                    if (matchingItems.isNotEmpty()) {
                                        val next = (searchMatchCursor + 1) % matchingItems.size
                                        searchMatchCursor = next
                                        focusOnItem(matchingItems[next])
                                    }
                                },
                                onClear = {
                                    canvasSearchQuery = ""
                                    showCompactSearchBar = false
                                },
                                onFocusChange = { isSearchFocused = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Compact-Phone floating Zoom strip directly under top bar
                if (isCompactPhone) {
                    GlassCard(
                        elevated = true,
                        shape = CircleShape,
                        elevation = 8.dp,
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            GlassCircleIconButton(
                                onClick = { applyButtonZoom(0.82f) },
                                visualSize = 32.dp,
                                modifier = Modifier.testTag("zoom_out_button")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "تصغير", tint = tokens.textPrimary, modifier = Modifier.size(16.dp))
                            }
                            ZoomPercentText(
                                zoomScaleProvider = { zoomScale },
                                color = tokens.textPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            GlassCircleIconButton(
                                onClick = { applyButtonZoom(1.22f) },
                                visualSize = 32.dp,
                                modifier = Modifier.testTag("zoom_in_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "تكبير", tint = tokens.textPrimary, modifier = Modifier.size(16.dp))
                            }
                            GlassCircleIconButton(
                                onClick = {
                                    userInteractedCamera = false
                                    focusOnNearestCluster(items)
                                },
                                visualSize = 32.dp,
                                modifier = Modifier.testTag("reset_view_button")
                            ) {
                                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "تركيز على العناصر", tint = tokens.textPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Compact Linking Guidance Overlay (matches Export guidance proportions on phones & tablets)
                AnimatedVisibility(
                    visible = isLinkingMode,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    GlassCard(
                        elevated = true,
                        shape = RoundedCornerShape(20.dp),
                        elevation = 12.dp,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .testTag("linking_guidance_overlay")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                tint = tokens.palette.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (pendingLinkSourceId == null) {
                                    "اختر العنصر الأول لبدء الربط"
                                } else {
                                    "اختر العنصر الثاني لإتمام الربط (يمكنك تحريك السبورة)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = tokens.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            TextButton(
                                onClick = {
                                    isLinkingMode = false
                                    pendingLinkSourceId = null
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("cancel_link_mode_button")
                            ) {
                                Text(
                                    text = "إلغاء",
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.palette.secondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                // Compact Region Export Guidance Prompt (kept below top bar so it never collides with bottom dock/music buttons)
                if (isRegionSelectMode) {
                    GlassCard(
                        elevated = true,
                        shape = RoundedCornerShape(20.dp),
                        elevation = 12.dp,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .widthIn(max = 520.dp)
                            .testTag("region_export_guidance_overlay")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (isVideoExportMode) Icons.Rounded.Videocam else Icons.Rounded.Crop,
                                contentDescription = null,
                                tint = if (isVideoExportMode) Color(0xFF0277BD) else Color(0xFFD84359),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isVideoExportMode) {
                                    "اسحب بإصبعك لتحديد الفيديو أو المقاطع الصوتية"
                                } else {
                                    "اسحب بإصبعك بأي اتجاه أو زاوية لتحديد مساحة التصدير"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = tokens.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            TextButton(
                                onClick = {
                                    regionRectScreen = null
                                    isRegionSelectMode = false
                                    isVideoExportMode = false
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("cancel_region_export_button")
                            ) {
                                Text(
                                    text = "إلغاء",
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.palette.secondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                // Compact non-blocking Video Export Progress Pill (stays properly sized on phones)
                AnimatedVisibility(
                    visible = videoExportProgress.isExporting,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    GlassCard(
                        elevated = true,
                        shape = RoundedCornerShape(20.dp),
                        elevation = 12.dp,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .testTag("video_export_progress_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = tokens.palette.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "جارٍ تصدير الفيديو ${(videoExportProgress.progress * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            LinearProgressIndicator(
                                progress = { videoExportProgress.progress.coerceIn(0f, 1f) },
                                color = tokens.palette.primary,
                                trackColor = tokens.palette.primary.copy(alpha = 0.2f),
                                modifier = Modifier
                                    .widthIn(min = 44.dp, max = 72.dp)
                                    .height(5.dp)
                                    .clip(CircleShape)
                            )
                            IconButton(
                                onClick = onCancelVideoExport,
                                modifier = Modifier.testTag("cancel_video_export_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "إلغاء تصدير الفيديو",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Contextual Toolbar floats directly ABOVE the selected item (or right under header if item sits near top edge)
            }

            // Floating Selected Item Contextual Toolbar positioned directly above selected item (LTR physical TopStart origin + RTL content inside)
            val activeSelected = selectedItem
            if (activeSelected != null && !isLinkingMode && !isRegionSelectMode && viewportSize.width > 0 && viewportSize.height > 0) {
                var measuredBarSize by remember { mutableStateOf(IntSize.Zero) }
                val fallbackBarWidthPx = with(density) { 300.dp.toPx() }
                val fallbackBarHeightPx = with(density) { 54.dp.toPx() }
                val fallbackTopPx = with(density) { if (isCompactPhone) 144.dp.toPx() else 98.dp.toPx() }
                val fallbackBottomReservePx = with(density) { 128.dp.toPx() }
                val minTopPx = if (topHeaderHeightPx > 0) topHeaderHeightPx + with(density) { 6.dp.toPx() } else fallbackTopPx
                val bottomReservePx = if (bottomDockHeightPx > 0) bottomDockHeightPx + with(density) { 6.dp.toPx() } else fallbackBottomReservePx
                val sideMarginPx = with(density) { 12.dp.toPx() }
                val gapPx = with(density) { 10.dp.toPx() }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        GlassCard(
                            elevated = true,
                            shape = RoundedCornerShape(24.dp),
                            elevation = 14.dp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset {
                                    // Read panOffset/zoomScale strictly inside Layout phase so panning never recomposes CanvasScreen
                                    val livePos = liveItemWorldPos(activeSelected)
                                    val barWidthPx = if (measuredBarSize.width > 0) measuredBarSize.width.toFloat() else fallbackBarWidthPx
                                    val barHeightPx = if (measuredBarSize.height > 0) measuredBarSize.height.toFloat() else fallbackBarHeightPx
                                    val maxBottomPx = (viewportSize.height - bottomReservePx - barHeightPx).coerceAtLeast(minTopPx)
                                    val (targetX, targetY) = computeSelectedToolbarOffset(
                                        itemX = livePos.x,
                                        itemY = livePos.y,
                                        itemWidth = activeSelected.width,
                                        itemHeight = activeSelected.height,
                                        panOffsetX = panOffset.x,
                                        panOffsetY = panOffset.y,
                                        zoomScale = zoomScale,
                                        densityPx = densityPx,
                                        viewportWidthPx = viewportSize.width,
                                        viewportHeightPx = viewportSize.height,
                                        barWidthPx = barWidthPx,
                                        barHeightPx = barHeightPx,
                                        minTopPx = minTopPx,
                                        maxBottomPx = maxBottomPx,
                                        sideMarginPx = sideMarginPx,
                                        gapPx = gapPx
                                    )
                                    IntOffset(targetX.roundToInt(), targetY.roundToInt())
                                }
                                .widthIn(max = (adaptive.windowWidth - 24.dp).coerceAtLeast(220.dp))
                                .onSizeChanged { measuredBarSize = it }
                                .testTag("selected_item_toolbar")
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = if (isCompactPhone) 6.dp else 10.dp, vertical = 3.dp)
                                ) {
                                    if (activeSelected.title.isNotBlank() && (!isCompactPhone || adaptive.windowWidth >= 400.dp)) {
                                        Text(
                                            text = activeSelected.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .widthIn(max = if (isCompactPhone) 64.dp else 96.dp)
                                                .padding(end = 4.dp)
                                        )
                                    }
                                    if (activeSelected.itemType == BoardItemType.PAPER_NOTE ||
                                        activeSelected.itemType == BoardItemType.STICKY_NOTE ||
                                        activeSelected.itemType == BoardItemType.CLIPPING ||
                                        activeSelected.itemType == BoardItemType.AUDIO ||
                                        activeSelected.itemType == BoardItemType.UPLOADED_AUDIO
                                    ) {
                                        IconButton(
                                            onClick = {
                                                if (activeSelected.itemType == BoardItemType.AUDIO ||
                                                    activeSelected.itemType == BoardItemType.UPLOADED_AUDIO
                                                ) {
                                                    editingAudioItem = activeSelected
                                                } else {
                                                    editingItem = activeSelected
                                                }
                                            },
                                            modifier = Modifier.testTag("edit_selected_item_button")
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "تعديل العنصر", tint = tokens.palette.primary)
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            isLinkingMode = true
                                            pendingLinkSourceId = activeSelected.id
                                        },
                                        modifier = Modifier.testTag("link_selected_item_button")
                                    ) {
                                        Icon(Icons.Rounded.Link, contentDescription = "ربط بخيط", tint = tokens.palette.secondary)
                                    }
                                    IconButton(
                                        onClick = { inspectLinksItem = activeSelected },
                                        modifier = Modifier.testTag("inspect_links_button")
                                    ) {
                                        Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "عرض الروابط", tint = tokens.textPrimary)
                                    }
                                    IconButton(
                                        onClick = { onCopyItem(activeSelected) },
                                        modifier = Modifier.testTag("copy_selected_item_button")
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ", tint = tokens.textPrimary)
                                    }
                                    IconButton(
                                        onClick = { deleteItemImmediately(activeSelected) },
                                        modifier = Modifier.testTag("delete_selected_item_button")
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Busy Progress Overlay
            if (isBusy) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    GlassCard(elevated = true, shape = RoundedCornerShape(20.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("جارٍ المعالجة...", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }

            // 4. Bottom Floating Frosted Glass Capsule Dock (modern 3D glass squircle buttons)
            val isSelectModeActive = !isLinkingMode && !isRegionSelectMode
            GlassCard(
                elevated = true,
                shape = RoundedCornerShape(adaptive.canvasDockCornerRadius),
                elevation = 18.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { bottomDockHeightPx = it.height }
                    .navigationBarsPadding()
                    .padding(horizontal = adaptive.canvasHeaderPaddingH, vertical = adaptive.canvasHeaderPaddingV)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(adaptive.canvasDockItemSpacing),
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(
                            horizontal = adaptive.canvasDockHorizontalPadding,
                            vertical = adaptive.canvasDockVerticalPadding
                        )
                ) {
                    CanvasDockAction(
                        icon = Icons.Rounded.NearMe,
                        label = "تحديد",
                        active = isSelectModeActive,
                        accentColor = tokens.palette.primary,
                        isPrimaryAction = true,
                        onClick = {
                            val wasOtherMode = isLinkingMode || isRegionSelectMode
                            isLinkingMode = false
                            pendingLinkSourceId = null
                            regionRectScreen = null
                            isRegionSelectMode = false
                            isVideoExportMode = false
                            tappedLinkId = null
                            if (!wasOtherMode) {
                                if (items.isEmpty()) {
                                    onNotify("أضف عنصراً أولاً")
                                } else {
                                    onNotify("وضع التحديد مفعّل")
                                }
                            }
                        },
                        testTag = "dock_select_button"
                    )

                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .width(1.dp)
                            .height(34.dp)
                            .background(tokens.glassBorderEnd.copy(alpha = 0.7f))
                    )

                    CanvasDockAction(
                        icon = Icons.Rounded.Image,
                        label = "صورة",
                        active = false,
                        accentColor = Color(0xFF0097A7),
                        onClick = {
                            isLinkingMode = false
                            pendingLinkSourceId = null
                            regionRectScreen = null
                            isRegionSelectMode = false
                            isVideoExportMode = false
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        testTag = "dock_image_button"
                    )

                    CanvasDockAction(
                        icon = Icons.Rounded.Mic,
                        label = "صوت",
                        active = showAudioDialog,
                        accentColor = Color(0xFFE55934),
                        onClick = {
                            isLinkingMode = false
                            pendingLinkSourceId = null
                            regionRectScreen = null
                            isRegionSelectMode = false
                            isVideoExportMode = false
                            showAudioDialog = true
                        },
                        testTag = "dock_audio_button"
                    )

                    CanvasDockAction(
                        icon = Icons.Rounded.MusicNote,
                        label = "مقطع",
                        active = pendingAudioUpload != null,
                        accentColor = Color(0xFF00897B),
                        onClick = {
                            isLinkingMode = false
                            pendingLinkSourceId = null
                            regionRectScreen = null
                            isRegionSelectMode = false
                            isVideoExportMode = false
                            audioFilePickerLauncher.launch(arrayOf("audio/*"))
                        },
                        testTag = "dock_upload_audio_button"
                    )

                    CanvasDockAction(
                        icon = Icons.Rounded.VideoLibrary,
                        label = "فيديو",
                        active = false,
                        accentColor = Color(0xFF2E7D32),
                        onClick = {
                            isLinkingMode = false
                            pendingLinkSourceId = null
                            regionRectScreen = null
                            isRegionSelectMode = false
                            isVideoExportMode = false
                            videoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        testTag = "dock_video_button"
                    )

                    CanvasDockAction(
                        icon = Icons.Rounded.Description,
                        label = "قصاصة",
                        active = showNoteCreator == BoardItemType.CLIPPING,
                        accentColor = Color(0xFF0F9D75),
                        onClick = { showNoteCreator = BoardItemType.CLIPPING },
                        testTag = "dock_clipping_button"
                    )

                    CanvasDockAction(
                        icon = Icons.AutoMirrored.Rounded.NoteAdd,
                        label = "ملاحظة",
                        active = showNoteCreator == BoardItemType.STICKY_NOTE,
                        accentColor = Color(0xFFD9820B),
                        onClick = { showNoteCreator = BoardItemType.STICKY_NOTE },
                        testTag = "add_item_menu_button"
                    )

                    CanvasDockAction(
                        icon = Icons.Rounded.Link,
                        label = "ربط",
                        active = isLinkingMode,
                        accentColor = Color(0xFF1976D2),
                        onClick = {
                            regionRectScreen = null
                            isRegionSelectMode = false
                            isVideoExportMode = false
                            val next = !isLinkingMode
                            isLinkingMode = next
                            pendingLinkSourceId = if (next) selectedItemId else null
                        },
                        testTag = "toolbar_link_button"
                    )

                    CanvasDockAction(
                        icon = Icons.Rounded.Crop,
                        label = "تصدير",
                        active = isRegionSelectMode && !isVideoExportMode,
                        accentColor = Color(0xFFD84359),
                        onClick = {
                            isLinkingMode = false
                            pendingLinkSourceId = null
                            regionRectScreen = null
                            if (isRegionSelectMode && !isVideoExportMode) {
                                isRegionSelectMode = false
                            } else {
                                isVideoExportMode = false
                                isRegionSelectMode = true
                            }
                        },
                        testTag = "toolbar_region_export_button"
                    )

                    CanvasDockAction(
                        icon = Icons.Rounded.Videocam,
                        label = "تصدير فيديو",
                        active = isRegionSelectMode && isVideoExportMode,
                        accentColor = Color(0xFF0277BD),
                        onClick = {
                            isLinkingMode = false
                            pendingLinkSourceId = null
                            regionRectScreen = null
                            if (videoExportProgress.isExporting) {
                                isRegionSelectMode = false
                                isVideoExportMode = false
                                onNotify("يوجد تصدير قيد التنفيذ حالياً")
                            } else if (isRegionSelectMode && isVideoExportMode) {
                                isRegionSelectMode = false
                                isVideoExportMode = false
                            } else if (visibleItems.none {
                                    it.itemType == BoardItemType.VIDEO ||
                                        it.itemType == BoardItemType.AUDIO ||
                                        it.itemType == BoardItemType.UPLOADED_AUDIO
                                }
                            ) {
                                isRegionSelectMode = false
                                isVideoExportMode = false
                                onNotify("يجب وجود فيديو أو مقطع صوتي داخل السبورة أولاً")
                            } else {
                                isVideoExportMode = true
                                isRegionSelectMode = true
                            }
                        },
                        testTag = "toolbar_video_export_button"
                    )

                    if (copiedItemTemplate != null) {
                        CanvasDockAction(
                            icon = Icons.Rounded.ContentPaste,
                            label = "لصق",
                            active = false,
                            accentColor = tokens.palette.secondary,
                            onClick = {
                                val c = findOpenSpotInCurrentView()
                                onPasteItem(c.x, c.y)
                            },
                            testTag = "toolbar_paste_button"
                        )
                    }
                }
            }

            // 5. Floating Bottom-End Quick Music Play/Pause & Mute Pills
            // Automatically lift above the measured bottom dock on phones and tablets (< 1200dp)
            // so the floating music buttons never cover dock actions like "تصدير فيديو" or "لصق".
            val liftMusicAboveDock = isCompactPhone || adaptive.windowWidth < 1200.dp
            val musicBottomModifier = if (liftMusicAboveDock && bottomDockHeightPx > 0) {
                Modifier.padding(
                    end = adaptive.musicEndMargin,
                    bottom = with(density) { bottomDockHeightPx.toDp() } + 8.dp
                )
            } else {
                Modifier
                    .navigationBarsPadding()
                    .padding(
                        end = adaptive.musicEndMargin,
                        bottom = if (liftMusicAboveDock) adaptive.musicBottomMarginCompactCanvas else adaptive.musicBottomMarginWideCanvas
                    )
            }
            FloatingMusicControls(
                isPlaying = isMusicPlaying,
                isMuted = isMusicMuted,
                onToggleMute = onToggleMusicMute,
                onTogglePlayPause = onToggleMusic,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(musicBottomModifier)
            )
        }
    }

    // --- Dialogs ---
    showNoteCreator?.let { noteType ->
        val (itemW, itemH) = when (noteType) {
            BoardItemType.CLIPPING -> 216f to 212f
            BoardItemType.STICKY_NOTE -> 228f to 188f
            else -> 248f to 220f
        }
        val spot = findOpenSpotInCurrentView(itemW, itemH)
        NoteEditorDialog(
            initialItem = null,
            initialType = noteType,
            onDismiss = { showNoteCreator = null },
            onSave = { title, body, chosenType, designIdx ->
                onAddNote(chosenType, title, body, designIdx, spot.x, spot.y) { created ->
                    showNoteCreator = null
                    selectedItemId = created.id
                }
            }
        )
    }

    editingItem?.let { target ->
        NoteEditorDialog(
            initialItem = target,
            initialType = target.itemType,
            onDismiss = { editingItem = null },
            onSave = { title, body, chosenType, designIdx ->
                onUpdateNote(target, title, body, chosenType, designIdx) {
                    editingItem = null
                }
            }
        )
    }

    editingAudioItem?.let { target ->
        AudioTitleEditorDialog(
            dialogTitle = "تعديل عنوان الصوت",
            initialTitle = target.title,
            suggestedPlaceholder = target.title.ifBlank { "مقطع صوتي" },
            confirmLabel = "حفظ",
            durationMs = target.audioDurationMs,
            onDismiss = { editingAudioItem = null },
            onSave = { newTitle ->
                onRenameItemTitle(target, newTitle) {
                    editingAudioItem = null
                }
            }
        )
    }

    pendingAudioUpload?.let { info ->
        val spot = findOpenSpotInCurrentView(248f, 96f)
        AudioTitleEditorDialog(
            dialogTitle = "تسمية المقطع الصوتي",
            initialTitle = info.suggestedTitle,
            suggestedPlaceholder = info.suggestedTitle,
            confirmLabel = "إضافة إلى اللوحة",
            durationMs = info.durationMs,
            onDismiss = {
                onDiscardStagedAudio(info.path)
                pendingAudioUpload = null
            },
            onSave = { chosenTitle ->
                onConfirmUploadedAudio(info, chosenTitle, spot.x, spot.y) { created ->
                    pendingAudioUpload = null
                    selectedItemId = created.id
                }
            }
        )
    }

    if (showAudioDialog) {
        val spot = findOpenSpotInCurrentView(232f, 78f)
        val audioCount = remember(items) { items.count { it.itemType == BoardItemType.AUDIO } }
        AudioRecorderDialog(
            state = recorderState,
            suggestedDefaultTitle = "تسجيل صوتي ${audioCount + 1}",
            onStartRecording = onStartAudioRecord,
            onStopRecording = onStopAudioRecord,
            onTogglePreview = onToggleAudioPreview,
            onSeekPreview = onSeekAudioPreview,
            onReRecord = onReRecordAudio,
            onDiscardAndClose = {
                onDiscardAudioRecord()
                showAudioDialog = false
            },
            onSave = { title ->
                onSaveAudioRecord(title, spot.x, spot.y) {
                    showAudioDialog = false
                }
            }
        )
    }

    inspectLinksItem?.let { target ->
        ItemLinksDialog(
            targetItem = target,
            allItems = visibleItems,
            links = links,
            onDeleteLink = onDeleteLink,
            onAddAnotherLink = {
                isLinkingMode = true
                pendingLinkSourceId = target.id
            },
            onDismiss = { inspectLinksItem = null }
        )
    }

    tappedLink?.let { link ->
        val itemMap = remember(visibleItems) { visibleItems.associateBy { it.id } }
        val fromItem = itemMap[link.fromItemId]
        val toItem = itemMap[link.toItemId]
        val fromLabel = fromItem?.title?.takeIf { it.isNotBlank() }
            ?: fromItem?.content?.take(18)?.takeIf { it.isNotBlank() }
            ?: "عنصر"
        val toLabel = toItem?.title?.takeIf { it.isNotBlank() }
            ?: toItem?.content?.take(18)?.takeIf { it.isNotBlank() }
            ?: "عنصر"
        ThreadOptionsDialog(
            link = link,
            fromLabel = fromLabel,
            toLabel = toLabel,
            onRandomizeStyle = { onRandomizeLinkStyle(link.id) },
            onDeleteLink = {
                onDeleteLink(link.id)
                tappedLinkId = null
            },
            onDismiss = { tappedLinkId = null }
        )
    }

    exportedImageResult?.let { result ->
        ExportSuccessDialog(
            result = result,
            onDismiss = onClearExportResult
        )
    }

    exportedVideoResult?.let { result ->
        VideoExportSuccessDialog(
            result = result,
            onDismiss = onClearExportVideoResult
        )
    }

    pendingMediaExportChoice?.let { choice ->
        ExportMediaTypeChoiceDialog(
            videoCount = choice.videos.size,
            audioCount = choice.audios.size,
            onChooseVideo = { onChooseMediaExportType(true) },
            onChooseAudio = { onChooseMediaExportType(false) },
            onDismiss = onDismissMediaExportChoice
        )
    }

    pendingVideoOrderRequest?.let { req ->
        VideoOrderSelectionDialog(
            videos = req.videos,
            onDismiss = onDismissVideoExportOrder,
            onConfirm = onConfirmVideoExportOrder,
            onPauseBackgroundAudio = onPauseAllPlaybackForPreview
        )
    }

    pendingAudioOrderRequest?.let { req ->
        AudioOrderSelectionDialog(
            audios = req.audios,
            onDismiss = onDismissAudioExportOrder,
            onConfirm = onConfirmAudioExportOrder,
            onPauseBackgroundAudio = onPauseAllPlaybackForPreview
        )
    }

    if (showShortcutHelp && allowKeyboardShortcuts) {
        AlertDialog(
            onDismissRequest = { showShortcutHelp = false },
            title = { Text("اختصارات لوحة المفاتيح") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ctrl + Z / Ctrl + Shift + Z : تراجع / إعادة")
                    Text("Ctrl + C : نسخ العنصر المحدد")
                    Text("Ctrl + V : لصق العنصر")
                    Text("Ctrl + D : تكرار العنصر المحدد")
                    Text("Delete : حذف العنصر المحدد")
                    Text("Ctrl + / - / 0 : تكبير / تصغير / تركيز على العناصر")
                    Text("الأسهم : تحريك السبورة (ومع Shift لتحريك العنصر)")
                }
            },
            confirmButton = {
                TextButton(onClick = { showShortcutHelp = false }) { Text("إغلاق") }
            }
        )
    }
}

@Composable
private fun CanvasSearchFieldPill(
    query: String,
    matchCount: Int,
    onQueryChange: (String) -> Unit,
    onNextMatch: () -> Unit,
    onClear: () -> Unit,
    onFocusChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    DisposableEffect(Unit) { onDispose { onFocusChange(false) } }
    val tokens = LocalGlassTokens.current
    Surface(
        shape = CircleShape,
        color = if (tokens.isDark) Color(0x991C3644) else Color(0xE6FFFFFF),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (query.isNotBlank()) tokens.palette.primary.copy(alpha = 0.5f)
            else Color.White.copy(alpha = 0.85f)
        ),
        modifier = modifier.heightIn(min = 42.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = tokens.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.weight(1f)
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "بحث في العناوين وال...",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = tokens.textPrimary),
                    cursorBrush = SolidColor(tokens.palette.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onFocusChange(it.isFocused) }
                        .testTag("canvas_search_input")
                )
            }
            if (query.isNotBlank()) {
                if (matchCount > 0) {
                    Text(
                        text = "$matchCount",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.palette.primary,
                        modifier = Modifier
                            .clickable(onClick = onNextMatch)
                            .padding(horizontal = 4.dp)
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "مسح البحث",
                    tint = tokens.textSecondary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(16.dp)
                        .clickable(onClick = onClear)
                )
            }
        }
    }
}

@Composable
private fun CanvasDockAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    isPrimaryAction: Boolean = false
) {
    val tokens = LocalGlassTokens.current
    val adaptive = LocalAdaptiveSpec.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "dock_btn_scale"
    )
    val tileSize = if (isPrimaryAction) adaptive.canvasDockPrimaryTile else adaptive.canvasDockTile
    val iconSize = if (isPrimaryAction) adaptive.canvasDockPrimaryIcon else adaptive.canvasDockIcon
    val tileShape = RoundedCornerShape(if (adaptive.isTablet) 16.dp else 14.dp)

    val inactiveTop = if (tokens.isDark) Color(0xCC24414F) else Color(0xEBFFFFFF)
    val inactiveBottom = accentColor.copy(alpha = if (tokens.isDark) 0.24f else 0.14f)
    val activeTop = accentColor
    val activeBottom = Color(
        red = (accentColor.red * 0.78f).coerceIn(0f, 1f),
        green = (accentColor.green * 0.78f).coerceIn(0f, 1f),
        blue = (accentColor.blue * 0.88f).coerceIn(0f, 1f),
        alpha = 1f
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .scale(pressScale)
            .defaultMinSize(
                minWidth = adaptive.canvasDockMinItemWidth,
                minHeight = adaptive.canvasDockMinItemHeight
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = if (adaptive.isTablet) 6.dp else 4.dp, vertical = 3.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(tileSize)
                .shadow(
                    elevation = if (active) 10.dp else 4.dp,
                    shape = tileShape,
                    ambientColor = accentColor.copy(alpha = if (active) 0.55f else 0.24f),
                    spotColor = accentColor.copy(alpha = if (active) 0.55f else 0.24f)
                )
                .clip(tileShape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = if (active) listOf(activeTop, activeBottom) else listOf(inactiveTop, inactiveBottom)
                    )
                )
                .border(
                    width = if (active) 1.5.dp else 1.2.dp,
                    brush = Brush.verticalGradient(
                        colors = if (active) {
                            listOf(Color.White.copy(alpha = 0.88f), accentColor.copy(alpha = 0.65f))
                        } else {
                            listOf(
                                Color.White.copy(alpha = if (tokens.isDark) 0.40f else 0.96f),
                                accentColor.copy(alpha = if (tokens.isDark) 0.42f else 0.34f)
                            )
                        }
                    ),
                    shape = tileShape
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color.White else accentColor,
                modifier = Modifier.size(iconSize)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active || isPrimaryAction) FontWeight.Bold else FontWeight.SemiBold,
            color = if (active) accentColor else tokens.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Hit-tests tapped screen coordinate against 10 thread styles using 20-segment curve sampling.
 */
private fun findHitLink(
    tapScreen: Offset,
    itemMap: Map<String, BoardItemEntity>,
    links: List<BoardLinkEntity>,
    panOffset: Offset,
    zoomScale: Float,
    densityPx: Float,
    hitThresholdPx: Float,
    livePosProvider: (BoardItemEntity) -> Offset
): BoardLinkEntity? {
    if (links.isEmpty()) return null
    val scalePx = densityPx * zoomScale
    var bestLink: BoardLinkEntity? = null
    var bestDist = hitThresholdPx

    for (k in links.indices) {
        val link = links[k]
        val rawFrom = itemMap[link.fromItemId] ?: continue
        val rawTo = itemMap[link.toItemId] ?: continue
        val posFrom = livePosProvider(rawFrom)
        val posTo = livePosProvider(rawTo)

        // Fast AABB reject before computing anchors or sampling 20 curve segments
        val pad = hitThresholdPx + max(abs(link.curveOffset) * 0.9f, 120f) * scalePx
        val minSX = panOffset.x + min(posFrom.x, posTo.x) * scalePx - pad
        val maxSX = panOffset.x + max(posFrom.x + rawFrom.width, posTo.x + rawTo.width) * scalePx + pad
        if (tapScreen.x < minSX || tapScreen.x > maxSX) continue
        val minSY = panOffset.y + min(posFrom.y, posTo.y) * scalePx - pad
        val maxSY = panOffset.y + max(posFrom.y + rawFrom.height, posTo.y + rawTo.height) * scalePx + pad
        if (tapScreen.y < minSY || tapScreen.y > maxSY) continue

        val liveFrom = if (posFrom.x == rawFrom.x && posFrom.y == rawFrom.y) rawFrom else rawFrom.copy(x = posFrom.x, y = posFrom.y)
        val liveTo = if (posTo.x == rawTo.x && posTo.y == rawTo.y) rawTo else rawTo.copy(x = posTo.x, y = posTo.y)

        val aWorld = computeFixedPinAnchor(liveFrom, link.fromAnchorX, link.fromAnchorY, liveTo)
        val bWorld = computeFixedPinAnchor(liveTo, link.toAnchorX, link.toAnchorY, liveFrom)
        val start = Offset(panOffset.x + aWorld.x * scalePx, panOffset.y + aWorld.y * scalePx)
        val end = Offset(panOffset.x + bWorld.x * scalePx, panOffset.y + bWorld.y * scalePx)

        val mid2D = computeThreadControlPoint(
            start = Point2D(start.x, start.y),
            end = Point2D(end.x, end.y),
            curveOffset = link.curveOffset,
            styleIndex = link.styleIndex,
            scalePx = scalePx
        )
        val mid = Offset(mid2D.x, mid2D.y)

        val steps = 20
        var prevPt = start
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val bx = (1 - t) * (1 - t) * start.x + 2 * (1 - t) * t * mid.x + t * t * end.x
            val by = (1 - t) * (1 - t) * start.y + 2 * (1 - t) * t * mid.y + t * t * end.y
            val pt = Offset(bx, by)
            val segDist = pointToSegmentDistance(tapScreen, prevPt, pt)
            if (segDist < bestDist) {
                bestDist = segDist
                bestLink = link
            }
            prevPt = pt
        }
    }
    return bestLink
}

private fun pointToSegmentDistance(p: Offset, a: Offset, b: Offset): Float {
    val abX = b.x - a.x
    val abY = b.y - a.y
    val lenSq = abX * abX + abY * abY
    if (lenSq < 0.001f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * abX + (p.y - a.y) * abY) / lenSq).coerceIn(0f, 1f)
    val projX = a.x + t * abX
    val projY = a.y + t * abY
    return hypot(p.x - projX, p.y - projY)
}

internal fun computeCanvasMediaDecodeCapPx(
    item: BoardItemEntity,
    densityPx: Float,
    isSelected: Boolean,
    isCrowdedViewport: Boolean,
    isAnyVideoPlaying: Boolean,
    cache: MutableMap<String, Int>
): Int {
    val cached = cache[item.id]
    if (item.itemType == BoardItemType.VIDEO) {
        val target = cached ?: if (isAnyVideoPlaying || isCrowdedViewport) 640 else 960
        cache[item.id] = target
        return target
    }
    if (item.itemType != BoardItemType.IMAGE) {
        return 960
    }
    if (isSelected) {
        // Keep selected image crisp up to 2048px (4x less RAM/GPU than 4096px) without downgrading later.
        val selectedCap = maxOf(cached ?: 0, 2048)
        cache[item.id] = selectedCap
        return selectedCap
    }
    // Reuse cached decode size so toggling playback or crossing crowded threshold never causes decode thrashing.
    if (cached != null) return cached

    val maxCardPx = max(item.width, item.height) * densityPx.coerceAtLeast(1f)
    val bucket = when {
        maxCardPx <= 520f -> 768
        maxCardPx <= 820f -> 1024
        else -> 1280
    }
    val cap = if (isAnyVideoPlaying || isCrowdedViewport) min(bucket, 1024) else bucket
    cache[item.id] = cap
    return cap
}

/**
 * Draws a thin, smooth, genuinely 3D matte frosted-glass thread strand that naturally tilts with any
 * diagonal movement angle and contains zero sinusoidal wiggling or zigzag distortion.
 */
private fun DrawScope.drawDetectiveThreadStrand(
    start: Offset,
    end: Offset,
    link: BoardLinkEntity,
    zoomScale: Float,
    densityPx: Float,
    shadowColor: Color,
    isHighlighted: Boolean = false,
    mainPath: Path = Path(),
    secondaryPath: Path = Path(),
    dashEffectCache: MutableMap<Long, PathEffect>? = null,
    simplifiedPass: Boolean = false
) {
    val threadColor = Color(link.colorHex)
    val deepMatteColor = Color(
        red = (threadColor.red * 0.56f).coerceIn(0f, 1f),
        green = (threadColor.green * 0.56f).coerceIn(0f, 1f),
        blue = (threadColor.blue * 0.56f).coerceIn(0f, 1f),
        alpha = 0.84f
    )
    val frostedBodyColor = lerp(threadColor, Color.White, 0.10f).copy(alpha = 0.86f)
    val frostedRimColor = lerp(threadColor, Color.White, 0.45f).copy(alpha = 0.44f)
    val auraColor = threadColor.copy(alpha = 0.16f)

    val scalePx = densityPx * zoomScale
    val style = link.styleIndex.coerceAtLeast(0) % 10
    val baseStroke = when (style) {
        2 -> (1.30f * scalePx).coerceIn(1.0f, 3.4f)
        5 -> (1.00f * scalePx).coerceIn(0.85f, 2.7f)
        8 -> (2.05f * scalePx).coerceIn(1.5f, 5.2f)
        else -> (1.55f * scalePx).coerceIn(1.1f, 4.2f)
    }

    val dx = end.x - start.x
    val dy = end.y - start.y
    val dist = hypot(dx, dy).coerceAtLeast(1f)
    val nx = -dy / dist
    val ny = dx / dist
    val mid2D = computeThreadControlPoint(
        start = Point2D(start.x, start.y),
        end = Point2D(end.x, end.y),
        curveOffset = link.curveOffset,
        styleIndex = link.styleIndex,
        scalePx = scalePx
    )
    val mid = Offset(mid2D.x, mid2D.y)

    fun cachedDash(dashStyle: Int, intervals: FloatArray): PathEffect {
        val qZoom = (zoomScale * 10f).roundToInt().coerceAtLeast(1)
        val key = (dashStyle.toLong() shl 32) or (qZoom.toLong() and 0xFFFF_FFFFL)
        if (dashEffectCache == null) {
            return PathEffect.dashPathEffect(intervals, 0f)
        }
        return dashEffectCache.getOrPut(key) {
            val z = qZoom / 10f
            PathEffect.dashPathEffect(FloatArray(intervals.size) { idx -> intervals[idx] * z }, 0f)
        }
    }

    fun draw3DMatteGlassPath(path: Path, effect: PathEffect? = null, widthMult: Float = 1f) {
        val w = baseStroke * widthMult
        if (isHighlighted) {
            drawPath(
                path,
                Color.White.copy(alpha = 0.65f),
                style = Stroke(w * 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
            )
        }
        // 1. Soft depth cast shadow below
        translate(left = 1.6f * zoomScale, top = 3.0f * zoomScale) {
            if (!simplifiedPass) {
                drawPath(
                    path,
                    shadowColor.copy(alpha = 0.14f),
                    style = Stroke(w * 1.95f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
                )
            }
            drawPath(
                path,
                shadowColor.copy(alpha = 0.22f),
                style = Stroke(w * 1.25f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
            )
        }
        if (!simplifiedPass) {
            // 2. Soft frosted light diffusion halo
            drawPath(
                path,
                auraColor,
                style = Stroke(w * 1.55f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
            )
            // 3. Lower-right 3D cylindrical shaded bevel
            translate(left = 0.38f * w, top = 0.46f * w) {
                drawPath(
                    path,
                    deepMatteColor,
                    style = Stroke(w * 0.92f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
                )
            }
        }
        // 4. Translucent frosted-matte core
        drawPath(
            path,
            frostedBodyColor,
            style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
        )
        if (!simplifiedPass) {
            // 5. Soft upper-left matte bevel edge (non-glossy)
            translate(left = -0.24f * w, top = -0.30f * w) {
                drawPath(
                    path,
                    frostedRimColor,
                    style = Stroke(w * 0.44f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
                )
            }
        }
    }

    mainPath.reset()
    mainPath.moveTo(start.x, start.y)
    mainPath.quadraticTo(mid.x, mid.y, end.x, end.y)

    when (style) {
        1 -> {
            val effect = cachedDash(1, floatArrayOf(10f, 6f))
            draw3DMatteGlassPath(mainPath, effect = effect)
        }
        4 -> {
            draw3DMatteGlassPath(mainPath, widthMult = 0.94f)
            if (!simplifiedPass) {
                val beadCount = (dist / (52f * scalePx)).roundToInt().coerceIn(3, 9)
                val beadR = (2.4f * scalePx).coerceIn(1.7f, 4.8f)
                for (i in 1 until beadCount) {
                    val t = i.toFloat() / beadCount
                    val bx = (1 - t) * (1 - t) * start.x + 2 * (1 - t) * t * mid.x + t * t * end.x
                    val by = (1 - t) * (1 - t) * start.y + 2 * (1 - t) * t * mid.y + t * t * end.y
                    drawMatteGlassSphere(Offset(bx, by), beadR, threadColor, shadowColor)
                }
            }
        }
        5 -> {
            // Smooth dual-filament frosted glass strands (no wiggling/spiral distortion)
            val sep = 1.6f * scalePx
            mainPath.reset()
            mainPath.moveTo(start.x + nx * sep, start.y + ny * sep)
            mainPath.quadraticTo(mid.x + nx * sep, mid.y + ny * sep, end.x + nx * sep, end.y + ny * sep)
            secondaryPath.reset()
            secondaryPath.moveTo(start.x - nx * sep, start.y - ny * sep)
            secondaryPath.quadraticTo(mid.x - nx * sep, mid.y - ny * sep, end.x - nx * sep, end.y - ny * sep)
            draw3DMatteGlassPath(mainPath)
            draw3DMatteGlassPath(secondaryPath)
        }
        6 -> {
            val effect = cachedDash(6, floatArrayOf(7f, 6f))
            draw3DMatteGlassPath(mainPath, effect = effect, widthMult = 1.04f)
        }
        7 -> {
            val effect = cachedDash(7, floatArrayOf(13f, 5.5f, 2.5f, 5.5f))
            draw3DMatteGlassPath(mainPath, effect = effect)
        }
        else -> {
            draw3DMatteGlassPath(mainPath)
        }
    }
}

private fun DrawScope.drawMatteGlassSphere(
    center: Offset,
    radius: Float,
    baseColor: Color,
    shadowColor: Color
) {
    val lightTone = lerp(baseColor, Color.White, 0.36f).copy(alpha = 0.92f)
    val midTone = baseColor.copy(alpha = 0.88f)
    val shadeTone = Color(
        red = (baseColor.red * 0.56f).coerceIn(0f, 1f),
        green = (baseColor.green * 0.56f).coerceIn(0f, 1f),
        blue = (baseColor.blue * 0.56f).coerceIn(0f, 1f),
        alpha = 0.92f
    )
    drawCircle(
        color = shadowColor.copy(alpha = 0.24f),
        radius = radius * 1.22f,
        center = center + Offset(radius * 0.28f, radius * 0.45f)
    )
    drawCircle(
        color = shadeTone,
        radius = radius * 1.02f,
        center = center + Offset(0f, radius * 0.14f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to lightTone,
                0.58f to midTone,
                1f to shadeTone
            ),
            center = center - Offset(radius * 0.30f, radius * 0.30f),
            radius = radius * 1.35f
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.32f),
        radius = radius,
        center = center,
        style = Stroke(width = (radius * 0.16f).coerceAtLeast(0.7f))
    )
}

private fun DrawScope.drawDetectivePin(
    center: Offset,
    pinColor: Color,
    zoomScale: Float,
    densityPx: Float,
    shadowColor: Color
) {
    val pinR = (3.9f * densityPx * zoomScale).coerceIn(2.6f, 7.5f)
    drawMatteGlassSphere(center, pinR, pinColor, shadowColor)
}

@Composable
private fun ZoomPercentText(
    zoomScaleProvider: () -> Float,
    color: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null
) {
    val currentProvider by rememberUpdatedState(zoomScaleProvider)
    val zoomPercent by remember {
        derivedStateOf { (currentProvider() * 100f).roundToInt() }
    }
    Text(
        text = "$zoomPercent%",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = fontWeight,
        color = color,
        modifier = modifier
    )
}

@Composable
private fun CanvasBoardItemNode(
    item: BoardItemEntity,
    livePosProvider: (BoardItemEntity) -> Offset,
    panOffsetProvider: () -> Offset,
    zoomScaleProvider: () -> Float,
    densityPx: Float,
    isSelected: Boolean,
    isPendingLinkSource: Boolean,
    isSearchHighlighted: Boolean,
    isAudioPlaying: Boolean,
    audioPositionMs: Long,
    isVideoPlaying: Boolean,
    videoResumePositionMs: Long,
    imageDecodeCapPx: Int,
    onToggleAudio: () -> Unit,
    onVideoPlaybackEnded: () -> Unit,
    onVideoPositionChanged: (Long) -> Unit
) {
    val tokens = LocalGlassTokens.current

    Box(
        modifier = Modifier
            .requiredSize(item.width.dp, item.height.dp)
            .graphicsLayer {
                val curPan = panOffsetProvider()
                val curZoom = zoomScaleProvider()
                val curPos = livePosProvider(item)
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = curPan.x + curPos.x * densityPx * curZoom
                translationY = curPan.y + curPos.y * densityPx * curZoom
                scaleX = curZoom
                scaleY = curZoom
            }
            .let { mod ->
                when {
                    isPendingLinkSource -> mod.border(3.dp, tokens.palette.secondary, RoundedCornerShape(18.dp))
                    isSearchHighlighted -> mod.border(3.dp, tokens.palette.primary, RoundedCornerShape(18.dp))
                    else -> mod
                }
            }
            .testTag("canvas_item_${item.id}")
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            when (item.itemType) {
                BoardItemType.PAPER_NOTE,
                BoardItemType.STICKY_NOTE,
                BoardItemType.CLIPPING -> {
                    PaperNoteCard(
                        title = item.title,
                        body = item.content,
                        itemType = item.itemType,
                        designIndex = item.designIndex,
                        isSelected = isSelected,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Frameless soft-rounded photo card — minimal 5dp radius keeps corners smooth with ~83% less occlusion than 12dp
                BoardItemType.IMAGE -> {
                    val shape = RoundedCornerShape(5.dp)
                    val mediaPath = item.mediaPath?.takeIf { it.isNotBlank() }
                    val mediaFile = remember(mediaPath) { mediaPath?.let(::File) }
                    val naturalAspect = mediaPath?.let { MediaStorageManager.peekCachedImageAspect(it, readExif = true) }
                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val boxW = maxWidth
                        val boxH = maxHeight
                        val (fitW, fitH) = if (naturalAspect != null && boxW > 0.dp && boxH > 0.dp) {
                            val boxAspect = boxW / boxH
                            if (naturalAspect > boxAspect) {
                                boxW to (boxW / naturalAspect)
                            } else {
                                (boxH * naturalAspect) to boxH
                            }
                        } else {
                            boxW to boxH
                        }
                        Box(
                            modifier = Modifier
                                .size(width = fitW, height = fitH)
                                .shadow(
                                    elevation = if (isSelected) 22.dp else 12.dp,
                                    shape = shape,
                                    ambientColor = tokens.glassShadow
                                )
                                .clip(shape)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(
                                            width = 2.5.dp,
                                            brush = Brush.linearGradient(listOf(tokens.palette.primary, tokens.palette.secondary)),
                                            shape = shape
                                        )
                                    } else Modifier
                                )
                        ) {
                            if (mediaFile != null) {
                                val context = LocalContext.current
                                val previewPath = if (imageDecodeCapPx <= 1280) {
                                    MediaStorageManager.peekCachedImagePreviewPath(mediaFile.path)
                                } else null
                                val activeFile = remember(mediaFile.path, previewPath) {
                                    if (previewPath != null) File(previewPath) else mediaFile
                                }
                                val currentCacheKey = "${mediaFile.path}|$imageDecodeCapPx"
                                val loadedCacheKeyRef = remember(mediaFile.path) { arrayOfNulls<String>(1) }
                                val request = remember(activeFile.path, imageDecodeCapPx) {
                                    ImageRequest.Builder(context)
                                        .data(activeFile)
                                        // Right-sized card resolution (768-1280px normal, 2048px selected) avoids 64 MB 4K texture stalls
                                        .size(imageDecodeCapPx, imageDecodeCapPx)
                                        .precision(Precision.INEXACT)
                                        .scale(Scale.FIT)
                                        .memoryCacheKey(currentCacheKey)
                                        .apply {
                                            val fallbackKey = loadedCacheKeyRef[0]
                                            if (fallbackKey != null && fallbackKey != currentCacheKey) {
                                                placeholderMemoryCacheKey(fallbackKey)
                                            }
                                        }
                                        .memoryCachePolicy(CachePolicy.ENABLED)
                                        .crossfade(false)
                                        .build()
                                }
                                AsyncImage(
                                    model = request,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.Medium,
                                    onSuccess = { loadedCacheKeyRef[0] = currentCacheKey },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                // Frameless video card — shows 100% of the original video frame with zero corner cropping, bars, or padding
                BoardItemType.VIDEO -> {
                    VideoItemView(
                        mediaPath = item.mediaPath,
                        isPlaying = isVideoPlaying,
                        isSelected = isSelected,
                        onPlaybackEnded = onVideoPlaybackEnded,
                        resumePositionMs = videoResumePositionMs,
                        posterMaxPx = imageDecodeCapPx,
                        onPositionChanged = onVideoPositionChanged,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 3D Sculpted Voice Recording Card (elevated glossy orb echoing the recording dialog + recessed waveform well)
                BoardItemType.AUDIO -> {
                    val shape = RoundedCornerShape(22.dp)
                    val pulseScale = if (isAudioPlaying) {
                        val pulseTransition = rememberInfiniteTransition(label = "audio_orb_pulse_${item.id}")
                        val p by pulseTransition.animateFloat(
                            initialValue = 1f,
                            targetValue = 1.09f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(720, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "audio_pulse_scale"
                        )
                        p
                    } else 1f
                    val secs = (item.audioDurationMs / 1000L).coerceIn(0L, 30L)
                    val durLabel = remember(secs) { String.format(Locale("ar"), "00:%02d", secs) }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .shadow(
                                elevation = if (isSelected) 24.dp else 15.dp,
                                shape = shape,
                                ambientColor = tokens.palette.secondary.copy(alpha = 0.34f),
                                spotColor = tokens.palette.primary.copy(alpha = 0.30f)
                            )
                            .clip(shape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        if (tokens.isDark) Color(0xF0203644) else Color(0xFAFFFFFF),
                                        if (tokens.isDark) Color(0xEE12222E) else Color(0xF2EDF5FA)
                                    )
                                )
                            )
                            .drawBehind {
                                // Ambient radial glow behind the 3D play orb (RTL start = right edge)
                                val orbCenter = Offset(size.width - 36.dp.toPx(), size.height * 0.5f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(
                                            tokens.palette.secondary.copy(alpha = if (tokens.isDark) 0.30f else 0.18f),
                                            tokens.palette.primary.copy(alpha = if (tokens.isDark) 0.10f else 0.06f),
                                            Color.Transparent
                                        ),
                                        center = orbCenter,
                                        radius = 52.dp.toPx()
                                    ),
                                    radius = 52.dp.toPx(),
                                    center = orbCenter
                                )
                                // Top specular bevel sheen
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = if (tokens.isDark) 0.16f else 0.62f),
                                            Color.Transparent
                                        ),
                                        startY = 0f,
                                        endY = size.height * 0.48f
                                    )
                                )
                                // Subtle bottom inner thickness lip
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            tokens.palette.primary.copy(alpha = if (tokens.isDark) 0.22f else 0.10f)
                                        ),
                                        startY = size.height - 8.dp.toPx(),
                                        endY = size.height
                                    )
                                )
                            }
                            .border(
                                width = if (isSelected) 2.5.dp else 1.5.dp,
                                brush = if (isSelected) {
                                    Brush.linearGradient(listOf(tokens.palette.primary, tokens.palette.secondary))
                                } else {
                                    Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = if (tokens.isDark) 0.44f else 0.96f),
                                            tokens.palette.secondary.copy(alpha = if (tokens.isDark) 0.48f else 0.36f)
                                        )
                                    )
                                },
                                shape = shape
                            )
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // 3D Sculpted Play Orb echoing the recording dialog orb
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onToggleAudio)
                                    .testTag("audio_play_button_${item.id}")
                            ) {
                                // Outer soft radial aura halo
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .graphicsLayer {
                                            scaleX = pulseScale
                                            scaleY = pulseScale
                                        }
                                        .background(
                                            Brush.radialGradient(
                                                listOf(
                                                    tokens.palette.secondary.copy(alpha = if (isAudioPlaying) 0.44f else 0.30f),
                                                    tokens.palette.primary.copy(alpha = 0.12f),
                                                    Color.Transparent
                                                )
                                            ),
                                            CircleShape
                                        )
                                )
                                // Concentric delicate precision ring
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .graphicsLayer {
                                            scaleX = pulseScale
                                            scaleY = pulseScale
                                        }
                                        .border(
                                            width = 1.2.dp,
                                            color = tokens.palette.secondary.copy(alpha = if (isAudioPlaying) 0.56f else 0.30f),
                                            shape = CircleShape
                                        )
                                )
                                // Raised glossy 3D gradient sphere
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(37.dp)
                                        .shadow(
                                            elevation = if (isAudioPlaying) 12.dp else 9.dp,
                                            shape = CircleShape,
                                            ambientColor = tokens.palette.secondary.copy(alpha = 0.55f),
                                            spotColor = tokens.palette.secondary.copy(alpha = 0.65f)
                                        )
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(tokens.palette.secondary, tokens.palette.primary)
                                            )
                                        )
                                        .drawBehind {
                                            // Top-left glossy crescent specular highlight
                                            drawOval(
                                                brush = Brush.verticalGradient(
                                                    listOf(Color.White.copy(alpha = 0.56f), Color.Transparent),
                                                    startY = size.height * 0.06f,
                                                    endY = size.height * 0.48f
                                                ),
                                                topLeft = Offset(size.width * 0.18f, size.height * 0.07f),
                                                size = Size(size.width * 0.64f, size.height * 0.42f)
                                            )
                                        }
                                        .border(1.1.dp, Color.White.copy(alpha = 0.62f), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = if (isAudioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isAudioPlaying) "إيقاف الصوت" else "تشغيل الصوت",
                                        tint = Color.White,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = null,
                                        tint = tokens.palette.secondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        color = tokens.palette.secondary.copy(alpha = if (tokens.isDark) 0.24f else 0.12f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = durLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.palette.secondary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                // Recessed 3D frosted waveform well with symmetric pill bars
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            if (tokens.isDark) Color(0x480A141C)
                                            else tokens.palette.primary.copy(alpha = 0.09f)
                                        )
                                        .border(
                                            width = 0.8.dp,
                                            color = Color.White.copy(alpha = if (tokens.isDark) 0.18f else 0.56f),
                                            shape = RoundedCornerShape(11.dp)
                                        )
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        val heights = listOf(5, 9, 13, 7, 14, 10, 15, 8, 12, 6, 11, 13, 7, 5)
                                        heights.forEachIndexed { idx, h ->
                                            val barScale = if (isAudioPlaying) {
                                                0.78f + 0.28f * kotlin.math.abs(kotlin.math.sin((audioPositionMs / 160.0 + idx * 0.72))).toFloat()
                                            } else 1f
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height((h * barScale).coerceIn(4f, 15f).dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        Brush.verticalGradient(
                                                            if (isAudioPlaying) {
                                                                listOf(tokens.palette.secondary, tokens.palette.primary)
                                                            } else {
                                                                listOf(
                                                                    tokens.palette.secondary.copy(alpha = 0.82f),
                                                                    tokens.palette.primary.copy(alpha = 0.58f)
                                                                )
                                                            }
                                                        )
                                                    )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3D Sculpted Uploaded Audio / Music Track Card (glossy vinyl-glass orb + recessed capsule progress)
                BoardItemType.UPLOADED_AUDIO -> {
                    val shape = RoundedCornerShape(22.dp)
                    val totalDurMs = item.audioDurationMs.coerceAtLeast(1000L)
                    val progressFrac = if (isAudioPlaying) {
                        (audioPositionMs.toFloat() / totalDurMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val pulseScale = if (isAudioPlaying) {
                        val pulseTransition = rememberInfiniteTransition(label = "music_orb_pulse_${item.id}")
                        val p by pulseTransition.animateFloat(
                            initialValue = 1f,
                            targetValue = 1.08f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(760, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "music_pulse_scale"
                        )
                        p
                    } else 1f

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .shadow(
                                elevation = if (isSelected) 24.dp else 15.dp,
                                shape = shape,
                                ambientColor = tokens.palette.tertiary.copy(alpha = 0.36f),
                                spotColor = tokens.palette.primary.copy(alpha = 0.28f)
                            )
                            .clip(shape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        if (tokens.isDark) Color(0xF218343A) else Color(0xFAF8FFFD),
                                        if (tokens.isDark) Color(0xF010202A) else Color(0xF0E7F5F2)
                                    )
                                )
                            )
                            .drawBehind {
                                val discCenter = Offset(size.width - 40.dp.toPx(), size.height * 0.5f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(
                                            tokens.palette.tertiary.copy(alpha = if (tokens.isDark) 0.32f else 0.19f),
                                            tokens.palette.primary.copy(alpha = if (tokens.isDark) 0.12f else 0.07f),
                                            Color.Transparent
                                        ),
                                        center = discCenter,
                                        radius = 58.dp.toPx()
                                    ),
                                    radius = 58.dp.toPx(),
                                    center = discCenter
                                )
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = if (tokens.isDark) 0.16f else 0.65f),
                                            Color.Transparent
                                        ),
                                        startY = 0f,
                                        endY = size.height * 0.46f
                                    )
                                )
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            tokens.palette.tertiary.copy(alpha = if (tokens.isDark) 0.24f else 0.11f)
                                        ),
                                        startY = size.height - 8.dp.toPx(),
                                        endY = size.height
                                    )
                                )
                            }
                            .border(
                                width = if (isSelected) 2.5.dp else 1.6.dp,
                                brush = if (isSelected) {
                                    Brush.linearGradient(listOf(tokens.palette.primary, tokens.palette.tertiary))
                                } else {
                                    Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = if (tokens.isDark) 0.46f else 0.96f),
                                            tokens.palette.tertiary.copy(alpha = if (tokens.isDark) 0.52f else 0.42f)
                                        )
                                    )
                                },
                                shape = shape
                            )
                            .padding(horizontal = 11.dp, vertical = 9.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // 3D Glossy Vinyl/Glass Disc Orb
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onToggleAudio)
                                    .testTag("audio_play_button_${item.id}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(58.dp)
                                        .graphicsLayer {
                                            scaleX = pulseScale
                                            scaleY = pulseScale
                                        }
                                        .background(
                                            Brush.radialGradient(
                                                listOf(
                                                    tokens.palette.tertiary.copy(alpha = if (isAudioPlaying) 0.46f else 0.30f),
                                                    tokens.palette.primary.copy(alpha = 0.12f),
                                                    Color.Transparent
                                                )
                                            ),
                                            CircleShape
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .graphicsLayer {
                                            scaleX = pulseScale
                                            scaleY = pulseScale
                                        }
                                        .border(
                                            width = 1.2.dp,
                                            color = tokens.palette.tertiary.copy(alpha = if (isAudioPlaying) 0.60f else 0.34f),
                                            shape = CircleShape
                                        )
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .shadow(
                                            elevation = if (isAudioPlaying) 14.dp else 10.dp,
                                            shape = CircleShape,
                                            ambientColor = tokens.palette.tertiary.copy(alpha = 0.56f),
                                            spotColor = tokens.palette.tertiary.copy(alpha = 0.65f)
                                        )
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(tokens.palette.tertiary, tokens.palette.primary)
                                            )
                                        )
                                        .drawBehind {
                                            // Subtle vinyl grooves
                                            drawCircle(
                                                color = Color.White.copy(alpha = 0.28f),
                                                radius = size.minDimension * 0.40f,
                                                style = Stroke(width = 0.8.dp.toPx())
                                            )
                                            drawCircle(
                                                color = Color.White.copy(alpha = 0.20f),
                                                radius = size.minDimension * 0.31f,
                                                style = Stroke(width = 0.7.dp.toPx())
                                            )
                                            // Glossy top crescent glint
                                            drawOval(
                                                brush = Brush.verticalGradient(
                                                    listOf(Color.White.copy(alpha = 0.48f), Color.Transparent),
                                                    startY = size.height * 0.05f,
                                                    endY = size.height * 0.45f
                                                ),
                                                topLeft = Offset(size.width * 0.16f, size.height * 0.06f),
                                                size = Size(size.width * 0.68f, size.height * 0.40f)
                                            )
                                        }
                                        .border(1.2.dp, Color.White.copy(alpha = 0.62f), CircleShape)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.radialGradient(
                                                    listOf(
                                                        tokens.palette.primary.copy(alpha = 0.90f),
                                                        tokens.palette.tertiary.copy(alpha = 0.95f)
                                                    )
                                                )
                                            )
                                            .border(0.9.dp, Color.White.copy(alpha = 0.50f), CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = if (isAudioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isAudioPlaying) "إيقاف المقطع" else "تشغيل المقطع",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        color = tokens.palette.tertiary.copy(alpha = if (tokens.isDark) 0.28f else 0.14f),
                                        shape = CircleShape
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            tint = tokens.palette.tertiary,
                                            modifier = Modifier
                                                .padding(3.dp)
                                                .size(12.dp)
                                        )
                                    }
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        color = tokens.palette.tertiary.copy(alpha = if (tokens.isDark) 0.24f else 0.12f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = MediaStorageManager.formatMediaDuration(item.audioDurationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.palette.tertiary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (isAudioPlaying) {
                                        Text(
                                            text = MediaStorageManager.formatMediaDuration(audioPositionMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.textSecondary
                                        )
                                    }
                                }

                                // Recessed 3D capsule progress track with glowing scrubber bead
                                BoxWithConstraints(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(12.dp)
                                ) {
                                    val thumbSize = 10.dp
                                    val effectiveFrac = progressFrac.coerceIn(0f, 1f)
                                    val thumbOffset = ((maxWidth - thumbSize) * effectiveFrac)
                                        .coerceIn(0.dp, (maxWidth - thumbSize).coerceAtLeast(0.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(tokens.palette.tertiary.copy(alpha = if (tokens.isDark) 0.34f else 0.16f))
                                            .border(0.6.dp, Color.White.copy(alpha = if (tokens.isDark) 0.18f else 0.55f), CircleShape)
                                    ) {
                                        if (effectiveFrac > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(effectiveFrac)
                                                    .height(6.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            listOf(tokens.palette.primary, tokens.palette.tertiary)
                                                        )
                                                    )
                                            )
                                        }
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .offset(x = thumbOffset)
                                            .size(thumbSize)
                                            .shadow(4.dp, CircleShape)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(tokens.palette.tertiary)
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
}

@Composable
private fun RegionSelectionOverlay(
    rectScreen: RectF?,
    viewportSize: IntSize,
    onUpdateRect: (RectF) -> Unit,
    onFinishDraw: (RectF) -> Unit,
    onTooSmall: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val density = LocalDensity.current
    val minSpanPx = with(density) { 24.dp.toPx() }
    val minBandPx = with(density) { 48.dp.toPx() }
    val latestOnUpdate by rememberUpdatedState(onUpdateRect)
    val latestOnFinish by rememberUpdatedState(onFinishDraw)
    val latestOnTooSmall by rememberUpdatedState(onTooSmall)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val vw = size.width.toFloat().coerceAtLeast(1f)
                    val vh = size.height.toFloat().coerceAtLeast(1f)
                    val startPt = Offset(down.position.x.coerceIn(0f, vw), down.position.y.coerceIn(0f, vh))

                    var currentRect = RectF(startPt.x, startPt.y, startPt.x, startPt.y)
                    var lastTrailPt = startPt
                    var activeId = down.id
                    latestOnUpdate(currentRect)

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            event.changes.forEach { it.consume() }
                            val currentDiag = hypot(currentRect.width(), currentRect.height())
                            val normalized = normalizeFlexibleSelectionRect(
                                rawRect = currentRect,
                                pathDistancePx = currentDiag,
                                minSpanPx = minSpanPx,
                                minBandPx = minBandPx,
                                maxWidthPx = vw,
                                maxHeightPx = vh
                            )
                            if (normalized != null) {
                                latestOnFinish(normalized)
                            } else {
                                latestOnTooSmall()
                            }
                            break
                        }

                        val activeChange = pressed.firstOrNull { it.id == activeId } ?: pressed.first().also {
                            activeId = it.id
                        }
                        pressed.forEach { it.consume() }

                        val clampedPos = Offset(
                            activeChange.position.x.coerceIn(0f, vw),
                            activeChange.position.y.coerceIn(0f, vh)
                        )
                        val stepDist = hypot(clampedPos.x - lastTrailPt.x, clampedPos.y - lastTrailPt.y)
                        if (stepDist >= 1.0f) {
                            lastTrailPt = clampedPos
                            // Resize dynamically from anchor startPt to current finger position so dragging back up/inward shrinks the selection smoothly
                            currentRect = computeResizableSelectionRect(startPt, clampedPos)
                            latestOnUpdate(currentRect)
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(Color(0x3310222A))
            rectScreen?.let { r ->
                val preview = normalizeFlexibleSelectionRect(
                    rawRect = r,
                    pathDistancePx = hypot(r.width(), r.height()),
                    minSpanPx = 4f,
                    minBandPx = 28.dp.toPx(),
                    maxWidthPx = size.width,
                    maxHeightPx = size.height
                ) ?: r
                if (preview.width() > 4f && preview.height() > 4f) {
                    val corner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                    drawRoundRect(
                        color = tokens.palette.primary.copy(alpha = 0.16f),
                        topLeft = Offset(preview.left, preview.top),
                        size = Size(preview.width(), preview.height()),
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        color = tokens.palette.primary,
                        topLeft = Offset(preview.left, preview.top),
                        size = Size(preview.width(), preview.height()),
                        cornerRadius = corner,
                        style = Stroke(width = 2.6.dp.toPx())
                    )
                }
            }
        }
    }
}

/**
 * Computes the live selection rectangle strictly between the drag anchor point and the current
 * finger position so users can both expand and shrink the region smoothly in any direction
 * (e.g. pulling back up or inward makes the rectangle smaller immediately).
 */
internal fun computeResizableSelectionRect(anchor: Offset, current: Offset): RectF {
    return RectF(
        minOf(anchor.x, current.x),
        minOf(anchor.y, current.y),
        maxOf(anchor.x, current.x),
        maxOf(anchor.y, current.y)
    )
}

/**
 * Normalizes a user's freehand/angled export drag bounding box so diagonal, shallow, curved,
 * or narrow vertical/horizontal drags are never rejected as "too small" and expand cleanly
 * around the user's swept path. Returns null only for tiny accidental taps.
 */
internal fun normalizeFlexibleSelectionRect(
    rawRect: RectF,
    pathDistancePx: Float,
    minSpanPx: Float,
    minBandPx: Float,
    maxWidthPx: Float,
    maxHeightPx: Float
): RectF? {
    val w = rawRect.width()
    val h = rawRect.height()
    val diag = hypot(w, h)
    if (diag < minSpanPx && pathDistancePx < minSpanPx) {
        return null
    }

    var left = rawRect.left
    var right = rawRect.right
    var top = rawRect.top
    var bottom = rawRect.bottom

    val effectiveBandW = minBandPx.coerceAtMost(maxWidthPx)
    if (right - left < effectiveBandW) {
        val cx = (left + right) / 2f
        left = (cx - effectiveBandW / 2f).coerceIn(0f, (maxWidthPx - effectiveBandW).coerceAtLeast(0f))
        right = (left + effectiveBandW).coerceAtMost(maxWidthPx)
    }

    val effectiveBandH = minBandPx.coerceAtMost(maxHeightPx)
    if (bottom - top < effectiveBandH) {
        val cy = (top + bottom) / 2f
        top = (cy - effectiveBandH / 2f).coerceIn(0f, (maxHeightPx - effectiveBandH).coerceAtLeast(0f))
        bottom = (top + effectiveBandH).coerceAtMost(maxHeightPx)
    }

    return RectF(
        left.coerceIn(0f, maxWidthPx),
        top.coerceIn(0f, maxHeightPx),
        right.coerceIn(0f, maxWidthPx),
        bottom.coerceIn(0f, maxHeightPx)
    )
}

internal fun computeSelectedToolbarOffset(
    itemX: Float,
    itemY: Float,
    itemWidth: Float,
    itemHeight: Float,
    panOffsetX: Float,
    panOffsetY: Float,
    zoomScale: Float,
    densityPx: Float,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    barWidthPx: Float,
    barHeightPx: Float,
    minTopPx: Float,
    maxBottomPx: Float,
    sideMarginPx: Float,
    gapPx: Float
): Pair<Float, Float> {
    val scalePx = densityPx * zoomScale
    val itemCenterX = panOffsetX + (itemX + itemWidth / 2f) * scalePx
    val itemTopY = panOffsetY + itemY * scalePx
    val itemBottomY = panOffsetY + (itemY + itemHeight) * scalePx

    val maxX = (viewportWidthPx - barWidthPx - sideMarginPx).coerceAtLeast(sideMarginPx)
    val targetX = (itemCenterX - barWidthPx / 2f).coerceIn(sideMarginPx, maxX)

    val clampedMaxTop = maxBottomPx.coerceAtLeast(minTopPx)
    val aboveY = itemTopY - barHeightPx - gapPx
    val targetY = when {
        aboveY >= minTopPx -> aboveY.coerceAtMost(clampedMaxTop)
        itemBottomY + gapPx <= clampedMaxTop -> (itemBottomY + gapPx).coerceAtLeast(minTopPx)
        else -> minTopPx
    }
    return targetX to targetY
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

/**
 * Checks whether any VIDEO item overlaps [selectionWorldRect] with a small forgiving margin.
 */
internal fun hasOverlappingVideoItem(
    items: List<BoardItemEntity>,
    selectionWorldRect: RectF,
    checkFileExists: Boolean = true,
    tolerancePx: Float = 4f
): Boolean {
    val expanded = RectF(
        selectionWorldRect.left - tolerancePx,
        selectionWorldRect.top - tolerancePx,
        selectionWorldRect.right + tolerancePx,
        selectionWorldRect.bottom + tolerancePx
    )
    return items.any { item ->
        item.itemType == BoardItemType.VIDEO &&
            (!checkFileExists || (!item.mediaPath.isNullOrBlank() && File(item.mediaPath).exists())) &&
            RectF.intersects(
                RectF(item.x, item.y, item.x + item.width, item.y + item.height),
                expanded
            )
    }
}

/**
 * Checks whether any AUDIO or UPLOADED_AUDIO item overlaps [selectionWorldRect] with a small forgiving margin.
 */
internal fun hasOverlappingAudioItem(
    items: List<BoardItemEntity>,
    selectionWorldRect: RectF,
    checkFileExists: Boolean = true,
    tolerancePx: Float = 4f
): Boolean {
    val expanded = RectF(
        selectionWorldRect.left - tolerancePx,
        selectionWorldRect.top - tolerancePx,
        selectionWorldRect.right + tolerancePx,
        selectionWorldRect.bottom + tolerancePx
    )
    return items.any { item ->
        (item.itemType == BoardItemType.AUDIO || item.itemType == BoardItemType.UPLOADED_AUDIO) &&
            (!checkFileExists || (!item.mediaPath.isNullOrBlank() && File(item.mediaPath).exists())) &&
            RectF.intersects(
                RectF(item.x, item.y, item.x + item.width, item.y + item.height),
                expanded
            )
    }
}




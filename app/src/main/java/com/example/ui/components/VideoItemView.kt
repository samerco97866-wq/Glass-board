package com.example.ui.components

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.data.MediaStorageManager
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Frameless soft-rounded video card mirroring image items with minimal 5dp radius (~83% less corner
 * occlusion than 12dp) and zero extra chrome or padding. Uses TextureView so playback transforms
 * smoothly under Compose graphicsLayer pan/zoom without SurfaceView hole-punching artifacts.
 */
@Composable
fun VideoItemView(
    mediaPath: String?,
    isPlaying: Boolean,
    isSelected: Boolean,
    onPlaybackEnded: () -> Unit,
    modifier: Modifier = Modifier,
    resumePositionMs: Long = 0L,
    posterMaxPx: Int = 960,
    onPositionChanged: (Long) -> Unit = {}
) {
    val tokens = LocalGlassTokens.current
    val shape = RoundedCornerShape(5.dp)
    val shadowShape = shape
    val latestOnPlaybackEnded by rememberUpdatedState(onPlaybackEnded)
    val latestOnPositionChanged by rememberUpdatedState(onPositionChanged)

    val thumbFile = remember(mediaPath) {
        mediaPath?.takeIf { it.isNotBlank() }?.let { path ->
            File(MediaStorageManager.thumbnailPathForVideo(path))
        }
    }
    val videoFile = remember(mediaPath) {
        mediaPath?.takeIf { it.isNotBlank() }?.let(::File)
    }

    var thumbAspect by remember(mediaPath) {
        mutableStateOf(
            thumbFile?.let { MediaStorageManager.peekCachedImageAspect(it.path, readExif = false) }
        )
    }
    // Start optimistically so Coil begins decoding the poster on frame 0 without waiting for IO aspect checks
    var thumbExists by remember(mediaPath) { mutableStateOf(thumbFile != null) }
    var videoExists by remember(mediaPath) { mutableStateOf(videoFile != null) }

    LaunchedEffect(mediaPath) {
        if (mediaPath.isNullOrBlank()) {
            thumbExists = false
            videoExists = false
            thumbAspect = null
            return@LaunchedEffect
        }
        val (tOk, vOk, resolvedAspect) = withContext(Dispatchers.IO) {
            val tf = File(MediaStorageManager.thumbnailPathForVideo(mediaPath))
            val vf = File(mediaPath)
            val tPresent = tf.exists()
            val vPresent = vf.exists()
            val asp = if (tPresent) MediaStorageManager.resolveImageFileAspect(tf, readExif = false) else null
            Triple(tPresent, vPresent, asp)
        }
        thumbExists = tOk
        videoExists = vOk
        if (resolvedAspect != null) thumbAspect = resolvedAspect
    }

    var liveVideoAspect by remember(mediaPath) { mutableStateOf<Float?>(null) }
    val naturalAspect = liveVideoAspect ?: thumbAspect

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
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
        var hasRenderedFirstFrame by remember(isPlaying, mediaPath) { mutableStateOf(false) }

        // Static drop shadow on a sibling layer so HWUI never re-rasterizes it around a live TextureView
        Box(
            modifier = Modifier
                .size(width = fitW, height = fitH)
                .shadow(
                    elevation = if (isSelected) 22.dp else 12.dp,
                    shape = shadowShape,
                    ambientColor = tokens.glassShadow
                )
        )
        Box(
            modifier = Modifier
                .size(width = fitW, height = fitH)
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
            // Keep poster frame always mounted with alpha gating so pause/play toggles never blink
            // while transitioning between the static thumbnail and the live TextureView.
            if (thumbFile != null && thumbExists) {
                val context = LocalContext.current
                val posterCacheKey = "${thumbFile.path}|poster|$posterMaxPx"
                val loadedPosterKeyRef = remember(thumbFile.path) { arrayOfNulls<String>(1) }
                val posterRequest = remember(thumbFile.path, posterMaxPx) {
                    ImageRequest.Builder(context)
                        .data(thumbFile)
                        .size(posterMaxPx, posterMaxPx)
                        .precision(Precision.INEXACT)
                        .scale(Scale.FIT)
                        .memoryCacheKey(posterCacheKey)
                        .apply {
                            val fallbackKey = loadedPosterKeyRef[0]
                            if (fallbackKey != null && fallbackKey != posterCacheKey) {
                                placeholderMemoryCacheKey(fallbackKey)
                            }
                        }
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = posterRequest,
                    contentDescription = "فيديو",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.Medium,
                    onSuccess = { loadedPosterKeyRef[0] = posterCacheKey },
                    onError = { thumbExists = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = if (isPlaying && hasRenderedFirstFrame) 0f else 1f
                        }
                )
            }

        // Inline TextureView video playback only when actively playing (keeps idle cards ultra-light)
        if (isPlaying && videoFile != null && videoExists) {
            val isReleased = remember(videoFile.absolutePath) { AtomicBoolean(false) }
            val startSeekMs = remember(isPlaying, videoFile.absolutePath) { resumePositionMs.coerceAtLeast(0L) }
            var activePlayer by remember(videoFile.absolutePath) { mutableStateOf<MediaPlayer?>(null) }
            var activeSurface by remember(videoFile.absolutePath) { mutableStateOf<Surface?>(null) }
            var isPrepared by remember(videoFile.absolutePath) { mutableStateOf(false) }
            var videoNativeWidth by remember(videoFile.absolutePath) { mutableStateOf(0) }
            var videoNativeHeight by remember(videoFile.absolutePath) { mutableStateOf(0) }

            fun releaseResources(reportFinalPosition: Boolean) {
                if (isReleased.compareAndSet(false, true)) {
                    val mp = activePlayer
                    val preparedNow = isPrepared
                    isPrepared = false
                    activePlayer = null
                    val surf = activeSurface
                    activeSurface = null
                    // Run pause/setSurface(null)/stop/release completely off the UI thread so pause taps are instant
                    kotlin.concurrent.thread(name = "video-release") {
                        if (reportFinalPosition && preparedNow && mp != null) {
                            val posMs = runCatching { mp.currentPosition.toLong() }.getOrNull()
                            if (posMs != null && posMs > 0L) {
                                latestOnPositionChanged(posMs)
                            }
                        }
                        runCatching { mp?.pause() }
                        runCatching { mp?.setSurface(null) }
                        runCatching { mp?.stop() }
                        runCatching { mp?.release() }
                        runCatching { surf?.release() }
                    }
                }
            }

            fun applyCenterFit(textureView: TextureView, viewW: Int, viewH: Int, videoW: Int, videoH: Int) {
                if (videoW <= 0 || videoH <= 0 || viewW <= 0 || viewH <= 0) return
                val vw = viewW.toFloat()
                val vh = viewH.toFloat()
                val videoAspect = videoW.toFloat() / videoH.toFloat()
                val viewAspect = vw / vh
                val scaleX: Float
                val scaleY: Float
                if (videoAspect > viewAspect) {
                    scaleX = 1f
                    scaleY = viewAspect / videoAspect
                } else {
                    scaleX = videoAspect / viewAspect
                    scaleY = 1f
                }
                val matrix = android.graphics.Matrix()
                matrix.setScale(scaleX, scaleY, vw / 2f, vh / 2f)
                textureView.setTransform(matrix)
            }

            // Silently record live playback position in memory while playing (zero UI overhead)
            LaunchedEffect(videoFile.absolutePath, activePlayer, isPrepared) {
                val mp = activePlayer ?: return@LaunchedEffect
                if (!isPrepared) return@LaunchedEffect
                while (isActive && !isReleased.get()) {
                    val posMs = runCatching {
                        if (mp.isPlaying) mp.currentPosition.toLong() else -1L
                    }.getOrDefault(-1L)
                    if (posMs >= 0L) {
                        latestOnPositionChanged(posMs)
                    }
                    delay(150L)
                }
            }

            DisposableEffect(videoFile.absolutePath) {
                onDispose { releaseResources(reportFinalPosition = true) }
            }

            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        val textureView = this
                        isOpaque = false
                        keepScreenOn = true
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                if (isReleased.get()) return
                                val surface = Surface(st)
                                activeSurface = surface
                                val targetPath = videoFile.absolutePath
                                // Construct & setDataSource on a background thread so MP4 header parsing never stalls play taps
                                kotlin.concurrent.thread(name = "video-prepare") {
                                    if (isReleased.get()) {
                                        runCatching { surface.release() }
                                        return@thread
                                    }
                                    runCatching {
                                        val mp = MediaPlayer().apply {
                                            setDataSource(targetPath)
                                            setSurface(surface)
                                            isLooping = false
                                            setOnVideoSizeChangedListener { _, videoW, videoH ->
                                                if (isReleased.get()) return@setOnVideoSizeChangedListener
                                                videoNativeWidth = videoW
                                                videoNativeHeight = videoH
                                                if (videoW > 0 && videoH > 0) {
                                                    liveVideoAspect = videoW.toFloat() / videoH.toFloat()
                                                }
                                                textureView.post {
                                                    if (!isReleased.get()) {
                                                        applyCenterFit(textureView, textureView.width, textureView.height, videoW, videoH)
                                                    }
                                                }
                                            }
                                            setOnPreparedListener { player ->
                                                if (!isReleased.get()) {
                                                    isPrepared = true
                                                    if (startSeekMs > 0L) {
                                                        val durMs = runCatching { player.duration.toLong() }.getOrDefault(0L)
                                                        val safeSeek = if (durMs > 500L) startSeekMs.coerceIn(0L, durMs - 250L) else startSeekMs
                                                        runCatching {
                                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                                player.seekTo(safeSeek, MediaPlayer.SEEK_CLOSEST)
                                                            } else {
                                                                player.seekTo(safeSeek.toInt())
                                                            }
                                                        }
                                                    }
                                                    runCatching { player.start() }
                                                        .onFailure {
                                                            textureView.post {
                                                                releaseResources(reportFinalPosition = false)
                                                                latestOnPlaybackEnded()
                                                            }
                                                        }
                                                }
                                            }
                                            setOnCompletionListener {
                                                if (!isReleased.get()) {
                                                    textureView.post {
                                                        releaseResources(reportFinalPosition = false)
                                                        latestOnPlaybackEnded()
                                                    }
                                                }
                                            }
                                            setOnErrorListener { _, _, _ ->
                                                if (!isReleased.get()) {
                                                    textureView.post {
                                                        releaseResources(reportFinalPosition = false)
                                                        latestOnPlaybackEnded()
                                                    }
                                                }
                                                true
                                            }
                                            prepareAsync()
                                        }
                                        if (isReleased.get()) {
                                            runCatching { mp.setSurface(null) }
                                            runCatching { mp.release() }
                                        } else {
                                            activePlayer = mp
                                        }
                                    }.onFailure {
                                        textureView.post {
                                            releaseResources(reportFinalPosition = false)
                                            latestOnPlaybackEnded()
                                        }
                                    }
                                }
                            }

                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                                applyCenterFit(textureView, width, height, videoNativeWidth, videoNativeHeight)
                            }

                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                releaseResources(reportFinalPosition = true)
                                return true
                            }

                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                                if (!hasRenderedFirstFrame && !isReleased.get()) {
                                    hasRenderedFirstFrame = true
                                    // Mark opaque once real video pixels arrive so HWUI skips blending hidden layers behind it
                                    if (!textureView.isOpaque) {
                                        textureView.isOpaque = true
                                    }
                                }
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { textureView ->
                    if (textureView.keepScreenOn != isPlaying) {
                        textureView.keepScreenOn = isPlaying
                    }
                }
            )
        }

        // Minimal translucent centered play emblem only while paused (zero extra chrome, borders, or text)
        if (!isPlaying) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(46.dp)
                    .background(Color(0x66162A33), CircleShape)
                    .border(1.2.dp, Color.White.copy(alpha = 0.72f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "تشغيل الفيديو",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        }
    }
}

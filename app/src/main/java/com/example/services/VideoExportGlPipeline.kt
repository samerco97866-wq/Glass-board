package com.example.services

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure helper computing UV scaling factors inside [0..1] for center-crop rendering of a video
 * frame (accounting for rotation metadata) into a target card rect without stretching.
 */
internal fun computeCenterCropUvScale(
    videoWidth: Int,
    videoHeight: Int,
    rotationDegrees: Int,
    targetWidth: Float,
    targetHeight: Float
): Pair<Float, Float> {
    if (videoWidth <= 0 || videoHeight <= 0 || targetWidth <= 0f || targetHeight <= 0f) {
        return 1f to 1f
    }
    val normRot = ((rotationDegrees % 360) + 360) % 360
    val effW = if (normRot == 90 || normRot == 270) videoHeight.toFloat() else videoWidth.toFloat()
    val effH = if (normRot == 90 || normRot == 270) videoWidth.toFloat() else videoHeight.toFloat()
    val videoAspect = effW / effH
    val targetAspect = targetWidth / targetHeight
    return if (videoAspect > targetAspect) {
        // Video is wider than target card: crop left/right horizontally
        (targetAspect / videoAspect).coerceIn(0.05f, 1f) to 1f
    } else {
        // Video is taller than target card: crop top/bottom vertically
        1f to (videoAspect / targetAspect).coerceIn(0.05f, 1f)
    }
}

/**
 * Pure helper computing a centered aspect-fit sub-rectangle inside [leftPx..rightPx, topPx..bottomPx]
 * so the full video/poster frame (accounting for rotation) is always visible without cropping.
 */
internal fun computeCenterFitCardRect(
    videoWidth: Int,
    videoHeight: Int,
    rotationDegrees: Int,
    leftPx: Float,
    topPx: Float,
    rightPx: Float,
    bottomPx: Float
): FloatArray {
    val boxW = (rightPx - leftPx).coerceAtLeast(1f)
    val boxH = (bottomPx - topPx).coerceAtLeast(1f)
    if (videoWidth <= 0 || videoHeight <= 0) {
        return floatArrayOf(leftPx, topPx, rightPx, bottomPx)
    }
    val normRot = ((rotationDegrees % 360) + 360) % 360
    val effW = if (normRot == 90 || normRot == 270) videoHeight.toFloat() else videoWidth.toFloat()
    val effH = if (normRot == 90 || normRot == 270) videoWidth.toFloat() else videoHeight.toFloat()
    val videoAspect = effW / effH
    val boxAspect = boxW / boxH
    val fitW: Float
    val fitH: Float
    if (videoAspect > boxAspect) {
        fitW = boxW
        fitH = boxW / videoAspect
    } else {
        fitH = boxH
        fitW = boxH * videoAspect
    }
    val cx = (leftPx + rightPx) * 0.5f
    val cy = (topPx + bottomPx) * 0.5f
    return floatArrayOf(cx - fitW * 0.5f, cy - fitH * 0.5f, cx + fitW * 0.5f, cy + fitH * 0.5f)
}

/**
 * Offscreen EGL14 context bound directly to a MediaCodec encoder input Surface
 * with EGL_RECORDABLE_ANDROID so frames render on the GPU with zero CPU readback.
 */
internal class VideoExportEglSurface(private val surface: Surface) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    init {
        try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay === EGL14.EGL_NO_DISPLAY) {
                throw IOException("تعذر تهيئة EGL display لتصدير الفيديو")
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                throw IOException("تعذر بدء EGL لتصدير الفيديو")
            }

            val configAttribsWithRecordable = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
            )
            val configAttribsFallback = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            val chosen = EGL14.eglChooseConfig(eglDisplay, configAttribsWithRecordable, 0, configs, 0, 1, numConfigs, 0) &&
                numConfigs[0] > 0 && configs[0] != null
            if (!chosen) {
                numConfigs[0] = 0
                if (!EGL14.eglChooseConfig(eglDisplay, configAttribsFallback, 0, configs, 0, 1, numConfigs, 0) ||
                    numConfigs[0] <= 0
                ) {
                    throw IOException("تعذر اختيار إعدادات EGL المناسبة للتصدير")
                }
            }
            val config = configs[0] ?: throw IOException("تعذر اختيار إعدادات EGL")

            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (eglContext === EGL14.EGL_NO_CONTEXT) {
                throw IOException("تعذر إنشاء سياق الرسوميات للتصدير")
            }

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surface, surfaceAttribs, 0)
            if (eglSurface === EGL14.EGL_NO_SURFACE) {
                throw IOException("تعذر إنشاء سطح التصدير الرسومي")
            }
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    fun makeCurrent() {
        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            throw IOException("تعذر تفعيل سياق الرسوميات للتصدير")
        }
    }

    fun setPresentationTime(nanoseconds: Long) {
        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, nanoseconds)
    }

    fun swapBuffers(): Boolean = EGL14.eglSwapBuffers(eglDisplay, eglSurface)

    fun release() {
        if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface !== EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }

    companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142
    }
}

/**
 * OpenGL ES 2.0 compositor drawing premultiplied static board layers and anti-aliased
 * rounded-corner video cards (from either live OES SurfaceTexture or cached 2D poster/last-frame textures).
 */
internal class VideoExportRenderer(
    private val outWidth: Int,
    private val outHeight: Int
) {
    private val quadPosBuffer: FloatBuffer = floatBufferOf(
        -1f, -1f,
        1f, -1f,
        -1f, 1f,
        1f, 1f
    )
    private val texCoord2dTopOriginBuffer: FloatBuffer = floatBufferOf(
        0f, 1f,
        1f, 1f,
        0f, 0f,
        1f, 0f
    )
    private val texCoordGlBottomOriginBuffer: FloatBuffer = floatBufferOf(
        0f, 0f,
        1f, 0f,
        0f, 1f,
        1f, 1f
    )
    private val tempPosBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val tempUvBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    private val identityMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val program2d: Int
    private val program2dRounded: Int
    private val programOesRounded: Int

    private val uTexMatrix2dRounded: Int
    private val uRectSize2dRounded: Int
    private val uCornerRadius2dRounded: Int
    private val aPos2dRounded: Int
    private val aTex2dRounded: Int
    private val aLocalUv2dRounded: Int

    private val uTexMatrixOes: Int
    private val uRectSizeOes: Int
    private val uCornerRadiusOes: Int
    private val aPosOes: Int
    private val aTexOes: Int
    private val aLocalUvOes: Int

    private val aPos2d: Int
    private val aTex2d: Int

    private val fboIds = IntArray(1)

    init {
        program2d = linkProgram(VS_SIMPLE, FS_TEX_2D)
        aPos2d = GLES20.glGetAttribLocation(program2d, "aPosition")
        aTex2d = GLES20.glGetAttribLocation(program2d, "aTexCoord")

        program2dRounded = linkProgram(VS_ROUNDED, FS_TEX_2D_ROUNDED)
        aPos2dRounded = GLES20.glGetAttribLocation(program2dRounded, "aPosition")
        aTex2dRounded = GLES20.glGetAttribLocation(program2dRounded, "aTexCoord")
        aLocalUv2dRounded = GLES20.glGetAttribLocation(program2dRounded, "aLocalUv")
        uTexMatrix2dRounded = GLES20.glGetUniformLocation(program2dRounded, "uTexMatrix")
        uRectSize2dRounded = GLES20.glGetUniformLocation(program2dRounded, "uRectSizePx")
        uCornerRadius2dRounded = GLES20.glGetUniformLocation(program2dRounded, "uCornerRadiusPx")

        programOesRounded = linkProgram(VS_ROUNDED, FS_TEX_OES_ROUNDED)
        aPosOes = GLES20.glGetAttribLocation(programOesRounded, "aPosition")
        aTexOes = GLES20.glGetAttribLocation(programOesRounded, "aTexCoord")
        aLocalUvOes = GLES20.glGetAttribLocation(programOesRounded, "aLocalUv")
        uTexMatrixOes = GLES20.glGetUniformLocation(programOesRounded, "uTexMatrix")
        uRectSizeOes = GLES20.glGetUniformLocation(programOesRounded, "uRectSizePx")
        uCornerRadiusOes = GLES20.glGetUniformLocation(programOesRounded, "uCornerRadiusPx")

        GLES20.glGenFramebuffers(1, fboIds, 0)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    fun createOesTexture(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return texId
    }

    fun uploadBitmapTexture(bitmap: Bitmap): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        return texId
    }

    fun updateBitmapTexture(texId: Int, bitmap: Bitmap) {
        if (texId == 0 || bitmap.isRecycled) return
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
    }

    fun deleteTexture(texId: Int) {
        if (texId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
        }
    }

    fun beginFrame() {
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outWidth, outHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    fun beginClip(leftPx: Float, topPx: Float, rightPx: Float, bottomPx: Float) {
        val x = leftPx.roundToInt().coerceIn(0, outWidth)
        val r = rightPx.roundToInt().coerceIn(x, outWidth)
        val t = topPx.roundToInt().coerceIn(0, outHeight)
        val b = bottomPx.roundToInt().coerceIn(t, outHeight)
        val glY = (outHeight - b).coerceIn(0, outHeight)
        val w = (r - x).coerceAtLeast(0)
        val h = (b - t).coerceAtLeast(0)
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        GLES20.glScissor(x, glY, w, h)
    }

    fun endClip() {
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
    }

    fun drawFullScreenTexture2D(texId: Int) {
        GLES20.glUseProgram(program2d)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)

        quadPosBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos2d)
        GLES20.glVertexAttribPointer(aPos2d, 2, GLES20.GL_FLOAT, false, 0, quadPosBuffer)

        texCoord2dTopOriginBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aTex2d)
        GLES20.glVertexAttribPointer(aTex2d, 2, GLES20.GL_FLOAT, false, 0, texCoord2dTopOriginBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos2d)
        GLES20.glDisableVertexAttribArray(aTex2d)
    }

    /**
     * Draws an axis-aligned premultiplied 2D texture at exact output pixel coordinates without
     * rounding-masking its borders (used for padded transparent audio cards preserving drop shadows).
     */
    fun drawRectTexture2D(
        texId: Int,
        leftPx: Float,
        topPx: Float,
        rightPx: Float,
        bottomPx: Float
    ) {
        if (texId == 0 || rightPx <= leftPx || bottomPx <= topPx) return
        writeRectPositions(leftPx, topPx, rightPx, bottomPx)
        GLES20.glUseProgram(program2d)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)

        tempPosBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos2d)
        GLES20.glVertexAttribPointer(aPos2d, 2, GLES20.GL_FLOAT, false, 0, tempPosBuffer)

        texCoord2dTopOriginBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aTex2d)
        GLES20.glVertexAttribPointer(aTex2d, 2, GLES20.GL_FLOAT, false, 0, texCoord2dTopOriginBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos2d)
        GLES20.glDisableVertexAttribArray(aTex2d)
    }

    /**
     * Draws a premultiplied 2D texture (poster or captured final video frame) with full-frame
     * center-fit aspect ratio (zero cropping) and anti-aliased rounded corners.
     */
    fun drawRoundedRectTexture2D(
        texId: Int,
        leftPx: Float,
        topPx: Float,
        rightPx: Float,
        bottomPx: Float,
        cornerRadiusPx: Float,
        srcWidth: Int,
        srcHeight: Int,
        isBottomOrigin: Boolean
    ) {
        val fit = computeCenterFitCardRect(srcWidth, srcHeight, 0, leftPx, topPx, rightPx, bottomPx)
        val rectW = (fit[2] - fit[0]).coerceAtLeast(1f)
        val rectH = (fit[3] - fit[1]).coerceAtLeast(1f)
        val safeRadius = cornerRadiusPx.coerceIn(0f, min(rectW, rectH) * 0.5f)
        writeRectPositions(fit[0], fit[1], fit[2], fit[3])
        writeCroppedUvs(1f, 1f, bottomOrigin = isBottomOrigin)

        GLES20.glUseProgram(program2dRounded)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)

        GLES20.glUniformMatrix4fv(uTexMatrix2dRounded, 1, false, identityMatrix, 0)
        GLES20.glUniform2f(uRectSize2dRounded, rectW, rectH)
        GLES20.glUniform1f(uCornerRadius2dRounded, safeRadius)

        tempPosBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos2dRounded)
        GLES20.glVertexAttribPointer(aPos2dRounded, 2, GLES20.GL_FLOAT, false, 0, tempPosBuffer)

        tempUvBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aTex2dRounded)
        GLES20.glVertexAttribPointer(aTex2dRounded, 2, GLES20.GL_FLOAT, false, 0, tempUvBuffer)

        texCoordGlBottomOriginBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aLocalUv2dRounded)
        GLES20.glVertexAttribPointer(aLocalUv2dRounded, 2, GLES20.GL_FLOAT, false, 0, texCoordGlBottomOriginBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos2dRounded)
        GLES20.glDisableVertexAttribArray(aTex2dRounded)
        GLES20.glDisableVertexAttribArray(aLocalUv2dRounded)
    }

    /**
     * Draws a live hardware-decoded video frame from SurfaceTexture (GL_TEXTURE_EXTERNAL_OES)
     * with exact SurfaceTexture transform matrix, full-frame center-fit (zero cropping), and rounded corners.
     */
    fun drawRoundedRectOesVideo(
        oesTexId: Int,
        stMatrix: FloatArray,
        leftPx: Float,
        topPx: Float,
        rightPx: Float,
        bottomPx: Float,
        cornerRadiusPx: Float,
        videoWidth: Int,
        videoHeight: Int,
        rotationDegrees: Int
    ) {
        val fit = computeCenterFitCardRect(videoWidth, videoHeight, rotationDegrees, leftPx, topPx, rightPx, bottomPx)
        val rectW = (fit[2] - fit[0]).coerceAtLeast(1f)
        val rectH = (fit[3] - fit[1]).coerceAtLeast(1f)
        val safeRadius = cornerRadiusPx.coerceIn(0f, min(rectW, rectH) * 0.5f)
        writeRectPositions(fit[0], fit[1], fit[2], fit[3])
        writeCroppedUvs(1f, 1f, bottomOrigin = true)

        GLES20.glUseProgram(programOesRounded)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)

        GLES20.glUniformMatrix4fv(uTexMatrixOes, 1, false, stMatrix, 0)
        GLES20.glUniform2f(uRectSizeOes, rectW, rectH)
        GLES20.glUniform1f(uCornerRadiusOes, safeRadius)

        tempPosBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPosOes)
        GLES20.glVertexAttribPointer(aPosOes, 2, GLES20.GL_FLOAT, false, 0, tempPosBuffer)

        tempUvBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aTexOes)
        GLES20.glVertexAttribPointer(aTexOes, 2, GLES20.GL_FLOAT, false, 0, tempUvBuffer)

        texCoordGlBottomOriginBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aLocalUvOes)
        GLES20.glVertexAttribPointer(aLocalUvOes, 2, GLES20.GL_FLOAT, false, 0, texCoordGlBottomOriginBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPosOes)
        GLES20.glDisableVertexAttribArray(aTexOes)
        GLES20.glDisableVertexAttribArray(aLocalUvOes)
    }

    /**
     * Copies the current OES frame into a persistent GL_TEXTURE_2D via an offscreen FBO so that
     * finished videos cleanly hold their exact final frame while later segments play.
     */
    fun captureOesToTexture2D(
        oesTexId: Int,
        stMatrix: FloatArray,
        captureWidth: Int,
        captureHeight: Int
    ): Int {
        val safeW = captureWidth.coerceAtLeast(1).toFloat()
        val safeH = captureHeight.coerceAtLeast(1).toFloat()
        val scale = kotlin.math.min(1f, kotlin.math.min(outWidth.toFloat() / safeW, outHeight.toFloat() / safeH))
        val w = (safeW * scale).toInt().coerceIn(64, outWidth)
        val h = (safeH * scale).toInt().coerceIn(64, outHeight)
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val dstTex = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, dstTex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIds[0])
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, dstTex, 0)
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glDeleteTextures(1, ids, 0)
            return 0
        }
        GLES20.glViewport(0, 0, w, h)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(programOesRounded)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glUniformMatrix4fv(uTexMatrixOes, 1, false, stMatrix, 0)
        GLES20.glUniform2f(uRectSizeOes, w.toFloat(), h.toFloat())
        GLES20.glUniform1f(uCornerRadiusOes, 0f)

        quadPosBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPosOes)
        GLES20.glVertexAttribPointer(aPosOes, 2, GLES20.GL_FLOAT, false, 0, quadPosBuffer)

        texCoordGlBottomOriginBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aTexOes)
        GLES20.glVertexAttribPointer(aTexOes, 2, GLES20.GL_FLOAT, false, 0, texCoordGlBottomOriginBuffer)

        texCoordGlBottomOriginBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aLocalUvOes)
        GLES20.glVertexAttribPointer(aLocalUvOes, 2, GLES20.GL_FLOAT, false, 0, texCoordGlBottomOriginBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPosOes)
        GLES20.glDisableVertexAttribArray(aTexOes)
        GLES20.glDisableVertexAttribArray(aLocalUvOes)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outWidth, outHeight)
        GLES20.glEnable(GLES20.GL_BLEND)
        return dstTex
    }

    private fun writeRectPositions(leftPx: Float, topPx: Float, rightPx: Float, bottomPx: Float) {
        val x0 = (leftPx / outWidth.toFloat()) * 2f - 1f
        val x1 = (rightPx / outWidth.toFloat()) * 2f - 1f
        val yTop = 1f - (topPx / outHeight.toFloat()) * 2f
        val yBot = 1f - (bottomPx / outHeight.toFloat()) * 2f
        tempPosBuffer.clear()
        tempPosBuffer.put(x0).put(yBot)
        tempPosBuffer.put(x1).put(yBot)
        tempPosBuffer.put(x0).put(yTop)
        tempPosBuffer.put(x1).put(yTop)
        tempPosBuffer.position(0)
    }

    private fun writeCroppedUvs(uScale: Float, vScale: Float, bottomOrigin: Boolean) {
        val u0 = (1f - uScale) * 0.5f
        val u1 = 1f - u0
        val v0 = (1f - vScale) * 0.5f
        val v1 = 1f - v0
        tempUvBuffer.clear()
        if (bottomOrigin) {
            tempUvBuffer.put(u0).put(v0)
            tempUvBuffer.put(u1).put(v0)
            tempUvBuffer.put(u0).put(v1)
            tempUvBuffer.put(u1).put(v1)
        } else {
            tempUvBuffer.put(u0).put(v1)
            tempUvBuffer.put(u1).put(v1)
            tempUvBuffer.put(u0).put(v0)
            tempUvBuffer.put(u1).put(v0)
        }
        tempUvBuffer.position(0)
    }

    fun release() {
        GLES20.glDeleteFramebuffers(1, fboIds, 0)
        GLES20.glDeleteProgram(program2d)
        GLES20.glDeleteProgram(program2dRounded)
        GLES20.glDeleteProgram(programOesRounded)
    }

    private fun linkProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(prog)
            GLES20.glDeleteProgram(prog)
            throw IOException("GL program link failed: $log")
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw IOException("GL shader compile failed: $log")
        }
        return shader
    }

    private fun floatBufferOf(vararg values: Float): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(values)
                position(0)
            }

    companion object {
        private const val VS_SIMPLE = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = aTexCoord;
            }
        """

        private const val FS_TEX_2D = """
            precision mediump float;
            uniform sampler2D sTexture;
            varying vec2 vTexCoord;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord);
            }
        """

        private const val VS_ROUNDED = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            attribute vec2 aLocalUv;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            varying vec2 vLocalUv;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
                vLocalUv = aLocalUv;
            }
        """

        private const val FS_TEX_2D_ROUNDED = """
            precision mediump float;
            uniform sampler2D sTexture;
            uniform vec2 uRectSizePx;
            uniform float uCornerRadiusPx;
            varying vec2 vTexCoord;
            varying vec2 vLocalUv;
            void main() {
                vec2 p = (vLocalUv - 0.5) * uRectSizePx;
                vec2 halfSize = uRectSizePx * 0.5;
                float r = min(uCornerRadiusPx, min(halfSize.x, halfSize.y));
                vec2 q = abs(p) - (halfSize - vec2(r));
                float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
                float alpha = 1.0 - smoothstep(-0.75, 0.75, dist);
                vec4 c = texture2D(sTexture, vTexCoord);
                gl_FragColor = vec4(c.rgb * alpha, c.a * alpha);
            }
        """

        private const val FS_TEX_OES_ROUNDED = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES sTexture;
            uniform vec2 uRectSizePx;
            uniform float uCornerRadiusPx;
            varying vec2 vTexCoord;
            varying vec2 vLocalUv;
            void main() {
                vec2 p = (vLocalUv - 0.5) * uRectSizePx;
                vec2 halfSize = uRectSizePx * 0.5;
                float r = min(uCornerRadiusPx, min(halfSize.x, halfSize.y));
                vec2 q = abs(p) - (halfSize - vec2(r));
                float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
                float alpha = 1.0 - smoothstep(-0.75, 0.75, dist);
                vec4 c = texture2D(sTexture, vTexCoord);
                gl_FragColor = vec4(c.rgb * alpha, alpha);
            }
        """
    }
}

/**
 * Dedicated sequential video decoder backed by MediaExtractor + MediaCodec decoding directly
 * into a GL SurfaceTexture on a background HandlerThread so frame availability never deadlocks
 * and no frame is silently dropped or frozen under concurrent live playback or user interaction.
 */
internal class SequentialVideoDecoder(
    videoPath: String,
    private val oesTexId: Int
) {
    private val extractor = MediaExtractor()
    private val decoder: MediaCodec
    private val handlerThread = HandlerThread("GlassVideoExportST").apply { start() }
    private val frameSyncLock = Object()
    @Volatile private var frameAvailable = false
    private var surfaceTexture: SurfaceTexture? = null
    private var decoderSurface: Surface? = null
    private val bufferInfo = MediaCodec.BufferInfo()

    private var inputEos = false
    private var outputEos = false
    private var hasRenderedFrame = false
    private var basePtsUs: Long = -1L
    private var lastDecodedPtsUs = Long.MIN_VALUE
    private var stalledCycles = 0

    val hasAnyFrame: Boolean get() = hasRenderedFrame
    val videoWidth: Int
    val videoHeight: Int
    val rotationDegrees: Int
    val stMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    init {
        var initialized = false
        try {
            extractor.setDataSource(videoPath)
            var trackIndex = -1
            var selectedFormat: MediaFormat? = null
            for (t in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(t)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    trackIndex = t
                    selectedFormat = fmt
                    break
                }
            }
            if (trackIndex < 0 || selectedFormat == null) {
                throw IOException("لم يتم العثور على مسار فيديو صالح")
            }
            extractor.selectTrack(trackIndex)

            val mime = selectedFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            videoWidth = if (selectedFormat.containsKey(MediaFormat.KEY_WIDTH)) {
                selectedFormat.getInteger(MediaFormat.KEY_WIDTH)
            } else 0
            videoHeight = if (selectedFormat.containsKey(MediaFormat.KEY_HEIGHT)) {
                selectedFormat.getInteger(MediaFormat.KEY_HEIGHT)
            } else 0
            rotationDegrees = if (selectedFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                selectedFormat.getInteger(MediaFormat.KEY_ROTATION)
            } else {
                0
            }

            val st = SurfaceTexture(oesTexId)
            st.setOnFrameAvailableListener(
                {
                    synchronized(frameSyncLock) {
                        frameAvailable = true
                        frameSyncLock.notifyAll()
                    }
                },
                Handler(handlerThread.looper)
            )
            surfaceTexture = st
            val surf = Surface(st)
            decoderSurface = surf
            decoder = createAndStartDecoder(mime, selectedFormat, surf)
            initialized = true
        } finally {
            if (!initialized) {
                runCatching { decoderSurface?.release() }
                decoderSurface = null
                runCatching { surfaceTexture?.release() }
                surfaceTexture = null
                runCatching { extractor.release() }
                runCatching { handlerThread.quitSafely() }
            }
        }
    }

    private fun createAndStartDecoder(mime: String, format: MediaFormat, surface: Surface): MediaCodec {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !format.containsKey(MediaFormat.KEY_PRIORITY)) {
            runCatching { format.setInteger(MediaFormat.KEY_PRIORITY, 1) }
        }
        val requestedSdrToneMap = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isHdrColorTransfer(format)
        if (requestedSdrToneMap) {
            runCatching {
                format.setInteger(
                    MediaFormat.KEY_COLOR_TRANSFER_REQUEST,
                    MediaFormat.COLOR_TRANSFER_SDR_VIDEO
                )
            }
        }

        fun tryStart(codec: MediaCodec): MediaCodec {
            try {
                try {
                    codec.configure(format, surface, null, 0)
                } catch (e: Exception) {
                    if (requestedSdrToneMap && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        format.removeKey(MediaFormat.KEY_COLOR_TRANSFER_REQUEST)
                        codec.configure(format, surface, null, 0)
                    } else {
                        throw e
                    }
                }
                codec.start()
                return codec
            } catch (e: Exception) {
                runCatching { codec.release() }
                throw e
            }
        }

        // First try default (hardware-accelerated) decoder for blazing speed.
        // If all hardware decoder slots are occupied by live MediaPlayer playback on a budget SoC
        // (either configure() or start() may fail), automatically fall back to a dedicated software decoder.
        runCatching {
            return tryStart(MediaCodec.createDecoderByType(mime))
        }

        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (info in codecList.codecInfos) {
            if (info.isEncoder) continue
            val supportsMime = info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            if (!supportsMime) continue
            val isSoftware = info.name.startsWith("c2.android.", ignoreCase = true) ||
                info.name.startsWith("OMX.google.", ignoreCase = true)
            if (!isSoftware) continue
            runCatching {
                return tryStart(MediaCodec.createByCodecName(info.name))
            }
        }
        throw IOException("تعذر تشغيل وحدة فك ترميز الفيديو")
    }

    /**
     * Advances decoding monotonically until the frame at or after [targetPtsUs] is latched into
     * the OES SurfaceTexture (or EOS is reached). Returns true if at least one valid frame exists.
     */
    fun advanceToPtsUs(targetPtsUs: Long, isCancelled: () -> Boolean): Boolean {
        if (hasRenderedFrame && lastDecodedPtsUs >= targetPtsUs) {
            return true
        }
        if (outputEos) {
            return hasRenderedFrame
        }

        stalledCycles = 0
        while (!outputEos && !isCancelled()) {
            // Saturate decoder input queue non-blocking before waiting on output
            if (!inputEos) {
                var fedCount = 0
                while (!inputEos && fedCount < 4) {
                    val inIndex = try {
                        decoder.dequeueInputBuffer(0L)
                    } catch (_: Exception) {
                        inputEos = true
                        break
                    }
                    if (inIndex < 0) break
                    val inBuf = runCatching { decoder.getInputBuffer(inIndex) }.getOrNull() ?: break
                    val sampleSize = try {
                        extractor.readSampleData(inBuf, 0)
                    } catch (_: Exception) {
                        -1
                    }
                    if (sampleSize < 0) {
                        runCatching {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        }
                        inputEos = true
                    } else {
                        val rawPts = extractor.sampleTime.coerceAtLeast(0L)
                        if (basePtsUs < 0L) basePtsUs = rawPts
                        val normPts = (rawPts - basePtsUs).coerceAtLeast(0L)
                        runCatching {
                            decoder.queueInputBuffer(inIndex, 0, sampleSize, normPts, 0)
                        }.onFailure {
                            inputEos = true
                        }
                        extractor.advance()
                        fedCount++
                    }
                }
            }

            // Drain decoded output buffers until we reach targetPtsUs or EOS
            val outIndex = try {
                decoder.dequeueOutputBuffer(bufferInfo, 2_000L)
            } catch (_: Exception) {
                break
            }
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    stalledCycles++
                    if (stalledCycles > 1_250) break
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    stalledCycles = 0
                }
                outIndex >= 0 -> {
                    stalledCycles = 0
                    val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    val hasData = bufferInfo.size > 0
                    val framePtsUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L)
                    // Render very first frame, frames at/past targetPtsUs, or EOS frame
                    val shouldRender = hasData && (!hasRenderedFrame || framePtsUs >= targetPtsUs || isEos)
                    if (shouldRender) {
                        synchronized(frameSyncLock) { frameAvailable = false }
                    }
                    val released = runCatching { decoder.releaseOutputBuffer(outIndex, shouldRender) }.isSuccess
                    if (shouldRender && released) {
                        if (awaitAndLatchFrame()) {
                            hasRenderedFrame = true
                            lastDecodedPtsUs = max(lastDecodedPtsUs, framePtsUs)
                        }
                    } else if (hasData) {
                        lastDecodedPtsUs = max(lastDecodedPtsUs, framePtsUs)
                    }
                    if (isEos) {
                        outputEos = true
                        break
                    }
                    if (shouldRender && lastDecodedPtsUs >= targetPtsUs) {
                        break
                    }
                }
            }
        }
        return hasRenderedFrame
    }

    private fun awaitAndLatchFrame(): Boolean {
        val st = surfaceTexture ?: return false
        synchronized(frameSyncLock) {
            val deadline = System.currentTimeMillis() + 2_500L
            while (!frameAvailable) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) return false
                try {
                    frameSyncLock.wait(min(remaining, 100L))
                } catch (_: InterruptedException) {
                    return false
                }
            }
            frameAvailable = false
        }
        return runCatching {
            st.updateTexImage()
            st.getTransformMatrix(stMatrix)
            true
        }.getOrDefault(false)
    }

    fun release() {
        runCatching { decoder.stop() }
        runCatching { decoder.release() }
        runCatching { decoderSurface?.release() }
        decoderSurface = null
        runCatching { surfaceTexture?.release() }
        surfaceTexture = null
        runCatching { extractor.release() }
        runCatching { handlerThread.quitSafely() }
    }
}

internal fun isHdrColorTransfer(format: MediaFormat): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
    if (!format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) return false
    val transfer = runCatching { format.getInteger(MediaFormat.KEY_COLOR_TRANSFER) }.getOrDefault(0)
    return transfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
        transfer == MediaFormat.COLOR_TRANSFER_HLG
}

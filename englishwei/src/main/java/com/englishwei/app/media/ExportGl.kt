package com.englishwei.app.media

import android.graphics.SurfaceTexture
import android.opengl.EGL14 as EGL
import android.opengl.EGLExt
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES20 as GL
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import kotlinx.coroutines.ensureActive
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext

/** One decoder frame is latched and drawn before the next one is released. */
internal class ExportGl(private val width: Int, private val height: Int, rotation: Int) : Closeable {
    private var display = EGL.EGL_NO_DISPLAY
    private var context = EGL.EGL_NO_CONTEXT
    private var window = EGL.EGL_NO_SURFACE
    private val callback = HandlerThread("FilmExportFrames")
    private val available = Semaphore(0)
    private var surface: Surface? = null
    private var texture: SurfaceTexture? = null
    private var videoProgram = 0
    private var captionProgram = 0
    private var videoTexture = 0
    private var captionTexture = 0
    private var previous: ExportCaption? = null
    private var bandHeight = 0
    private val transform = FloatArray(16)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val positions = buffer(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    // Decoder UVs are bottom to top. Bitmap row zero starts at the top.
    private val videoUvs = when (rotation) {
        0 -> buffer(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
        90 -> buffer(1f, 0f, 1f, 1f, 0f, 0f, 0f, 1f)
        180 -> buffer(1f, 1f, 0f, 1f, 1f, 0f, 0f, 0f)
        270 -> buffer(0f, 1f, 0f, 0f, 1f, 1f, 1f, 0f)
        else -> error("Unsupported video rotation")
    }
    private val bitmapUvs = buffer(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)

    fun open(encoder: Surface): Surface {
        display = EGL.eglGetDisplay(EGL.EGL_DEFAULT_DISPLAY)
        check(display != EGL.EGL_NO_DISPLAY)
        val version = IntArray(2)
        check(EGL.eglInitialize(display, version, 0, version, 1))
        val attributes = intArrayOf(
            EGL.EGL_RED_SIZE, 8, EGL.EGL_GREEN_SIZE, 8, EGL.EGL_BLUE_SIZE, 8,
            EGL.EGL_SURFACE_TYPE, EGL.EGL_WINDOW_BIT,
            EGL.EGL_RENDERABLE_TYPE, EGL.EGL_OPENGL_ES2_BIT,
            EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL.EGL_NONE
        )
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        check(EGL.eglChooseConfig(display, attributes, 0, configs, 0, 1, IntArray(1), 0))
        val config = requireNotNull(configs[0])
        context = EGL.eglCreateContext(display, config, EGL.EGL_NO_CONTEXT,
            intArrayOf(EGL.EGL_CONTEXT_CLIENT_VERSION, 2, EGL.EGL_NONE), 0)
        check(context != EGL.EGL_NO_CONTEXT)
        window = EGL.eglCreateWindowSurface(display, config, encoder, intArrayOf(EGL.EGL_NONE), 0)
        check(window != EGL.EGL_NO_SURFACE)
        check(EGL.eglMakeCurrent(display, window, window, context))
        videoProgram = program(true)
        captionProgram = program(false)
        videoTexture = createTexture(GL_TEXTURE_EXTERNAL_OES)
        captionTexture = createTexture(GL.GL_TEXTURE_2D)
        check(GL.glGetError() == GL.GL_NO_ERROR)
        callback.start()
        val decoded = SurfaceTexture(videoTexture)
        texture = decoded
        decoded.setOnFrameAvailableListener({ available.release() }, Handler(callback.looper))
        return Surface(decoded).also { surface = it }
    }

    fun render(job: CoroutineContext, timeUs: Long, cue: ExportCaption?) {
        val deadline = SystemClock.elapsedRealtime() + 5_000
        while (!available.tryAcquire(50, TimeUnit.MILLISECONDS)) {
            job.ensureActive()
            check(SystemClock.elapsedRealtime() < deadline) { "Decoder frame missing" }
        }
        job.ensureActive()
        val image = requireNotNull(texture)
        image.updateTexImage()
        image.getTransformMatrix(transform)
        GL.glViewport(0, 0, width, height)
        GL.glBindTexture(GL_TEXTURE_EXTERNAL_OES, videoTexture)
        draw(videoProgram, videoUvs, transform)

        if (cue != null) {
            GL.glBindTexture(GL.GL_TEXTURE_2D, captionTexture)
            if (cue != previous) {
                val bitmap = captionBand(width, height, cue)
                try {
                    bandHeight = bitmap.height
                    GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, bitmap, 0)
                } finally { bitmap.recycle() }
                previous = cue
            }
            GL.glViewport(0, height / 16, width, bandHeight)
            GL.glEnable(GL.GL_BLEND)
            // Canvas creates premultiplied pixels, including the anti-aliased text edges.
            GL.glBlendFunc(GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA)
            draw(captionProgram, bitmapUvs, identity)
            GL.glDisable(GL.GL_BLEND)
        }
        check(GL.glGetError() == GL.GL_NO_ERROR)
        check(EGLExt.eglPresentationTimeANDROID(display, window, timeUs * 1_000L))
        check(EGL.eglSwapBuffers(display, window))
    }

    private fun draw(program: Int, uv: FloatBuffer, matrix: FloatArray) {
        GL.glUseProgram(program)
        GL.glUniformMatrix4fv(GL.glGetUniformLocation(program, "matrix"), 1, false, matrix, 0)
        GL.glEnableVertexAttribArray(0)
        GL.glEnableVertexAttribArray(1)
        GL.glVertexAttribPointer(0, 2, GL.GL_FLOAT, false, 0, positions)
        GL.glVertexAttribPointer(1, 2, GL.GL_FLOAT, false, 0, uv)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
    }

    override fun close() {
        texture?.setOnFrameAvailableListener(null)
        surface?.release()
        texture?.release()
        if (callback.isAlive) callback.quitSafely()
        if (display != EGL.EGL_NO_DISPLAY) {
            EGL.eglMakeCurrent(display, EGL.EGL_NO_SURFACE, EGL.EGL_NO_SURFACE, EGL.EGL_NO_CONTEXT)
            if (window != EGL.EGL_NO_SURFACE) EGL.eglDestroySurface(display, window)
            // Programs and textures belong exclusively to this unshared context.
            if (context != EGL.EGL_NO_CONTEXT) EGL.eglDestroyContext(display, context)
            EGL.eglReleaseThread()
            EGL.eglTerminate(display)
        }
    }
}

private fun buffer(vararg values: Float): FloatBuffer =
    ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply { put(values); rewind() }

private fun createTexture(target: Int): Int {
    val ids = IntArray(1)
    GL.glGenTextures(1, ids, 0)
    GL.glBindTexture(target, ids[0])
    GL.glTexParameteri(target, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
    GL.glTexParameteri(target, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
    GL.glTexParameteri(target, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
    GL.glTexParameteri(target, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
    return ids[0]
}

private fun program(external: Boolean): Int {
    val program = GL.glCreateProgram()
    val ok = IntArray(1)
    fun shader(type: Int, source: String) {
        val handle = GL.glCreateShader(type)
        GL.glShaderSource(handle, source)
        GL.glCompileShader(handle)
        GL.glGetShaderiv(handle, GL.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { GL.glGetShaderInfoLog(handle) }
        GL.glAttachShader(program, handle)
        GL.glDeleteShader(handle)
    }
    shader(GL.GL_VERTEX_SHADER, """
        attribute vec2 position;
        attribute vec2 uv;
        uniform mat4 matrix;
        varying vec2 vUv;
        void main() {
            gl_Position = vec4(position, 0.0, 1.0);
            vUv = (matrix * vec4(uv, 0.0, 1.0)).xy;
        }
    """.trimIndent())
    val prefix = if (external) "#extension GL_OES_EGL_image_external : require\n" else ""
    val sampler = if (external) "samplerExternalOES" else "sampler2D"
    shader(GL.GL_FRAGMENT_SHADER, prefix + """
        precision mediump float;
        uniform $sampler pixels;
        varying vec2 vUv;
        void main() { gl_FragColor = texture2D(pixels, vUv); }
    """.trimIndent())
    GL.glBindAttribLocation(program, 0, "position")
    GL.glBindAttribLocation(program, 1, "uv")
    GL.glLinkProgram(program)
    GL.glGetProgramiv(program, GL.GL_LINK_STATUS, ok, 0)
    check(ok[0] != 0) { GL.glGetProgramInfoLog(program) }
    return program
}

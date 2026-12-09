package com.lumera.app.launcher.glass

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * NeonGlass: the home screen's film and its glass drawn in one place, on the graphics chip.
 *
 * Android 12 (the Ugoos SK3) has no RuntimeShader, and a film on a SurfaceView can't be blurred by
 * anything drawn over it. So the film comes here instead: the player decodes into a
 * [SurfaceTexture], and every frame this thread draws the film sharp across the screen, makes a
 * soft copy of it (a quarter-size frame blurred by a dual Kawase filter, cheap even at 4K), and
 * then, for each pane of glass the home screen lays out, draws that soft copy inside the pane's
 * rounded shape: bent inward near the rim like a thick lens, with a hair of colour split at the
 * very edge, a little more saturated and lit than the film, darker for menus. The window above
 * draws the rims, gloss and text as before, so the panes become real glass with no other change.
 *
 * All GL work runs on its own thread; the main thread only hands over pane rectangles.
 */
internal class NeonGlassRenderer private constructor() {

    /** Where the player draws. Lives as long as the renderer, whether or not a screen is attached. */
    lateinit var input: Surface
        private set

    private val thread = HandlerThread("NeonGlass").apply { start() }
    private val handler = Handler(thread.looper)
    private val panes = AtomicReference(FloatArray(0))
    @Volatile private var videoAspect = 0f
    @Volatile private var released = false

    private lateinit var egl: EGLDisplay
    private lateinit var context: EGLContext
    private lateinit var config: EGLConfig
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE
    private var outW = 0
    private var outH = 0
    private lateinit var texture: SurfaceTexture
    private var oesTex = 0
    private val texMatrix = FloatArray(16)
    private var newFrame = false
    private var dirty = true
    private var hasFrame = false
    private var lastPanes: FloatArray? = null

    private var progOes = 0
    private var progDown = 0
    private var progUp = 0
    private var progPane = 0
    private val fbo = IntArray(3)
    private val fboTex = IntArray(3)
    private val fboW = IntArray(3)
    private val fboH = IntArray(3)
    private val blurFbo = IntArray(2)
    private val blurTex = IntArray(2)
    private lateinit var quad: FloatBuffer

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (released) return
            tick()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun setup(): Boolean {
        egl = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(egl, version, 0, version, 1)) return false
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        if (!EGL14.eglChooseConfig(egl, attribs, 0, configs, 0, 1, count, 0) || count[0] == 0) return false
        config = configs[0]!!
        context = EGL14.eglCreateContext(egl, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        if (context == EGL14.EGL_NO_CONTEXT) return false
        pbuffer = EGL14.eglCreatePbufferSurface(egl, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        if (!EGL14.eglMakeCurrent(egl, pbuffer, pbuffer, context)) return false

        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        oesTex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        texture = SurfaceTexture(oesTex)
        texture.setOnFrameAvailableListener({ newFrame = true }, handler)
        input = Surface(texture)

        progOes = program(VS_FILM, FS_OES) ?: return false
        progDown = program(VS, FS_DOWN) ?: return false
        progUp = program(VS, FS_UP) ?: return false
        progPane = program(VS, FS_PANE) ?: return false
        quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        Choreographer.getInstance().postFrameCallback(frameCallback)
        return true
    }

    /** The screen to draw on, from the SurfaceView under the window; null when it goes. */
    fun attach(surface: Surface?, width: Int, height: Int) {
        val done = CountDownLatch(1)
        handler.post {
            if (window != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(egl, pbuffer, pbuffer, context)
                EGL14.eglDestroySurface(egl, window)
                window = EGL14.EGL_NO_SURFACE
            }
            if (surface != null && surface.isValid && !released) {
                window = EGL14.eglCreateWindowSurface(egl, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
                if (window == EGL14.EGL_NO_SURFACE) Log.w(TAG, "can't draw on the screen surface")
                outW = width
                outH = height
                makeTargets()
                dirty = true
            }
            done.countDown()
        }
        // The SurfaceView's callbacks must not return before the GL thread has let go of it
        done.await(500, TimeUnit.MILLISECONDS)
    }

    @Volatile private var leanX = 0f
    @Volatile private var leanY = 0f
    @Volatile private var leanScale = 1f

    /** The film shifted by (x, y) px and enlarged round the middle, as the home screen leans. */
    fun setLean(x: Float, y: Float, scale: Float) {
        if (x == leanX && y == leanY && scale == leanScale) return
        leanX = x; leanY = y; leanScale = scale
        handler.post { dirty = true }
    }

    fun setVideoAspect(aspect: Float) {
        videoAspect = aspect
        handler.post { dirty = true }
    }

    /** Panes as [x, y, w, h, radius, kind, clipL, clipT, clipR, clipB] per pane, in surface pixels. */
    fun setPanes(data: FloatArray) {
        panes.set(data)
    }

    private val drawTick = Runnable { if (!released) tick() }

    /** Draws the glass now if the panes moved, rather than at the GL thread's next vsync. */
    fun drawNow() {
        if (panes.get() === lastPanes) return
        handler.removeCallbacks(drawTick)
        handler.post(drawTick)
    }

    fun release() {
        released = true
        handler.post {
            runCatching {
                EGL14.eglMakeCurrent(egl, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(egl, window)
                EGL14.eglDestroySurface(egl, pbuffer)
                EGL14.eglDestroyContext(egl, context)
                EGL14.eglTerminate(egl)
                input.release()
                texture.release()
            }
            thread.quitSafely()
        }
    }

    private fun tick() {
        if (newFrame) {
            newFrame = false
            // Always latch, screen or not, so the decoder never waits on us
            runCatching { texture.updateTexImage(); texture.getTransformMatrix(texMatrix) }
            hasFrame = true
            dirty = true
        }
        val p = panes.get()
        if (p !== lastPanes) {
            lastPanes = p
            dirty = true
        }
        if (!dirty || window == EGL14.EGL_NO_SURFACE || outW == 0) return
        dirty = false
        EGL14.eglMakeCurrent(egl, window, window, context)
        draw(p)
        EGL14.eglSwapBuffers(egl, window)
    }

    private fun makeTargets() {
        GLES20.glDeleteFramebuffers(3, fbo, 0)
        GLES20.glDeleteTextures(3, fboTex, 0)
        GLES20.glDeleteFramebuffers(2, blurFbo, 0)
        GLES20.glDeleteTextures(2, blurTex, 0)
        for (i in 0..2) {
            fboW[i] = maxOf(1, outW shr (2 + i))
            fboH[i] = maxOf(1, outH shr (2 + i))
        }
        GLES20.glGenFramebuffers(3, fbo, 0)
        GLES20.glGenTextures(3, fboTex, 0)
        for (i in 0..2) target(fbo[i], fboTex[i], fboW[i], fboH[i])
        // Up-sample targets: 1/8 and 1/4 size
        GLES20.glGenFramebuffers(2, blurFbo, 0)
        GLES20.glGenTextures(2, blurTex, 0)
        target(blurFbo[0], blurTex[0], fboW[1], fboH[1])
        target(blurFbo[1], blurTex[1], fboW[0], fboH[0])
    }

    private fun target(fb: Int, tex: Int, w: Int, h: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fb)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    /** The film's rectangle on the screen, in 0..1, centred as the SurfaceView path places it. */
    private fun frameRect(): FloatArray {
        val a = videoAspect
        var l = 0f
        var t = 0f
        if (a > 0f) {
            val (fw, fh) = com.lumera.app.dream.videoFrame(outW, outH, a)
            l = (outW - fw) / 2f / outW
            t = (outH - fh) / 2f / outH
        }
        // The lean: enlarged round the middle, then shifted, as the window's backdrop layer does
        val s = leanScale
        val dx = leanX / outW
        val dy = leanY / outH
        fun x(v: Float) = 0.5f + (v - 0.5f) * s + dx
        fun y(v: Float) = 0.5f + (v - 0.5f) * s + dy
        return floatArrayOf(x(l), y(t), x(1f - l), y(1f - t))
    }

    private fun draw(p: FloatArray) {
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        if (!hasFrame) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, outW, outH)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }
        val r = frameRect()
        // 1. The film into the quarter-size target, then the blur chain: 1/4 -> 1/8 -> 1/16 -> 1/8 -> 1/4
        film(fbo[0], fboW[0], fboH[0], r)
        pass(progDown, fboTex[0], fboW[0], fboH[0], fbo[1], fboW[1], fboH[1])
        pass(progDown, fboTex[1], fboW[1], fboH[1], fbo[2], fboW[2], fboH[2])
        pass(progUp, fboTex[2], fboW[2], fboH[2], blurFbo[0], fboW[1], fboH[1])
        pass(progUp, blurTex[0], fboW[1], fboH[1], blurFbo[1], fboW[0], fboH[0])
        // 2. The film sharp on the screen
        film(0, outW, outH, r)
        // 3. Each pane of glass
        if (p.isEmpty()) return
        GLES20.glUseProgram(progPane)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, blurTex[1])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progPane, "uBlur"), 0)
        // Liquid glass shows more of the film's shapes: the 1/8 step of the chain, less blurred
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTex[1])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progPane, "uClear"), 2)
        // The quarter-size film before the blur: the rim bends real detail, not only colour
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTex[0])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progPane, "uSharp"), 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progPane, "uOut"), outW.toFloat(), outH.toFloat())
        val uRect = GLES20.glGetUniformLocation(progPane, "uRect")
        val uShape = GLES20.glGetUniformLocation(progPane, "uShape")
        var i = 0
        while (i + PANE_FLOATS <= p.size) {
            val x = p[i]; val y = p[i + 1]; val w = p[i + 2]; val h = p[i + 3]
            val cl = p[i + 6].coerceAtLeast(0f); val ct = p[i + 7].coerceAtLeast(0f)
            val cr = p[i + 8].coerceAtMost(outW.toFloat()); val cb = p[i + 9].coerceAtMost(outH.toFloat())
            if (w > 1f && h > 1f && cr > cl && cb > ct) {
                // Scissor in GL's bottom-up pixels
                GLES20.glScissor(cl.toInt(), (outH - cb).toInt(), (cr - cl).toInt() + 1, (cb - ct).toInt() + 1)
                GLES20.glUniform4f(uRect, x, y, w, h)
                GLES20.glUniform2f(uShape, p[i + 4], p[i + 5])
                rect(x - 2f, y - 2f, x + w + 2f, y + h + 2f)
            }
            i += PANE_FLOATS
        }
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun film(target: Int, w: Int, h: Int, r: FloatArray) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(progOes)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progOes, "uTex"), 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(progOes, "uTexMatrix"), 1, false, texMatrix, 0)
        // r is in 0..1 of the target, top-down; in clip space the bottom-left corner comes first
        GLES20.glUniform4f(GLES20.glGetUniformLocation(progOes, "uQuad"), r[0] * 2 - 1, 1 - r[3] * 2, r[2] * 2 - 1, 1 - r[1] * 2)
        ndc(r[0], r[1], r[2], r[3])
    }

    private fun pass(prog: Int, src: Int, sw: Int, sh: Int, dst: Int, dw: Int, dh: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, dst)
        GLES20.glViewport(0, 0, dw, dh)
        GLES20.glUseProgram(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, src)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uTex"), 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(prog, "uHalf"), 0.5f / sw, 0.5f / sh)
        ndc(0f, 0f, 1f, 1f)
    }

    /** A quad over [l, t, r, b] given in 0..1 of the viewport, top-down. */
    private fun ndc(l: Float, t: Float, r: Float, b: Float) {
        quadDraw(l * 2 - 1, 1 - t * 2, r * 2 - 1, 1 - b * 2)
    }

    /** A quad over a rectangle in screen pixels, top-down. */
    private fun rect(l: Float, t: Float, r: Float, b: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outW, outH)
        ndc(l / outW, t / outH, r / outW, b / outH)
    }

    private fun quadDraw(x0: Float, y0: Float, x1: Float, y1: Float) {
        // Triangle strip: top-left, bottom-left, top-right, bottom-right
        quad.position(0)
        quad.put(floatArrayOf(x0, y0, x0, y1, x1, y0, x1, y1)).position(0)
        val prog = IntArray(1).also { GLES20.glGetIntegerv(GLES20.GL_CURRENT_PROGRAM, it, 0) }[0]
        val aPos = GLES20.glGetAttribLocation(prog, "aPos")
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos)
    }

    private fun program(vs: String, fs: String): Int? {
        fun shader(type: Int, src: String): Int? {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) {
                Log.w(TAG, "shader: " + GLES20.glGetShaderInfoLog(s))
                return null
            }
            return s
        }
        val v = shader(GLES20.GL_VERTEX_SHADER, vs) ?: return null
        val f = shader(GLES20.GL_FRAGMENT_SHADER, fs) ?: return null
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            Log.w(TAG, "link: " + GLES20.glGetProgramInfoLog(p))
            return null
        }
        return p
    }

    companion object {
        private const val TAG = "NeonGlass"
        const val PANE_FLOATS = 10

        /** A renderer with its GL thread running, or null where the chip can't do it (the old path stays). */
        fun create(): NeonGlassRenderer? {
            val r = NeonGlassRenderer()
            val ok = BooleanArray(1)
            val done = CountDownLatch(1)
            r.handler.post {
                ok[0] = runCatching { r.setup() }.onFailure { Log.w(TAG, "setup failed", it) }.getOrDefault(false)
                done.countDown()
            }
            if (!done.await(1500, TimeUnit.MILLISECONDS) || !ok[0]) {
                Log.w(TAG, "NeonGlass unavailable, using the plain video surface")
                r.release()
                return null
            }
            Log.i(TAG, "NeonGlass running")
            return r
        }

        // The film's quad: vUv runs 0..1 over the film's own rectangle, given in clip space
        private const val VS_FILM = """
attribute vec2 aPos;
uniform vec4 uQuad;
varying vec2 vUv;
void main() {
    vUv = (aPos - uQuad.xy) / (uQuad.zw - uQuad.xy);
    gl_Position = vec4(aPos, 0.0, 1.0);
}"""

        private const val VS = """
attribute vec2 aPos;
varying vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}"""

        // The film: vUv runs 0..1 over the film's own rectangle
        private const val FS_OES = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
varying vec2 vUv;
void main() {
    vec2 uv = (uTexMatrix * vec4(vUv, 0.0, 1.0)).xy;
    gl_FragColor = vec4(texture2D(uTex, uv).rgb, 1.0);
}"""

        // Dual Kawase down-sample: the centre and four diagonal neighbours
        private const val FS_DOWN = """
precision mediump float;
uniform sampler2D uTex;
uniform vec2 uHalf;
varying vec2 vUv;
void main() {
    vec4 s = texture2D(uTex, vUv) * 4.0;
    s += texture2D(uTex, vUv - uHalf);
    s += texture2D(uTex, vUv + uHalf);
    s += texture2D(uTex, vUv + vec2(uHalf.x, -uHalf.y));
    s += texture2D(uTex, vUv - vec2(uHalf.x, -uHalf.y));
    gl_FragColor = s / 8.0;
}"""

        // Dual Kawase up-sample: a ring of eight taps
        private const val FS_UP = """
precision mediump float;
uniform sampler2D uTex;
uniform vec2 uHalf;
varying vec2 vUv;
void main() {
    vec4 s = texture2D(uTex, vUv + vec2(-uHalf.x * 2.0, 0.0));
    s += texture2D(uTex, vUv + vec2(-uHalf.x, uHalf.y)) * 2.0;
    s += texture2D(uTex, vUv + vec2(0.0, uHalf.y * 2.0));
    s += texture2D(uTex, vUv + vec2(uHalf.x, uHalf.y)) * 2.0;
    s += texture2D(uTex, vUv + vec2(uHalf.x * 2.0, 0.0));
    s += texture2D(uTex, vUv + vec2(uHalf.x, -uHalf.y)) * 2.0;
    s += texture2D(uTex, vUv + vec2(0.0, -uHalf.y * 2.0));
    s += texture2D(uTex, vUv + vec2(-uHalf.x, -uHalf.y)) * 2.0;
    gl_FragColor = s / 12.0;
}"""

        // One pane: rounded-box distance, a lens near the rim, colour split at the very edge.
        // uShape.x = corner radius in px, uShape.y = kind (0 liquid, 1 frost, 2 menu panel)
        private const val FS_PANE = """
precision highp float;
uniform sampler2D uBlur;
uniform sampler2D uSharp;
uniform sampler2D uClear;
uniform vec2 uOut;
uniform vec4 uRect;
uniform vec2 uShape;
float box(vec2 p, vec2 hs, float r) {
    vec2 q = abs(p) - hs + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}
vec3 soft(vec2 px) {
    return texture2D(uBlur, vec2(px.x / uOut.x, 1.0 - px.y / uOut.y)).rgb;
}
vec3 clear(vec2 px) {
    return texture2D(uClear, vec2(px.x / uOut.x, 1.0 - px.y / uOut.y)).rgb;
}
vec3 sharp(vec2 px) {
    return texture2D(uSharp, vec2(px.x / uOut.x, 1.0 - px.y / uOut.y)).rgb;
}
void main() {
    vec2 px = vec2(gl_FragCoord.x, uOut.y - gl_FragCoord.y);
    vec2 hs = uRect.zw * 0.5;
    vec2 c = uRect.xy + hs;
    vec2 p = px - c;
    float r = min(uShape.x, min(hs.x, hs.y));
    float d = box(p, hs, r);
    float alpha = clamp(0.5 - d, 0.0, 1.0);
    if (alpha <= 0.0) discard;
    vec2 eps = vec2(1.0, 0.0);
    vec2 n = normalize(vec2(box(p + eps.xy, hs, r) - box(p - eps.xy, hs, r),
                            box(p + eps.yx, hs, r) - box(p - eps.yx, hs, r)) + 1e-5);
    float kind = uShape.y;
    float thick = clamp(min(hs.x, hs.y) * 0.45, 6.0, 64.0);
    // 1 at the rim, 0 a lens-thickness inside
    float rim = clamp(1.0 + d / thick, 0.0, 1.0);
    float bend = kind < 0.5 ? rim * rim * thick * 0.55 : rim * rim * thick * 0.15;
    vec2 q = px - n * bend;
    vec3 col;
    if (kind < 0.5) {
        float split = rim * rim * rim * 2.5;
        col = vec3(clear(q - n * split).r, clear(q).g, clear(q + n * split).b);
        col = mix(col, soft(q), 0.35);
        // Near the rim the lens bends what is really behind, sharp, as thick glass does
        col = mix(col, sharp(q), rim * rim * rim * 0.5);
    } else {
        col = soft(q);
    }
    // A touch more colour and light than the film, as glass gathers it
    float luma = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(vec3(luma), col, kind < 0.5 ? 1.35 : 1.18);
    if (kind > 1.5) {
        col = col * 0.62;
    } else if (kind > 0.5) {
        col = col * 0.92 + 0.035;
    } else {
        // Liquid glass tones itself to what is behind: a bright film is dimmed under it so
        // white writing on it stays clear, a dark one lifted a little so the pane still reads
        col = col * mix(1.04, 0.82, smoothstep(0.45, 0.85, luma)) + 0.03 * (1.0 - luma);
    }
    // The glass's own thickness catching light just inside the rim, and the light from the top
    // left caught along that edge (strongest at the corner), with a fainter bounce opposite
    col += vec3(0.05) * pow(rim, 3.0);
    if (kind < 1.5) {
        vec2 L = normalize(vec2(-0.6, -0.8));
        float edge = pow(rim, 4.0);
        float spec = 0.55 * pow(max(dot(n, L), 0.0), 6.0) * edge + 0.25 * pow(max(dot(n, -L), 0.0), 6.0) * edge;
        col += vec3(spec);
    }
    gl_FragColor = vec4(clamp(col, 0.0, 1.0), alpha);
}"""
    }
}

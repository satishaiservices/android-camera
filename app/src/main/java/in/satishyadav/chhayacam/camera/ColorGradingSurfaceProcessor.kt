package `in`.satishyadav.chhayacam.camera

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.camera.core.CameraEffect
import androidx.camera.core.SurfaceOutput
import androidx.camera.core.SurfaceProcessor
import androidx.camera.core.SurfaceRequest
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executor

/**
 * Lightweight single-pass OpenGL ES 2.0 SurfaceProcessor for CameraX CameraEffect.
 * Renders all 15 real-time color grading & film looks smoothly on Android 10+ GPUs
 * with minimal battery overhead and zero extra dependencies.
 */
class ColorGradingSurfaceProcessor : SurfaceProcessor, SurfaceTexture.OnFrameAvailableListener {

    private val glThread = HandlerThread("ChhayaCamGL").apply { start() }
    private val glHandler = Handler(glThread.looper)
    val glExecutor: Executor = Executor { command -> glHandler.post(command) }

    @Volatile
    var activeFilterIndex: Int = FilmFilter.ORIGINAL.shaderIndex

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var pbufferSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId: Int = 0
    private var externalTexId: Int = 0
    private var aPositionLoc: Int = -1
    private var aTexCoordLoc: Int = -1
    private var uTexMatrixLoc: Int = -1
    private var uFilterModeLoc: Int = -1
    private var uTimeLoc: Int = -1

    private var inputSurfaceTexture: SurfaceTexture? = null
    private var inputSurface: Surface? = null
    private val outputSurfaces = LinkedHashMap<SurfaceOutput, EGLSurface>()

    private val texMatrix = FloatArray(16)
    private val outputMatrix = FloatArray(16)
    private var frameCounter = 0f
    private var isReleased = false

    private val vertexBuffer: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f
        )
    )
    private val texCoordBuffer: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f
        )
    )

    override fun onInputSurface(request: SurfaceRequest) {
        if (isReleased) {
            request.willNotProvideSurface()
            return
        }
        ensureGlInitialized()
        releaseInput()

        val size = request.resolution
        val st = SurfaceTexture(externalTexId).apply {
            setDefaultBufferSize(size.width, size.height)
            setOnFrameAvailableListener(this@ColorGradingSurfaceProcessor, glHandler)
        }
        val surface = Surface(st)
        inputSurfaceTexture = st
        inputSurface = surface

        request.provideSurface(surface, glExecutor) {
            st.setOnFrameAvailableListener(null)
            surface.release()
            st.release()
            if (inputSurface === surface) inputSurface = null
            if (inputSurfaceTexture === st) inputSurfaceTexture = null
        }
    }

    override fun onOutputSurface(surfaceOutput: SurfaceOutput) {
        if (isReleased) {
            surfaceOutput.close()
            return
        }
        ensureGlInitialized()

        val surface = surfaceOutput.getSurface(glExecutor) {
            val eglSurface = outputSurfaces.remove(surfaceOutput)
            if (eglSurface != null && eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
            }
            surfaceOutput.close()
        }

        val config = eglConfig ?: run {
            surfaceOutput.close()
            return
        }

        val eglSurface = try {
            EGL14.eglCreateWindowSurface(
                eglDisplay,
                config,
                surface,
                intArrayOf(EGL14.EGL_NONE),
                0
            )
        } catch (_: Exception) {
            EGL14.EGL_NO_SURFACE
        }

        if (eglSurface == null || eglSurface == EGL14.EGL_NO_SURFACE) {
            surfaceOutput.close()
            return
        }
        outputSurfaces[surfaceOutput] = eglSurface
    }

    override fun onFrameAvailable(surfaceTexture: SurfaceTexture) {
        if (isReleased || programId == 0) return
        val st = inputSurfaceTexture ?: return

        try {
            EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        } catch (_: Exception) {
            return
        }

        frameCounter = (frameCounter + 1f) % 1000f
        val filterMode = activeFilterIndex
        val timestampNs = st.timestamp

        val iterator = outputSurfaces.entries.iterator()
        while (iterator.hasNext()) {
            val (surfaceOutput, eglSurface) = iterator.next()
            try {
                if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                    continue
                }
                surfaceOutput.updateTransformMatrix(outputMatrix, texMatrix)
                val outSize = surfaceOutput.size
                GLES20.glViewport(0, 0, outSize.width, outSize.height)

                GLES20.glUseProgram(programId)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, externalTexId)

                GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, outputMatrix, 0)
                GLES20.glUniform1i(uFilterModeLoc, filterMode)
                GLES20.glUniform1f(uTimeLoc, frameCounter)

                GLES20.glEnableVertexAttribArray(aPositionLoc)
                GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

                GLES20.glEnableVertexAttribArray(aTexCoordLoc)
                GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, timestampNs)
                EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            } catch (_: Exception) {
                // Skip transient output surface errors safely.
            }
        }

        try {
            EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
        } catch (_: Exception) {
        }
    }

    fun release() {
        glHandler.post {
            if (isReleased) return@post
            isReleased = true
            releaseInput()
            outputSurfaces.values.forEach { surface ->
                if (surface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, surface)
                }
            }
            outputSurfaces.clear()
            if (programId != 0) {
                GLES20.glDeleteProgram(programId)
                programId = 0
            }
            if (externalTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(externalTexId), 0)
                externalTexId = 0
            }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
                if (pbufferSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, pbufferSurface)
                    pbufferSurface = EGL14.EGL_NO_SURFACE
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                    eglContext = EGL14.EGL_NO_CONTEXT
                }
                EGL14.eglTerminate(eglDisplay)
                eglDisplay = EGL14.EGL_NO_DISPLAY
            }
            glThread.quitSafely()
        }
    }

    private fun releaseInput() {
        inputSurfaceTexture?.setOnFrameAvailableListener(null)
        inputSurface?.release()
        inputSurfaceTexture?.release()
        inputSurface = null
        inputSurfaceTexture = null
    }

    private fun ensureGlInitialized() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && programId != 0) return

        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        EGL14.eglInitialize(eglDisplay, version, 0, version, 1)

        val attribList = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)
        eglConfig = configs[0] ?: throw IllegalStateException("No suitable EGL config found")

        val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)

        pbufferSurface = EGL14.eglCreatePbufferSurface(
            eglDisplay,
            eglConfig,
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE),
            0
        )
        EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)

        programId = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
        uTexMatrixLoc = GLES20.glGetUniformLocation(programId, "uTexMatrix")
        uFilterModeLoc = GLES20.glGetUniformLocation(programId, "uFilterMode")
        uTimeLoc = GLES20.glGetUniformLocation(programId, "uTime")

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        externalTexId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, externalTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }

    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142

        const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uTexMatrix * aTexCoord).xy;
            }
        """

        // Single-pass low-power GLSL shader implementing all 15 ChhayaCam looks.
        const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            uniform int uFilterMode;
            uniform float uTime;

            float filmGrain(vec2 uv, float seed) {
                return fract(sin(dot(uv * vec2(127.1, 311.7) + seed, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
            }

            float luma(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            vec3 applyContrast(vec3 c, float amount) {
                return clamp((c - 0.5) * amount + 0.5, 0.0, 1.0);
            }

            vec3 applySaturation(vec3 c, float amount) {
                float g = luma(c);
                return clamp(mix(vec3(g), c, amount), 0.0, 1.0);
            }

            void main() {
                vec4 tex = texture2D(sTexture, vTexCoord);
                // Fast pass-through for Original (zero extra math, keeps pipeline bound continuously)
                if (uFilterMode == 0) {
                    gl_FragColor = tex;
                    return;
                }
                vec3 c = tex.rgb;

                if (uFilterMode == 1) {
                    // Black & White (Mono)
                    float g = luma(c);
                    c = vec3(g);
                } else if (uFilterMode == 2) {
                    // High-Contrast B&W
                    float g = luma(c);
                    c = applyContrast(vec3(g), 1.42);
                } else if (uFilterMode == 3) {
                    // Sepia
                    vec3 s;
                    s.r = dot(c, vec3(0.393, 0.769, 0.189));
                    s.g = dot(c, vec3(0.349, 0.686, 0.168));
                    s.b = dot(c, vec3(0.272, 0.534, 0.131));
                    c = clamp(s, 0.0, 1.0);
                } else if (uFilterMode == 4) {
                    // Vintage Film
                    c = applySaturation(c, 0.72);
                    c = c * vec3(1.06, 0.98, 0.86) + vec3(0.03, 0.02, 0.0);
                    c = applyContrast(c, 0.92);
                } else if (uFilterMode == 5) {
                    // Old Film (warm faded highlights + subtle grain)
                    float g = filmGrain(vTexCoord, uTime * 0.13) * 0.045;
                    c = applySaturation(c, 0.62);
                    c = c * vec3(1.05, 0.96, 0.80) + vec3(0.06, 0.04, 0.01);
                    c = clamp(mix(vec3(0.95, 0.88, 0.74), c, 0.86) + g, 0.0, 1.0);
                } else if (uFilterMode == 6) {
                    // Grain Film (authentic subtle grain)
                    float g = filmGrain(vTexCoord, uTime * 0.17) * 0.075;
                    c = applyContrast(c, 1.06);
                    c = applySaturation(c, 0.88);
                    c = clamp(c + g, 0.0, 1.0);
                } else if (uFilterMode == 7) {
                    // Warm Cinematic
                    c = applyContrast(c, 1.12);
                    c = c * vec3(1.09, 1.01, 0.88);
                    c = clamp(c, 0.0, 1.0);
                } else if (uFilterMode == 8) {
                    // Cool Teal Cinematic
                    c = applyContrast(c, 1.14);
                    float y = luma(c);
                    vec3 shadows = vec3(0.0, 0.06, 0.09);
                    vec3 highlights = vec3(0.06, 0.02, -0.02);
                    c = clamp(c + mix(shadows, highlights, y), 0.0, 1.0);
                } else if (uFilterMode == 9) {
                    // Vivid
                    c = applyContrast(c, 1.12);
                    c = applySaturation(c, 1.38);
                } else if (uFilterMode == 10) {
                    // Matte Fade
                    c = applySaturation(c, 0.80);
                    c = c * 0.82 + vec3(0.08, 0.075, 0.07);
                    c = clamp(c, 0.0, 1.0);
                } else if (uFilterMode == 11) {
                    // Retro Warm
                    c = applySaturation(c, 0.84);
                    c = c * vec3(1.12, 0.99, 0.80) + vec3(0.02, 0.01, 0.0);
                    c = applyContrast(c, 1.04);
                } else if (uFilterMode == 12) {
                    // Emerald Moody
                    c = applyContrast(c, 1.16);
                    c = applySaturation(c, 0.78);
                    c = c * vec3(0.88, 1.04, 0.94) + vec3(-0.01, 0.02, 0.01);
                    c = clamp(c, 0.0, 1.0);
                } else if (uFilterMode == 13) {
                    // Old Film B&W (warm faded monochrome + grain)
                    float g = luma(c);
                    float grain = filmGrain(vTexCoord, uTime * 0.13) * 0.06;
                    vec3 tone = vec3(g * 0.82 + 0.08);
                    tone = tone * vec3(1.03, 1.0, 0.94);
                    c = clamp(tone + grain, 0.0, 1.0);
                } else if (uFilterMode == 14) {
                    // Vintage B&W (rich classic monochrome + subtle grain)
                    float g = luma(c);
                    float grain = filmGrain(vTexCoord, uTime * 0.11) * 0.04;
                    vec3 tone = applyContrast(vec3(g), 1.18);
                    tone = tone * vec3(1.01, 1.0, 0.96) + vec3(0.02);
                    c = clamp(tone + grain, 0.0, 1.0);
                }

                gl_FragColor = vec4(c, tex.a);
            }
        """
    }
}

/**
 * Convenience CameraEffect wrapper attaching ColorGradingSurfaceProcessor to targeted use cases.
 */
class ColorGradingCameraEffect(
    targets: Int,
    private val processor: ColorGradingSurfaceProcessor,
    onError: (Throwable) -> Unit
) : CameraEffect(targets, processor.glExecutor, processor, { error -> onError(error) })

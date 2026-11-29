package com.dskmusic.vidgrid.render

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.Surface
import com.dskmusic.vidgrid.data.MAX_CELLS
import com.dskmusic.vidgrid.data.Project
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class RenderState(val project: Project, val dir: File, val timeMs: Long, val animate: Boolean, val dip: Float = 0f)

/** Vista GL de la vista previa: cada celda tiene un SurfaceTexture al que dibuja su ExoPlayer. */
class MosaicSurfaceView(ctx: Context) : GLSurfaceView(ctx) {
    private val gl = MosaicGl(ctx)
    @Volatile var state: RenderState? = null
    /** Se llama (en el hilo principal) cada vez que se crean las superficies (también tras perder el contexto GL). */
    var onSurfaces: ((Array<Surface?>) -> Unit)? = null

    private val sts = arrayOfNulls<SurfaceTexture>(MAX_CELLS)
    private val surfaces = arrayOfNulls<Surface>(MAX_CELLS)
    private val frame = Array(MAX_CELLS) { AtomicBoolean(false) }
    private var w = 1
    private var h = 1

    init {
        setEGLContextClientVersion(2)
        setRenderer(object : Renderer {
            override fun onSurfaceCreated(g: GL10?, c: EGLConfig?) {
                gl.init()
                for (i in 0 until MAX_CELLS) {
                    surfaces[i]?.release(); sts[i]?.release()
                    val t = SurfaceTexture(gl.oesTex[i])
                    t.setOnFrameAvailableListener { frame[i].set(true) }
                    sts[i] = t
                    surfaces[i] = Surface(t)
                    gl.has[i] = false
                }
                val copy = surfaces.copyOf()
                post { onSurfaces?.invoke(copy) }
            }

            override fun onSurfaceChanged(g: GL10?, width: Int, height: Int) {
                w = width; h = height
            }

            override fun onDrawFrame(g: GL10?) {
                for (i in 0 until MAX_CELLS) {
                    if (frame[i].getAndSet(false)) {
                        try {
                            sts[i]?.updateTexImage()
                            sts[i]?.getTransformMatrix(gl.st[i])
                            gl.has[i] = true
                        } catch (_: Exception) {
                        }
                    }
                }
                val s = state
                if (s == null) {
                    GLES20.glClearColor(0f, 0f, 0f, 1f)
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                } else {
                    gl.draw(w, h, s.project, s.dir, s.timeMs, s.animate)
                    if (s.dip > 0.001f) gl.dip(w, h, s.dip)
                }
            }
        })
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    /** Copia lo que se está mostrando ahora mismo (para la miniatura del proyecto). */
    fun capture(cb: (android.graphics.Bitmap?) -> Unit) {
        if (width <= 0 || height <= 0) return cb(null)
        val bmp = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            android.view.PixelCopy.request(this, bmp, { r -> cb(if (r == android.view.PixelCopy.SUCCESS) bmp else null) }, android.os.Handler(android.os.Looper.getMainLooper()))
        } catch (_: Exception) {
            cb(null)
        }
    }

    /** Tamaño del búfer de la celda (para las celdas de imagen/GIF que se dibujan con Canvas). */
    fun setBufferSize(i: Int, w: Int, h: Int) {
        sts[i]?.setDefaultBufferSize(w, h)
    }

    /** Crea una Surface nueva para la celda (tras usarla con Canvas no puede volver a recibir un vídeo). */
    fun renewSurface(i: Int) {
        queueEvent {
            surfaces[i]?.release(); sts[i]?.release()
            val st = SurfaceTexture(gl.oesTex[i])
            st.setOnFrameAvailableListener { frame[i].set(true) }
            sts[i] = st
            surfaces[i] = Surface(st)
            gl.has[i] = false
            val copy = surfaces.copyOf()
            post { onSurfaces?.invoke(copy) }
        }
    }

    fun setVideoSize(i: Int, vw: Int, vh: Int) {
        gl.vw[i] = vw; gl.vh[i] = vh
    }

    /** La celda cambió de medio: hasta el primer fotograma nuevo se dibuja el marcador. */
    fun resetCell(i: Int) {
        gl.has[i] = false
        frame[i].set(false)
    }
}



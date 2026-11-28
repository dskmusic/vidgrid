package com.dskmusic.vidgrid.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dskmusic.vidgrid.VidGridApp
import com.dskmusic.vidgrid.data.Cell
import com.dskmusic.vidgrid.data.MediaUtil
import com.dskmusic.vidgrid.data.Project
import com.dskmusic.vidgrid.data.Style
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Estado del proyecto abierto: edición con deshacer/rehacer y autoguardado (compartido por todas las pantallas del editor). */
class EditorViewModel(app: Application) : AndroidViewModel(app) {
    private val store = VidGridApp.store
    var project by mutableStateOf<Project?>(null)
        private set
    /** Última versión guardada de forma explícita (o la del momento de abrir). El autoguardado va aparte, como red de seguridad. */
    private var saved by mutableStateOf<Project?>(null)
    /** Hay cambios sin guardar respecto a [saved]. */
    val dirty: Boolean get() = project != null && project != saved
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    /** Mensaje de error puntual para la UI (id de recurso de string). */
    var error by mutableStateOf<Int?>(null)

    private val undo = ArrayDeque<Project>()
    private val redo = ArrayDeque<Project>()
    private var lastKey: String? = null
    private var lastT = 0L
    private var saveJob: Job? = null

    val dir: File get() = File(store.dir(project?.id ?: "none"), "media")

    fun open(id: String) {
        project = store.load(id)
        undo.clear(); redo.clear(); lastKey = null
        saved = project
        refreshFlags()
    }

    private fun refreshFlags() {
        canUndo = undo.isNotEmpty(); canRedo = redo.isNotEmpty()
    }

    /** Aplica un cambio. Cambios seguidos con la misma [key] (arrastres de slider) se agrupan en un solo paso de deshacer. */
    fun edit(key: String? = null, f: (Project) -> Project) {
        val cur = project ?: return
        val n = f(cur)
        if (n == cur) return
        val now = System.currentTimeMillis()
        if (key == null || key != lastKey || now - lastT > 1000) {
            undo.addLast(cur)
            if (undo.size > 60) undo.removeFirst()
        }
        redo.clear()
        lastKey = key; lastT = now
        project = n
        refreshFlags()
        scheduleSave()
    }

    fun editCell(i: Int, key: String? = null, f: (Cell) -> Cell) = edit(key) { it.withCell(i, f) }
    fun editStyle(key: String? = null, f: (Style) -> Style) = edit(key) { it.copy(style = f(it.style)) }

    fun undo() {
        val cur = project ?: return
        val prev = undo.removeLastOrNull() ?: return
        redo.addLast(cur); project = prev; lastKey = null
        refreshFlags(); scheduleSave()
    }

    fun redo() {
        val cur = project ?: return
        val next = redo.removeLastOrNull() ?: return
        undo.addLast(cur); project = next; lastKey = null
        refreshFlags(); scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(600)
            val p = project ?: return@launch
            withContext(Dispatchers.IO) { store.save(p) }
        }
    }

    /** Guarda ya, limpia medios sin usar y regenera la miniatura (al salir del editor). */
    /** Guarda ya los cambios (botón Guardar). */
    fun saveNow() {
        val p = project ?: return
        saveJob?.cancel()
        saved = p
        viewModelScope.launch { withContext(Dispatchers.IO) { store.save(p) } }
    }

    /** Lo registra el editor: copia la imagen que muestra el preview (para la miniatura). */
    var capture: (((android.graphics.Bitmap?) -> Unit) -> Unit)? = null

    /** Cierra el proyecto. Con [discard] vuelve a la última versión guardada. */
    fun close(discard: Boolean = false, onDone: () -> Unit = {}) {
        val cur = project ?: return onDone()
        val p = if (discard) (saved ?: cur) else cur
        saveJob?.cancel()
        // La miniatura se renueva si se guardan cambios (o si aún no tiene): con la última imagen del editor si no es oscura.
        val wantThumb = !discard && (dirty || !store.thumb(p.id).exists())
        val cap = capture
        if (wantThumb && cap != null) cap { bmp -> finishClose(p, wantThumb, bmp, onDone) } else finishClose(p, wantThumb, null, onDone)
    }

    private fun finishClose(p: Project, wantThumb: Boolean, shot: android.graphics.Bitmap?, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                // Proyecto vacío (sin ningún vídeo): se descarta en vez de guardarlo.
                if (!p.hasAnyMedia) { store.delete(p.id); return@withContext }
                val s = store.save(p)
                store.cleanup(s)
                if (wantThumb) {
                    try {
                        if (shot != null && MediaUtil.meanLuma(shot) > 30f) {
                            val w = 360
                            val sc = android.graphics.Bitmap.createScaledBitmap(shot, w, (w * shot.height / shot.width.toFloat()).toInt().coerceAtLeast(1), true)
                            java.io.FileOutputStream(store.thumb(s.id)).use { sc.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }
                        } else {
                            MediaUtil.makeThumb(s, store.mediaDir(s.id), store.thumb(s.id))
                        }
                    } catch (_: Exception) {}
                }
            }
            saved = null
            project = null
            undo.clear(); redo.clear(); refreshFlags()
            onDone()
        }
    }

    /** Asigna a una celda un archivo ya presente en la carpeta media (grabado o importado). */
    fun setCellMedia(i: Int, file: String, recordedFront: Boolean?, offsetMs: Int) {
        val f = File(dir, file)
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { MediaUtil.videoInfo(f) }
            if (info == null) { f.delete(); error = com.dskmusic.vidgrid.R.string.err_bad_video; return@launch }
            edit {
                it.withCell(i) { _ ->
                    Cell(path = file, durationMs = info.durationMs, vw = info.w, vh = info.h, flipH = recordedFront == true, syncOffsetMs = if (recordedFront != null) offsetMs else 0)
                }
            }
        }
    }

    fun importVideo(i: Int, uri: Uri) {
        val id = project?.id ?: return
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { store.importUri(id, uri, "mp4") }
            if (name == null) error = com.dskmusic.vidgrid.R.string.err_import else setCellMedia(i, name, null, 0)
        }
    }

    fun importMusic(uri: Uri) {
        val id = project?.id ?: return
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { store.importUri(id, uri, "m4a") }
            if (name == null) error = com.dskmusic.vidgrid.R.string.err_import else edit { it.copy(musicPath = name) }
        }
    }

    fun importBgImage(uri: Uri) {
        val id = project?.id ?: return
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { store.importUri(id, uri, "jpg") }
            if (name == null) error = com.dskmusic.vidgrid.R.string.err_import else editStyle { it.copy(bgType = 2, bgImage = name) }
        }
    }

    fun importCardImage(uri: Uri, onName: (String) -> Unit) {
        val id = project?.id ?: return
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { store.importUri(id, uri, "jpg") }
            if (name == null) error = com.dskmusic.vidgrid.R.string.err_import else onName(name)
        }
    }

    fun swapCells(a: Int, b: Int) = edit {
        val l = it.cells.toMutableList()
        if (a in l.indices && b in l.indices) { val t = l[a]; l[a] = l[b]; l[b] = t }
        it.copy(cells = l)
    }
}





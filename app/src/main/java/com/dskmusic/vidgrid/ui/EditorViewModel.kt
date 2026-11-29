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
    val dirty: Boolean get() = project != null && project?.canon() != saved?.canon()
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
    /** El usuario guardó a propósito: el proyecto no se descarta aunque no tenga vídeos. */
    private var userSaved = false

    val dir: File get() = File(store.dir(project?.id ?: "none"), "media")

    fun open(id: String) {
        project = store.load(id)
        undo.clear(); redo.clear(); lastKey = null
        saved = project; userSaved = false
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
            try { withContext(Dispatchers.IO) { store.save(p) } } catch (_: Exception) { }
        }
    }

    /** Guarda ya, limpia medios sin usar y regenera la miniatura (al salir del editor). */
    /** Guarda ya los cambios (botón Guardar). */
    fun saveNow() {
        val p = project ?: return
        saveJob?.cancel()
        saved = p; userSaved = true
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
        val keep = userSaved || (!discard && dirty)
        val wantThumb = !discard && (dirty || userSaved || !store.thumb(p.id).exists())
        val cap = capture
        if (wantThumb && cap != null) cap { bmp -> finishClose(p, wantThumb, bmp, keep, onDone) } else finishClose(p, wantThumb, null, keep, onDone)
    }

    private fun finishClose(p: Project, wantThumb: Boolean, shot: android.graphics.Bitmap?, keep: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                // Proyecto vacío (sin ningún vídeo): se descarta en vez de guardarlo.
                if (!p.hasAnyMedia && !keep) { store.delete(p.id); return@withContext }
                val s = store.save(p)
                store.cleanup(s)
                if (wantThumb) {
                    try {
                        MediaUtil.makeThumb(s.select(0), store.mediaDir(s.id), store.thumb(s.id))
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
    fun setCellMedia(i: Int, file: String, recordedFront: Boolean?, offsetMs: Int, label: String = "", refs: List<com.dskmusic.vidgrid.data.EchoRef> = emptyList()) {
        val f = File(dir, file)
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { MediaUtil.anyInfo(f) }
            if (info == null) { f.delete(); error = com.dskmusic.vidgrid.R.string.err_bad_video; return@launch }
            edit {
                it.withCell(i) { _ ->
                    Cell(path = file, kind = MediaUtil.kindOf(f), name = label.ifBlank { if (recordedFront != null) "Rec " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()) else file }, durationMs = info.durationMs, vw = info.w, vh = info.h, flipH = recordedFront == true, syncOffsetMs = if (recordedFront != null) offsetMs else 0, echoRefs = refs, fx = com.dskmusic.vidgrid.data.Fx(aec = refs.isNotEmpty()))
                }
            }
        }
    }

    /** Guarda el fondo (color/degradado renderizado o imagen copiada) en media y devuelve su nombre. Bloqueante. */
    private fun makeBgFile(id: String, spec: BgSpec): String? {
        if (spec.mode == 2) return spec.uri?.let { store.importUri(id, it, "jpg") }
        val name = "bg_${System.currentTimeMillis()}.jpg"
        val b = renderBg(spec, 720)
        File(store.mediaDir(id), name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
        b.recycle()
        return name
    }

    /** Convierte la celda [i] en una celda de solo audio: [audio] ya grabado + fondo. */
    fun setAudioCell(i: Int, audio: String, spec: BgSpec, offsetMs: Int, refs: List<com.dskmusic.vidgrid.data.EchoRef> = emptyList()) {
        val id = project?.id ?: return
        val f = File(dir, audio)
        viewModelScope.launch {
            val (bg, dur) = withContext(Dispatchers.IO) { makeBgFile(id, spec) to MediaUtil.audioDuration(f) }
            val info = bg?.let { withContext(Dispatchers.IO) { MediaUtil.anyInfo(File(dir, it)) } }
            if (bg == null || info == null || dur <= 0) { f.delete(); error = com.dskmusic.vidgrid.R.string.err_record; return@launch }
            val label = "Audio " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            edit { it.withCell(i) { _ -> Cell(path = bg, kind = 1, audio = audio, name = label, durationMs = dur, vw = info.w, vh = info.h, syncOffsetMs = offsetMs, echoRefs = refs, fx = com.dskmusic.vidgrid.data.Fx(aec = refs.isNotEmpty())) } }
        }
    }

    /** Cambia el fondo de una celda de solo audio. */
    fun setCellBg(i: Int, spec: BgSpec) {
        val id = project?.id ?: return
        viewModelScope.launch {
            val bg = withContext(Dispatchers.IO) { makeBgFile(id, spec) }
            val info = bg?.let { withContext(Dispatchers.IO) { MediaUtil.anyInfo(File(dir, it)) } }
            if (bg == null || info == null) { error = com.dskmusic.vidgrid.R.string.err_import; return@launch }
            edit { it.withCell(i) { c -> c.copy(path = bg, vw = info.w, vh = info.h) } }
        }
    }

    fun importVideo(i: Int, uri: Uri) {
        val id = project?.id ?: return
        viewModelScope.launch {
            val mime = getApplication<Application>().contentResolver.getType(uri) ?: ""
            val ext = when { mime.contains("gif") -> "gif"; mime.startsWith("image/") -> "jpg"; else -> "mp4" }
            val name = withContext(Dispatchers.IO) { store.importUri(id, uri, ext) }
            if (name == null) error = com.dskmusic.vidgrid.R.string.err_import else setCellMedia(i, name, null, 0, displayName(uri))
        }
    }

    private fun displayName(uri: Uri): String = try {
        getApplication<Application>().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else "" } ?: ""
    } catch (_: Exception) { "" }

    /** Importa una pista de música a la ranura [slot] (0 general, 1 intro, 2 mosaico, 3 final). */
    fun importMusic(slot: Int, uri: Uri) {
        val id = project?.id ?: return
        viewModelScope.launch {
            val label = displayName(uri)
            val (name, dur) = withContext(Dispatchers.IO) {
                val n = store.importUri(id, uri, "m4a") ?: return@withContext null to 0L
                val r = android.media.MediaMetadataRetriever()
                val d = try { r.setDataSource(File(store.mediaDir(id), n).path); r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } catch (_: Exception) { 0L } finally { r.release() }
                n to d
            }
            if (name == null || dur <= 0) { error = com.dskmusic.vidgrid.R.string.err_import; return@launch }
            val m = com.dskmusic.vidgrid.data.Music(path = name, name = label.ifBlank { name }, durationMs = dur)
            edit { pr -> when (slot) { 0 -> pr.copy(music = m); 1 -> pr.copy(musicIntro = m); 2 -> pr.copy(musicMain = m); 4 -> pr.copy(sceneMusic = m); else -> pr.copy(musicOutro = m) } }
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

    /** scope = -1: decoraciones generales del mosaico; scope >= 0: decoraciones de esa celda. */
    private fun mapOverlays(p: Project, scope: Int, f: (List<com.dskmusic.vidgrid.data.Overlay>) -> List<com.dskmusic.vidgrid.data.Overlay>): Project =
        if (scope < 0) p.copy(overlays = f(p.overlays)) else p.withCell(scope) { it.copy(overlays = f(it.overlays)) }

    fun editOverlay(scope: Int, id: String, key: String? = null, f: (com.dskmusic.vidgrid.data.Overlay) -> com.dskmusic.vidgrid.data.Overlay) =
        edit(key) { p -> mapOverlays(p, scope) { l -> l.map { if (it.id == id) f(it) else it } } }
    fun addOverlay(scope: Int, o: com.dskmusic.vidgrid.data.Overlay) = edit { p -> mapOverlays(p, scope) { it + o } }
    fun removeOverlay(scope: Int, id: String) = edit { p -> mapOverlays(p, scope) { l -> l.filter { it.id != id } } }

    // ---- Colocación libre de celdas y orden de capas ----
    fun setCellRect(i: Int, rect: List<Float>) = editCell(i, "rect$i") { it.copy(rect = rect) }
    fun bringToFront(i: Int) = edit { p -> val top = (p.cells.maxOfOrNull { it.z } ?: 0) + 1; p.withCell(i) { it.copy(z = top) } }
    fun sendToBack(i: Int) = edit { p -> val low = (p.cells.minOfOrNull { it.z } ?: 0) - 1; p.withCell(i) { it.copy(z = low) } }
    /** Vuelve al diseño original: quita las posiciones libres y el orden de capas. */
    fun resetLayout() = edit { p -> p.copy(cells = p.cells.map { it.copy(rect = null, z = 0) }) }

    // ---- Escenas ----
    /** Cambia de escena sin crear un paso de deshacer ni marcar cambios. */
    fun selectScene(i: Int) {
        val cur = project ?: return
        if (cur.scenes.size > 1 && i == cur.cur) return
        project = cur.select(i); lastKey = null
    }

    fun addScene(layoutId: String) = edit { p ->
        val all = p.allScenes
        val lay = com.dskmusic.vidgrid.data.Layouts.byId(layoutId)
        val ns = com.dskmusic.vidgrid.data.Scene(layout = lay.id, cells = List(lay.count) { Cell() }, style = p.style)
        val list = all + ns
        p.withScene(ns).copy(scenes = list, cur = list.lastIndex)
    }

    fun duplicateScene() = edit { p ->
        val all = p.allScenes
        val list = all.toMutableList().also { it.add(p.cur + 1, all[p.cur.coerceIn(0, all.lastIndex)]) }
        p.withScene(list[p.cur + 1]).copy(scenes = list, cur = p.cur + 1)
    }

    fun deleteScene() = edit { p ->
        val all = p.allScenes
        if (all.size <= 1) return@edit p
        val list = all.filterIndexed { i, _ -> i != p.cur }
        val k = minOf(p.cur, list.lastIndex)
        p.withScene(list[k]).copy(scenes = if (list.size > 1) list else emptyList(), cur = if (list.size > 1) k else 0)
    }

    fun moveScene(dir: Int) = edit { p ->
        val all = p.allScenes.toMutableList()
        val j = p.cur + dir
        if (all.size <= 1 || j !in all.indices) return@edit p
        val t = all[p.cur]; all[p.cur] = all[j]; all[j] = t
        p.copy(scenes = all, cur = j)
    }

    fun swapCells(a: Int, b: Int) = edit {
        val l = it.cells.toMutableList()
        if (a in l.indices && b in l.indices) { val t = l[a]; l[a] = l[b]; l[b] = t }
        it.copy(cells = l)
    }
}














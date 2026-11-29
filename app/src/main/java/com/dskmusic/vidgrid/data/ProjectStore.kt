package com.dskmusic.vidgrid.data

import android.content.Context
import android.net.Uri
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Proyectos: filesDir/projects/<id>/{project.json, media/, thumb.jpg}. */
class ProjectStore(private val ctx: Context) {
    private val root = File(ctx.filesDir, "projects").apply { mkdirs() }

    fun dir(id: String) = File(root, id)
    fun mediaDir(id: String) = File(dir(id), "media").apply { mkdirs() }
    fun thumb(id: String) = File(dir(id), "thumb.jpg")

    /** Lista los proyectos; los que no tienen ningún vídeo (vacíos) se descartan. */
    fun list(): List<Project> = root.listFiles().orEmpty().mapNotNull { f ->
        load(f.name)?.also { if (!it.hasAnyMedia && it.modified == it.created) delete(it.id) }?.takeIf { it.hasAnyMedia || it.modified != it.created }
    }.sortedByDescending { it.modified }

    fun load(id: String): Project? = try {
        AppJson.decodeFromString<Project>(File(dir(id), "project.json").readText())
    } catch (_: Exception) {
        null
    }

    fun save(p: Project): Project {
        val q = p.copy(modified = System.currentTimeMillis())
        dir(q.id).mkdirs()
        val tmp = File(dir(q.id), "project.json.tmp")
        tmp.writeText(AppJson.encodeToString(q))
        tmp.renameTo(File(dir(q.id), "project.json"))
        return q
    }

    fun create(name: String, aspect: Int, layout: LayoutDef): Project {
        val now = System.currentTimeMillis()
        val p = Project(
            id = UUID.randomUUID().toString().take(12), name = name, aspect = aspect, layout = layout.id,
            cells = List(layout.count) { Cell() }, created = now, modified = now,
        )
        mediaDir(p.id)
        return save(p)
    }

    fun duplicate(id: String, newName: String): Project? {
        val p = load(id) ?: return null
        val nid = UUID.randomUUID().toString().take(12)
        dir(id).copyRecursively(dir(nid), overwrite = true)
        return save(p.copy(id = nid, name = newName, created = System.currentTimeMillis()))
    }

    fun rename(id: String, name: String) {
        load(id)?.let { save(it.copy(name = name)) }
    }

    fun delete(id: String) {
        dir(id).deleteRecursively()
    }

    // ---- Papelera: los proyectos borrados se conservan 30 días y se pueden restaurar ----
    private val trash = File(ctx.filesDir, "trash").apply { mkdirs() }
    private fun trashDir(id: String) = File(trash, id)
    fun trashThumb(id: String) = File(trashDir(id), "thumb.jpg")

    fun moveToTrash(id: String) {
        val d = dir(id)
        if (!d.exists()) return
        trashDir(id).deleteRecursively()
        if (!d.renameTo(trashDir(id))) { d.copyRecursively(trashDir(id), true); d.deleteRecursively() }
        File(trashDir(id), "deleted.txt").writeText(System.currentTimeMillis().toString())
    }

    /** Proyectos en la papelera con los días que les quedan; los caducados se eliminan. */
    fun listTrash(): List<Pair<Project, Int>> {
        val now = System.currentTimeMillis()
        return trash.listFiles().orEmpty().mapNotNull { d ->
            val at = File(d, "deleted.txt").takeIf { it.exists() }?.readText()?.toLongOrNull() ?: now
            val days = TRASH_DAYS - ((now - at) / 86_400_000L).toInt()
            if (days <= 0) { d.deleteRecursively(); return@mapNotNull null }
            try { AppJson.decodeFromString<Project>(File(d, "project.json").readText()) to days } catch (_: Exception) { null }
        }.sortedBy { it.second }
    }

    fun restore(id: String) {
        val t = trashDir(id)
        if (!t.exists()) return
        File(t, "deleted.txt").delete()
        t.renameTo(dir(id))
    }

    /** Borra definitivamente un proyecto de la papelera (o toda la papelera si [id] es null). */
    fun purge(id: String? = null) {
        if (id == null) trash.listFiles().orEmpty().forEach { it.deleteRecursively() } else trashDir(id).deleteRecursively()
    }

    companion object { const val TRASH_DAYS = 30 }

    /** Copia un Uri externo a la carpeta media y devuelve el nombre de archivo (o null si falla). */
    fun importUri(id: String, uri: Uri, ext: String): String? {
        val name = "m_${System.currentTimeMillis()}.$ext"
        return try {
            val input = ctx.contentResolver.openInputStream(uri) ?: return null
            input.use { i -> File(mediaDir(id), name).outputStream().use { o -> i.copyTo(o) } }
            name
        } catch (_: Exception) {
            null
        }
    }

    /** Borra de media los archivos que el proyecto ya no referencia. */
    fun cleanup(p: Project) {
        val used = buildSet {
            listOf(p.music, p.musicIntro, p.musicMain, p.musicOutro).forEach { m -> m.path?.let(::add) }
            // Todas las escenas: lo que solo usa una escena que no está abierta tampoco se borra.
            p.allScenes.forEach { s ->
                s.cells.forEach { c -> c.path?.let(::add); c.audio?.let(::add); c.echoRefs.forEach { add(it.file) }; c.overlays.filter { it.kind == 2 }.forEach { add(it.content) } }
                s.overlays.filter { it.kind == 2 }.forEach { add(it.content) }
                s.style.bgImage?.let(::add); s.intro.bgImage?.let(::add); s.outro.bgImage?.let(::add); s.sceneMusic.path?.let(::add)
            }
        }
        mediaDir(p.id).listFiles().orEmpty().filter { it.name !in used }.forEach { it.delete() }
    }
}







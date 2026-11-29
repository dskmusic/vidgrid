package com.dskmusic.vidgrid.ui

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.PathParser
import androidx.emoji2.emojipicker.EmojiPickerView
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.data.EmojiSearch
import com.dskmusic.vidgrid.data.Overlay
import com.dskmusic.vidgrid.data.Project
import com.dskmusic.vidgrid.data.ShapeLib
import com.dskmusic.vidgrid.data.StickerApi
import com.dskmusic.vidgrid.data.StickerItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.min

/**
 * Capa interactiva sobre la vista previa (pestaña Decora): tocar selecciona; arrastrar mueve; pellizcar escala y gira.
 * Con [scope] >= 0 las posiciones son relativas a esa celda.
 */
@Composable
fun OverlayEditLayer(vm: EditorViewModel, scope: Int, rects: List<RectF>, canvas: androidx.compose.ui.unit.IntSize, sel: String?, onSel: (String?) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val box = if (scope >= 0) rects.getOrNull(scope) else null
    val bx = box?.left ?: 0f
    val by = box?.top ?: 0f
    val bw = (box?.width() ?: canvas.width.toFloat()).coerceAtLeast(1f)
    val bh = (box?.height() ?: canvas.height.toFloat()).coerceAtLeast(1f)
    var confirmDel by remember { mutableStateOf(false) }
    fun current() = if (scope < 0) vm.project?.overlays.orEmpty() else vm.project?.cells?.getOrNull(scope)?.overlays.orEmpty()
    Box(
        Modifier.fillMaxSize()
            .pointerInput(scope, bx, by, bw, bh) {
                detectTapGestures { o ->
                    val hit = current().lastOrNull { hypot(o.x - (bx + it.x * bw), o.y - (by + it.y * bh)) <= it.size * min(bw, bh) / 2f + 12f }
                    onSel(hit?.id)
                }
            }
            .pointerInput(sel, scope, bx, by, bw, bh) {
                detectTransformGestures { _, pan, zoom, rotation ->
                    val id = sel ?: return@detectTransformGestures
                    vm.editOverlay(scope, id, "ov$id") {
                        it.copy(
                            x = (it.x + pan.x / bw).coerceIn(0f, 1f), y = (it.y + pan.y / bh).coerceIn(0f, 1f),
                            size = (it.size * zoom).coerceIn(0.05f, 1.5f), rot = it.rot + rotation,
                        )
                    }
                }
            },
    ) {
        // Botón pequeño para borrar el elemento seleccionado, sin tener que ir al final del panel (pide confirmación).
        val so = current().firstOrNull { it.id == sel }
        if (so != null) {
            val rad = so.size * min(bw, bh) / 2f
            val bxp = (bx + so.x * bw + rad * 0.72f + 9f).coerceIn(0f, canvas.width.toFloat())
            val byp = (by + so.y * bh - rad * 0.72f - 9f).coerceIn(0f, canvas.height.toFloat())
            Box(
                Modifier.offset { androidx.compose.ui.unit.IntOffset((bxp - 9.dp.toPx()).toInt(), (byp - 9.dp.toPx()).toInt()) }
                    .size(18.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xE6E53935)).clickable { confirmDel = true },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Close, stringResource(R.string.delete), Modifier.size(11.dp), tint = Color.White) }
        }
        if (confirmDel && sel != null) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirmDel = false },
                title = { Text(stringResource(R.string.delete)) },
                text = { Text(stringResource(R.string.delete_overlay_confirm)) },
                confirmButton = { androidx.compose.material3.TextButton({ vm.removeOverlay(scope, sel); onSel(null); confirmDel = false }) { Text(stringResource(R.string.delete)) } },
                dismissButton = { androidx.compose.material3.TextButton({ confirmDel = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            if (box != null) drawRect(accent, Offset(box.left, box.top), androidx.compose.ui.geometry.Size(box.width(), box.height()), style = Stroke(2.dp.toPx()))
            current().firstOrNull { it.id == sel }?.let { o ->
                drawCircle(accent, o.size * min(bw, bh) / 2f, Offset(bx + o.x * bw, by + o.y * bh), style = Stroke(2.dp.toPx()))
            }
        }
    }
}

/** Panel de la pestaña Decora: ámbito (general o una celda), lista, añadir y ajustes del elemento seleccionado. */
@Composable
fun StickersPanel(vm: EditorViewModel, p: Project, scope: Int, onScope: (Int) -> Unit, sel: String?, onSel: (String?) -> Unit, onAdd: () -> Unit) {
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        item { FilterChip(scope < 0, { onScope(-1); onSel(null) }, { Text(stringResource(R.string.scope_general)) }) }
        items(p.cells.indices.filter { p.cells[it].hasMedia }) { i -> FilterChip(scope == i, { onScope(i); onSel(null) }, { Text(stringResource(R.string.scope_cell, i + 1)) }) }
    }
    val list = if (scope < 0) p.overlays else p.cells.getOrNull(scope)?.overlays.orEmpty()
    Button(onAdd, Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("  " + stringResource(R.string.add_overlay)) }
    if (list.isEmpty()) {
        Text(stringResource(if (scope < 0) R.string.overlay_hint else R.string.overlay_hint_cell), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        items(list, key = { it.id }) { o ->
            FilterChip(o.id == sel, { onSel(o.id) }, { Text(when (o.kind) { 0 -> o.content; 1 -> "◆"; 3 -> "T " + o.content.take(6); else -> "GIF" }, fontSize = 18.sp, maxLines = 1) })
        }
    }
    val o = list.firstOrNull { it.id == sel } ?: run {
        Text(stringResource(R.string.overlay_select), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    fun edit(key: String? = null, f: (Overlay) -> Overlay) = vm.editOverlay(scope, o.id, key, f)
    Text(stringResource(R.string.overlay_gesture_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    LabeledSlider(stringResource(R.string.size), o.size, 0.05f..1.2f, "${(o.size * 100).toInt()}%") { v -> edit("sz${o.id}") { it.copy(size = v) } }
    LabeledSlider(stringResource(R.string.rotation), o.rot, -180f..180f, "${o.rot.toInt()}°") { v -> edit("rt${o.id}") { it.copy(rot = v) } }
    if (o.kind == 3) androidx.compose.material3.OutlinedTextField(o.content, { v -> edit("tx${o.id}") { it.copy(content = v) } }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.text_label)) })
    if (o.kind == 1 || o.kind == 3) ColorField(stringResource(R.string.color), o.color) { c -> edit { it.copy(color = c) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.flip_h), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(o.flip, { on -> edit { it.copy(flip = on) } })
    }
    val total = p.contentMs.toFloat()
    val endShown = if (o.endMs <= 0) total else o.endMs.toFloat()
    LabeledSlider(stringResource(R.string.appears_at), o.startMs.toFloat(), 0f..total, fmtTime(o.startMs)) { v -> edit("st${o.id}") { it.copy(startMs = v.toLong().coerceAtMost(endShown.toLong() - 200)) } }
    LabeledSlider(stringResource(R.string.disappears_at), endShown, 0f..total, fmtTime(endShown.toLong())) { v -> edit("en${o.id}") { it.copy(endMs = if (v >= total - 50f) 0 else v.toLong().coerceAtLeast(o.startMs + 200)) } }
    val base = p.style
    AnimPickerRow(R.string.anim_entry, 0, o.animIn, base) { id -> edit { it.copy(animIn = id) } }
    AnimPickerRow(R.string.anim_loop, 1, o.animLoop, base) { id -> edit { it.copy(animLoop = id) } }
    AnimPickerRow(R.string.anim_exit, 2, o.animOut, base) { id -> edit { it.copy(animOut = id) } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        androidx.compose.material3.OutlinedButton({ val n = o.copy(id = UUID.randomUUID().toString().take(8), x = (o.x + 0.06f).coerceAtMost(1f), y = (o.y + 0.06f).coerceAtMost(1f)); vm.addOverlay(scope, n); onSel(n.id) }) {
            Icon(Icons.Default.ContentCopy, null); Text("  " + stringResource(R.string.duplicate))
        }
        androidx.compose.material3.OutlinedButton({ vm.removeOverlay(scope, o.id); onSel(null) }) { Icon(Icons.Default.Delete, null); Text("  " + stringResource(R.string.delete)) }
    }
}
private object GifCache {
    val map = object : android.util.LruCache<String, ByteArray>(12 * 1024 * 1024) { override fun sizeOf(k: String, v: ByteArray) = v.size }
}

/** Miniatura de un sticker: si es un GIF animado se reproduce en bucle (software, vía Movie) con caché en memoria. */
@Composable
fun RemoteImage(url: String, modifier: Modifier, maxSide: Int = 256) {
    val data by produceState<ByteArray?>(GifCache.map.get(url), url) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                try { StickerApi.bytes(url).also { GifCache.map.put(url, it) } } catch (_: Exception) { null }
            }
        }
    }
    val movie = remember(data) { data?.let { try { android.graphics.Movie.decodeByteArray(it, 0, it.size) } catch (_: Exception) { null } } }
    val bmp = remember(movie) { movie?.takeIf { it.width() > 0 && it.height() > 0 }?.let { run { val sc = min(1f, maxSide.toFloat() / maxOf(it.width(), it.height())); android.graphics.Bitmap.createBitmap(maxOf(2, (it.width() * sc).toInt()), maxOf(2, (it.height() * sc).toInt()), android.graphics.Bitmap.Config.ARGB_8888) } } }
    var t by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    LaunchedEffect(movie) {
        if (movie != null && movie.duration() > 0) {
            var start = -1L
            while (true) androidx.compose.runtime.withFrameNanos { n -> if (start < 0) start = n; t = (n - start) / 1_000_000L }
        }
    }
    Box(modifier.background(Color(0x22888888))) {
        if (movie != null && bmp != null) {
            Canvas(Modifier.fillMaxSize()) {
                val tt = t
                bmp.eraseColor(0)
                val cv = android.graphics.Canvas(bmp)
                movie.setTime(if (movie.duration() > 0) (tt % movie.duration()).toInt() else 0)
                cv.scale(bmp.width.toFloat() / movie.width(), bmp.height.toFloat() / movie.height())
                movie.draw(cv, 0f, 0f)
                val sc = min(size.width / bmp.width, size.height / bmp.height)
                val dw = (bmp.width * sc).toInt().coerceAtLeast(1)
                val dh = (bmp.height * sc).toInt().coerceAtLeast(1)
                drawImage(bmp.asImageBitmap(), dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - dw) / 2).toInt(), ((size.height - dh) / 2).toInt()), dstSize = androidx.compose.ui.unit.IntSize(dw, dh))
            }
        } else {
            val still = remember(data) { data?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
            still?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        }
    }
}
@Composable
private fun ShapeCell(item: ShapeLib.Item, color: Color, modifier: Modifier) {
    val path = remember(item.id) { PathParser.createPathFromPathData(item.d) }
    Canvas(modifier) {
        val b = RectF(); path.computeBounds(b, true)
        val sc = size.minDimension * 0.8f / maxOf(b.width(), b.height()).coerceAtLeast(0.001f)
        val m = Matrix().apply { postTranslate(-b.centerX(), -b.centerY()); postScale(sc, sc); postTranslate(size.width / 2, size.height / 2) }
        val q = android.graphics.Path(path); q.transform(m)
        val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            if (item.stroke > 0f) { style = Paint.Style.STROKE; strokeWidth = item.stroke * sc; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        }
        drawContext.canvas.nativeCanvas.drawPath(q, pt)
    }
}


/** Selector a pantalla completa: emojis (con categorías y búsqueda), formas vectoriales y stickers animados de GIPHY/KLIPY. */
@Composable
fun OverlayPicker(dir: File, onDismiss: () -> Unit, onPick: (Overlay) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf("GIPHY") }
    var busy by remember { mutableStateOf(false) }
    val es = java.util.Locale.getDefault().language == "es"

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.systemBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BackButton(onDismiss)
                    OutlinedTextField(
                        query, { query = it }, Modifier.weight(1f).padding(end = 12.dp), singleLine = true,
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                    )
                }
                PrimaryTabRow(tab) {
                    listOf(R.string.tab_emojis, R.string.tab_shapes, R.string.tab_stickers_net, R.string.tab_text).forEachIndexed { i, r -> Tab(tab == i, { tab = i }, selectedContentColor = MaterialTheme.colorScheme.onSurface, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant, text = { Text(stringResource(r)) }) }
                }
                when (tab) {
                    0 -> {
                        val found = EmojiSearch.search(query)
                        if (query.isBlank()) {
                            AndroidView(
                                factory = { c -> EmojiPickerView(c).apply { emojiGridColumns = 8; setOnEmojiPickedListener { item -> onPick(Overlay(UUID.randomUUID().toString().take(8), 0, item.emoji)) } } },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            if (found.isEmpty()) Text(stringResource(R.string.no_results), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LazyVerticalGrid(GridCells.Adaptive(56.dp), contentPadding = PaddingValues(12.dp)) {
                                items(found) { e -> Text(e, Modifier.clickable { onPick(Overlay(UUID.randomUUID().toString().take(8), 0, e)) }.padding(6.dp), fontSize = 34.sp, textAlign = TextAlign.Center) }
                            }
                        }
                    }
                    1 -> {
                        val all = remember { ShapeLib.all(ctx) }
                        val q = query.trim().lowercase()
                        val list = all.filter { (cat.isEmpty() || it.cat == cat) && (q.isEmpty() || it.matches(q)) }
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FilterChip(cat.isEmpty(), { cat = "" }, { Text(stringResource(R.string.all)) }) }
                            items(ShapeLib.categories) { c -> FilterChip(cat == c, { cat = c }, { Text(c) }) }
                        }
                        LazyVerticalGrid(GridCells.Adaptive(68.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(list, key = { it.id }) { s ->
                                ShapeCell(s, MaterialTheme.colorScheme.onBackground, Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable {
                                    onPick(Overlay(UUID.randomUUID().toString().take(8), 1, s.id, size = 0.25f))
                                })
                            }
                        }
                    }
                    3 -> {
                        var text by remember { mutableStateOf("") }
                        var color by remember { mutableIntStateOf(0xFFFFFFFF.toInt()) }
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(stringResource(R.string.text_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.text_label)) })
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf(0xFFFFFFFF, 0xFF000000, 0xFFFFEB3B, 0xFFFF5252, 0xFF00E5FF, 0xFFFF4081).map { it.toInt() }.forEach { c -> ColorSwatch(c) { color = c } }
                            }
                            androidx.compose.material3.Button({ if (text.isNotBlank()) onPick(Overlay(UUID.randomUUID().toString().take(8), 3, text.trim(), size = 0.5f, color = color)) }, Modifier.fillMaxWidth(), enabled = text.isNotBlank()) {
                                Text(stringResource(R.string.add_text))
                            }
                        }
                    }
                    else -> {
                        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StickerApi.providers.forEach { pr -> FilterChip(provider == pr, { provider = pr }, { Text(pr) }) }
                        }
                        if (!StickerApi.hasKey(provider)) {
                            Text(stringResource(R.string.stickers_no_key), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val results by produceState<List<StickerItem>?>(null, provider, query) {
                                value = null
                                delay(400)
                                value = withContext(Dispatchers.IO) { try { StickerApi.search(provider, query, if (es) "es" else "en") } catch (_: Exception) { emptyList() } }
                            }
                            val shown = results   // copia local: el estado puede volver a null mientras la rejilla se compone
                            when {
                                shown == null -> Text(stringResource(R.string.loading), Modifier.padding(24.dp))
                                shown.isEmpty() -> Text(stringResource(R.string.no_results), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> LazyVerticalGrid(GridCells.Adaptive(96.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(shown, key = { it.id }) { st ->
                                        RemoteImage(st.thumbUrl, Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy) {
                                            busy = true
                                            scope.launch {
                                                val name = withContext(Dispatchers.IO) {
                                                    try { val f = File(dir, "stk_${System.currentTimeMillis()}.gif"); f.writeBytes(StickerApi.bytes(st.url)); f.name } catch (_: Exception) { null }
                                                }
                                                busy = false
                                                if (name != null) onPick(Overlay(UUID.randomUUID().toString().take(8), 2, name, size = 0.4f, aspect = st.aspect))
                                            }
                                        })
                                    }
                                }
                            }
                            if (busy) LaunchedEffect(Unit) {}
                        }
                    }
                }
            }
        }
    }
}











package com.dskmusic.vidgrid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.data.Cell
import com.dskmusic.vidgrid.data.Fx
import com.dskmusic.vidgrid.export.CellFx
import com.dskmusic.vidgrid.data.MediaUtil
import com.dskmusic.vidgrid.data.Project
import com.dskmusic.vidgrid.data.Style
import com.dskmusic.vidgrid.render.Geometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val MIN_TRIM = 300L

/** Fracción visible del vídeo en cada eje (igual que el compositor GL) para convertir gestos en desplazamiento. */
private fun cropOf(c: Cell, cellAspect: Float): Pair<Float, Float> {
    val vw = if (c.vw > 0) c.vw else 16
    val vh = if (c.vh > 0) c.vh else 9
    val disp = if (c.rot % 2 == 1) vh.toFloat() / vw else vw.toFloat() / vh
    return if (disp > cellAspect) (cellAspect / disp) to 1f else 1f to (disp / cellAspect)
}

@Composable
fun CellEditScreen(vm: EditorViewModel, index: Int, onBack: () -> Unit) {
    val p = vm.project ?: return
    val c = p.cells.getOrNull(index)
    if (c == null || !c.hasMedia) { LaunchedEffect(Unit) { onBack() }; return }
    val m = rememberMosaic()
    var tab by remember { mutableIntStateOf(0) }

    val rect = Geometry.cellRects(p, 1000f, 1000f / p.ratio)[index]
    val cellAspect = rect.width() / rect.height()
    // El preview reproduce el vídeo entero (sin recorte); el bucle se limita al rango recortado.
    val plain = Style(bgType = 0, bg1 = 0xFF000000.toInt(), gap = 0f, margin = 0f, border = 0f, radius = 0f, shadow = 0, anim = 0)
    val prev = Project(id = p.id, name = "", layout = "one", cells = listOf(c.copy(trimStartMs = 0, trimEndMs = 0, syncOffsetMs = 0)), style = plain)
    val loopA = (c.effStartMs / c.speed).toLong()
    val loopB = max(loopA + 100, (c.endMs / c.speed).toLong())
    LaunchedEffect(prev, loopA, loopB) {
        m.player.update(prev, vm.dir)
        m.player.loopStart = loopA
        m.player.loopEnd = loopB
        if (m.player.posMs < loopA || m.player.posMs > loopB) m.player.seek(loopA)
    }
    LaunchedEffect(Unit) { m.player.play() }
    val cNow by rememberUpdatedState(c)

    val preview: @Composable () -> Unit = {
        FitBox(cellAspect, Modifier.fillMaxSize().padding(8.dp)) { mod ->
            MosaicPreview(m, prev, cellAspect, mod) { _, _ ->
                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val cur = cNow
                            val (cx, cy) = cropOf(cur, cellAspect)
                            val nz = (cur.zoom * zoom).coerceIn(1f, 8f)
                            val ax = cx / nz
                            val ay = cy / nz
                            val rx = (1f - ax) / 2f
                            val ry = (1f - ay) / 2f
                            var px = 0f
                            var py = 0f
                            if (rx > 1e-4f) px = cur.panX - (pan.x / size.width) * ax / rx
                            if (ry > 1e-4f) py = cur.panY + (pan.y / size.height) * ay / ry
                            vm.editCell(index, "crop") { it.copy(zoom = nz, panX = px.coerceIn(-1f, 1f), panY = py.coerceIn(-1f, 1f)) }
                        }
                    },
                )
            }
        }
    }
    val transport: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ m.player.toggle() }) { Icon(if (m.player.playing) Icons.Default.Pause else Icons.Default.PlayArrow, null) }
            Text(stringResource(R.string.pinch_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val panel: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize()) {
            PrimaryTabRow(tab) {
                listOf(R.string.tab_trim, R.string.tab_frame, R.string.tab_audio, R.string.tab_filters).forEachIndexed { i, r ->
                    Tab(tab == i, { tab = i }, selectedContentColor = MaterialTheme.colorScheme.onSurface, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant, text = { Text(stringResource(r), maxLines = 1) })
                }
            }
            Column(Modifier.weight(1f).hintedScroll().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (tab) {
                    0 -> TrimTab(vm, index, c, m)
                    1 -> FrameTab(vm, index, c)
                    2 -> AudioTab(vm, index, c)
                    else -> FilterTab(vm, index, c)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.edit_cell) + " ${index + 1}") },
                navigationIcon = { BackButton { m.player.pause(); onBack() } },
                actions = {
                    IconButton({ vm.undo() }, enabled = vm.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.undo)) }
                    IconButton({ vm.redo() }, enabled = vm.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.redo)) }
                },
            )
        },
    ) { pad ->
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(pad).fillMaxSize()) {
            if (androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) { Box(Modifier.weight(1f)) { preview() }; transport() }
                    Box(Modifier.width(380.dp).fillMaxHeight()) { panel() }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(0.5f)) { preview() }
                    transport()
                    Box(Modifier.weight(0.5f)) { panel() }
                }
            }
        }
    }
}

@Composable
private fun TrimTab(vm: EditorViewModel, i: Int, c: Cell, m: Mosaic) {
    // Modo "inicio propio": en qué momento del mosaico empieza esta celda.
    val pr = vm.project
    if (pr != null && pr.playMode == 1) {
        val maxStart = maxOf(10_000L, pr.contentMs).toFloat() / 1000f
        LabeledSlider(stringResource(R.string.cell_start), c.startMs / 1000f, 0f..maxStart, String.format("%.1f s", c.startMs / 1000f)) { v ->
            vm.editCell(i, "cstart") { it.copy(startMs = (v * 10).roundToInt() * 100L) }
        }
    }
    if (c.kind != 0 && c.audio == null) {
        // Imagen o GIF: no hay timeline; se elige cuánto dura en el mosaico.
        Text(stringResource(if (c.kind == 2) R.string.kind_gif else R.string.kind_image), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        LabeledSlider(stringResource(R.string.still_duration), c.durationMs / 1000f, 1f..60f, String.format("%.1f s", c.durationMs / 1000f)) { v ->
            vm.editCell(i, "stilldur") { it.copy(durationMs = (v * 10).toLong() * 100, trimStartMs = 0, trimEndMs = 0) }
        }
        return
    }
    val file = File(vm.dir, c.path!!)
    // Celda de solo audio: sin fotogramas, solo la forma de onda. En vídeo la onda se dibuja encima de los fotogramas.
    val thumbs by produceState<List<ImageBitmap>>(emptyList(), c.path, c.audio) {
        value = if (c.audio != null) emptyList() else withContext(Dispatchers.IO) { MediaUtil.filmstrip(file, c.durationMs, 10, 120).map { it.asImageBitmap() } }
    }
    val audioSrc: String = c.audio ?: c.path!!
    val wave by produceState<FloatArray?>(null, audioSrc) {
        value = withContext(Dispatchers.IO) { CellFx.peaks(File(vm.dir, audioSrc).path, c.durationMs, 240) }
    }
    val dur = c.durationMs
    fun setRange(s: Long, e: Long) {
        val ss = s.coerceIn(0L, dur - MIN_TRIM)
        val ee = e.coerceIn(ss + MIN_TRIM, dur)
        vm.editCell(i, "trim") { it.copy(trimStartMs = ss, trimEndMs = if (ee >= dur) 0 else ee) }
    }
    TrimBar(
        thumbs, dur, c.trimStartMs, c.endMs, (m.player.posMs * c.speed).toLong(),
        onRange = { s, e ->
            val startMoved = s != c.trimStartMs
            setRange(s, e)
            m.player.seek(((if (startMoved) s else e) / c.speed).toLong())
        },
        onSeek = { m.player.seek((it / c.speed).toLong()) },
        wave = wave,
    )
    Text(
        stringResource(R.string.trim_info, fmtTime(c.trimStartMs), fmtTime(c.endMs), fmtTime(c.lenMs)),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    NudgeRow(stringResource(R.string.trim_start)) { d -> setRange(c.trimStartMs + d, c.endMs); m.player.seek(((c.trimStartMs + d) / c.speed).toLong()) }
    NudgeRow(stringResource(R.string.end)) { d -> setRange(c.trimStartMs, c.endMs + d); m.player.seek(((c.endMs + d) / c.speed).toLong()) }
    if (c.audio != null) {
        HorizontalDivider()
        var spec by remember { mutableStateOf(BgSpec()) }
        Text(stringResource(R.string.bg_change), style = MaterialTheme.typography.labelLarge)
        BgPicker(spec) { spec = it }
        OutlinedButton({ vm.setCellBg(i, spec) }, enabled = spec.mode < 2 || spec.uri != null) { Text(stringResource(R.string.apply)) }
    }
}

@Composable
private fun NudgeRow(label: String, onNudge: (Long) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(56.dp), style = MaterialTheme.typography.labelLarge)
        listOf(-100L, -10L, 10L, 100L).forEach { d ->
            TextButton({ onNudge(d) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) { Text((if (d > 0) "+" else "") + d + " ms", style = MaterialTheme.typography.labelMedium) }
        }
    }
}

/** Tira de miniaturas con tiradores de inicio y fin y cabezal. Arrastrar un tirador lo mueve; arrastrar fuera de ellos o tocar mueve el cabezal. */
@Composable
fun TrimBar(
    thumbs: List<ImageBitmap>, dur: Long, start: Long, end: Long, pos: Long,
    onRange: (Long, Long) -> Unit, onSeek: (Long) -> Unit, modifier: Modifier = Modifier, wave: FloatArray? = null,
) {
    val st by rememberUpdatedState(start)
    val en by rememberUpdatedState(end)
    val onR by rememberUpdatedState(onRange)
    val onS by rememberUpdatedState(onSeek)
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(dur) {
                var mode = 0
                fun apply(x: Float) {
                    val us = (x / size.width * dur).toLong().coerceIn(0L, dur)
                    when (mode) {
                        1 -> onR(min(us, en - MIN_TRIM).coerceAtLeast(0L), en)
                        2 -> onR(st, max(us, st + MIN_TRIM).coerceAtMost(dur))
                        else -> onS(us)
                    }
                }
                detectDragGestures(
                    onDragStart = { o ->
                        val xs = st.toFloat() / dur * size.width
                        val xe = en.toFloat() / dur * size.width
                        val d = 28.dp.toPx()
                        mode = if (abs(o.x - xs) < d && abs(o.x - xs) <= abs(o.x - xe)) 1 else if (abs(o.x - xe) < d) 2 else 3
                        apply(o.x)
                    },
                    onDrag = { ch, _ -> apply(ch.position.x) },
                )
            }
            .pointerInput(dur) { detectTapGestures { o -> onS((o.x / size.width * dur).toLong()) } },
    ) {
        val w = size.width
        val h = size.height
        if (thumbs.isNotEmpty()) {
            val cw = w / thumbs.size
            thumbs.forEachIndexed { k, b ->
                drawImage(b, dstOffset = IntOffset((k * cw).toInt(), 0), dstSize = IntSize(cw.toInt() + 1, h.toInt()))
            }
        }
        if (wave != null && wave.isNotEmpty()) {
            val bw = w / wave.size
            val col = if (thumbs.isEmpty()) accent else Color.White.copy(alpha = 0.7f)
            wave.forEachIndexed { k, v ->
                val hh = (v * h * 0.45f).coerceAtLeast(1f)
                drawRect(col, Offset(k * bw, h / 2 - hh), Size(max(bw - 0.6f, 1f), hh * 2))
            }
        }
        val xs = start.toFloat() / dur * w
        val xe = end.toFloat() / dur * w
        drawRect(Color.Black.copy(alpha = 0.6f), Offset.Zero, Size(xs, h))
        drawRect(Color.Black.copy(alpha = 0.6f), Offset(xe, 0f), Size(w - xe, h))
        drawRect(accent, Offset(xs, 0f), Size(xe - xs, h), style = Stroke(3.dp.toPx()))
        val hw = 10.dp.toPx()
        drawRoundRect(accent, Offset(xs - hw / 2, 0f), Size(hw, h), CornerRadius(4.dp.toPx()))
        drawRoundRect(accent, Offset(xe - hw / 2, 0f), Size(hw, h), CornerRadius(4.dp.toPx()))
        val px = pos.coerceIn(0L, dur).toFloat() / dur * w
        drawRect(Color.White, Offset(px - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), h))
    }
}

@Composable
private fun FrameTab(vm: EditorViewModel, i: Int, c: Cell) {
    LabeledSlider(stringResource(R.string.zoom), c.zoom, 1f..8f, String.format("%.1fx", c.zoom)) { v -> vm.editCell(i, "zoom") { it.copy(zoom = v) } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(c.flipH, { vm.editCell(i) { it.copy(flipH = !it.flipH) } }, { Text(stringResource(R.string.flip_h)) })
        FilterChip(c.flipV, { vm.editCell(i) { it.copy(flipV = !it.flipV) } }, { Text(stringResource(R.string.flip_v)) })
        OutlinedButton({ vm.editCell(i) { it.copy(rot = (it.rot + 1) and 3) } }) { Icon(Icons.Default.RotateRight, null); Text(" 90°") }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        OutlinedButton({ vm.editCell(i) { it.copy(zoom = 1f, panX = 0f, panY = 0f) } }) { Text(stringResource(R.string.reset_frame)) }
    }
    HorizontalDivider()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.custom_border), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(c.borderOverride, { on -> vm.editCell(i) { it.copy(borderOverride = on) } })
    }
    if (c.borderOverride) {
        LabeledSlider(stringResource(R.string.thickness), c.borderW, 0f..30f, "${c.borderW.toInt()}") { v -> vm.editCell(i, "cb") { it.copy(borderW = v) } }
        ColorField(stringResource(R.string.color), c.borderColor) { col -> vm.editCell(i) { it.copy(borderColor = col) } }
    }
}

@Composable
private fun AudioTab(vm: EditorViewModel, i: Int, c: Cell) {
    if (c.kind != 0 && c.audio == null) {
        Text(stringResource(R.string.no_audio_still), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (c.kind == 2) {
            Text(stringResource(R.string.speed), style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                listOf(0.5f, 1f, 2f).forEach { sp -> FilterChip(c.speed == sp, { vm.editCell(i) { it.copy(speed = sp) } }, { Text("${if (sp == 1f) "1" else sp.toString()}x") }) }
            }
        }
        return
    }
    Text(stringResource(R.string.speed) + if (c.kind == 0) " (" + stringResource(R.string.speed_both) + ")" else "", style = MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        listOf(0.5f, 1f, 2f).forEach { s -> FilterChip(c.speed == s, { vm.editCell(i) { it.copy(speed = s) } }, { Text("${if (s == 1f) "1" else s.toString()}x") }) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.mute), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(c.muted, { on -> vm.editCell(i) { it.copy(muted = on) } })
    }
    LabeledSlider(stringResource(R.string.volume), c.volume, 0f..1f, "${(c.volume * 100).toInt()}%") { v -> vm.editCell(i, "vol") { it.copy(volume = v) } }
    HorizontalDivider()
    LabeledSlider(stringResource(R.string.sync_offset), c.syncOffsetMs.toFloat(), 0f..1000f, "${c.syncOffsetMs} ms") { v -> vm.editCell(i, "off") { it.copy(syncOffsetMs = v.toInt()) } }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(-10, -1, 1, 10).forEach { d ->
            OutlinedButton({ vm.editCell(i) { it.copy(syncOffsetMs = (it.syncOffsetMs + d).coerceIn(0, 1000)) } }) { Text((if (d > 0) "+" else "") + d) }
        }
    }
    Text(stringResource(R.string.offset_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FxSection(vm, i, c)
}

@Composable
private fun FxSection(vm: EditorViewModel, i: Int, c: Cell) {
    val fx = c.fx
    fun set(tag: String, f: (Fx) -> Fx) = vm.editCell(i, tag) { it.copy(fx = f(it.fx)) }
    fun pct(v: Float) = "${(v * 100).roundToInt()}%"
    var sel by remember { mutableIntStateOf(R.string.fx_t_pitch) }
    HorizontalDivider()
    Text(stringResource(R.string.fx_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

    // Preajustes de un toque (no tocan la velocidad del audio ni los fundidos).
    val presets = listOf(
        R.string.fxp_original to Fx(),
        R.string.fxp_deep to Fx(pitch = -4, bass = 4f),
        R.string.fxp_high to Fx(pitch = 5),
        R.string.fxp_robot to Fx(robot = 0.8f, pitch = -2),
        R.string.fxp_room to Fx(reverb = 0.3f),
        R.string.fxp_hall to Fx(reverb = 0.8f, echo = 0.2f),
        R.string.fxp_radio to Fx(denoise = true, bass = -8f, treble = 4f, norm = true),
        R.string.fx_chorus to Fx(chorus = 0.7f),
        R.string.fx_echo to Fx(echo = 0.6f),
    )
    val base = fx.copy(aSpeed = 1f, fadeIn = 0, fadeOut = 0, aec = false)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { (r, p) ->
            FilterChip(base == p, { set("fxpre") { cur -> p.copy(aSpeed = cur.aSpeed, fadeIn = cur.fadeIn, fadeOut = cur.fadeOut, aec = cur.aec) } }, { Text(stringResource(r), maxLines = 1, softWrap = false) })
        }
    }

    // Ajuste fino: una sola sección visible a la vez; el punto marca las que están activas.
    val sections = buildList {
        add(R.string.fx_t_pitch to (fx.pitch != 0))
        if (c.kind == 0) add(R.string.fx_t_speed to (fx.aSpeed != 1f))
        add(R.string.fx_reverb to (fx.reverb > 0f))
        add(R.string.fx_chorus to (fx.chorus > 0f))
        add(R.string.fx_echo to (fx.echo > 0f))
        add(R.string.fx_robot to (fx.robot > 0f))
        add(R.string.fx_t_eq to (fx.bass != 0f || fx.treble != 0f))
        add(R.string.fx_t_fade to (fx.fadeIn > 0 || fx.fadeOut > 0))
        add(R.string.fx_t_clean to (fx.denoise || fx.norm || fx.aec))
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sections.forEach { (r, on) ->
            FilterChip(sel == r, { sel = r }, { Text(stringResource(r) + if (on) " ●" else "", maxLines = 1, softWrap = false) })
        }
    }
    when (sel) {
        R.string.fx_t_pitch -> LabeledSlider(stringResource(R.string.fx_pitch), fx.pitch.toFloat(), -12f..12f, (if (fx.pitch > 0) "+" else "") + fx.pitch) { v -> set("fxp") { it.copy(pitch = v.roundToInt()) } }
        R.string.fx_t_speed -> {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s -> FilterChip(fx.aSpeed == s, { set("fxs") { it.copy(aSpeed = s) } }, { Text("${s}x".replace(".0x", "x"), maxLines = 1, softWrap = false) }) }
            }
            Text(stringResource(R.string.audio_speed_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        R.string.fx_reverb -> LabeledSlider(stringResource(R.string.fx_amount), fx.reverb, 0f..1f, pct(fx.reverb)) { v -> set("fxr") { it.copy(reverb = v) } }
        R.string.fx_chorus -> LabeledSlider(stringResource(R.string.fx_amount), fx.chorus, 0f..1f, pct(fx.chorus)) { v -> set("fxc") { it.copy(chorus = v) } }
        R.string.fx_echo -> LabeledSlider(stringResource(R.string.fx_amount), fx.echo, 0f..1f, pct(fx.echo)) { v -> set("fxe") { it.copy(echo = v) } }
        R.string.fx_robot -> LabeledSlider(stringResource(R.string.fx_amount), fx.robot, 0f..1f, pct(fx.robot)) { v -> set("fxo") { it.copy(robot = v) } }
        R.string.fx_t_eq -> {
            LabeledSlider(stringResource(R.string.fx_bass), fx.bass, -12f..12f, "${fx.bass.roundToInt()} dB") { v -> set("fxb") { it.copy(bass = v.roundToInt().toFloat()) } }
            LabeledSlider(stringResource(R.string.fx_treble), fx.treble, -12f..12f, "${fx.treble.roundToInt()} dB") { v -> set("fxt") { it.copy(treble = v.roundToInt().toFloat()) } }
        }
        R.string.fx_t_fade -> {
            LabeledSlider(stringResource(R.string.fx_fade_in), fx.fadeIn / 1000f, 0f..5f, String.format("%.1f s", fx.fadeIn / 1000f)) { v -> set("fxfi") { it.copy(fadeIn = (v * 10).roundToInt() * 100) } }
            LabeledSlider(stringResource(R.string.fx_fade_out), fx.fadeOut / 1000f, 0f..5f, String.format("%.1f s", fx.fadeOut / 1000f)) { v -> set("fxfo") { it.copy(fadeOut = (v * 10).roundToInt() * 100) } }
        }
        else -> {
            if (c.echoRefs.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.fx_aec), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Switch(fx.aec, { on -> set("fxa") { it.copy(aec = on) } })
                }
                Text(stringResource(R.string.fx_aec_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fx_denoise), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Switch(fx.denoise, { on -> set("fxd") { it.copy(denoise = on) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fx_norm), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Switch(fx.norm, { on -> set("fxn") { it.copy(norm = on) } })
            }
        }
    }
    Text(stringResource(R.string.fx_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        OutlinedButton({ set("fxx") { Fx() } }, enabled = fx.on) { Text(stringResource(R.string.fx_reset)) }
    }
}

@Composable
private fun FilterTab(vm: EditorViewModel, i: Int, c: Cell) {
    val names = stringArrayResource(R.array.filter_names)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Miniaturas del fotograma actual de ESTA celda con cada filtro aplicado (como en Vixa) y el nombre del archivo.
    val thumbs by produceState<List<ImageBitmap>>(emptyList(), c.path, c.effStartMs) {
        value = withContext(Dispatchers.Default) {
            val base = MediaUtil.bestFrame(File(vm.dir, c.path!!), c.effStartMs, c.endMs, 200) ?: return@withContext emptyList()
            names.indices.map { k -> com.dskmusic.vidgrid.data.FilterPreview.apply(base, k).asImageBitmap() }
        }
    }
    Text(
        stringResource(R.string.filters_for, c.name.ifBlank { c.path ?: "" }),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(names) { k, n ->
            Column(Modifier.clickable { vm.editCell(i) { it.copy(filter = k) } }.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(84.dp, 64.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .then(if (c.filter == k) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)) else Modifier),
                ) {
                    thumbs.getOrNull(k)?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                }
                Text(n, style = MaterialTheme.typography.labelSmall, maxLines = 1, color = if (c.filter == k) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    LabeledSlider(stringResource(R.string.brightness), c.brightness, -0.5f..0.5f, String.format("%+.2f", c.brightness)) { v -> vm.editCell(i, "br") { it.copy(brightness = v) } }
    LabeledSlider(stringResource(R.string.contrast), c.contrast, 0.5f..1.5f, String.format("%.2f", c.contrast)) { v -> vm.editCell(i, "co") { it.copy(contrast = v) } }
    LabeledSlider(stringResource(R.string.saturation), c.saturation, 0f..2f, String.format("%.2f", c.saturation)) { v -> vm.editCell(i, "sa") { it.copy(saturation = v) } }
    LabeledSlider(stringResource(R.string.sharpness), c.sharpness, 0f..1f, String.format("%.2f", c.sharpness)) { v -> vm.editCell(i, "sh") { it.copy(sharpness = v) } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        OutlinedButton({ vm.editCell(i) { it.copy(filter = 0, brightness = 0f, contrast = 1f, saturation = 1f, sharpness = 0f) } }) { Text(stringResource(R.string.reset)) }
        OutlinedButton({
            vm.edit { p -> p.copy(cells = p.cells.map { o -> o.copy(filter = c.filter, brightness = c.brightness, contrast = c.contrast, saturation = c.saturation, sharpness = c.sharpness) }) }
        }) { Text(stringResource(R.string.apply_all)) }
    }
}














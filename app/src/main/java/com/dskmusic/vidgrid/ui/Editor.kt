package com.dskmusic.vidgrid.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.Nav
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.Screen
import com.dskmusic.vidgrid.data.Cell
import com.dskmusic.vidgrid.data.randomStyle
import kotlin.math.min

/** Caja que ajusta su contenido a la relación de aspecto dentro del espacio disponible. */
@Composable
fun FitBox(ratio: Float, modifier: Modifier = Modifier, content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val w: Dp = min(maxWidth.value, maxHeight.value * ratio).dp
        content(Modifier.width(w))
    }
}

@Composable
fun EditorScreen(vm: EditorViewModel, nav: Nav, onExit: () -> Unit) {
    val p = vm.project ?: return
    val ctx = LocalContext.current
    val m = rememberMosaic()
    LaunchedEffect(p) { m.player.update(p, vm.dir) }
    DisposableEffect(m) {
        vm.capture = { cb -> m.view.capture(cb) }
        onDispose { vm.capture = null }
    }
    LaunchedEffect(vm.error) { vm.error?.let { Toast.makeText(ctx, ctx.getString(it), Toast.LENGTH_LONG).show(); vm.error = null } }
    var tab by remember { mutableIntStateOf(0) }
    var sel by remember { mutableIntStateOf(-1) }
    var selOv by remember { mutableStateOf<String?>(null) }     // elemento (emoji/forma/sticker) seleccionado
    var picker by remember { mutableStateOf(false) }
    var importMenu by remember { mutableIntStateOf(-1) }          // celda a la que se añade contenido (menú galería / online)
    var onlineFor by remember { mutableIntStateOf(-1) }
    var scope by remember { mutableIntStateOf(-1) }               // ámbito de Decora: -1 general, >= 0 una celda
    var free by remember { mutableStateOf(false) }                // colocación libre de celdas
    val hintOnce = remember { booleanArrayOf(false) }             // el rebote de ayuda del scroll solo una vez
    var panelState by remember { mutableIntStateOf(1) }      // 0 minimizado, 1 normal, 2 maximizado
    // Reproducir la secuencia de escenas: al acabar una se pasa a la siguiente.
    var seq by remember { mutableStateOf(false) }
    var seqTick by remember { mutableIntStateOf(0) }
    DisposableEffect(m, seq) {
        m.player.onEnd = if (!seq) null else ({
            val cur = vm.project
            if (cur != null && cur.cur < cur.sceneCount - 1) { vm.selectScene(cur.cur + 1); seqTick++ } else seq = false
        })
        onDispose { m.player.onEnd = null }
    }
    // Al cambiar de escena a mano, el cabezal vuelve al principio (en la secuencia lo gestiona el arranque de la siguiente).
    LaunchedEffect(p.cur) { if (!seq) { m.player.pause(); m.player.seek(0L) } }
    LaunchedEffect(seqTick) {
        if (seqTick > 0 && seq) { kotlinx.coroutines.delay(300); m.player.seek(0L); m.player.play() }
    }
    var full by remember { mutableStateOf(false) }           // vista previa a pantalla completa
    BackHandler(full) { full = false }
    // Atrás deshace la navegación: primero vuelve a la pestaña Celdas y después sale del editor.
    BackHandler(!full && tab != 0) { tab = 0 }

    // Importar vídeo desde el botón de una celda.
    val importTarget = remember { intArrayOf(-1) }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && importTarget[0] >= 0) vm.importVideo(importTarget[0], uri)
    }
    val actions = remember {
        CellActions(
            onRecord = { nav.push(Screen.Record(it, true)) },
            onImport = { importMenu = it },
            onEdit = { nav.push(Screen.CellEdit(it)) },
            onClear = { i -> vm.editCell(i) { Cell() } },
            onDuplicate = { i ->
                val cur = vm.project
                val target = cur?.cells?.indexOfFirst { !it.hasMedia } ?: -1
                if (cur == null || target < 0) Toast.makeText(ctx, ctx.getString(R.string.no_empty_cell), Toast.LENGTH_SHORT).show()
                else vm.editCell(target) { cur.cells[i] }
            },
            onMute = { i -> vm.editCell(i) { it.copy(muted = !it.muted) } },
            onDecorate = { i -> scope = i; tab = 2; picker = true },
        )
    }

    val preview: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            FitBox(p.ratio, Modifier.fillMaxSize().padding(8.dp)) { mod ->
                MosaicPreview(m, p, p.ratio, mod) { rects, size ->
                    // Las celdas solo se seleccionan/mueven/graban en la pestaña Celdas.
                    if (tab == 2 && !full) OverlayEditLayer(vm, scope, rects, size, selOv) { selOv = it }
                    if (tab == 0 && !full && !m.player.playing) CellOverlay(p, rects, size, sel, actions, free, onRect = { i, rc -> vm.setCellRect(i, rc) }, onTap = { sel = if (sel == it && !free) -1 else it }, onSwap = { a, b -> vm.swapCells(a, b); sel = b })
                }
            }
            // Dado: estilo aleatorio, fuera del lienzo, encima del contador de tiempo (se puede deshacer y guardar como preset).
            if (tab == 1 && !full) {
                SmallFloatingActionButton({ vm.editStyle { randomStyle(it) } }, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 2.dp)) {
                    Icon(Icons.Default.Casino, stringResource(R.string.random_style))
                }
            }
        }
    }
    val transport: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ m.player.toggle() }) { Icon(if (m.player.playing) Icons.Default.Pause else Icons.Default.PlayArrow, null) }
            Slider(m.player.posMs.toFloat(), { m.player.seek(it.toLong()) }, Modifier.weight(1f), valueRange = 0f..p.durationMs.toFloat())
            Text(fmtTime(m.player.posMs) + " / " + fmtTime(p.durationMs), style = MaterialTheme.typography.labelSmall)
            IconButton({ full = !full }) { Icon(if (full) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, stringResource(R.string.fullscreen)) }
        }
    }
    val panel: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrimaryTabRow(tab, Modifier.weight(1f)) {
                    listOf(R.string.tab_cells, R.string.tab_design, R.string.tab_decor, R.string.tab_extras).forEachIndexed { i, r ->
                        Tab(tab == i, { tab = i; if (panelState == 0) panelState = 1 }, selectedContentColor = MaterialTheme.colorScheme.onSurface, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant) {
                            Text(stringResource(r), Modifier.padding(vertical = 14.dp), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                // Maximizar / minimizar el panel.
                IconButton({ panelState = (panelState + 1).coerceAtMost(2) }, Modifier.size(36.dp), enabled = panelState < 2) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.maximize)) }
                IconButton({ panelState = (panelState - 1).coerceAtLeast(0) }, Modifier.size(36.dp), enabled = panelState > 0) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.minimize)) }
            }
            Column(Modifier.weight(1f).hintedScroll(hintOnce, panelState != 0).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (tab) {
                    0 -> {
                        SceneBar(vm, p) { m.player.pause(); vm.selectScene(0); seq = true; seqTick++ }
                        Collapsible(R.string.play_mode, p.playMode != 0 || p.holdMs > 0 || p.endHide) { PlayModePanel(vm, p) }
                        if (m.player.overBudget) Text(stringResource(R.string.over_budget), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(if (free) R.string.free_hint else R.string.cells_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.free_layout), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            androidx.compose.material3.Switch(free, { free = it })
                        }
                        if (free) {
                            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                                androidx.compose.material3.OutlinedButton({ if (sel >= 0) vm.bringToFront(sel) }, enabled = sel >= 0) { Text(stringResource(R.string.to_front)) }
                                androidx.compose.material3.OutlinedButton({ if (sel >= 0) vm.sendToBack(sel) }, enabled = sel >= 0) { Text(stringResource(R.string.to_back)) }
                                androidx.compose.material3.OutlinedButton({ vm.resetLayout() }) { Text(stringResource(R.string.reset_layout)) }
                            }
                        }
                        // Aviso: celdas mucho más cortas que el resto (se quedan congeladas en el último fotograma).
                        val shortOnes = if (p.playMode != 0) emptyList() else p.cells.withIndex().filter { it.value.hasMedia && it.value.lenMs < p.contentMs * 0.6 }.map { it.index + 1 }
                        if (shortOnes.isNotEmpty()) Text(stringResource(R.string.short_warn, shortOnes.joinToString(", ")), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                    }
                    1 -> DesignPanel(vm)
                    2 -> StickersPanel(vm, p, scope, { scope = it }, selOv, { selOv = it }) { picker = true }
                    else -> ExtrasPanel(vm) { which -> m.player.pause(); m.player.seek(if (which == 0) 1L else p.introMs + p.contentMs + 1) }
                }
            }
        }
    }

    if (importMenu >= 0) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { importMenu = -1 },
            title = { Text(stringResource(R.string.add_content_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.Button({
                        importTarget[0] = importMenu; importMenu = -1
                        pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.from_gallery)) }
                    androidx.compose.material3.OutlinedButton({ onlineFor = importMenu; importMenu = -1 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.from_online)) }
                }
            },
            confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton({ importMenu = -1 }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (onlineFor >= 0) OnlinePicker(vm.dir, { onlineFor = -1 }) { name, label -> vm.setCellMedia(onlineFor, name, null, 0, label); onlineFor = -1 }
    if (picker) OverlayPicker(vm.dir, { picker = false }) { o -> vm.addOverlay(scope, o); selOv = o.id; picker = false }

    Scaffold(
        topBar = {
            if (!full) TopAppBar(
                title = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onExit) },
                actions = {
                    IconButton({ vm.undo() }, enabled = vm.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.undo)) }
                    IconButton({ vm.redo() }, enabled = vm.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.redo)) }
                    IconButton({ vm.saveNow(); Toast.makeText(ctx, ctx.getString(R.string.saved), Toast.LENGTH_SHORT).show() }, enabled = vm.dirty) {
                        Icon(Icons.Default.Save, stringResource(R.string.save))
                    }
                    IconButton({ m.player.pause(); nav.push(Screen.Export) }, enabled = p.hasAnyMedia) { Icon(Icons.Default.Download, stringResource(R.string.export)) }
                },
            )
        },
    ) { pad ->
        // Con el teclado abierto el panel ocupa todo el espacio libre sobre él (así no tapa los campos de texto).
        val imeVisible = WindowInsets.isImeVisible
        BoxWithConstraints(Modifier.padding(pad).imePadding().fillMaxSize()) {
            if (androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) { Box(Modifier.weight(1f)) { preview() }; transport() }
                    if (!full) {
                        val w = when (panelState) { 2 -> 560.dp; 0 -> 320.dp; else -> if (tab == 0) 320.dp else 400.dp }
                        Box(Modifier.width(w).fillMaxHeight()) { panel() }
                    }
                }
            } else if (full) {
                Column(Modifier.fillMaxSize()) { Box(Modifier.weight(1f)) { preview() }; transport() }
            } else if (panelState == 0 && !imeVisible) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) { preview() }
                    transport()
                    Box(Modifier.height(52.dp)) { panel() }
                }
            } else {
                // En la pestaña Celdas el panel casi no hace falta: el mosaico ocupa todo el espacio.
                // Con el teclado abierto la vista previa se encoge al mínimo (sin cambiar la estructura: así no se pierde el estado del panel).
                val pw = if (imeVisible) 0.0001f else if (panelState == 2) 0.22f else if (tab == 0) (if (free) 0.56f else 0.66f) else 0.52f
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(pw)) { preview() }
                    transport()
                    Box(Modifier.weight(1f - pw)) { panel() }
                }
            }
        }
    }
}















package com.dskmusic.vidgrid.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.VidGridApp

@Composable
fun ChipRow(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, t -> FilterChip(selected == i, { onPick(i) }, { Text(t) }) }
    }
}

/** Sección plegable: cabecera con barra de acento y flecha; el contenido se anima al abrir/cerrar. */
@Composable
fun Collapsible(title: Int, startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(startOpen) }
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).clickable { open = !open }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(Modifier.width(4.dp).height(18.dp).background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
        Text(stringResource(title), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    androidx.compose.animation.AnimatedVisibility(open) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

/** Tarjeta de un preset: miniatura con su fondo, el color y el redondeo de los bordes y un 2×2 de celdas, y su nombre. */
@Composable
private fun PresetCard(name: String, st: com.dskmusic.vidgrid.data.Style, onClick: () -> Unit, onDelete: (() -> Unit)? = null) {
    Column(Modifier.width(76.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.layout.Box(Modifier.size(68.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (st.bgType == 1) {
                    val a = Math.toRadians(st.bgAngle.toDouble())
                    val dx = Math.cos(a).toFloat() * w / 2
                    val dy = -Math.sin(a).toFloat() * h / 2
                    val cols = if (st.bg3On) listOf(Color(st.bg1), Color(st.bg2), Color(st.bg3)) else listOf(Color(st.bg1), Color(st.bg2))
                    drawRect(androidx.compose.ui.graphics.Brush.linearGradient(cols, androidx.compose.ui.geometry.Offset(w / 2 - dx, h / 2 - dy), androidx.compose.ui.geometry.Offset(w / 2 + dx, h / 2 + dy)))
                } else drawRect(Color(st.bg1))
                val m = st.margin / 1000f * w * 2.2f + w * 0.06f
                val g = st.gap / 1000f * w * 1.6f + w * 0.03f
                val cw = (w - 2 * m - g) / 2
                val ch = (h - 2 * m - g) / 2
                val rad = (st.radius / 200f * cw / 2f).coerceAtMost(cw / 2)
                val bw = (st.border / 30f * 3.5.dp.toPx()).coerceAtMost(cw / 3)
                for (i in 0 until 4) {
                    val x = m + (i % 2) * (cw + g)
                    val y = m + (i / 2) * (ch + g)
                    val tl = androidx.compose.ui.geometry.Offset(x, y)
                    val sz = androidx.compose.ui.geometry.Size(cw, ch)
                    if (st.shadow == 2) drawRoundRect(Color(st.glowColor).copy(alpha = 0.45f), androidx.compose.ui.geometry.Offset(x - 2.dp.toPx(), y - 2.dp.toPx()), androidx.compose.ui.geometry.Size(cw + 4.dp.toPx(), ch + 4.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(rad + 2.dp.toPx()))
                    drawRoundRect(Color(0xFF2B2B35), tl, sz, androidx.compose.ui.geometry.CornerRadius(rad))
                    if (bw > 0.3f) drawRoundRect(Color(st.borderColor), tl, sz, androidx.compose.ui.geometry.CornerRadius(rad), style = androidx.compose.ui.graphics.drawscope.Stroke(bw))
                }
            }
            if (onDelete != null) {
                Icon(
                    Icons.Default.Close, stringResource(R.string.delete),
                    Modifier.align(Alignment.TopEnd).padding(2.dp).size(20.dp).background(Color.Black.copy(alpha = 0.6f), androidx.compose.foundation.shape.CircleShape).clickable { onDelete() }.padding(3.dp),
                    tint = Color.White,
                )
            }
        }
        Text(name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
fun DesignPanel(vm: EditorViewModel) {
    val p = vm.project ?: return
    val s = p.style
    val presets = VidGridApp.presets
    var userPresets by remember { mutableStateOf(presets.user()) }
    var saveDlg by remember { mutableStateOf(false) }
    var delPreset by remember { mutableStateOf<String?>(null) }
    val pickBg = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(vm::importBgImage) }

    // Presets: cada uno enseña sus colores; guardar el estilo actual, a la derecha de la cabecera.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.width(4.dp).height(18.dp).background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
        Text(stringResource(R.string.presets), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        androidx.compose.material3.FilledTonalIconButton({ saveDlg = true }) { Icon(Icons.Default.Save, stringResource(R.string.save_preset)) }
    }
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(presets.builtIn) { n -> PresetCard(if (n.name == "none") stringResource(R.string.none) else n.name, n.style, { vm.editStyle { n.style.copy(bgImage = it.bgImage) } }) }
        items(userPresets) { n -> PresetCard(n.name, n.style, { vm.editStyle { n.style.copy(bgImage = it.bgImage) } }, onDelete = { delPreset = n.name }) }
    }

    Collapsible(R.string.background, startOpen = true) {
        ChipRow(listOf(stringResource(R.string.bg_solid), stringResource(R.string.bg_gradient), stringResource(R.string.bg_image)), s.bgType) { t ->
            if (t == 2 && s.bgImage == null) pickBg.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else vm.editStyle { it.copy(bgType = t) }
        }
        ColorField(stringResource(R.string.color) + " 1", s.bg1) { c -> vm.editStyle { it.copy(bg1 = c) } }
        if (s.bgType == 1) {
            ColorField(stringResource(R.string.color) + " 2", s.bg2) { c -> vm.editStyle { it.copy(bg2 = c) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.third_color), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Switch(s.bg3On, { on -> vm.editStyle { it.copy(bg3On = on) } })
            }
            if (s.bg3On) ColorField(stringResource(R.string.color) + " 3", s.bg3) { c -> vm.editStyle { it.copy(bg3 = c) } }
            LabeledSlider(stringResource(R.string.angle), s.bgAngle, 0f..360f, "${s.bgAngle.toInt()}°") { v -> vm.editStyle("angle") { it.copy(bgAngle = v) } }
        }
        if (s.bgType == 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                OutlinedButton({ pickBg.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(stringResource(R.string.pick_image)) }
            }
        }
    }
    Collapsible(R.string.spacing) {
        LabeledSlider(stringResource(R.string.gap), s.gap, 0f..60f, "${s.gap.toInt()}") { v -> vm.editStyle("gap") { it.copy(gap = v) } }
        LabeledSlider(stringResource(R.string.margin), s.margin, 0f..80f, "${s.margin.toInt()}") { v -> vm.editStyle("margin") { it.copy(margin = v) } }
    }
    Collapsible(R.string.borders) {
        LabeledSlider(stringResource(R.string.thickness), s.border, 0f..30f, "${s.border.toInt()}") { v -> vm.editStyle("border") { it.copy(border = v) } }
        ColorField(stringResource(R.string.color), s.borderColor) { c -> vm.editStyle { it.copy(borderColor = c) } }
        LabeledSlider(stringResource(R.string.radius), s.radius, 0f..200f, "${s.radius.toInt()}") { v -> vm.editStyle("radius") { it.copy(radius = v) } }
    }
    Collapsible(R.string.effects) {
        ChipRow(listOf(stringResource(R.string.none), stringResource(R.string.shadow), stringResource(R.string.glow)), s.shadow) { t -> vm.editStyle { it.copy(shadow = t) } }
        if (s.shadow == 2) ColorField(stringResource(R.string.glow_color), s.glowColor) { c -> vm.editStyle { it.copy(glowColor = c) } }
    }
    Collapsible(R.string.anim_section) {
        AnimPickerRow(R.string.anim_entry, 0, s.anim, s) { id -> vm.editStyle { it.copy(anim = id) } }
        AnimPickerRow(R.string.anim_loop, 1, s.animLoop, s) { id -> vm.editStyle { it.copy(animLoop = id) } }
        AnimPickerRow(R.string.anim_exit, 2, s.animOut, s) { id -> vm.editStyle { it.copy(animOut = id) } }
        if (s.anim != 0 || s.animOut != 0) {
            LabeledSlider(stringResource(R.string.anim_duration), s.animDur.toFloat(), 200f..2000f, "${s.animDur} ms") { v -> vm.editStyle("animDur") { it.copy(animDur = v.toInt()) } }
            LabeledSlider(stringResource(R.string.stagger), s.stagger.toFloat(), 0f..600f, "${s.stagger} ms") { v -> vm.editStyle("stagger") { it.copy(stagger = v.toInt()) } }
        }
    }

    delPreset?.let { nm ->
        AlertDialog(
            onDismissRequest = { delPreset = null },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(stringResource(R.string.delete_preset_confirm, nm)) },
            confirmButton = { TextButton({ presets.delete(nm); userPresets = presets.user(); delPreset = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ delPreset = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (saveDlg) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saveDlg = false },
            title = { Text(stringResource(R.string.save_preset)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.project_name)) }) },
            confirmButton = {
                TextButton({
                    if (name.isNotBlank()) { presets.save(name.trim(), s.copy(bgImage = null)); userPresets = presets.user() }
                    saveDlg = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton({ saveDlg = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun ExtrasPanel(vm: EditorViewModel, onPreview: (Int) -> Unit = {}) {
    val p = vm.project ?: return
    Collapsible(R.string.intro_card, p.intro.on) { CardSection(R.string.intro_card, p.intro, p, vm, { f -> vm.edit("intro") { it.copy(intro = f(it.intro)) } }) { onPreview(0) } }
    Collapsible(R.string.outro_card, p.outro.on) { CardSection(R.string.outro_card, p.outro, p, vm, { f -> vm.edit("outro") { it.copy(outro = f(it.outro)) } }) { onPreview(1) } }
    androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
    if (p.sceneCount > 1 && p.cur < p.sceneCount - 1) Collapsible(R.string.transition, p.transition != 0) { SceneTransitionPanel(vm, p) }
    Collapsible(R.string.music, p.music.on || p.musicMain.on || p.sceneMusic.on) { MusicSection(vm, p) }
    androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))

}
/** Pantalla inicial / final con texto animado (todas las plantillas de Vixa) y fondo propio editable. */
@Composable
private fun CardSection(
    title: Int, spec: com.dskmusic.vidgrid.data.CardSpec, project: com.dskmusic.vidgrid.data.Project, vm: EditorViewModel,
    onChange: ((com.dskmusic.vidgrid.data.CardSpec) -> com.dskmusic.vidgrid.data.CardSpec) -> Unit, onPreview: () -> Unit,
) {
    val es = java.util.Locale.getDefault().language == "es"
    var picker by remember { mutableStateOf(false) }
    val pickBg = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importCardImage(uri) { name -> onChange { it.copy(bgMode = 3, bgImage = name) } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.card_enable), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(spec.on, { on -> onChange { it.copy(on = on) } })
    }
    if (!spec.on) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        TemplateThumb(spec, project, es, Modifier.width(72.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            androidx.compose.material3.Button({ picker = true }) { Text(stringResource(R.string.pick_template)) }
            TextButton(onPreview) { Text(stringResource(R.string.card_preview)) }
        }
    }
    val defaults = com.dskmusic.vidgrid.data.Cards.get(spec.template).layers(es).filter { !it.rect && it.dynamic.isEmpty() }
    repeat(minOf(defaults.size, 3)) { i ->
        OutlinedTextField(
            spec.texts.getOrElse(i) { "" },
            { v -> onChange { s -> val l = s.texts.toMutableList(); while (l.size <= i) l.add(""); l[i] = v; s.copy(texts = l) } },
            Modifier.fillMaxWidth(), maxLines = 6,
            label = { Text(stringResource(R.string.card_text) + " ${i + 1}") }, placeholder = { Text(defaults[i].text.take(60)) },
        )
    }
    LabeledSlider(stringResource(R.string.card_duration), spec.durationMs / 1000f, 1f..10f, String.format("%.1f s", spec.durationMs / 1000f)) { v -> onChange { it.copy(durationMs = (v * 10).toInt() * 100) } }

    // Edición del fondo de la tarjeta.
    Text(stringResource(R.string.card_bg), style = MaterialTheme.typography.labelLarge)
    ChipRow(
        listOf(stringResource(R.string.bg_project), stringResource(R.string.bg_solid), stringResource(R.string.bg_gradient), stringResource(R.string.bg_image)), spec.bgMode,
    ) { m -> if (m == 3 && spec.bgImage == null) pickBg.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else onChange { it.copy(bgMode = m) } }
    if (spec.bgMode == 1 || spec.bgMode == 2) ColorField(stringResource(R.string.color) + " 1", spec.bg1) { c -> onChange { it.copy(bg1 = c) } }
    if (spec.bgMode == 2) {
        ColorField(stringResource(R.string.color) + " 2", spec.bg2) { c -> onChange { it.copy(bg2 = c) } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.third_color), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Switch(spec.bg3On, { on -> onChange { it.copy(bg3On = on) } })
        }
        if (spec.bg3On) ColorField(stringResource(R.string.color) + " 3", spec.bg3) { c -> onChange { it.copy(bg3 = c) } }
        LabeledSlider(stringResource(R.string.angle), spec.bgAngle, 0f..360f, "${spec.bgAngle.toInt()}°") { v -> onChange { it.copy(bgAngle = v) } }
    }
    if (spec.bgMode == 3) OutlinedButton({ pickBg.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(stringResource(R.string.pick_image)) }

    if (picker) {
        TemplatePicker(spec, project, es, { picker = false }) { t -> onChange { it.copy(template = t.id, durationMs = t.durationMs) }; picker = false }
    }
}

/** Miniatura renderizada de una plantilla con el fondo de la tarjeta y los textos del usuario. */
@Composable
private fun TemplateThumb(spec: com.dskmusic.vidgrid.data.CardSpec, project: com.dskmusic.vidgrid.data.Project, es: Boolean, modifier: Modifier, selected: Boolean = false) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ratio = project.ratio
    val w = 320
    val h = (w / ratio).toInt().coerceIn(180, 640)
    val img by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, spec, project.style) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.dskmusic.vidgrid.render.CardText.preview(ctx, spec, project.style, w, h, es).asImageBitmap()
        }
    }
    androidx.compose.foundation.layout.Box(
        modifier.aspectRatio(w.toFloat() / h)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)) else Modifier),
    ) {
        img?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxWidth(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
    }
}

/**
 * Selector de plantillas a pantalla completa: lista por categorías con vistas previas ANIMADAS. Al tocar una se abre su vista
 * previa grande (con tus textos y tu fondo) con "Volver a la lista" (conserva la posición) y "Aplicar".
 */
@Composable
private fun TemplatePicker(
    spec: com.dskmusic.vidgrid.data.CardSpec, project: com.dskmusic.vidgrid.data.Project, es: Boolean,
    onDismiss: () -> Unit, onPick: (com.dskmusic.vidgrid.data.TextTemplate) -> Unit,
) {
    var cat by remember { mutableStateOf(-1) }       // -1 = todas
    var detail by remember { mutableStateOf<com.dskmusic.vidgrid.data.TextTemplate?>(null) }
    var replay by remember { mutableStateOf(0) }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()   // fuera del if: se conserva al volver del detalle
    androidx.compose.ui.window.Dialog({ if (detail != null) detail = null else onDismiss() }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val d = detail
            if (d != null) {
                val s = spec.copy(template = d.id, durationMs = d.durationMs)
                Column(Modifier.systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackButton { detail = null }
                        Text(d.label(es), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        Text(stringResource(d.catRes), Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    FitBox(project.ratio, Modifier.weight(1f).fillMaxWidth().padding(12.dp)) { mod ->
                        CardAnimPreview(s, project.style, es, mod.aspectRatio(project.ratio).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)), replay)
                    }
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton({ detail = null }, Modifier.weight(1f)) { Text(stringResource(R.string.back_to_list)) }
                        androidx.compose.material3.IconButton({ replay++ }) { Icon(Icons.Default.PlayArrow, stringResource(R.string.replay)) }
                        androidx.compose.material3.Button({ onPick(d) }, Modifier.weight(1f)) { Text(stringResource(R.string.apply)) }
                    }
                }
            } else {
                Column(Modifier.systemBarsPadding()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackButton(onDismiss)
                        Text(stringResource(R.string.pick_template), style = MaterialTheme.typography.titleLarge)
                    }
                    androidx.compose.foundation.lazy.LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(cat == -1, { cat = -1 }, { Text(stringResource(R.string.all)) }) }
                        items(com.dskmusic.vidgrid.data.Cards.categories) { c -> FilterChip(cat == c, { cat = c }, { Text(stringResource(c)) }) }
                    }
                    val list = com.dskmusic.vidgrid.data.Cards.all.filter { cat == -1 || it.catRes == cat }
                    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                        androidx.compose.foundation.lazy.grid.GridCells.Adaptive(130.dp), state = gridState,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val groups = if (cat == -1) com.dskmusic.vidgrid.data.Cards.categories.map { c -> c to list.filter { it.catRes == c } } else listOf(cat to list)
                        groups.forEach { (c, tpls) ->
                            if (cat == -1) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                Text(stringResource(c), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                            }
                            items(tpls, key = { it.id + c }) { t ->
                                Column(Modifier.clickable { detail = t }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    val ratio = project.ratio.coerceIn(0.5f, 1.8f)
                                    val sel = t.id == spec.template
                                    CardAnimPreview(
                                        spec.copy(template = t.id, durationMs = t.durationMs), project.style, es,
                                        Modifier.fillMaxWidth().aspectRatio(ratio).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                            .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)) else Modifier),
                                    )
                                    Text(t.label(es), style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}






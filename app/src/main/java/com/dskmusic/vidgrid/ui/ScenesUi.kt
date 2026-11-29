package com.dskmusic.vidgrid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.dskmusic.vidgrid.data.Layouts
import com.dskmusic.vidgrid.data.Project
import kotlin.math.roundToInt

/** Barra de escenas: una ficha por escena, añadir, mover, duplicar, borrar y reproducir toda la secuencia. */
@Composable
fun SceneBar(vm: EditorViewModel, p: Project, onPlaySeq: () -> Unit) {
    var layoutDlg by remember { mutableStateOf(false) }
    var delDlg by remember { mutableStateOf(false) }
    val n = p.sceneCount
    Text(stringResource(R.string.scenes), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth().horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until n) FilterChip(p.cur == i, { vm.selectScene(i) }, { Text("${i + 1}") })
        AssistChip({ layoutDlg = true }, { Text(stringResource(R.string.add_scene)) }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
    }
    if (n > 1) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.scene_of, p.cur + 1, n), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton({ vm.moveScene(-1) }, enabled = p.cur > 0) { Text("◀") }
            TextButton({ vm.moveScene(1) }, enabled = p.cur < n - 1) { Text("▶") }
            IconButton({ vm.duplicateScene() }) { Icon(Icons.Default.ContentCopy, stringResource(R.string.dup_scene)) }
            IconButton({ delDlg = true }) { Icon(Icons.Default.Delete, stringResource(R.string.delete_scene)) }
        }
        Button(onPlaySeq, Modifier.fillMaxWidth()) { Icon(Icons.Default.PlayArrow, null); Text("  " + stringResource(R.string.play_sequence)) }
    }
    if (layoutDlg) AlertDialog(
        onDismissRequest = { layoutDlg = false },
        title = { Text(stringResource(R.string.add_scene)) },
        text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.new_scene_layout), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Layouts.all.forEach { l -> AssistChip({ layoutDlg = false; vm.addScene(l.id) }, { Text(l.label) }) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton({ layoutDlg = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (delDlg) AlertDialog(
        onDismissRequest = { delDlg = false },
        title = { Text(stringResource(R.string.delete_scene)) },
        text = { Text(stringResource(R.string.delete_scene_confirm, p.cur + 1)) },
        confirmButton = { TextButton({ delDlg = false; vm.deleteScene() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton({ delDlg = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(on, onChange)
    }
}

/** Cómo se reproducen las celdas de la escena: a la vez, con inicio propio o una tras otra; qué pasa al terminar y cuánto se mantiene el final. */
@Composable
fun PlayModePanel(vm: EditorViewModel, p: Project) {
    ChipRow(
        listOf(stringResource(R.string.mode_together), stringResource(R.string.mode_own), stringResource(R.string.mode_sequence)),
        p.playMode,
    ) { m -> vm.edit { it.copy(playMode = m) } }
    Text(
        stringResource(when (p.playMode) { 1 -> R.string.mode_own_hint; 2 -> R.string.mode_sequence_hint; else -> R.string.mode_together_hint }),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (p.playMode != 0) SwitchRow(stringResource(R.string.wait_hidden), p.waitHidden) { on -> vm.edit { it.copy(waitHidden = on) } }
    SwitchRow(stringResource(R.string.end_hide), p.endHide) { on -> vm.edit { it.copy(endHide = on) } }
    LabeledSlider(stringResource(R.string.hold_last), p.holdMs / 1000f, 0f..10f, String.format("%.1f s", p.holdMs / 1000f)) { v ->
        vm.edit("hold") { it.copy(holdMs = (v * 2).roundToInt() * 500L) }
    }
    Text(stringResource(R.string.hold_last_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Paso de esta escena a la siguiente (se ve en el vídeo exportado). */
@Composable
fun SceneTransitionPanel(vm: EditorViewModel, p: Project) {
    ChipRow(listOf(stringResource(R.string.trans_cut), stringResource(R.string.trans_fade)), p.transition) { t -> vm.edit { it.copy(transition = t) } }
    if (p.transition == 1) LabeledSlider(stringResource(R.string.trans_duration), p.transMs / 1000f, 0.2f..2f, String.format("%.1f s", p.transMs / 1000f)) { v ->
        vm.edit("trans") { it.copy(transMs = (v * 10).roundToInt() * 100) }
    }
    Text(stringResource(R.string.trans_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

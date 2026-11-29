package com.dskmusic.vidgrid.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.data.Music
import com.dskmusic.vidgrid.data.Project

/** Música: una pista general o pistas independientes para la intro, el mosaico y el final, con recorte y fundidos. */
@Composable
fun MusicSection(vm: EditorViewModel, p: Project) {
    val slot = remember { intArrayOf(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importMusic(slot[0], it) } }
    fun pick(s: Int) { slot[0] = s; picker.launch(arrayOf("audio/*")) }

    val multi = p.sceneCount > 1
    if (!multi) ChipRow(listOf(stringResource(R.string.music_general), stringResource(R.string.music_per_section)), p.musicMode) { m -> vm.edit { it.copy(musicMode = m) } }
    LabeledSlider(stringResource(R.string.cells_volume), p.cellsVol, 0f..1.5f, "${(p.cellsVol * 100).toInt()}%") { v -> vm.edit("cellsVol") { it.copy(cellsVol = v) } }
    if (p.musicMode == 0 || multi) {
        MusicEditor(if (multi) R.string.music_all_scenes else R.string.music_general_track, p.music, { f -> vm.edit("m0") { it.copy(music = f(it.music)) } }) { pick(0) }
        if (multi) MusicEditor(R.string.music_scene_track, p.sceneMusic, { f -> vm.edit("m4") { it.copy(sceneMusic = f(it.sceneMusic)) } }) { pick(4) }
    } else {
        if (p.intro.on) MusicEditor(R.string.music_intro, p.musicIntro, { f -> vm.edit("m1") { it.copy(musicIntro = f(it.musicIntro)) } }) { pick(1) }
        MusicEditor(R.string.music_main, p.musicMain, { f -> vm.edit("m2") { it.copy(musicMain = f(it.musicMain)) } }) { pick(2) }
        if (p.outro.on) MusicEditor(R.string.music_outro, p.musicOutro, { f -> vm.edit("m3") { it.copy(musicOutro = f(it.musicOutro)) } }) { pick(3) }
    }
}

@Composable
private fun MusicEditor(title: Int, m: Music, onChange: ((Music) -> Music) -> Unit, onPick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onPick) { Text(stringResource(if (m.on) R.string.change_music else R.string.add_music)) }
            if (m.on) TextButton({ onChange { Music() } }) { Text(stringResource(R.string.remove)) }
        }
        if (!m.on) return
        Text(m.name.ifBlank { m.path ?: "" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        LabeledSlider(stringResource(R.string.volume), m.vol, 0f..1f, "${(m.vol * 100).toInt()}%") { v -> onChange { it.copy(vol = v) } }
        // Recorte de la pista (inicio y fin dentro del archivo).
        val durS = (m.durationMs / 1000f).coerceAtLeast(1f)
        val s0 = m.startMs / 1000f
        val s1 = m.clipEnd / 1000f
        Text(stringResource(R.string.trim_music) + "  ${fmtTime(m.startMs)} – ${fmtTime(m.clipEnd)}", style = MaterialTheme.typography.labelMedium)
        RangeSlider(
            s0..s1, { r -> onChange { it.copy(startMs = (r.start * 1000).toLong(), endMs = if (r.endInclusive >= durS - 0.05f) 0 else (r.endInclusive * 1000).toLong()) } },
            valueRange = 0f..durS,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.auto_fade), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Switch(m.fadeAuto, { on -> onChange { it.copy(fadeAuto = on) } })
        }
        if (!m.fadeAuto) {
            LabeledSlider(stringResource(R.string.fade_in), m.fadeInMs / 1000f, 0f..5f, String.format("%.1f s", m.fadeInMs / 1000f)) { v -> onChange { it.copy(fadeInMs = (v * 1000).toInt()) } }
            LabeledSlider(stringResource(R.string.fade_out), m.fadeOutMs / 1000f, 0f..5f, String.format("%.1f s", m.fadeOutMs / 1000f)) { v -> onChange { it.copy(fadeOutMs = (v * 1000).toInt()) } }
        }
    }
}



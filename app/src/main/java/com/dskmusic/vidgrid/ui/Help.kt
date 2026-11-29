package com.dskmusic.vidgrid.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.Nav
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.Screen

private val topics = listOf(
    R.string.help1_t to R.string.help1_b,
    R.string.help_ideas_t to R.string.help_ideas_b,
    R.string.help_modes_t to R.string.help_modes_b,
    R.string.help2_t to R.string.help2_b,
    R.string.help3_t to R.string.help3_b,
    R.string.help4_t to R.string.help4_b,
    R.string.help5_t to R.string.help5_b,
    R.string.help6_t to R.string.help6_b,
    R.string.help8_t to R.string.help8_b,
    R.string.help9_t to R.string.help9_b,
    R.string.help10_t to R.string.help10_b,
    R.string.help11_t to R.string.help11_b,
    R.string.help7_t to R.string.help7_b,
)

@Composable
fun HelpScreen(vm: EditorViewModel, nav: Nav) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.help)) }, navigationIcon = { BackButton { nav.pop() } }) }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).hintedScroll(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.help_intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            topics.forEachIndexed { i, (t, b) -> HelpCard(stringResource(t), stringResource(b), startOpen = i == 0) }
            Button({ nav.push(Screen.Tutorial) }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.replay_tutorial)) }
            androidx.compose.material3.OutlinedButton(
                {
                    busy = true
                    scope.launch {
                        val pr = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.dskmusic.vidgrid.data.Demo.create(ctx, com.dskmusic.vidgrid.VidGridApp.store) }
                        busy = false
                        if (pr != null) { vm.open(pr.id); nav.push(Screen.Editor) }
                    }
                },
                Modifier.fillMaxWidth().padding(bottom = 8.dp), enabled = !busy,
            ) { Text("✨  " + stringResource(R.string.create_demo)) }
            Text(stringResource(R.string.help_footer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 32.dp))
        }
    }
}

@Composable
private fun HelpCard(title: String, body: String, startOpen: Boolean) {
    var open by remember { mutableStateOf(startOpen) }
    Card(
        Modifier.fillMaxWidth().animateContentSize().clickable { open = !open },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            if (open) Text(body, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}






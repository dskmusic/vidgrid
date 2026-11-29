package com.dskmusic.vidgrid.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.Nav
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.Screen
import com.dskmusic.vidgrid.VidGridApp

@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
}

private val accents = listOf(0xFF00B0FF, 0xFF7C4DFF, 0xFF00E676, 0xFFFFC400, 0xFFFF5252, 0xFFFF4081, 0xFFFF6E40).map { it.toInt() }

@Composable
fun SettingsScreen(nav: Nav) {
    val p = VidGridApp.prefs
    val ctx = LocalContext.current
    var accentDialog by remember { mutableStateOf(false) }
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.settings)) }, navigationIcon = { BackButton { nav.pop() } }) }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).hintedScroll(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Section(R.string.language)
            Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(stringResource(R.string.lang_auto), "Español", "English").forEachIndexed { i, label ->
                    FilterChip(p.lang == i, { if (p.lang != i) { p.lang = i; (ctx as? android.app.Activity)?.recreate() } }, { Text(label) })
                }
            }
            Section(R.string.theme)
            val themes = listOf(R.string.theme_auto, R.string.theme_light, R.string.theme_dark, R.string.theme_oled)
            Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                themes.forEachIndexed { i, r -> FilterChip(p.theme == i, { p.theme = i }, { Text(stringResource(r)) }) }
            }
            Section(R.string.accent)
            Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                accents.forEach { c -> ColorSwatch(c) { p.accent = c } }
                OutlinedButton({ accentDialog = true }) { Text(stringResource(R.string.custom)) }
            }
            HorizontalDivider()
            Section(R.string.recording)
            Text(stringResource(R.string.countdown), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 3, 5, 10).forEach { s -> FilterChip(p.countdown == s, { p.countdown = s }, { Text(if (s == 0) stringResource(R.string.none) else "${s}s") }) }
            }
            LabeledSlider(stringResource(R.string.default_offset), p.syncOffset.toFloat(), 0f..600f, "${p.syncOffset} ms") { p.syncOffset = it.toInt() }
            Text(stringResource(R.string.offset_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.set_echo), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.Switch(p.echoCancel, { p.echoCancel = it })
            }
            Text(stringResource(R.string.set_echo_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.set_mic_aec), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.Switch(p.micAec, { p.micAec = it })
            }
            Text(stringResource(R.string.set_mic_aec_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.metro_sound), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.Switch(p.metroSound, { p.metroSound = it })
            }
            Text(stringResource(R.string.metro_sound_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Section(R.string.export)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(720, 1080).forEach { r -> FilterChip(p.exportRes == r, { p.exportRes = r }, { Text("${r}p") }) }
            }
            LabeledSlider(stringResource(R.string.bitrate), p.bitrate.toFloat(), 2f..24f, "${p.bitrate} Mbps") { p.bitrate = it.toInt() }
            HorizontalDivider()
            ApiKeysSection()
            HorizontalDivider()
            OutlinedButton({ nav.push(Screen.Tutorial) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.replay_tutorial)) }
            HorizontalDivider()
            Section(R.string.about)
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val link = MaterialTheme.colorScheme.primary
                AppLogo(88.dp)
                AppTitle(34.sp, animate = false)
                Text("v1.0.0", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({
                        try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:dskmusicapps@gmail.com")), "dskmusicapps@gmail.com").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { android.widget.Toast.makeText(ctx, "dskmusicapps@gmail.com", android.widget.Toast.LENGTH_LONG).show() }
                    }) { Icon(Icons.Default.Email, "dskmusicapps@gmail.com", tint = link) }
                    IconButton({ try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.dskmusic.com/dsk_dev_redirect.php")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }) { Icon(Icons.Default.Language, "DSK", tint = link) }
                }
            }
            Box(Modifier.height(24.dp))
        }
    }
    if (accentDialog) ColorPickerDialog(p.accent, { accentDialog = false }) { p.accent = it; accentDialog = false }
}

@Composable
fun Section(r: Int) = Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    androidx.compose.foundation.layout.Box(Modifier.width(4.dp).height(18.dp).background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
    Text(stringResource(r), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 8.dp))
}

@Composable
fun Modifier.horizontalScrollCompat() = this.then(Modifier.horizontalScroll(rememberScrollState()))













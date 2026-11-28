package com.dskmusic.vidgrid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.VidGridApp
import com.dskmusic.vidgrid.settings.ApiKeys

/**
 * Ajustes → Claves de API del contenido online. Cada servicio muestra su estado (propia / de serie / sin clave), se puede
 * cambiar la clave, abrir la web donde conseguirla y volver a la de serie (la de compilación local, si existe).
 */
@Composable
fun ApiKeysSection() {
    val prefs = VidGridApp.prefs
    @Suppress("UNUSED_VARIABLE") val ver = prefs.apiVersion      // releer al cambiar una clave
    var editing by remember { mutableStateOf<String?>(null) }
    Section(R.string.api_keys)
    Text(stringResource(R.string.api_keys_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    ApiKeys.providers.forEach { pr ->
        val custom = ApiKeys.isCustom(pr)
        val builtIn = ApiKeys.builtIn(pr).isNotBlank()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(pr, style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        custom -> stringResource(R.string.api_custom) + ": " + prefs.apiKey(pr).take(4) + "…"
                        builtIn -> stringResource(R.string.api_default)
                        else -> stringResource(R.string.api_not_set)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (!custom && !builtIn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton({ editing = pr }) { Text(stringResource(R.string.api_edit)) }
        }
    }
    editing?.let { pr ->
        var text by remember(pr) { mutableStateOf(prefs.apiKey(pr)) }
        val uri = LocalUriHandler.current
        val (site, keyPage) = ApiKeys.links(pr)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(pr) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.api_key_label)) })
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton({ uri.openUri(keyPage) }) { Text(stringResource(R.string.api_get_key)) }
                        TextButton({ uri.openUri(site) }) { Text(stringResource(R.string.api_website)) }
                    }
                    if (ApiKeys.isCustom(pr)) {
                        TextButton({ prefs.setApiKey(pr, ""); editing = null }) {
                            Text(stringResource(if (ApiKeys.builtIn(pr).isNotBlank()) R.string.api_restore_default else R.string.api_remove))
                        }
                    }
                }
            },
            confirmButton = { TextButton({ prefs.setApiKey(pr, text); editing = null }) { Text(stringResource(R.string.api_save)) } },
            dismissButton = { TextButton({ editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

package com.dskmusic.vidgrid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.Nav
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.Screen
import com.dskmusic.vidgrid.VidGridApp
import com.dskmusic.vidgrid.data.Aspects
import com.dskmusic.vidgrid.data.LayoutDef
import com.dskmusic.vidgrid.data.Layouts

/** Dibujo esquemático de un layout. */
@Composable
fun LayoutIcon(l: LayoutDef, modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val g = 3.dp.toPx()
        l.rects.forEach { r ->
            drawRoundRect(
                color, Offset(r[0] * size.width + g, r[1] * size.height + g),
                Size((r[2] - r[0]) * size.width - 2 * g, (r[3] - r[1]) * size.height - 2 * g), CornerRadius(4.dp.toPx()),
            )
        }
    }
}

@Composable
fun NewProjectScreen(vm: EditorViewModel, nav: Nav) {
    var layout by remember { mutableStateOf(Layouts.all[2]) }
    var aspect by remember { mutableIntStateOf(1) }      // 1:1 por defecto
    var name by remember { mutableStateOf("") }
    val defName = stringResource(R.string.default_name)
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.new_project)) }, navigationIcon = { BackButton { nav.pop() } }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
          Column(Modifier.weight(1f).hintedScroll().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.project_name)) }, placeholder = { Text(defName) })
            Text(stringResource(R.string.aspect), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                // 1:1 primero (los índices guardados no cambian, solo el orden en pantalla).
                listOf(1, 0, 2, 3, 4).forEach { i -> FilterChip(aspect == i, { aspect = i }, { Text(Aspects.labels[i]) }) }
            }
            Text(stringResource(R.string.layout), style = MaterialTheme.typography.titleSmall)
            LayoutGrid(layout, Aspects.ratio(aspect)) { layout = it }
            if (layout.experimental) {
                Text(stringResource(R.string.experimental_warn), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
          }
            Button(
                onClick = {
                    val p = VidGridApp.store.create(name.ifBlank { defName }, aspect, layout)
                    vm.open(p.id)
                    nav.replace(Screen.Editor)
                },
                Modifier.fillMaxWidth().padding(16.dp),
            ) { Text(stringResource(R.string.create)) }
        }
    }
}

/** Selector de diseño en 3 columnas: cada icono tiene la forma del aspecto elegido, para ver cómo quedará el mosaico. */
@Composable
fun LayoutGrid(selected: LayoutDef, ratio: Float, onPick: (LayoutDef) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Layouts.all.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { l ->
                    val sel = l.id == selected.id
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onPick(l) }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FitBox(ratio, Modifier.fillMaxWidth().height(84.dp)) { mod ->
                            LayoutIcon(l, mod.aspectRatio(ratio), if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        }
                        Text(l.label + if (l.experimental) "*" else "", style = MaterialTheme.typography.labelMedium)
                    }
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}



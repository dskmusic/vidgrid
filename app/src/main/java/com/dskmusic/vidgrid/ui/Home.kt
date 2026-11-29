package com.dskmusic.vidgrid.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dskmusic.vidgrid.Nav
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.Screen
import com.dskmusic.vidgrid.VidGridApp
import com.dskmusic.vidgrid.data.Aspects
import com.dskmusic.vidgrid.data.MediaUtil
import com.dskmusic.vidgrid.data.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(vm: EditorViewModel, nav: Nav) {
    val store = VidGridApp.store
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var trash by remember { mutableStateOf<List<Pair<Project, Int>>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(reloadKey) {
        withContext(Dispatchers.IO) { projects = store.list(); trash = store.listTrash() }
        loaded = true
    }
    var rename by remember { mutableStateOf<Project?>(null) }
    var delete by remember { mutableStateOf<Project?>(null) }
    var manager by remember { mutableStateOf(false) }
    var exitDlg by remember { mutableStateOf(false) }
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    BackHandler { exitDlg = true }

    var demoBusy by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val startDemo = {
        demoBusy = true
        scope.launch {
            val p = withContext(Dispatchers.IO) { com.dskmusic.vidgrid.data.Demo.create(ctx, store) }
            demoBusy = false
            if (p != null) { vm.open(p.id); nav.push(Screen.Editor) }
        }
        Unit
    }
    val actions = ProjectActions(
        onOpen = { p -> manager = false; vm.open(p.id); nav.push(Screen.Editor) },
        onRename = { rename = it },
        onDuplicate = { p -> scope.launch(Dispatchers.IO) { store.duplicate(p.id, p.name + " (2)"); reloadKey++ } },
        onDelete = { delete = it },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Row(verticalAlignment = Alignment.CenterVertically) { AppLogo(34.dp); Box(Modifier.size(10.dp)); AppTitle(26.sp) } },
                actions = {
                    IconButton({ nav.push(Screen.Help) }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, stringResource(R.string.help)) }
                    IconButton({ nav.push(Screen.Settings) }) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
                },
            )
        },
        bottomBar = {
            if (projects.isNotEmpty()) Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.FilledTonalButton({ manager = true }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.view_all) + " (${projects.size})")
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp))
                }
                Button({ nav.push(Screen.New) }, Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("  " + stringResource(R.string.new_project)) }
            }
        },
    ) { pad ->
        if (loaded && projects.isEmpty()) {
            EmptyHome(Modifier.padding(pad), demoBusy, onNew = { nav.push(Screen.New) }, onDemo = startDemo, onHelp = { nav.push(Screen.Help) })
        } else {
            // Solo los 4 más recientes; el resto, en el administrador.
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(700)
                if (gridState.canScrollForward) { gridState.animateScrollBy(120f); gridState.animateScrollBy(-120f) }
            }
            LazyVerticalGrid(
                GridCells.Adaptive(150.dp), Modifier.fillMaxSize().padding(pad), state = gridState,
                contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(R.string.recent_projects), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                items(projects.take(4), key = { it.id }) { p -> ProjectCard(p, actions) }
            }
        }
    }

    if (manager) ProjectManager(
        projects, trash, actions, onClose = { manager = false },
        onRestore = { p -> scope.launch(Dispatchers.IO) { store.restore(p.id); reloadKey++ } },
        onPurge = { p -> scope.launch(Dispatchers.IO) { store.purge(p?.id); reloadKey++ } },
        onTrashMany = { l -> scope.launch(Dispatchers.IO) { l.forEach { store.moveToTrash(it.id) }; reloadKey++ } },
    )

    rename?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton({ store.rename(p.id, name.ifBlank { p.name }); rename = null; reloadKey++ }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton({ rename = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    delete?.let { p ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(stringResource(R.string.delete_confirm, p.name)) },
            confirmButton = { TextButton({ scope.launch(Dispatchers.IO) { store.moveToTrash(p.id); reloadKey++ }; delete = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ delete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (exitDlg) {
        AlertDialog(
            onDismissRequest = { exitDlg = false },
            title = { Text(stringResource(R.string.exit_title)) },
            text = { Text(stringResource(R.string.exit_body)) },
            confirmButton = { TextButton({ exitDlg = false; activity?.finish() }) { Text(stringResource(R.string.exit)) } },
            dismissButton = { TextButton({ exitDlg = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

class ProjectActions(val onOpen: (Project) -> Unit, val onRename: (Project) -> Unit, val onDuplicate: (Project) -> Unit, val onDelete: (Project) -> Unit)

/** Pantalla inicial vacía: mosaico animado, mensaje de bienvenida, botón grande y ventajas de la app. */
@Composable
private fun EmptyHome(modifier: Modifier, busy: Boolean, onNew: () -> Unit, onDemo: () -> Unit, onHelp: () -> Unit) {
    val t = rememberInfiniteTransition(label = "empty")
    val pulse by t.animateFloat(0.92f, 1.04f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "pulse")
    val cols = listOf(
        listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF)), listOf(Color(0xFF7C4DFF), Color(0xFFFF4081)),
        listOf(Color(0xFFFF4081), Color(0xFFFFAB40)), listOf(Color(0xFFFFAB40), Color(0xFF00E5FF)),
    )
    Column(modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Column(Modifier.size(150.dp).scale(pulse), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(2) { r ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(2) { c ->
                        Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(cols[r * 2 + c])))
                    }
                }
            }
        }
        Text(stringResource(R.string.home_empty_title), Modifier.padding(top = 28.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.home_empty_body), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onNew, Modifier.padding(top = 24.dp).fillMaxWidth(0.8f)) { Icon(Icons.Default.Add, null); Text("  " + stringResource(R.string.new_project)) }
        androidx.compose.foundation.layout.FlowRow(
            Modifier.padding(top = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(R.string.feat_sync, R.string.feat_filters).forEach { r ->
                Text(
                    stringResource(r), Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false,
                )
            }
        }
        OutlinedButton(onDemo, Modifier.padding(top = 10.dp).fillMaxWidth(0.8f), enabled = !busy) {
            if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("✨  " + stringResource(R.string.view_demo))
        }
        TextButton(onHelp, Modifier.padding(top = 4.dp)) { Text(stringResource(R.string.how_it_works)) }
        Box(Modifier.weight(1f, fill = false).padding(top = 24.dp)) { AttributionFooter() }
    }
}

/** "Made with ❤️ by DSK" con el enlace a la web, al pie de la pantalla principal. */
@Composable
fun AttributionFooter(modifier: Modifier = Modifier) {
    val link = MaterialTheme.colorScheme.primary
    val made = stringResource(R.string.made_with)
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(made); append(" ")
            withLink(androidx.compose.ui.text.LinkAnnotation.Url("https://www.dskmusic.com/dsk_dev_redirect.php", androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = link, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)))) { append("DSK") }
        },
        modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(p: Project, a: ProjectActions, selecting: Boolean = false, isSel: Boolean = false, onToggle: (() -> Unit)? = null) {
    val thumb by produceState<ImageBitmap?>(null, p.modified) {
        value = withContext(Dispatchers.IO) {
            // La miniatura siempre existe y está al día: si falta o es anterior al último guardado (p. ej. se cerró la app dentro del editor), se regenera.
            val f = VidGridApp.store.thumb(p.id)
            if (!f.exists() || f.lastModified() < p.modified - 1000) {
                try { MediaUtil.makeThumb(p.select(0), VidGridApp.store.mediaDir(p.id), f) } catch (_: Exception) {}
            }
            BitmapFactory.decodeFile(f.path)?.asImageBitmap()
        }
    }
    var menu by remember { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth().then(if (isSel) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
            .combinedClickable(onLongClick = onToggle, onClick = { if (selecting) onToggle?.invoke() else a.onOpen(p) }),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xFF15151B)), contentAlignment = Alignment.Center) {
            thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            if (onToggle != null && selecting) Icon(
                if (isSel) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                Modifier.align(Alignment.TopStart).padding(6.dp), tint = if (isSel) MaterialTheme.colorScheme.primary else Color.White,
            )
        }
        Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${Aspects.labels[p.aspect]} · ${fmtTime(p.totalMs)} · " + DateFormat.getDateInstance(DateFormat.SHORT).format(Date(p.modified)),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, null) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.rename)) }, { menu = false; a.onRename(p) })
                    DropdownMenuItem({ Text(stringResource(R.string.duplicate)) }, { menu = false; a.onDuplicate(p) })
                    DropdownMenuItem({ Text(stringResource(R.string.delete)) }, { menu = false; a.onDelete(p) })
                }
            }
        }
    }
}

/** Administrador de proyectos: todos los proyectos con búsqueda y orden, y la papelera (restaurar o borrar del todo). */
@Composable
private fun ProjectManager(
    projects: List<Project>, trash: List<Pair<Project, Int>>, a: ProjectActions,
    onClose: () -> Unit, onRestore: (Project) -> Unit, onPurge: (Project?) -> Unit, onTrashMany: (List<Project>) -> Unit,
) {
    var selected by remember { mutableStateOf(setOf<String>()) }
    var trashAsk by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableIntStateOf(0) }
    var trashView by remember { mutableStateOf(false) }
    var purgeAsk by remember { mutableStateOf<Project?>(null) }
    var emptyAsk by remember { mutableStateOf(false) }
    val shown = projects.filter { it.name.contains(query, ignoreCase = true) }.let { l ->
        when (sort) { 1 -> l.sortedBy { it.name.lowercase() }; 2 -> l.sortedByDescending { it.totalMs }; else -> l.sortedByDescending { it.modified } }
    }
    Dialog({ if (trashView) trashView = false else onClose() }, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.systemBarsPadding()) {
                if (selected.isNotEmpty() && !trashView) Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ selected = emptySet() }) { Icon(Icons.Default.Close, null) }
                    Text("${selected.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton({ selected = projects.map { it.id }.toSet() }) { Icon(Icons.Default.SelectAll, null) }
                    IconButton({ trashAsk = true }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    BackButton { if (trashView) trashView = false else onClose() }
                    Text(stringResource(if (trashView) R.string.trash else R.string.projects_manager), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if (trashView && trash.isNotEmpty()) TextButton({ emptyAsk = true }) { Text(stringResource(R.string.trash_empty)) }
                    IconButton({ trashView = !trashView }) {
                        Icon(Icons.Default.Delete, stringResource(R.string.trash), tint = if (trashView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (trashView) {
                    Text(stringResource(R.string.trash_note, 30), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (trash.isEmpty()) Text(stringResource(R.string.trash_none), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(trash, key = { it.first.id }) { (p, days) ->
                            val thumb by produceState<ImageBitmap?>(null, p.id) {
                                value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(VidGridApp.store.trashThumb(p.id).path)?.asImageBitmap() }
                            }
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(64.dp).background(Color(0xFF15151B))) { thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
                                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                    Text(stringResource(R.string.trash_days_left, days), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton({ onRestore(p) }) { Text(stringResource(R.string.restore)) }
                                IconButton({ purgeAsk = p }) { Icon(Icons.Default.Delete, stringResource(R.string.delete_forever)) }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true,
                        placeholder = { Text(stringResource(R.string.search_projects)) }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    )
                    Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(R.string.sort_date, R.string.sort_name, R.string.sort_duration).forEachIndexed { i, r -> FilterChip(sort == i, { sort = i }, { Text(stringResource(r)) }) }
                    }
                    Text(stringResource(R.string.projects_count, shown.size), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyVerticalGrid(
                        GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(shown, key = { it.id }) { p ->
                            val toggle = { selected = if (p.id in selected) selected - p.id else selected + p.id }
                            ProjectCard(p, a, selected.isNotEmpty(), p.id in selected, toggle)
                        }
                    }
                }
            }
        }
    }
    if (trashAsk) AlertDialog(
        onDismissRequest = { trashAsk = false },
        title = { Text(stringResource(R.string.delete)) },
        text = { Text(stringResource(R.string.delete_selected_confirm, selected.size)) },
        confirmButton = { TextButton({ onTrashMany(projects.filter { it.id in selected }); selected = emptySet(); trashAsk = false }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton({ trashAsk = false }) { Text(stringResource(R.string.cancel)) } },
    )
    purgeAsk?.let { p ->
        AlertDialog(
            onDismissRequest = { purgeAsk = null },
            title = { Text(stringResource(R.string.delete_forever)) },
            text = { Text(stringResource(R.string.delete_forever_confirm, p.name)) },
            confirmButton = { TextButton({ purgeAsk = null; onPurge(p) }) { Text(stringResource(R.string.delete_forever)) } },
            dismissButton = { TextButton({ purgeAsk = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (emptyAsk) {
        AlertDialog(
            onDismissRequest = { emptyAsk = false },
            title = { Text(stringResource(R.string.trash_empty)) },
            text = { Text(stringResource(R.string.trash_empty_confirm)) },
            confirmButton = { TextButton({ emptyAsk = false; onPurge(null) }) { Text(stringResource(R.string.trash_empty)) } },
            dismissButton = { TextButton({ emptyAsk = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}










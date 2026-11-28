package com.dskmusic.vidgrid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dskmusic.vidgrid.ui.CellEditScreen
import com.dskmusic.vidgrid.ui.EditorScreen
import com.dskmusic.vidgrid.ui.EditorViewModel
import com.dskmusic.vidgrid.ui.ExportScreen
import com.dskmusic.vidgrid.ui.HelpScreen
import com.dskmusic.vidgrid.ui.HomeScreen
import com.dskmusic.vidgrid.ui.NewProjectScreen
import com.dskmusic.vidgrid.ui.RecordScreen
import com.dskmusic.vidgrid.ui.SettingsScreen
import com.dskmusic.vidgrid.ui.TutorialScreen
import com.dskmusic.vidgrid.ui.VidGridTheme

sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data object Tutorial : Screen
    data object Help : Screen
    data object New : Screen
    data object Editor : Screen
    data class CellEdit(val index: Int) : Screen
    data class Record(val index: Int, val front: Boolean) : Screen
    data object Export : Screen
}

class Nav(initial: Screen) {
    val stack = mutableStateListOf(initial)
    val current get() = stack.last()
    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
    fun home() { while (stack.size > 1) stack.removeAt(stack.lastIndex) }
}

class MainActivity : ComponentActivity() {
    /** Aplica el idioma elegido en Ajustes (automático = el del sistema). */
    override fun attachBaseContext(base: android.content.Context) {
        val lang = base.getSharedPreferences("vidgrid", MODE_PRIVATE).getInt("lang", 0)
        if (lang == 0) {
            java.util.Locale.setDefault(android.content.res.Resources.getSystem().configuration.locales[0])
            super.attachBaseContext(base)
            return
        }
        val loc = java.util.Locale(if (lang == 1) "es" else "en")
        java.util.Locale.setDefault(loc)
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { VidGridTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Root() } } }
    }
}

@Composable
private fun Root() {
    val vm: EditorViewModel = viewModel()
    val nav = remember { Nav(if (VidGridApp.prefs.tutorialDone) Screen.Home else Screen.Tutorial) }
    val leaveEditor = { vm.close { nav.home() } }
    // Salir del editor con cambios pide confirmación.
    var leaveDlg by remember { mutableStateOf(false) }
    val requestLeave = { if (vm.dirty) leaveDlg = true else leaveEditor() }
    if (leaveDlg) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { leaveDlg = false },
            title = { androidx.compose.material3.Text(stringResource(R.string.leave_title)) },
            text = { androidx.compose.material3.Text(stringResource(R.string.leave_body)) },
            confirmButton = { androidx.compose.material3.TextButton({ leaveDlg = false; leaveEditor() }) { androidx.compose.material3.Text(stringResource(R.string.save)) } },
            dismissButton = {
                Row {
                    androidx.compose.material3.TextButton({ leaveDlg = false; vm.close(discard = true) { nav.home() } }, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)) { androidx.compose.material3.Text(stringResource(R.string.dont_save)) }
                    androidx.compose.material3.TextButton({ leaveDlg = false }) { androidx.compose.material3.Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
    BackHandler(nav.stack.size > 1) {
        when (nav.current) {
            Screen.Editor -> requestLeave()
            Screen.Tutorial -> { VidGridApp.prefs.tutorialDone = true; if (nav.stack.size > 1) nav.pop() }
            else -> nav.pop()
        }
    }
    Box(Modifier.fillMaxSize()) {
        when (val s = nav.current) {
            Screen.Home -> HomeScreen(vm, nav)
            Screen.Settings -> SettingsScreen(nav)
            Screen.Help -> HelpScreen(vm, nav)
            Screen.Tutorial -> TutorialScreen(onDone = {
                VidGridApp.prefs.tutorialDone = true
                if (nav.stack.size > 1) nav.pop() else nav.replace(Screen.Home)
            })
            Screen.New -> NewProjectScreen(vm, nav)
            Screen.Editor -> EditorScreen(vm, nav, onExit = requestLeave)
            is Screen.CellEdit -> CellEditScreen(vm, s.index, onBack = { nav.pop() })
            is Screen.Record -> RecordScreen(vm, s.index, s.front, onBack = { nav.pop() })
            Screen.Export -> ExportScreen(vm, onBack = { nav.pop() })
        }
    }
}








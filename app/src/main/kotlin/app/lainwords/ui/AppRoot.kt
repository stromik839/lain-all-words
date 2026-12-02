package app.lainwords.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.lainwords.LainApp
import app.lainwords.core.ClaudeFocus

/** The screens of the app. */
sealed interface Screen {
    data object Setup : Screen
    data object Episodes : Screen
    data class Review(val number: Int, val textPath: String, val focus: ClaudeFocus? = null) : Screen
    data object Settings : Screen
    data object Cast : Screen
}

/** A plain stack of screens: the back button goes one screen back. */
class Navigator(start: Screen) {
    var stack by mutableStateOf(listOf(start))
        private set
    val current: Screen get() = stack.last()

    fun open(s: Screen) {
        stack = stack + s
    }

    fun back() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    fun reset(s: Screen) {
        stack = listOf(s)
    }
}

@Composable
fun AppRoot() {
    val app = LainApp.instance
    val settings by app.settings.state.collectAsState()
    val nav = remember { Navigator(if (settings.setupDone) Screen.Episodes else Screen.Setup) }
    BackHandler(enabled = nav.stack.size > 1) { nav.back() }
    when (val s = nav.current) {
        Screen.Setup -> SetupScreen(
            firstRun = !settings.setupDone,
            onDone = {
                app.settings.update { it.copy(setupDone = true) }
                if (nav.stack.size > 1) nav.back() else nav.reset(Screen.Episodes)
            },
            onBack = if (nav.stack.size > 1) ({ nav.back() }) else null,
        )
        Screen.Episodes -> EpisodesScreen(nav)
        is Screen.Review -> ReviewScreen(s.number, s.textPath, s.focus, onBack = { nav.back() })
        Screen.Settings -> SettingsScreen(nav)
        Screen.Cast -> CastScreen(onBack = { nav.back() })
    }
}

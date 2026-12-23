package de.einfach.start

import android.content.Intent
import android.os.Bundle
import android.view.WindowInsets as SystemInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

sealed interface Screen {
    data object Home : Screen
    data class Message(val notice: Notice) : Screen
    data object People : Screen
    data class OnePerson(val person: Person) : Screen
    data object Weather : Screen
    data object Photos : Screen
    data object Tv : Screen
    data class OnePhoto(val index: Int) : Screen
    data object AllApps : Screen
    data class Missing(val id: String) : Screen
    data object Settings : Screen
}

object Nav {
    private val stack = mutableStateListOf<Screen>(Screen.Home)
    val current get() = stack.last()
    val atHome get() = stack.size == 1

    fun go(s: Screen) { stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun home() { while (stack.size > 1) stack.removeAt(stack.lastIndex) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        setContent {
            LaunchedEffect(BarService.instance) { hideSystemBar() }
            MaterialTheme(lightColorScheme(primary = Blue, onSurface = Ink)) { StartApp() }
        }
    }

    override fun onResume() {
        super.onResume()
        front(true)
    }

    // Pause comes at once; stop can lag behind by seconds and used to leave apps without a Start button.
    override fun onPause() {
        super.onPause()
        front(false)
    }

    private fun hideSystemBar() {
        if (BarService.instance != null) window.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(SystemInsets.Type.navigationBars())
        }
    }

    private fun front(now: Boolean) {
        HomeButton.launcherVisible = now
        BarService.instance?.update() ?: HomeButton.refresh(this)
    }

    override fun onStart() {
        super.onStart()
        // Our own big bar is on this screen, so Android's would only be a second, confusing one.
        hideSystemBar()
        Device.onVisible()
        Sound.stopVideos()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Nav.home()
    }
}

@Composable
private fun StartApp() {
    // Our text is already large; a huge system font on top would push buttons off the screen.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceIn(1f, 1.15f))) {
        BackHandler { Nav.back() }
        val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        Column(Modifier.fillMaxSize().backdrop().safeDrawingPadding()) {
            Box(Modifier.weight(1f).padding(horizontal = 20.dp, vertical = 12.dp)) {
                val screen = Nav.current
                key(screen::class) {
                    when (screen) {
                        Screen.Home -> HomeScreen()
                        is Screen.Message -> MessageScreen(screen.notice)
                        Screen.People -> PeopleScreen()
                        is Screen.OnePerson -> PersonScreen(screen.person)
                        Screen.Weather -> WeatherScreen()
                        Screen.Photos -> PhotosScreen()
                        Screen.Tv -> TvScreen()
                        is Screen.OnePhoto -> PhotoScreen(screen.index)
                        Screen.AllApps -> AllAppsScreen()
                        is Screen.Missing -> MissingScreen(screen.id)
                        Screen.Settings -> SettingsScreen()
                    }
                }
            }
            if (!typing) BottomBar()
        }
    }
}

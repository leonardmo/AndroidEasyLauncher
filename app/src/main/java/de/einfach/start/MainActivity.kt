package de.einfach.start

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowInsets as SystemInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.areNavigationBarsVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

sealed interface Screen {
    data object Home : Screen
    data object Messages : Screen
    /** Everybody to call, or with [write] everybody to write to over WhatsApp. */
    data class People(val tab: CallTab? = null, val letter: Char? = null, val text: String = "", val write: Boolean = false) : Screen
    data object Dial : Screen
    data object Radio : Screen
    data object Listen : Screen
    data object AlarmList : Screen
    data object Timer : Screen
    data class TimerAsk(val minutes: Int) : Screen
    data class AlarmNew(val alarm: Alarm) : Screen
    data class OnePerson(val person: Person) : Screen
    data object Weather : Screen
    /** [album] is null for the first page. Remembers which entry stands first, so that "Zurück" from a photo leads to the same place. */
    class Photos(val album: Album? = null) : Screen { val at = mutableIntStateOf(0) }
    data object Tv : Screen
    data class Live(val channel: Int) : Screen
    /** Remembers day and time, so that "Zurück" from a film leads to the same place. */
    class Programme : Screen {
        var at by mutableStateOf(Guide.now())
        /** Only on the phone, which shows one at a time. */
        var channel by mutableIntStateOf(0)
    }
    data class Recording(val broadcast: Broadcast, val channel: Channel) : Screen
    data class Films(val show: Show) : Screen
    data class OneFilm(val film: Film) : Screen
    data class Assistant(val where: Where, val said: String = "") : Screen { val talk = Conversation(where) }
    data class Write(val person: Person, val text: String, val failed: Boolean = false) : Screen
    data class Which(val people: List<Person>, val text: String?) : Screen
    data class AlarmAsk(val alarm: Alarm) : Screen
    data class Search(val where: Where, val text: String = "") : Screen
    data class Internet(val text: String = "") : Screen
    data class Web(val url: String) : Screen
    class OnePhoto(val album: Album, first: Int, val from: Photos) : Screen { var index by mutableIntStateOf(first) }
    data object AllApps : Screen
    data class Missing(val id: String) : Screen
    data object Settings : Screen
}

object Nav {
    private val stack = mutableStateListOf<Screen>(Screen.Home)
    val current get() = stack.last()
    val atHome get() = stack.size == 1

    /** Television and films fill the whole screen and bring their own bar. */
    val full get() = current is Screen.Live || current is Screen.OneFilm

    /** A photo as well, but it is not always wide, so the device may be held as she likes. */
    val dark get() = full || current is Screen.OnePhoto

    /** A website needs all the room as well, but keeps clock and battery. */
    val ownBar get() = dark || current is Screen.Web

    /** When the page changed last, see [PanelButton]. */
    var changed = 0L; private set

    /** A finger sometimes taps twice; the page opens once. */
    fun go(s: Screen) { if (s != current) { Aloud.stop(); stack.add(s); changed = SystemClock.uptimeMillis() } }
    /** A page with pages of its own goes back through these first; false when it is at its first one. */
    var inside: (() -> Boolean)? = null

    fun back() { if (inside?.invoke() != true && stack.size > 1) { Aloud.stop(); stack.removeAt(stack.lastIndex); changed = SystemClock.uptimeMillis() } }
    /** Same page with changed content, so "Zurück" does not undo every single tap. */
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
    /** The page stayed but shows other buttons: a second tap of the same finger must not press these either. */
    fun settle() { changed = SystemClock.uptimeMillis() }
    fun home() { Aloud.stop(); while (stack.size > 1) stack.removeAt(stack.lastIndex) }
}

class MainActivity : ComponentActivity() {
    companion object { private var only: MainActivity? = null }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.ready(this)
        // Never two of them, see goHome(). The one opened last stays.
        only?.takeIf { it !== this && it.taskId != taskId }?.finishAndRemoveTask()
        only = this
        lightEdges()
        window.isNavigationBarContrastEnforced = false
        if (Safe.on) {
            setContent { Look { SafePage() } }
            // Our bar is not there, so Android's has to be seen.
            return WindowCompat.getInsetsController(window, window.decorView).run {
                isAppearanceLightNavigationBars = true
                isAppearanceLightStatusBars = true
                show(SystemInsets.Type.systemBars())
            }
        }
        setContent {
            LaunchedEffect(BarService.instance) { hideSystemBar() }
            LaunchedEffect(Config.now.landline, Config.now.telephone) { Landline.apply() }
            LaunchedEffect(Nav.dark, Nav.full) { fillScreen(Nav.dark, wide = Nav.full) }
            LaunchedEffect(Unit) {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        Config.reload()
                        delay(1000)
                    }
                }
            }
            Look { StartApp() }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent) = Typing.typed(event) || super.dispatchKeyEvent(event)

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

    /** Films are wide, so the phone turns its picture too, even if turning is switched off. */
    private fun fillScreen(on: Boolean, wide: Boolean) {
        requestedOrientation = if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        window.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (on) hide(SystemInsets.Type.systemBars()) else show(SystemInsets.Type.systemBars())
        }
        if (!on) hideSystemBar()
    }

    private fun front(now: Boolean) {
        if (Safe.on) return
        HomeButton.launcherVisible = now
        BarService.instance?.update() ?: HomeButton.refresh(this)
    }

    override fun onStart() {
        super.onStart()
        if (Safe.on) return
        // Our own big bar is on this screen, so Android's would only be a second, confusing one.
        hideSystemBar()
        Device.onVisible()
        Sound.stopVideos()
    }

    override fun onStop() {
        super.onStop()
        Aloud.stop()
    }

    override fun onDestroy() {
        if (only === this) only = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Nav.home()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StartApp() {
    // Our text is already large; a huge system font on top would push buttons off the screen.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceIn(1f, if (narrow()) 1f else 1.15f) * Config.now.textScale)) {
        BackHandler { Nav.back() }
        // Typing on an attached keyboard brings Android's bar back too, without one on the screen.
        val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0 ||
            Keyboard.connected && BarService.instance != null && WindowInsets.areNavigationBarsVisible
        LaunchedEffect(typing) { BarService.typing = typing }
        Column(Modifier.fillMaxSize().then(if (Nav.dark) Modifier.background(Color.Black) else Modifier.backdrop()).safeDrawingPadding()) {
            Box(Modifier.weight(1f).padding(horizontal = if (Nav.current is Screen.Web) 0.dp else if (Nav.dark) 4.dp else if (narrow()) 12.dp else 20.dp, vertical = if (Nav.current is Screen.Web) 0.dp else if (Nav.dark) 4.dp else if (narrow()) 8.dp else 12.dp)) {
                val screen = Nav.current
                key(screen::class) {
                    when (screen) {
                        Screen.Home -> HomeScreen()
                        Screen.Messages -> MessagesScreen()
                        is Screen.People -> CallMenu(screen)
                        Screen.Dial -> DialScreen()
                        Screen.Radio -> RadioScreen()
                        Screen.Listen -> ListenScreen()
                        Screen.AlarmList -> AlarmListScreen()
                        Screen.Timer -> TimerScreen()
                        is Screen.TimerAsk -> TimerAskScreen(screen.minutes)
                        is Screen.AlarmNew -> AlarmNewScreen(screen.alarm)
                        is Screen.OnePerson -> PersonScreen(screen.person)
                        Screen.Weather -> WeatherScreen()
                        is Screen.Photos -> PhotosScreen(screen)
                        Screen.Tv -> TvScreen()
                        is Screen.Live -> LiveScreen(screen.channel)
                        is Screen.Programme -> ProgrammeScreen(screen)
                        is Screen.Recording -> RecordingScreen(screen.broadcast, screen.channel)
                        is Screen.Films -> FilmsScreen(screen.show)
                        is Screen.OneFilm -> FilmScreen(screen.film)
                        is Screen.Assistant -> AssistantScreen(screen.where, screen.said, screen.talk)
                        is Screen.Write -> WriteScreen(screen.person, screen.text, screen.failed)
                        is Screen.Which -> WhichScreen(screen.people, screen.text)
                        is Screen.AlarmAsk -> AlarmAskScreen(screen.alarm)
                        is Screen.Search -> SearchScreen(screen.where, screen.text)
                        is Screen.Internet -> InternetScreen(screen.text)
                        is Screen.Web -> WebScreen(screen.url)
                        is Screen.OnePhoto -> PhotoScreen(screen)
                        Screen.AllApps -> AllAppsScreen()
                        is Screen.Missing -> MissingScreen(screen.id)
                        Screen.Settings -> SettingsScreen()
                    }
                }
                if (!Nav.dark) VolumeLevel(Modifier.align(Alignment.TopCenter).widthIn(max = 560.dp).fillMaxWidth())
            }
            if (!typing && !Nav.ownBar) BottomBar()
        }
    }
}

package de.einfach.start

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun has(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

/** For the helper, not for the user: denser on purpose. */
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    var asked by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked++ }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { asked++ }

    ScrollArea {
        Title("Einstellungen für Helfer", align = TextAlign.Start)

        Section("1. Freigaben")
        remember(Device.visits, asked) {
            listOf(
                Triple("Als Startbildschirm festlegen", context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)) {
                    role.launch(context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME))
                },
                Triple("Bluetooth, Kontakte, Telefon und Fotos", permissions.all { has(context, it) }) { ask.launch(permissions) },
                Triple("Nachrichten anzeigen (Benachrichtigungszugriff)", Notices.allowed(context)) {
                    Apps.start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    Unit
                },
                Triple("Feste Knopfleiste in allen Apps (Bedienungshilfe)", BarService.instance != null) {
                    Apps.start(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    Unit
                },
                Triple("Start-Knopf über anderen Apps", Settings.canDrawOverlays(context)) {
                    Apps.start(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    Unit
                },
                Triple("WhatsApp darf Kontakte lesen (Anrufe ohne Umweg über den Chat)",
                    context.packageManager.checkPermission(Manifest.permission.READ_CONTACTS, Tiles.WHATSAPP) == PackageManager.PERMISSION_GRANTED) {
                    Apps.start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${Tiles.WHATSAPP}")))
                    Unit
                },
                Triple("Einfach Tastatur: große Wörter und „Sprechen“ in jeder App", typingChosen(context)) {
                    val all = context.getSystemService(InputMethodManager::class.java)
                    // Has to be allowed once; after that it can be chosen.
                    if (all.enabledInputMethodList.any { it.packageName == context.packageName }) all.showInputMethodPicker()
                    else Apps.start(context, Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    Unit
                },
                Triple("Hotspot schalten (Systemeinstellungen ändern)", Hotspot.allowed(context)) {
                    Apps.start(context, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
                    Unit
                },
            )
        }.forEach { (label, ok, action) ->
            Line(if (ok) "✓  $label" else "✗  $label") { if (!ok) TextButton(action) { Small("Erlauben") } }
        }

        Section("2. Ort für das Wetter: ${Config.now.place?.name ?: "fehlt"}")
        PlaceSearch()

        val tiles = Config.now.tiles
        Section("3. Kacheln auf der Startseite (${tiles.size})")
        val apps = remember(Device.visits) { Apps.all(context) }
        tiles.forEachIndexed { i, t ->
            Line("${i + 1}. ${t.label ?: Apps.label(context, t.id)}") {
                TextButton({ Config.saveTiles(tiles.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Small("Nach vorn") }
                TextButton({ Config.saveTiles(tiles.map { if (it.id == t.id) it.copy(wide = !it.wide) else it }) }) { Small(if (t.wide) "Schmal" else "Breit") }
                TextButton({ Config.saveTiles(tiles - t) }, enabled = t.id != Tiles.ALL) { Small("Entfernen") }
            }
        }
        var adding by remember { mutableStateOf(false) }
        TextButton({ adding = !adding }) { Small(if (adding) "Liste schließen" else "Kachel hinzufügen …") }
        if (adding) {
            (Tiles.builtIn + apps.map { it.pkg }).filter { id -> tiles.none { it.id == id } }.forEach { id ->
                Line(Apps.label(context, id)) {
                    TextButton({ Config.saveTiles(tiles.dropLast(1) + TileSpec(id) + tiles.last()) }) { Small("Hinzufügen") }
                }
            }
        }

        Section("4. Nachrichten anzeigen von")
        val senders = (Config.seen + Tiles.WHATSAPP).filter { !Phone.handles(context, it) }.sortedBy { Apps.label(context, it).lowercase() }
        senders.forEach { pkg ->
            Line(Apps.label(context, pkg)) { Switch(pkg in Config.now.messageApps, { Config.setMessages(pkg, it) }) }
        }
        Small("Weitere Apps erscheinen hier, sobald sie zum ersten Mal eine Nachricht geschickt haben.")

        Section("5. Internet, Fernsehen und Fotos")
        Line("Werbung auf Internetseiten blockieren") { Switch(Config.now.adBlocker, Config::saveAdBlocker) }
        Small("Verlangt eine Seite, dass der Werbeblocker ausgeschaltet wird, geht das hier; er ist dann für alle Seiten aus.")
        Favourites()
        Channels()
        PhotoFolders()

        Section("6. Hörgerät und Knopfleiste")
        if ("hearing" in Config.now.bar) {
            Small("Hörgerät trennen, wenn der Bildschirm so lange aus ist:")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(0 to "Nie", 30 to "30 Minuten", 60 to "1 Stunde", 120 to "2 Stunden", 240 to "4 Stunden").forEach { (minutes, word) ->
                    TextButton({ Config.saveHearingAidOff(minutes) }) { Small(if (Config.now.hearingAidOffMinutes == minutes) "✓  $word" else word) }
                }
            }
            Small("Beide zugleich, Hörgerät und Lautsprecher: „Lautsprecher“ ${HOLD / 1000} Sekunden halten, während das Hörgerät verbunden ist.")
        }
        Line("Knopfleiste in anderen Apps anzeigen") { Switch(Config.now.barInApps, Config::saveBarInApps) }
        Line("Start-Knopf am linken statt am rechten Rand") { Switch(Config.now.startButtonLeft, Config::saveStartButtonLeft) }

        Section("7. Wecker und Anruf üben")
        Small("So laut klingeln Wecker und Timer, immer gleich. „Sehr laut“ ist für Menschen, die das Hörgerät ablegen; dabei vibriert und blinkt das Gerät auch.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(100 to "Sehr laut", 80 to "Laut", 60 to "Mittel", 40 to "Leise").forEach { (percent, word) ->
                TextButton({ Config.saveAlarmVolume(percent) }) { Small(if (Config.now.alarmVolume == percent) "✓  $word" else word) }
            }
            TextButton({ AlarmService.test(context, Alarm(0)) }) { Small("Probe") }
        }
        Small("Zeigt den Anruf-Bildschirm, ohne dass jemand angerufen wird. Bei 10 Sekunden bleibt Zeit, den Bildschirm auszuschalten.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton({ Calls.practice(context, 0) }) { Small("Probeanruf jetzt") }
            TextButton({ Calls.practice(context, 10) }) { Small("Probeanruf in 10 Sekunden") }
        }

        Section("8. Fernhilfe mit TeamViewer")
        Small(
            when {
                !RemoteHelp.installed(context) -> "TeamViewer Host ist nicht installiert."
                RemoteHelp.ready -> "✓  TeamViewer Host läuft und wird aktiv gehalten."
                else -> "✗  TeamViewer Host wartet nicht auf Verbindungen. Die App versucht jede Minute, es neu zu starten."
            },
        )
        TextButton({ if (!Apps.launch(context, RemoteHelp.HOST)) Nav.go(Screen.Missing(RemoteHelp.HOST)) }) { Small("TeamViewer Host öffnen") }

        Section("9. Sprechen")
        AssistantKey()

        val shift = if (Config.now.landline && !Phone.cellular(context)) 1 else 0
        if (shift == 1) {
            Section("10. Festnetz")
            LandlineLogin { ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) }
        }

        Section("${10 + shift}. Videoanrufe")
        VideoAccess { ask.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }

        Section("${11 + shift}. Android")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton({ Apps.start(context, Intent(Settings.ACTION_SETTINGS)) }) { Small("Android-Einstellungen") }
            TextButton({ Apps.start(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }) { Small("Hörgerät koppeln (Bluetooth)") }
            TextButton({ Hotspot.openSettings() }) { Small("Hotspot: Name und Passwort") }
            TextButton({ Apps.start(context, Intent(Settings.ACTION_HOME_SETTINGS)) }) { Small("Startbildschirm wechseln") }
        }

        Section("${12 + shift}. Wenn etwas nicht geht")
        Helper()

        Section("${13 + shift}. Konfigurationsdatei")
        Small(Config.error?.let { "✗  Die Datei hat einen Fehler, es gilt noch der letzte Stand: $it" } ?: "✓  Die Datei ist in Ordnung.")
        Small("Alles hier lässt sich auch vom Computer aus ändern: scripts/config.sh, erklärt in docs/config.md.")
        var sure by remember { mutableStateOf(false) }
        TextButton({ if (sure) Config.reset(); sure = !sure }) {
            Small(if (sure) "Wirklich alles auf den Grundzustand setzen?" else "Auf den Grundzustand zurücksetzen …")
        }

        Section("${14 + shift}. Neue Version")
        NewVersion()
    }
}

/** A new version from GitHub, without a cable: see [Update]. */
@Composable
private fun NewVersion() {
    val context = LocalContext.current
    val allowed = remember(Device.visits) { Update.allowed(context) }
    Small("Installiert ist Version ${remember { Update.version(context) }}.")
    if (!allowed) {
        Small("✗  Die App darf noch keine Apps installieren.")
        TextButton({
            Apps.start(context, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        }) { Small("Erlauben") }
    }
    Update.state?.let { Small(it) }
    if (Update.busy) Circle(28.dp)
    else FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton({ Update.check(context) }) { Small("Nach neuer Version suchen") }
        Update.found?.let { TextButton({ Update.install(context) }) { Small("Version ${it.code} installieren") } }
    }
}

fun typingChosen(c: Context) =
    Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty().startsWith(c.packageName + "/")

private val permissions = arrayOf(
    Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.READ_CONTACTS,
    Manifest.permission.READ_EXTERNAL_STORAGE,
) + Phone.permissions

/** Who gets the button "Problem", and what the app has written down about itself. */
@Composable
private fun Helper() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    var lines by remember { mutableStateOf<List<String>?>(null) }
    Small("Knopf „Problem“ in der Leiste: schickt nach einer Frage ein Bild vom Bildschirm und die letzten Zeilen des Protokolls über WhatsApp, an eine Person oder eine Gruppe.")
    Line("Geht an: ${Config.now.helper ?: "niemanden, der Knopf ist aus"}") {
        TextButton({ choosing = !choosing }) { Small(if (choosing) "Liste schließen" else "Auswählen …") }
        TextButton({ Config.saveHelper(null) }, enabled = Config.now.helper != null) { Small("Aus") }
    }
    if (choosing) {
        // Groups and others without a contact first: there are only a few of them.
        val people by produceState<List<Person>?>(null) { value = withContext(Dispatchers.IO) { People.everybody(context).filter(People::hasWhatsApp).sortedBy { it.id >= 0 && it.chatId?.endsWith("@g.us") != true } } }
        Small("Eine Gruppe fehlt? Dieses Gerät in WhatsApp in die Gruppe aufnehmen und etwas hineinschreiben. WhatsApp nennt nur die letzten Chats.")
        if (people == null) Circle(28.dp)
        people?.forEach { p -> Line(p.name) { TextButton({ Config.saveHelper(p.name); Report.remember(context, listOf(p).filter { it.chatId != null }, p.name); choosing = false }) { Small("Auswählen") } } }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton({ if (lines != null) lines = null else scope.launch { lines = withContext(Dispatchers.IO) { Diary.last(60) } } }) { Small(if (lines == null) "Protokoll ansehen" else "Protokoll schließen") }
        TextButton({ scope.launch { Report.shareDiary(context) } }) { Small("Protokoll senden …") }
    }
    lines?.asReversed()?.forEach { Text(it, fontSize = 15.sp) }
}

/** Her websites on the page "Internet". The star on a website changes the same list. */
@Composable
private fun Favourites() {
    val sites = Config.now.websites
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Website?>(null) }
    val url = Internet.website(address)
    fun done() { name = ""; address = ""; editing = null }
    Small("Kacheln auf der Seite „Internet“ (${sites.size}). Sechs passen auf eine Seite. „Favorit“ auf einer Internetseite ändert dieselbe Liste.")
    sites.forEachIndexed { i, s ->
        Line("${i + 1}. ${s.name}" + if (narrow()) "" else "  (${Internet.host(s.url)})") {
            TextButton({ Config.saveWebsites(sites.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Small("Nach vorn") }
            TextButton({ editing = s; name = s.name; address = s.url }) { Small("Ändern") }
            TextButton({ Config.saveWebsites(sites - s); if (editing == s) done() }) { Small("Entfernen") }
        }
    }
    val nameField = @Composable { m: Modifier -> OutlinedTextField(name, { name = it }, m, singleLine = true, label = { Text("Name") }) }
    val addressField = @Composable { m: Modifier -> OutlinedTextField(address, { address = it }, m, singleLine = true, label = { Text("Adresse, z. B. wetter.de") }) }
    val save = @Composable {
        TextButton({
            val new = Website(name.trim().ifEmpty { Internet.host(url!!) }, url!!)
            Config.saveWebsites(if (editing in sites) sites.map { if (it == editing) new else it } else sites.filter { !Internet.same(it.url, new.url) } + new)
            done()
        }, enabled = url != null) { Small(if (editing == null) "Hinzufügen" else "Speichern") }
    }
    if (narrow()) {
        nameField(Modifier.fillMaxWidth())
        addressField(Modifier.fillMaxWidth())
        save()
    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        nameField(Modifier.weight(1f))
        addressField(Modifier.weight(1.5f))
        save()
    }
    if (address.isNotBlank() && url == null) Small("Das ist keine Internetadresse.")
}

/** The channels of the programme on the page "Fernsehen". */
@Composable
private fun Channels() {
    val chosen = Config.now.channels
    var adding by remember { mutableStateOf(false) }
    Small("Fernsehsender, live und im Programm (${chosen.size}, höchstens $MAX_CHANNELS).")
    chosen.forEachIndexed { i, c ->
        Line("${i + 1}. ${c.name}") {
            TextButton({ Config.saveChannels(chosen.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Small("Nach vorn") }
            TextButton({ Config.saveChannels(chosen - c) }, enabled = chosen.size > 1) { Small("Entfernen") }
        }
    }
    if (chosen.size < MAX_CHANNELS) TextButton({ adding = !adding }) { Small(if (adding) "Liste schließen" else "Sender hinzufügen …") }
    if (adding && chosen.size < MAX_CHANNELS) Config.now.allChannels.filter { c -> chosen.none { it.name == c.name } }.forEach { c ->
        Line(c.name) { TextButton({ Config.saveChannels(chosen + c) }) { Small("Hinzufügen") } }
    }
}

/** The folders on the page "Fotos". More of them are copied to the device with a cable or Quick Share and chosen here. */
@Composable
private fun PhotoFolders() {
    val context = LocalContext.current
    val chosen = Config.now.photoFolders
    var adding by remember { mutableStateOf(false) }
    val all by produceState<List<Photo>?>(null, Device.visits) { value = withContext(Dispatchers.IO) { Photos.load(context).orEmpty() } }
    val there = remember(all) { all?.let(Photos::folders) }
    fun missing(f: String) = there != null && there.orEmpty().none { it.equals(f, ignoreCase = true) }
    Small("Ordner auf der Seite „Fotos“ (${chosen.size}), mit allem, was darin liegt. Ein einziger öffnet sich sofort. Ist keiner da, zeigt die Seite alle Fotos.")
    chosen.forEachIndexed { i, f ->
        Line("${i + 1}. $f" + if (missing(f)) "  (hier nicht vorhanden)" else "") {
            TextButton({ Config.savePhotoFolders(chosen.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Small("Nach vorn") }
            TextButton({ Config.savePhotoFolders(chosen - f) }) { Small("Entfernen") }
        }
    }
    TextButton({ adding = !adding }) { Small(if (adding) "Liste schließen" else "Ordner hinzufügen …") }
    if (!adding) return
    // What lies in a chosen folder is shown already.
    val more = there?.filter { f -> chosen.none { f.equals(it, ignoreCase = true) || f.startsWith("$it/", ignoreCase = true) } }
    if (more == null) Circle(28.dp)
    else if (more.isEmpty()) Small("Es gibt keinen weiteren Ordner mit Fotos.")
    more?.forEach { f -> Line(f) { TextButton({ Config.savePhotoFolders(chosen + f) }) { Small("Hinzufügen") } } }
}

/** The key itself is never shown again. */
@Composable
private fun AssistantKey() {
    var text by remember { mutableStateOf("") }
    var there by remember { mutableStateOf(Ai.ready) }
    var state by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun check() {
        state = "Wird geprüft …"
        busy = true
        scope.launch { state = withContext(Dispatchers.IO) { Ai.check() }; busy = false }
    }
    if (busy) Circle(28.dp)
    Small("Einfache Sätze gehen immer. Für freie Sätze braucht es einen Schlüssel von openrouter.ai; das Ausgabenlimit wird dort gesetzt.")
    state?.let { Small(it) }
    if (there) FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Small("✓  Schlüssel gespeichert")
        TextButton(::check) { Small("Prüfen") }
        TextButton({ Ai.key = ""; there = false; state = null }) { Small("Entfernen") }
    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true, label = { Text("Schlüssel (sk-or-…)") }, visualTransformation = PasswordVisualTransformation())
        TextButton({ Ai.key = text; text = ""; there = Ai.ready; check() }, enabled = text.trim().length > 20) { Small("Speichern") }
    }
}

/** The password is never shown again. */
@Composable
private fun LandlineLogin(askMicrophone: () -> Unit) {
    val context = LocalContext.current
    val saved = Landline.login
    if (saved != null) {
        Small("${Phone.pretty(saved.number)}: ${Landline.state}")
        if (!microphoneAllowed(context)) Line("✗  Mikrofon") { TextButton(askMicrophone) { Small("Erlauben") } }
        TextButton({ Landline.save(null) }, enabled = !Landline.inCall) { Small("Zugangsdaten entfernen") }
        return
    }
    Small("Das Tablet als weiteres Telefon am Telekom-Anschluss, nur im eigenen WLAN. Die anderen Telefone klingeln weiter mit. Zugangsdaten: telekom.de, „SIP-Client“.")
    var number by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(number, { number = it }, Modifier.weight(1f), singleLine = true, label = { Text("Festnetznummer") })
        OutlinedTextField(user, { user = it }, Modifier.weight(1f), singleLine = true, label = { Text("Benutzername") })
        OutlinedTextField(password, { password = it }, Modifier.weight(1f), singleLine = true, label = { Text("Passwort") }, visualTransformation = PasswordVisualTransformation())
        TextButton({
            if (!microphoneAllowed(context)) askMicrophone()
            Landline.save(LandlineLogin(number.trim(), user.trim(), password))
        }, enabled = number.count { it.isDigit() } > 5) { Small("Speichern") }
    }
}

/** The keys come from the computer (scripts/video.sh); only who is who is entered here. */
@Composable
private fun VideoAccess(askCamera: () -> Unit) {
    val context = LocalContext.current
    val login = Video.login
    if (login == null) return Small("Die Familie ruft im Browser an, hier klingelt es. Einrichten am Computer: scripts/video.sh.")
    Small(if (Video.online) "✓  Erreichbar" else "✗  Keine Verbindung, wird von selbst wieder versucht.")
    val allowed = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO).all { has(context, it) }
    if (!allowed) Line("✗  Kamera und Mikrofon") { TextButton(askCamera) { Small("Erlauben") } }
    Small("Wer gehört zu welchem Link? Der Name genau wie in den Kontakten. „Mit Bild“ ruft diese Personen dann über einen Link an.")
    val contacts by produceState<Set<String>?>(null) { value = withContext(Dispatchers.IO) { runCatching { People.load(context).all.map { it.name }.toSet() }.getOrNull() } }
    login.people.keys.sorted().forEach { id ->
        var name by remember(id) { mutableStateOf(Video.names[id].orEmpty()) }
        OutlinedTextField(name, { name = it; Video.name(id, it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(id) })
        if (name.isNotBlank() && contacts?.contains(name.trim()) == false) Small("✗  Kein Kontakt heißt so.")
    }
    TextButton({ Video.forget() }, enabled = !Video.inCall) { Small("Zugang entfernen") }
}

private const val SEARCHING = "Suche läuft …"

@Composable
private fun PlaceSearch() {
    var text by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf(emptyList<Place>()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true, label = { Text("Ort suchen") })
        TextButton({
            hint = SEARCHING
            Weather.search(text) {
                found = it.orEmpty()
                hint = if (it == null) "Keine Verbindung." else if (it.isEmpty()) "Nichts gefunden." else null
            }
        }, enabled = text.trim().length > 1) { Small("Suchen") }
    }
    if (hint == SEARCHING) Circle(28.dp)
    hint?.let { Small(it) }
    found.forEach { p ->
        Line(p.name) {
            TextButton({
                Config.savePlace(p)
                Weather.refresh(true)
                found = emptyList()
                text = ""
            }) { Small("Übernehmen") }
        }
    }
}

@Composable
private fun Section(text: String) {
    HorizontalDivider(Modifier.padding(top = 18.dp, bottom = 10.dp))
    Text(text, color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Small(text: String) = Text(text, fontSize = 18.sp)

@Composable
private fun Line(text: String, action: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = Ink, fontSize = 20.sp)
        action()
    }
}

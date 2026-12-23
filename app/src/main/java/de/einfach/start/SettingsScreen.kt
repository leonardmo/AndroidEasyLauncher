package de.einfach.start

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun has(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

/** For the helper, not for the user: denser on purpose. */
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    var asked by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked++ }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { asked++ }

    ScrollArea {
        Title("Einstellungen für Helfer")

        Section("1. Freigaben")
        remember(Device.visits, asked) {
            listOf(
                Triple("Als Startbildschirm festlegen", context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)) {
                    role.launch(context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME))
                },
                Triple("Bluetooth, Kontakte, Anrufe und Fotos", permissions.all { has(context, it) }) { ask.launch(permissions) },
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
            )
        }.forEach { (label, ok, action) ->
            Line(if (ok) "✓  $label" else "✗  $label") { if (!ok) TextButton(action) { Small("Erlauben") } }
        }

        Section("2. Ort für das Wetter: ${Prefs.place?.name ?: "fehlt"}")
        PlaceSearch()

        Section("3. Kacheln auf der Startseite (${Prefs.tiles.size} von ${Prefs.MAX_TILES})")
        val apps = remember(Device.visits) { Apps.all(context) }
        Prefs.tiles.forEachIndexed { i, id ->
            Line("${i + 1}. ${Apps.label(context, id)}") {
                TextButton({ Prefs.saveTiles(Prefs.tiles.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Small("Nach vorn") }
                TextButton({ Prefs.saveTiles(Prefs.tiles - id) }) { Small("Entfernen") }
            }
        }
        var adding by remember { mutableStateOf(false) }
        TextButton({ adding = !adding }) { Small(if (adding) "Liste schließen" else "Kachel hinzufügen …") }
        if (adding) {
            (Tiles.builtIn + apps.map { it.pkg }).filter { it !in Prefs.tiles }.forEach { id ->
                Line(Apps.label(context, id)) {
                    TextButton({ Prefs.saveTiles(Prefs.tiles + id) }, enabled = Prefs.tiles.size < Prefs.MAX_TILES) { Small("Hinzufügen") }
                }
            }
        }

        Section("4. Nachrichten anzeigen von")
        val senders = (Prefs.seen + Tiles.WHATSAPP).sortedBy { Apps.label(context, it).lowercase() }
        senders.forEach { pkg ->
            Line(Apps.label(context, pkg)) { Switch(pkg !in Prefs.muted, { Prefs.setMuted(pkg, !it) }) }
        }
        Small("Weitere Apps erscheinen hier, sobald sie zum ersten Mal eine Nachricht geschickt haben.")

        Section("5. Knopfleiste und Start-Knopf in anderen Apps")
        Line("Anzeigen") { Switch(Prefs.homeButton, { Prefs.saveHomeButton(it, Prefs.homeButtonLeft) }) }
        Line("Am linken statt am rechten Rand") { Switch(Prefs.homeButtonLeft, { Prefs.saveHomeButton(Prefs.homeButton, it) }) }

        Section("6. Anruf üben")
        Small("Zeigt den Anruf-Bildschirm, ohne dass jemand angerufen wird. Bei 10 Sekunden bleibt Zeit, das Tablet auszuschalten.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton({ Calls.practice(context, 0) }) { Small("Probeanruf jetzt") }
            TextButton({ Calls.practice(context, 10) }) { Small("Probeanruf in 10 Sekunden") }
        }

        Section("7. Fernhilfe mit TeamViewer")
        Small(
            when {
                !RemoteHelp.installed(context) -> "TeamViewer Host ist nicht installiert."
                RemoteHelp.running -> "✓  TeamViewer Host läuft und wird aktiv gehalten."
                else -> "✗  TeamViewer Host läuft nicht."
            },
        )
        TextButton({ if (!Apps.launch(context, RemoteHelp.HOST)) Nav.go(Screen.Missing(RemoteHelp.HOST)) }) { Small("TeamViewer Host öffnen") }

        Section("8. Android")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton({ Apps.start(context, Intent(Settings.ACTION_SETTINGS)) }) { Small("Android-Einstellungen") }
            TextButton({ Apps.start(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }) { Small("Hörgerät koppeln (Bluetooth)") }
            TextButton({ Apps.start(context, Intent(Settings.ACTION_HOME_SETTINGS)) }) { Small("Startbildschirm wechseln") }
        }
    }
}

private val permissions = arrayOf(
    Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.READ_CONTACTS,
    Manifest.permission.CALL_PHONE, Manifest.permission.READ_EXTERNAL_STORAGE,
)

@Composable
private fun PlaceSearch() {
    var text by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf(emptyList<Place>()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true, label = { Text("Ort suchen") })
        TextButton({
            hint = "Suche läuft …"
            Weather.search(text) {
                found = it.orEmpty()
                hint = if (it == null) "Keine Verbindung." else if (it.isEmpty()) "Nichts gefunden." else null
            }
        }, enabled = text.trim().length > 1) { Small("Suchen") }
    }
    hint?.let { Small(it) }
    found.forEach { p ->
        Line(p.name) {
            TextButton({
                Prefs.savePlace(p)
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

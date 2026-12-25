package de.einfach.start

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The layout: built-in defaults (config/common.json plus phone.json or tablet.json) with the device's own
 * files/config.json on top. That file is re-read while the launcher is open, so edits show within a second.
 */
object Config {
    private lateinit var app: Context
    private lateinit var state: SharedPreferences
    private lateinit var file: File
    private var stamp: Any? = null
    private var loaded = false

    var now by mutableStateOf(Layout()); private set

    /** Why the device's own file is being ignored, or null. */
    var error by mutableStateOf<String?>(null); private set

    /** Apps that have sent a notification at least once: not layout, so kept out of the file. */
    var seen by mutableStateOf(emptySet<String>()); private set

    fun init(context: Context) {
        app = context.applicationContext
        file = File(app.filesDir, "config.json")
        state = app.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        state.getStringSet("seen", null)?.let { seen = it.toSet() }
        runCatching { moveOldSettings() }
        now = parseLayout(defaults(JSONObject()))
        reload()
    }

    /** Cheap when nothing changed. A broken file leaves the last good layout in place. */
    fun reload() {
        val current = if (file.exists()) file.lastModified() to file.length() else null
        if (loaded && current == stamp) return
        loaded = true
        stamp = current
        runCatching {
            val own = own()
            val merged = mergeConfig(defaults(own), own)
            now = parseLayout(merged)
            // What "scripts/config.sh pull" fetches: the complete layout as it is now.
            File(app.filesDir, "config-active.json").writeText(merged.toString(2).replace("\\/", "/"))
        }.onSuccess { error = null }.onFailure { error = it.message ?: it.toString() }
        runCatching { Alarms.keepVolume(now.alarmVolume) }
        // Read back by scripts/config.sh, so a mistake is reported to whoever made it. Not worth a crash when storage is full.
        runCatching { File(app.filesDir, "config-error.txt").writeText(error.orEmpty()) }
    }

    fun tile(id: String) = now.tiles.firstOrNull { it.id == id } ?: TileSpec(id)

    fun saveTiles(tiles: List<TileSpec>) = change("tiles", JSONArray(tiles.map { it.toJson() }))
    fun setMessages(pkg: String, show: Boolean) =
        change("messageApps", JSONArray((if (show) now.messageApps + pkg else now.messageApps - pkg).sorted()))
    fun savePlace(p: Place) =
        change("weatherPlace", JSONObject().put("name", p.name).put("lat", p.lat).put("lon", p.lon))
    fun savePeople(names: List<String>) = change("callPeople", JSONArray(names))
    fun saveWebsites(sites: List<Website>) =
        change("websites", JSONArray(sites.map { JSONObject().put("name", it.name).put("url", it.url) }))
    fun savePhotoFolders(folders: List<String>) = change("photoFolders", JSONArray(folders))
    /** Those from the list by name, so that a new address in a later version reaches them. */
    fun saveChannels(channels: List<Channel>) {
        val list = defaults(JSONObject()).getJSONArray("tvChannelList").let { a -> List(a.length()) { a.getJSONObject(it).getString("name") } }
        change("tvChannels", JSONArray(channels.map { c ->
            if (c.name in list) c.name
            else JSONObject().put("name", c.name).put("stream", c.stream).put("app", c.app).put("page", c.page).put("guide", c.guide)
        }))
    }
    fun saveAdBlocker(on: Boolean) = change("adBlocker", on)
    fun saveHearingAidOff(minutes: Int) = change("hearingAidOffMinutes", minutes)
    fun saveAlarmVolume(percent: Int) = change("alarmVolume", percent)
    fun saveHelper(name: String?) = change("helper", name ?: JSONObject.NULL)
    fun saveBarInApps(on: Boolean) = change("barInApps", on)
    fun saveStartButtonLeft(left: Boolean) = change("startButtonLeft", left)

    fun reset() {
        file.delete()
        reload()
    }

    fun markSeen(pkg: String) {
        if (pkg in seen) return
        seen = seen + pkg
        state.edit().putStringSet("seen", seen).apply()
    }

    private fun own() = if (file.exists()) JSONObject(file.readText()) else JSONObject()

    private fun change(key: String, value: Any) {
        // Never overwrite a file somebody is in the middle of repairing.
        val own = runCatching { own() }.getOrElse { error = it.message; return }
        runCatching { write(own.put(key, value)) }.onFailure { error = "NICHT GESPEICHERT: $it"; return }
        reload()
    }

    private fun write(o: JSONObject) {
        val temp = File(file.path + ".new")
        temp.writeText(o.toString(2).replace("\\/", "/"))
        temp.renameTo(file)
    }

    private fun defaults(own: JSONObject): JSONObject {
        val phone = when (own.optString("device", "auto")) {
            "phone" -> true
            "tablet" -> false
            else -> app.resources.configuration.smallestScreenWidthDp < 600
        }
        fun asset(name: String) = JSONObject(app.assets.open(name).bufferedReader().use { it.readText() })
        // "device": "auto" is resolved here, so nothing after this has to ask again.
        if (own.optString("device") == "auto") own.remove("device")
        return mergeConfig(asset("common.json"), asset(if (phone) "phone.json" else "tablet.json"))
    }

    /** Settings made before config.json existed. */
    private fun moveOldSettings() {
        if (file.exists() || state.all.keys.none { it != "seen" }) return
        val o = JSONObject()
        state.getString("tiles", null)?.let { s -> o.put("tiles", JSONArray(s.split("\n").filter { it.isNotBlank() })) }
        val lat = state.getString("placeLat", null)?.toDoubleOrNull()
        val lon = state.getString("placeLon", null)?.toDoubleOrNull()
        val name = state.getString("placeName", null)
        if (name != null && lat != null && lon != null) {
            o.put("weatherPlace", JSONObject().put("name", name).put("lat", lat).put("lon", lon))
        }
        if (state.contains("homeButton")) o.put("barInApps", state.getBoolean("homeButton", true))
        if (state.contains("homeButtonLeft")) o.put("startButtonLeft", state.getBoolean("homeButtonLeft", false))
        write(o)
        state.edit().clear().putStringSet("seen", seen).apply()
    }
}

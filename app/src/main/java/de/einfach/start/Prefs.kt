package de.einfach.start

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class Place(val name: String, val lat: Double, val lon: Double)

/** Everything the helper can configure. Observable by Compose, stored in SharedPreferences. */
object Prefs {
    const val MAX_TILES = 9 // the last tile is always "Alle Apps"

    private val defaultTiles = listOf(
        Tiles.PEOPLE, Tiles.WHATSAPP, Tiles.WEATHER, Tiles.TV, Tiles.ZDF, Tiles.ARD, Tiles.PHOTOS, Tiles.CAMERA,
        Tiles.CHATGPT,
    )

    /** Technical chatter that would only confuse. The helper can switch each one back on. */
    private val defaultMuted = setOf(
        "android", "com.android.systemui", "com.android.settings", "com.android.vending",
        "com.google.android.gms", "com.google.android.googlequicksearchbox",
        "com.samsung.android.app.tips", "com.samsung.android.lool", "com.sec.android.app.samsungapps",
        "com.wssyncmldm", "com.samsung.android.app.omcagent", "com.samsung.android.themestore",
        "com.samsung.android.scloud", "com.samsung.android.mobileservice",
    )

    private lateinit var sp: SharedPreferences

    var tiles by mutableStateOf(defaultTiles); private set
    var muted by mutableStateOf(defaultMuted); private set
    var seen by mutableStateOf(emptySet<String>()); private set
    var place by mutableStateOf<Place?>(null); private set
    var homeButton by mutableStateOf(true); private set
    var homeButtonLeft by mutableStateOf(false); private set

    fun init(context: Context) {
        sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        sp.getString("tiles", null)?.let { s -> tiles = s.split("\n").filter { it.isNotBlank() } }
        sp.getStringSet("muted", null)?.let { muted = it.toSet() }
        sp.getStringSet("seen", null)?.let { seen = it.toSet() }
        sp.getString("placeName", null)?.let { name ->
            val lat = sp.getString("placeLat", null)?.toDoubleOrNull()
            val lon = sp.getString("placeLon", null)?.toDoubleOrNull()
            if (lat != null && lon != null) place = Place(name, lat, lon)
        }
        homeButton = sp.getBoolean("homeButton", true)
        homeButtonLeft = sp.getBoolean("homeButtonLeft", false)
    }

    fun saveTiles(value: List<String>) {
        tiles = value.take(MAX_TILES)
        sp.edit().putString("tiles", tiles.joinToString("\n")).apply()
    }

    fun setMuted(pkg: String, mute: Boolean) {
        muted = if (mute) muted + pkg else muted - pkg
        sp.edit().putStringSet("muted", muted).apply()
    }

    fun markSeen(pkg: String) {
        if (pkg in seen) return
        seen = seen + pkg
        sp.edit().putStringSet("seen", seen).apply()
    }

    fun savePlace(p: Place) {
        place = p
        sp.edit().putString("placeName", p.name).putString("placeLat", p.lat.toString())
            .putString("placeLon", p.lon.toString()).apply()
    }

    fun saveHomeButton(on: Boolean, left: Boolean) {
        homeButton = on
        homeButtonLeft = left
        sp.edit().putBoolean("homeButton", on).putBoolean("homeButtonLeft", left).apply()
    }
}

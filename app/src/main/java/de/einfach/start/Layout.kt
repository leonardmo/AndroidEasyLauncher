package de.einfach.start

import org.json.JSONArray
import org.json.JSONObject

data class Place(val name: String, val lat: Double, val lon: Double)
data class Station(val name: String, val stream: String)
/** A programme in the media libraries; [newest] plays the latest one at once instead of listing them. */
data class Show(val name: String, val search: String, val newest: Boolean)
/** [guide]: where its programme comes from, see [Guide]. Without one it only plays live. */
data class Channel(val name: String, val stream: String, val app: String, val page: String, val guide: String = "")

/** One of her favourites on the page "Internet". */
data class Website(val name: String, val url: String)

/** [color] fills the whole tile; [wide] gives it two columns. Both optional, like [label]. */
data class TileSpec(val id: String, val label: String? = null, val color: Long? = null, val wide: Boolean = false)

/** Everything config/(any).json can say. docs/config.md explains each field. */
data class Layout(
    val phone: Boolean = false,
    val columns: Int = 5,
    val tiles: List<TileSpec> = listOf(TileSpec(Tiles.ALL)),
    val bar: List<String> = emptyList(),
    val messages: String = "tiles",
    val textScale: Float = 1f,
    val place: Place? = null,
    val messageApps: Set<String> = emptySet(),
    val callPeople: List<String>? = null,
    val assistantModel: String = "",
    /** Turns what she said into text. */
    val voiceModel: String = "",
    /** The voice of the assistant. */
    val speechModel: String = "",
    val speechVoice: String = "",
    val telephone: Boolean = true,
    val landline: Boolean = false,
    val barInApps: Boolean = true,
    val controlsLeft: Boolean = false,
    val callsOnSpeaker: Boolean = false,
    val ringerAlwaysLoud: Boolean = false,
    val channels: List<Channel> = emptyList(),
    /** All that the helper can choose from; [channels] are the chosen ones. */
    val allChannels: List<Channel> = emptyList(),
    val shows: List<Show> = emptyList(),
    val stations: List<Station> = emptyList(),
    val websites: List<Website> = emptyList(),
    /** Folders of the shared storage on the page "Fotos", see [Photos]. */
    val photoFolders: List<String> = emptyList(),
    /** Websites come without advertising, as far as [Ads] knows it. */
    val adBlocker: Boolean = true,
    /** In percent; at 100 it also vibrates and blinks. */
    val alarmVolume: Int = 100,
    /** What a radio alarm plays; null: there is only the tone. */
    val alarmStation: Station? = null,
    /** Not used for this long, the hearing aid is let go. 0: never. */
    val hearingAidOffMinutes: Int = 60,
    /** Who gets "Problem": a name as in Contacts. Without one there is no such button. */
    val helper: String? = null,
)

/** Later objects win, field by field. A field set to null counts as "not set". */
fun mergeConfig(vararg layers: JSONObject): JSONObject {
    val out = JSONObject()
    layers.forEach { layer -> layer.keys().forEach { k -> if (!layer.isNull(k)) out.put(k, layer.get(k)) } }
    return out
}

/** Strict on purpose: a typo is reported instead of silently producing a strange screen. */
fun parseLayout(o: JSONObject): Layout {
    val tiles = o.getJSONArray("tiles").items().map { t ->
        if (t is JSONObject) TileSpec(
            t.getString("id"), t.optString("label").ifBlank { null },
            t.optString("color").ifBlank { null }?.let(::parseColor), t.optBoolean("wide"),
        ) else TileSpec(t as String)
    }.distinctBy { it.id }
    val bar = o.getJSONArray("bar").items().map { it as String }
    val helper = o.optString("helper").trim().ifEmpty { null }
    bar.firstOrNull { it !in barButtons }?.let { error("Unbekannter Knopf in \"bar\": $it") }
    tiles.firstOrNull { it.id.startsWith("@") && it.id !in Tiles.builtIn && it.id != Tiles.ALL }
        ?.let { error("Unbekannte Kachel: ${it.id}") }
    val messages = o.optString("messages", "tiles")
    require(messages in setOf("list", "strip", "tiles")) { "\"messages\" muss list, strip oder tiles sein: $messages" }
    val stations = o.objects("radioStations").map { Station(it.getString("name"), it.getString("stream")) }
    val known = o.objects("tvChannelList").map(::channel)
    // Only a name: one of the list. Written out: a channel of her own, or one from before there was a list.
    val channels = o.optJSONArray("tvChannels")?.items().orEmpty().map { c ->
        if (c is JSONObject) channel(c).let { own -> if (own.guide.isEmpty()) own.copy(guide = known.firstOrNull { it.name == own.name }?.guide.orEmpty()) else own }
        else known.firstOrNull { it.name == c } ?: error("Unbekannter Sender in \"tvChannels\": $c")
    }
    return Layout(
        phone = o.getString("device") == "phone",
        columns = o.optInt("columns", 5).coerceIn(1, 8),
        // Without "Alle Apps" nobody could reach the settings any more.
        tiles = if (tiles.any { it.id == Tiles.ALL }) tiles else tiles + TileSpec(Tiles.ALL),
        bar = (if (helper == null) bar - "report" else bar).let { if (o.optBoolean("controlsLeft")) mirrored(it) else it },
        helper = helper,
        messages = messages,
        textScale = o.optDouble("textScale", 1.0).toFloat().coerceIn(0.7f, 1.6f),
        place = o.optJSONObject("weatherPlace")
            ?.let { Place(it.getString("name"), it.getDouble("lat"), it.getDouble("lon")) },
        messageApps = o.optJSONArray("messageApps")?.items()?.map { it as String }?.toSet().orEmpty(),
        callPeople = o.optJSONArray("callPeople")?.items()?.map { (it as String).trim() }?.filter { it.isNotEmpty() },
        assistantModel = o.optString("assistantModel"),
        voiceModel = o.optString("voiceModel"),
        speechModel = o.optString("speechModel"),
        speechVoice = o.optString("speechVoice"),
        telephone = o.optBoolean("telephone", true),
        landline = o.optBoolean("landline"),
        barInApps = o.optBoolean("barInApps", true),
        controlsLeft = o.optBoolean("controlsLeft"),
        callsOnSpeaker = o.optBoolean("callsOnSpeaker"),
        ringerAlwaysLoud = o.optBoolean("ringerAlwaysLoud"),
        channels = channels,
        allChannels = (known + channels).distinctBy { it.name },
        shows = o.objects("tvShows").map { Show(it.getString("name"), it.optString("search").ifBlank { it.getString("name") }, it.optBoolean("newest")) },
        stations = stations,
        websites = o.objects("websites").map { w ->
            Website(w.getString("name"), w.getString("url").also { require(it.startsWith("https://")) { "Internetseite muss mit https:// anfangen: $it" } })
        },
        photoFolders = o.optJSONArray("photoFolders")?.items()?.map { (it as String).trim().trim('/') }?.filter { it.isNotEmpty() }?.distinct().orEmpty(),
        adBlocker = o.optBoolean("adBlocker", true),
        alarmVolume = o.optInt("alarmVolume", 100).coerceIn(10, 100),
        alarmStation = stations.firstOrNull { it.name == o.optString("alarmStation") },
        hearingAidOffMinutes = o.optInt("hearingAidOffMinutes", 60).coerceIn(0, 1440),
    )
}

private fun channel(o: JSONObject) = Channel(o.getString("name"), o.getString("stream"), o.optString("app"), o.optString("page"), o.optString("guide"))

/** More have no room beside each other. */
const val MAX_CHANNELS = 4

val barButtons = setOf("start", "back", "close", "hearing", "speaker", "quieter", "louder", "report")

/** Fills rows from left to right; a wide tile that no longer fits starts the next row. */
fun tileRows(tiles: List<TileSpec>, columns: Int): List<List<TileSpec>> {
    val rows = mutableListOf(mutableListOf<TileSpec>())
    var used = 0
    for (t in tiles) {
        val span = t.span(columns)
        if (used + span > columns) {
            rows += mutableListOf<TileSpec>()
            used = 0
        }
        rows.last() += t
        used += span
    }
    return rows.filter { it.isNotEmpty() }
}

fun TileSpec.span(columns: Int) = if (wide) minOf(2, columns) else 1

fun TileSpec.toJson(): Any = if (label == null && color == null && !wide) id else JSONObject().put("id", id).apply {
    label?.let { put("label", it) }
    color?.let { put("color", "#%06X".format(it and 0xFFFFFF)) }
    if (wide) put("wide", true)
}

private fun parseColor(s: String): Long {
    require(Regex("#[0-9a-fA-F]{6}").matches(s)) { "Farbe muss wie #137545 aussehen: $s" }
    return 0xFF000000L or s.drop(1).toLong(16)
}

private fun JSONArray.items(): List<Any> = List(length()) { get(it) }
private fun JSONObject.objects(key: String) = optJSONArray(key)?.items()?.map { it as JSONObject }.orEmpty()

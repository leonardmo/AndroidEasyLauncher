package de.einfach.start

import android.content.Context
import android.util.Log
import org.json.JSONObject
import kotlin.system.measureTimeMillis

/**
 * No advertising on websites: what only loads advertising is not fetched, and the places left for it are hidden.
 * The lists come from EasyList (assets/ads, made by scripts/dev/ads/build.py). Switched off with "adBlocker".
 */
object Ads {
    private lateinit var app: Context

    fun init(c: Context) { app = c.applicationContext }

    /** The first time takes a moment, so not on the main thread. */
    val now: AdRules by lazy {
        fun lines(name: String) = app.assets.open("ads/$name").bufferedReader().use { it.readLines() }
        var rules: AdRules? = null
        val took = measureTimeMillis { rules = runCatching { AdRules(lines("block.txt"), lines("hide.txt")) }.onFailure { Diary.note("Werbeblocker", "LISTEN FEHLEN", it) }.getOrNull() }
        Log.i("Ads", "lists read in $took ms")
        rules ?: AdRules(emptyList(), emptyList())
    }

    /**
     * Some websites notice that advertising is missing and then show other, the worst of all, which their own server hands out
     * as "picture.jpg". But it is asked for as a page in a frame, and that is no picture.
     */
    fun disguised(path: String, accept: String) = picture.containsMatchIn(path) && "text/html" in accept

    private val picture = Regex("\\.(jpe?g|png|gif|webp|avif)$", RegexOption.IGNORE_CASE)

    private var last: Pair<String, String>? = null

    /** Hides what is advertising on that website. A sheet made this way is allowed even where a website forbids foreign styles. */
    @Synchronized fun script(host: String): String = last?.takeIf { it.first == host }?.second ?: run {
        // One rule each: a selector the browser does not understand spoils only itself.
        val css = now.hidden(host).joinToString("\n") { "$it{display:none!important}" }
        "(function(){ if (document.einfach) return; document.einfach = true; var s = new CSSStyleSheet(); s.replaceSync(${JSONObject.quote(css)}); " +
            "document.adoptedStyleSheets = [...document.adoptedStyleSheets, s]; })()"
    }.also { last = host to it }
}

class AdRules(block: List<String>, hide: List<String>) {
    private val hosts = HashSet<String>()
    private val foreignHosts = HashSet<String>() // only on the websites of others
    private val paths = HashMap<String, MutableList<String>>()

    private val everywhere = ArrayList<String>()
    private val on = HashMap<String, MutableList<String>>()
    private val notOn = HashMap<String, MutableSet<String>>()

    init {
        block.forEach { line ->
            val rule = line.removePrefix("3 ")
            if ('/' in rule) paths.getOrPut(rule.substringBefore('/')) { ArrayList(1) } += line.substring(0, line.length - rule.length) + "/" + rule.substringAfter('/')
            else if (rule.isNotEmpty()) (if (rule == line) hosts else foreignHosts) += rule
        }
        hide.forEach { line ->
            val except = line.indexOf("#@#")
            val only = line.indexOf("##")
            when {
                line.isEmpty() -> {}
                except > 0 -> line.take(except).split(',').forEach { notOn.getOrPut(it) { HashSet() } += line.substring(except + 3) }
                only > 0 -> {
                    val what = line.substring(only + 2)
                    val (without, with) = line.take(only).split(',').partition { it.startsWith("~") }
                    with.forEach { on.getOrPut(it) { ArrayList(1) } += what }
                    without.forEach { notOn.getOrPut(it.drop(1)) { HashSet() } += what }
                    if (with.isEmpty()) everywhere += what
                }
                else -> everywhere += line
            }
        }
    }

    /** Whether something a page at [page] asks for is only advertising. */
    fun blocks(url: String, page: String): Boolean {
        val rest = url.substringAfter("://", "").ifEmpty { return false }
        val host = rest.substringBefore('/').substringBefore('?').substringBefore(':').lowercase()
        val path = "/" + rest.substringAfter('/', "")
        val foreign = site(host) != site(page)
        return parents(host).any { h ->
            // She has opened that website herself: then it is no advertising.
            (foreign && (h in hosts || h in foreignHosts)) ||
                paths[h]?.any { p -> if (p.startsWith("3 ")) foreign && path.startsWith(p.drop(2)) else path.startsWith(p) } == true
        }
    }

    /** What is hidden on that website, as CSS selectors. */
    fun hidden(host: String): List<String> {
        // "google.*" stands for google.de and google.com.
        val names = parents(host).flatMap { listOf(it, it.substringBeforeLast('.', "") + ".*") }
        val not = names.flatMap { notOn[it].orEmpty() }.toSet()
        val own = names.flatMap { on[it].orEmpty() }
        return (if (EVERYTHING in not) own else everywhere + own).filter { it !in not }
    }

    private fun site(host: String) = host.split('.').takeLast(2).joinToString(".")

    /** a.b.de, b.de */
    private fun parents(host: String) = generateSequence(host) { h -> h.substringAfter('.', "").ifEmpty { null } }.filter { '.' in it }.toList()

    private companion object { const val EVERYTHING = "*" }
}

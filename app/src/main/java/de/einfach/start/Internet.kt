package de.einfach.start

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.coroutines.resume

/** A page with only its text and pictures, as Mozilla's Readability finds them. */
data class Article(val title: String, val site: String, val html: String)

object Internet {
    private val address = Regex("(https?://)?([\\p{L}\\p{N}-]+\\.)+\\p{L}{2,}(:\\d+)?([/?#]\\S*)?", RegexOption.IGNORE_CASE)

    /** The website somebody named ("ard.de", also said as "ard punkt de"), or null if these are words to look up. */
    fun website(typed: String): String? {
        val t = typed.trim().replace(Regex("\\s+punkt\\s+", RegexOption.IGNORE_CASE), ".")
        return if (address.matches(t)) "https://" + t.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "") else null
    }

    fun find(typed: String) = website(typed) ?: ("https://www.google.com/search?hl=de&gl=de&q=" + URLEncoder.encode(typed.trim(), "UTF-8"))

    fun host(url: String) = runCatching { Uri.parse(url).host }.getOrNull().orEmpty().removePrefix("www.")
    fun isGoogle(url: String) = Regex("(.+\\.)?google\\.(com|de)").matches(host(url))

    /**
     * The address of a map, if [url] leads to Google Maps: a link to its website, or one that asks for its app. The website is of no use
     * without two fingers and wants its app at once, so this is the one app a website may lead to; only with a map in it, nothing else.
     */
    fun map(url: String): String? {
        val address = if (!url.startsWith("intent:")) url else {
            val (link, wishes) = url.removePrefix("intent:").split("#Intent;", limit = 2).takeIf { it.size == 2 } ?: return null
            val wish = wishes.split(';')
            if ("package=$MAPS" !in wish) return null
            (wish.firstOrNull { it.startsWith("scheme=") }?.substringAfter('=') ?: return null) + ":" + link
        }
        return address.takeIf { maps.matches(it) }
    }

    const val MAPS = "com.google.android.apps.maps"
    private val maps = Regex("(https://((www\\.)?google\\.(com|de)/maps|maps\\.google\\.(com|de)|maps\\.app\\.goo\\.gl|goo\\.gl/maps)([/?#].*)?|geo:.*)")

    fun openMap(c: Context, url: String) = map(url)?.let { Apps.start(c, Intent(Intent.ACTION_VIEW, Uri.parse(it)).setPackage(MAPS)) } == true

    fun same(a: String, b: String) = a.trimEnd('/') == b.trimEnd('/')

    /** The text of a page as it comes, at most half a megabyte. Only encrypted, and no other page than on that website. Blocking. */
    fun source(url: String): String {
        var at = url
        repeat(4) {
            val c = java.net.URL(at).openConnection() as? javax.net.ssl.HttpsURLConnection ?: return ""
            c.connectTimeout = 6_000
            c.readTimeout = 8_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome Mobile Safari/537.36")
            try {
                if (c.responseCode in 300..399) {
                    at = java.net.URL(java.net.URL(at), c.getHeaderField("Location")).toString()
                    if (host(at) != host(url)) return ""
                } else return c.inputStream.use { s -> val out = java.io.ByteArrayOutputStream(); val part = ByteArray(16_384)
                    while (out.size() < 500_000) { val n = s.read(part); if (n < 0) break; out.write(part, 0, n) }
                    out.toString("UTF-8") }
            } finally { c.disconnect() }
        }
        return ""
    }

    /** "Rhododendron schneiden | Mein schöner Garten" is too long for a button. */
    fun shortName(title: String, url: String) = title.split(" | ", " - ", " – ", " • ").first().trim().ifEmpty { host(url) }

    private val signs = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()

    fun known(url: String) = signs[host(url)]

    /** The sign a website gives itself for home screens, if it has one. Blocking. */
    fun sign(url: String): Bitmap? = signs.getOrPut(host(url)) {
        runCatching {
            val c = URL("https://${Uri.parse(url).host}/apple-touch-icon.png").openConnection() as HttpURLConnection
            c.connectTimeout = 6_000
            c.readTimeout = 6_000
            try { c.inputStream.use(BitmapFactory::decodeStream)!! } finally { c.disconnect() }
        }.getOrElse { return null } // perhaps only no internet: asks again next time
    }

    // ---------- What is asked of a page ----------

    private var reader = ""

    /**
     * Null for everything that is no article: front pages, lists, forms. Recipes too, because the list of ingredients gets lost.
     */
    fun articleScript(c: Context): String {
        if (reader.isEmpty()) {
            fun file(name: String) = c.assets.open("reader/$name").bufferedReader().use { it.readText() }
            reader = """(function(){ try { var module;
                ${file("Readability.js")}
                ${file("Readability-readerable.js")}
                if (location.pathname.length < 2 || /[\/:](hauptseite|startseite|index|home|start)(\.\w+)?\/?$/i.test(location.pathname)) return null;
                var data = Array.from(document.querySelectorAll('script[type="application/ld+json"]'));
                if (data.some(function(s){ return /"@type"\s*:\s*(\[[^\]]*)?"Recipe"/.test(s.textContent); })) return null;
                if (!isProbablyReaderable(document)) return null;
                var a = new Readability(document.cloneNode(true), { keepClasses: true }).parse();
                if (!a || a.length < 800) return null;
                return JSON.stringify({ title: a.title || document.title, site: a.siteName || '', html: a.content });
            } catch (e) { return null; } })()"""
        }
        return reader
    }

    fun article(json: String): Article = JSONObject(json).let { Article(it.getString("title"), it.optString("site"), it.getString("html")) }

    /** How far the page is, and whether it wants a password or a card. Says no to cookies where there is a plain button for it. */
    const val LOOK = """(function(){
        function seen(e){ var r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0 && getComputedStyle(e).visibility != 'hidden'; }
        var no = /^(alle ablehnen|alles ablehnen|ablehnen|nur notwendige|nur notwendige cookies|nur erforderliche|nur erforderliche cookies|nur essenzielle cookies akzeptieren|reject all)$/i;
        // The banners of the large providers live in a tree of their own.
        var roots = [document].concat(Array.from(document.querySelectorAll('body > *, body > * > *')).map(function(e){ return e.shadowRoot; }).filter(Boolean));
        var b = roots.flatMap(function(r){ return Array.from(r.querySelectorAll('button,[role=button],input[type=submit]')); }).find(function(e){
            return no.test((e.innerText || e.value || '').trim()) && seen(e);
        });
        for (var p = b, i = 0; p && i < 10; p = p.parentElement, i++) if (/cookie|privatsph|datenschutz|einwillig/i.test(p.innerText || '')) { b.click(); break; }
        var secret = Array.from(document.querySelectorAll('input[type=password],input[autocomplete^="cc-"]')).some(seen);
        return JSON.stringify({ ready: document.readyState, secret: secret });
    })()"""

    // ---------- Our own page for an article ----------

    /**
     * One column of large text, always alike.
     * Nothing of the website runs in here: its scripts, frames and forms are forbidden by the first line.
     */
    fun page(a: Article, size: Int): String {
        fun plain(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
        return """<!DOCTYPE html><html lang="de"><head><meta charset="utf-8">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src https: data:; style-src 'unsafe-inline'; form-action 'none'">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
            html, body { margin: 0; background: #F8F9FE; color: #1A1C22; }
            #b { max-width: 36em; margin: 0 auto; padding: 16px 18px 40px;
                 font: ${size}px/1.5 sans-serif; overflow-wrap: break-word; hyphens: auto; }
            h1 { font-size: 1.35em; line-height: 1.25; margin: 0 0 .5em; hyphens: manual; }
            h2, h3, h4 { font-size: 1.12em; line-height: 1.3; margin: .9em 0 .4em; }
            p { margin: 0 0 .8em; } li { margin-bottom: .4em; }
            a { color: #0B57D0; }
            img { display: block; max-width: 100% !important; max-height: 75vh; width: auto !important; height: auto !important; margin: 0 auto; border-radius: 16px; }
            figure { margin: 0 0 .8em; } figcaption, #s { font-size: .8em; color: #44474F; } #s { margin: 0 0 .3em; }
            table { border-collapse: collapse; max-width: 100%; font-size: .85em; } td, th { padding: .3em .5em; text-align: left; vertical-align: top; border-bottom: 1px solid #C5C9D6; }
            sup.reference, .references, .mw-editsection { display: none; } /* Wikipedia */
            pre { white-space: pre-wrap; } svg, video, audio, iframe, button, input { display: none; }
            </style></head><body><div id="b"><div id="s">${plain(a.site)}</div><h1>${plain(a.title)}</h1>${a.html}</div></body></html>"""
    }

    /** Follows the voice: moves only when the sentence is outside the upper part of the screen. */
    fun followScript(top: Int) = "if ($top < scrollY || $top > scrollY + innerHeight * 0.6) scrollTo({ top: $top - innerHeight * 0.15, behavior: 'smooth' })"

    /** The sentences from the top of the screen on, and how far down each one is, for reading aloud. */
    const val SENTENCES = """(function(){
        var b = document.getElementById('b'), out = [], cut = new Intl.Segmenter('de', { granularity: 'sentence' });
        b.querySelectorAll('h1,h2,h3,h4,p,li,blockquote').forEach(function(e){
            if (e.querySelector('p,li,h1,h2,h3,h4')) return;
            var nodes = [], text = '', w = document.createTreeWalker(e, NodeFilter.SHOW_TEXT, function(n){ return n.parentElement.getClientRects().length ? 1 : 2; });
            while (w.nextNode()) { nodes.push([w.currentNode, text.length]); text += w.currentNode.data; }
            for (var s of cut.segment(text)) {
                var words = s.segment.replace(/\s+/g, ' ').trim();
                if (!/[\p{L}\p{N}]/u.test(words)) continue;
                var at = s.index + s.segment.search(/\S/), n = nodes.filter(function(x){ return x[1] <= at; }).pop(), r = document.createRange();
                r.setStart(n[0], at - n[1]); r.setEnd(n[0], Math.min(n[0].length, at - n[1] + 1));
                var top = Math.round(r.getBoundingClientRect().top);
                if (top >= -5) out.push({ text: words, top: top + Math.round(scrollY) });
            }
        });
        return JSON.stringify(out);
    })()"""
}

data class Sentence(val text: String, val top: Int)

fun sentences(json: String?): List<Sentence> = if (json == null) emptyList() else
    JSONArray(json).let { a -> List(a.length()) { i -> a.getJSONObject(i).let { Sentence(it.getString("text"), it.getInt("top")) } } }

/** The answer of the page as a string, or null. A page that hangs does not hold us up. */
suspend fun WebView.ask(script: String): String? = withTimeoutOrNull(4000) {
    suspendCancellableCoroutine { wait ->
        evaluateJavascript(script) { wait.resume(runCatching { JSONTokener(it).nextValue() }.getOrNull()?.takeIf { v -> v != JSONObject.NULL }?.toString()) }
    }
}

/** What happens to the page in the browser. */
interface Watcher {
    fun started(url: String)
    fun leaving()
    fun failed(why: String?)
    fun refused(what: String)
    /** Its process has died, usually for want of memory. The view is of no more use. */
    fun gone()
}

/** Without it a page believes its window has no height. */
private fun full() = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

/** For looking things up only: no downloads, no other apps but the map, no windows, no questions about place, camera or microphone. */
@SuppressLint("SetJavaScriptEnabled")
fun browser(context: Context, zoom: Int, watcher: Watcher) = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.textZoom = zoom
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.setGeolocationEnabled(false)
    // A resting hand would otherwise select text and open Android's own menu.
    layoutParams = full()
    isHapticFeedbackEnabled = false
    setOnLongClickListener { true }
    setDownloadListener { _, _, _, _, _ -> watcher.refused("Herunterladen geht hier nicht.") }
    webChromeClient = object : WebChromeClient() {
        override fun onJsAlert(v: WebView, url: String, text: String, r: JsResult): Boolean { r.cancel(); return true }
        override fun onJsConfirm(v: WebView, url: String, text: String, r: JsResult): Boolean { r.cancel(); return true }
        override fun onJsPrompt(v: WebView, url: String, text: String, default: String?, r: JsPromptResult): Boolean { r.cancel(); return true }
        override fun onJsBeforeUnload(v: WebView, url: String, text: String, r: JsResult): Boolean { r.confirm(); return true }
    }
    webViewClient = object : WebViewClient() {
        @Volatile private var page = ""
        // Not on the main thread: may wait for the lists.
        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
            if (r.isForMainFrame) page = r.url.host.orEmpty()
            else if (Config.now.adBlocker && (Ads.disguised(r.url.path.orEmpty(), r.requestHeaders["Accept"].orEmpty()) || Ads.now.blocks(r.url.toString(), page))) return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            return null
        }
        /** More than once per page, as nobody knows which call finds the new page already there. */
        private fun clean(v: WebView, url: String?) {
            if (!Config.now.adBlocker) return
            thread(name = "ads") { Ads.script(Internet.host(url.orEmpty())).let { s -> v.post { if (v.url == url) v.evaluateJavascript(s, null) } } }
        }
        override fun onPageCommitVisible(v: WebView, url: String?) = clean(v, url)
        override fun onPageFinished(v: WebView, url: String?) = clean(v, url)
        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
            if (!r.isForMainFrame) return false
            // Only if she has tapped: no website opens it by itself.
            if ((r.hasGesture() || r.isRedirect) && Internet.openMap(v.context, r.url.toString())) return true
            when (r.url.scheme) {
                "https" -> { watcher.leaving(); return false }
                "http" -> { watcher.leaving(); v.loadUrl(r.url.buildUpon().scheme("https").build().toString()) }
                else -> watcher.refused("Das geht hier nicht.")
            }
            return true
        }
        override fun onPageStarted(v: WebView, url: String, icon: Bitmap?) {
            page = Uri.parse(url).host.orEmpty()
            watcher.started(url)
            clean(v, url)
        }
        override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) watcher.failed(null) }
        override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: SslError) {
            h.cancel()
            if (Internet.host(e.url) == Internet.host(v.url.orEmpty())) watcher.failed("Diese Seite ist nicht sicher.")
        }
        override fun onSafeBrowsingHit(v: WebView, r: WebResourceRequest, threat: Int, c: SafeBrowsingResponse) {
            c.backToSafety(false)
            watcher.failed("Diese Seite ist gefährlich.")
        }
        // Not handled, it would take the whole home screen with it.
        override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { watcher.gone(); return true }
    }
}

/** Shows our own page of an article; a tap on a link in it goes to [open]. */
@SuppressLint("SetJavaScriptEnabled")
fun articleView(context: Context, open: (String) -> Unit, ready: () -> Unit, gone: () -> Unit) = WebView(context).apply {
    settings.javaScriptEnabled = true // for our own questions; the page may not run any
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    layoutParams = full()
    isHapticFeedbackEnabled = false
    setOnLongClickListener { true }
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
            open(r.url.toString())
            return true
        }
        override fun onPageFinished(v: WebView, url: String?) = ready()
        override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { gone(); return true }
    }
}

/** Reads aloud with the voice of the device. Stops for a call. */
class Voice(private val context: Context, private val at: (Sentence) -> Unit, private val ended: (failed: Boolean) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private var tts: TextToSpeech? = null
    private var round = 0
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sound)
        .setOnAudioFocusChangeListener({ if (it < 0 && it != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) finish(false) }, main).build()

    fun read(list: List<Sentence>) {
        val mine = ++round
        val speaker = tts
        if (speaker != null) return say(speaker, list, mine)
        tts = TextToSpeech(context) { status ->
            main.post {
                val t = tts
                if (mine != round || t == null) return@post
                if (status != TextToSpeech.SUCCESS || t.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE) {
                    t.shutdown()
                    tts = null // perhaps the voice is installed until the next time
                    finish(true)
                } else say(t, list, mine)
            }
        }
    }

    private fun say(t: TextToSpeech, list: List<Sentence>, mine: Int) {
        if (list.isEmpty() || audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return finish(list.isNotEmpty())
        t.setAudioAttributes(sound)
        t.setSpeechRate(0.9f)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            private fun now(id: String, then: (Int) -> Unit) { main.post { if (mine == round) then(id.substringAfter(':').toInt()) } }
            override fun onStart(id: String) = now(id) { at(list[it]) }
            override fun onDone(id: String) = now(id) { if (it == list.lastIndex) finish(false) }
            @Deprecated("Deprecated in Java") override fun onError(id: String) = now(id) { finish(true) }
        })
        t.stop()
        list.forEachIndexed { i, s -> t.speak(s.text.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_ADD, null, "$mine:$i") }
    }

    private fun finish(failed: Boolean) {
        stop()
        ended(failed)
    }

    fun stop() {
        round++
        tts?.stop()
        audio.abandonAudioFocusRequest(focus)
    }

    fun close() {
        stop()
        tts?.shutdown()
        tts = null
    }
}

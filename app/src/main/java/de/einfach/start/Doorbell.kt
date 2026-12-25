package de.einfach.start

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The device's end of the doorbell of the video calls (server/README.md): stays connected, and connects again when the line is lost. */
class Doorbell(private val login: VideoLogin, private val scope: CoroutineScope, private val hear: (JSONObject) -> Unit, private val state: (Boolean) -> Unit) {
    private val client = OkHttpClient()
    private var line: WebSocket? = null
    private var closed = false
    private var answered = 0L
    private var pause = FIRST_PAUSE

    fun open() {
        if (closed || line != null) return
        answered = System.currentTimeMillis()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("type", "hello").put("auth", CallKeys.auth(login.key)).toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) = on(webSocket) {
                answered = System.currentTimeMillis()
                if (text == "pong") return@on
                val m = runCatching { JSONObject(text) }.getOrNull() ?: return@on
                Log.i(TAG, "bell: ${m.optString("type")}")
                if (m.optString("type") == "ready") { pause = FIRST_PAUSE; state(true) } else hear(m)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); lost(webSocket, "$code $reason", code in 4001..4003) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(webSocket, t.javaClass.simpleName, false)
        }
        val now = client.newWebSocket(Request.Builder().url("${login.url.replaceFirst("http", "ws")}/api/bell").build(), listener)
        line = now
        scope.launch {
            while (line === now) {
                delay(60_000)
                if (line !== now) return@launch
                if (System.currentTimeMillis() - answered > 130_000) { now.cancel(); lost(now, "silent", false) } else now.send("ping")
            }
        }
    }

    /** False if there is no line at the moment. */
    fun say(type: String, more: JSONObject.() -> Unit) = line?.send(JSONObject().put("type", type).apply(more).toString()) == true

    /** The internet is back: no need to wait any longer. */
    fun hurry() { pause = FIRST_PAUSE; open() }

    fun close() { closed = true; line?.close(1000, null); line = null }

    private fun on(from: WebSocket, what: () -> Unit) { scope.launch { if (from === line) what() } }

    /** [refused]: the key is not valid any more, or another device uses it. Asking again at once would not help. */
    private fun lost(from: WebSocket, why: String, refused: Boolean) = on(from) {
        Diary.note("Videoanruf", "KLINGEL GETRENNT: $why")
        line = null
        state(false)
        val wait = if (refused) LAST_PAUSE else pause
        pause = (pause * 2).coerceAtMost(LAST_PAUSE)
        scope.launch { delay(wait); open() }
    }

    private companion object {
        const val TAG = "Doorbell"
        const val FIRST_PAUSE = 3000L
        const val LAST_PAUSE = 60_000L
    }
}

/** The same things made of a secret as in server/public/keys.js: what the doorbell may know, and what it may not. */
object CallKeys {
    fun auth(secret: String) = derive(secret, "bell")
    fun call(secret: String, call: String) = derive(secret, "call $call")
    fun hash(auth: String) = MessageDigest.getInstance("SHA-256").digest(auth.toByteArray()).joinToString("") { "%02x".format(it) }
    fun new(): String = url64(ByteArray(24).also(SecureRandom()::nextBytes))

    private fun url64(b: ByteArray) = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    private fun derive(secret: String, purpose: String) = url64(hmac(hmac(ByteArray(32), secret.toByteArray()), purpose.toByteArray() + 1))
    private fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }
}

package de.einfach.videotest

import android.util.Base64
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
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The tablet's end of the doorbell (server/README.md): stays connected, and connects again when the line is lost. */
class Bell(private val address: String, private val secret: String, private val scope: CoroutineScope, private val hear: (JSONObject) -> Unit, private val state: (Boolean) -> Unit) {
    private val client = OkHttpClient()
    private var line: WebSocket? = null
    private var closed = false
    private var answered = 0L

    fun open() {
        if (closed) return
        answered = System.currentTimeMillis()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("type", "hello").put("auth", Keys.auth(secret)).toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) = on(webSocket) {
                answered = System.currentTimeMillis()
                if (text == "pong") return@on
                val m = JSONObject(text)
                Log.i(TAG, "bell: ${m.getString("type")}")
                if (m.getString("type") == "ready") state(true)
                hear(m)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); lost(webSocket, "$code $reason") }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(webSocket, "$t")
        }
        val now = client.newWebSocket(Request.Builder().url("$address/api/bell").build(), listener)
        line = now
        scope.launch {
            while (line === now) {
                delay(60_000)
                if (line !== now) return@launch
                if (System.currentTimeMillis() - answered > 130_000) { now.cancel(); lost(now, "silent") } else now.send("ping")
            }
        }
    }

    fun say(type: String, call: String) { line?.send(JSONObject().put("type", type).put("call", call).toString()) }

    fun close() { closed = true; line?.close(1000, null); line = null }

    private fun on(from: WebSocket, what: () -> Unit) { scope.launch { if (from === line) what() } }

    private fun lost(from: WebSocket, why: String) = on(from) {
        Log.w(TAG, "bell lost: $why")
        line = null
        state(false)
        scope.launch { delay(5000); if (line == null) open() }
    }
}

/** The same two things made of a secret as in server/public/keys.js. */
object Keys {
    fun auth(secret: String) = derive(secret, "bell")
    fun call(secret: String, call: String) = derive(secret, "call $call")

    private fun derive(secret: String, purpose: String): String {
        val key = hmac(ByteArray(32), secret.toByteArray())
        return Base64.encodeToString(hmac(key, purpose.toByteArray() + 1), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }
}

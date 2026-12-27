package com.hy320.launcher.remote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Liga o projetor ao site do controle no Cloudflare (https, link fixo, funciona de qualquer lugar).
 * O projetor abre a conexão (não precisa abrir portas no roteador) e responde aos pedidos do site
 * exatamente como responde na rede de casa: mesmo site, mesmas regras de liberação por código.
 */
class RelayClient(
    private val context: Context,
    private val handle: (HttpServer.Request) -> HttpServer.Response,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    private var socket: WebSocket? = null
    private var stopped = true
    private var backoff = 5_000L
    @Volatile private var lastPong = 0L
    @Volatile var connected = false
        private set

    fun start() {
        if (!stopped) return
        stopped = false
        connect()
        main.postDelayed(heartbeat, 30_000)
    }

    fun stop() {
        stopped = true
        main.removeCallbacksAndMessages(null)
        socket?.close(1000, "parado")
        socket = null
        connected = false
    }

    private fun connect() {
        if (stopped) return
        val url = "wss://$HOST/r/${room(context)}/projector?key=${key(context)}"
        socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
    }

    private fun reconnectLater() {
        connected = false
        if (stopped) return
        main.removeCallbacks(reconnect)
        main.postDelayed(reconnect, backoff)
        backoff = (backoff * 2).coerceAtMost(60_000L)
    }

    private val reconnect = Runnable { connect() }

    /** "ping" a cada 30 s; se o Cloudflare parar de responder, reconecta. */
    private val heartbeat = object : Runnable {
        override fun run() {
            if (stopped) return
            val s = socket
            if (connected && s != null) {
                if (System.currentTimeMillis() - lastPong > 75_000) {
                    s.cancel()
                } else {
                    s.send("ping")
                }
            }
            main.postDelayed(this, 30_000)
        }
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            connected = true
            backoff = 5_000L
            lastPong = System.currentTimeMillis()
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (text == "pong") {
                lastPong = System.currentTimeMillis()
                return
            }
            lastPong = System.currentTimeMillis()
            pool.execute { answer(webSocket, text) }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (webSocket === socket) reconnectLater()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (webSocket === socket) reconnectLater()
        }
    }

    private fun answer(ws: WebSocket, text: String) {
        val m = try {
            JSONObject(text)
        } catch (e: Exception) {
            return
        }
        val target = m.optString("path", "/")
        val q = target.indexOf('?')
        val path = if (q >= 0) target.substring(0, q) else target
        val query = if (q < 0) emptyMap() else target.substring(q + 1).split('&').mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else URLDecoder.decode(it.substring(0, i), "UTF-8") to URLDecoder.decode(it.substring(i + 1), "UTF-8")
        }.toMap()
        val request = HttpServer.Request(
            method = m.optString("method", "GET").uppercase(),
            path = path,
            query = query,
            headers = mapOf("x-token" to m.optString("token")),
            body = m.optString("body"),
            remote = "nuvem",
        )
        val response = try {
            handle(request)
        } catch (e: Exception) {
            HttpServer.Response.json(500, "{\"ok\":false,\"message\":\"Erro no projetor\"}")
        }
        val isText = response.type.startsWith("text") || response.type.contains("json")
        val reply = JSONObject()
            .put("id", m.optString("id"))
            .put("status", response.status)
            .put("type", response.type)
            .put("cache", response.cache)
            .put("b64", !isText)
            .put("body", if (isText) String(response.body, Charsets.UTF_8) else Base64.encodeToString(response.body, Base64.NO_WRAP))
        ws.send(reply.toString())
    }

    companion object {
        const val HOST = "hy320.painel-pessoal.workers.dev"
        private const val LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val random = SecureRandom()

        private fun prefs(context: Context) = context.getSharedPreferences("remote", Context.MODE_PRIVATE)

        /** Código de 8 letras/números do projetor no site (ex.: K7P2QX9M). */
        fun room(context: Context): String {
            val p = prefs(context)
            p.getString("room", null)?.let { return it }
            val code = (1..8).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("")
            p.edit().putString("room", code).apply()
            return code
        }

        /** Senha secreta do projetor (nunca aparece na tela): impede outro aparelho de se passar por ele. */
        private fun key(context: Context): String {
            val p = prefs(context)
            p.getString("relayKey", null)?.let { return it }
            val bytes = ByteArray(24).also { random.nextBytes(it) }
            val key = bytes.joinToString("") { "%02x".format(it) }
            p.edit().putString("relayKey", key).apply()
            return key
        }

        fun link(context: Context) = "https://$HOST/${room(context)}"
    }
}

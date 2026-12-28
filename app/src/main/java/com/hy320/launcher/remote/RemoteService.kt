package com.hy320.launcher.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import com.hy320.launcher.BuildConfig
import com.hy320.launcher.DefaultHome
import com.hy320.launcher.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.Inet4Address

/**
 * Controle pela rede: site para iPhone/computador e comandos de voz.
 * Fica ligado em segundo plano (serviço em primeiro plano) para funcionar mesmo com o YouTube aberto.
 */
class RemoteService : Service() {

    private lateinit var server: HttpServer
    private var relay: RelayClient? = null
    private lateinit var commands: RemoteCommands
    private lateinit var voice: VoiceCommands
    private val main = Handler(Looper.getMainLooper())
    private var nsd: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null
    private val iconCache = HashMap<String, ByteArray>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        recordCrashes(this)
        startForeground(NOTIFICATION_ID, notification())
        commands = RemoteCommands(this)
        voice = VoiceCommands(commands) { RemoteAccess.wakeWord(this) }
        RemoteAccess.onCodeCreated = { code, name -> main.post { showCode(code, name) } }
        RemoteAccess.onPaired = { main.post { PairActivity.close() } }
        server = HttpServer(PORT, ::handle)
        server.start()
        announce()
        // Site no Cloudflare: o projetor se conecta sozinho (https, link fixo).
        relay = RelayClient(this, ::handle).also { it.start() }
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!server.isRunning) server.start()
        if (intent?.action == ACTION_APPS_CHANGED) {
            commands.invalidateApps()
            iconCache.clear()
        }
        scheduleKeepAlive(this)
        return START_STICKY
    }

    override fun onDestroy() {
        relay?.stop()
        if (instance === this) instance = null
        server.stop()
        nsdListener?.let { try { nsd?.unregisterService(it) } catch (e: Exception) {} }
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Controle pela rede", NotificationManager.IMPORTANCE_MIN)
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("HY320 Home: controle pela rede ativo")
            .setContentText(address(this) ?: "Sem Wi-Fi")
            .setOngoing(true)
            .build()
    }

    /** Anuncia o projetor na rede (o app Android encontra sozinho, sem digitar IP). */
    private fun announce() {
        try {
            val info = NsdServiceInfo().apply {
                serviceName = "HY320"
                serviceType = SERVICE_TYPE
                port = PORT
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) = Unit
                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
            }
            nsd = getSystemService(NsdManager::class.java)
            nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            nsdListener = listener
        } catch (e: Exception) {
        }
    }

    private fun showCode(code: String, name: String) {
        // A tela do código abre por cima de qualquer app (a tela inicial tem essa permissão);
        // o aviso curto é a reserva caso o Android não deixe.
        // O Android às vezes bloqueia a tela sem avisar, então o aviso curto aparece sempre também.
        PairActivity.show(this, code, name)
        Toast.makeText(this, "Código para \"$name\": $code", Toast.LENGTH_LONG).show()
    }

    // ---------- Rotas ----------

    private fun handle(r: HttpServer.Request): HttpServer.Response {
        val path = r.path
        if (r.method == "GET" && (path == "/" || path == "/index.html")) return asset("web/index.html", "text/html; charset=utf-8")
        if (r.method == "GET" && path == "/manifest.json") return asset("web/manifest.json", "application/manifest+json")
        if (r.method == "GET" && path == "/icon.png") return HttpServer.Response(200, "image/png", appIcon(), cache = true)
        if (!path.startsWith("/api/")) return HttpServer.Response.json(404, "{\"ok\":false}")

        val body = try {
            if (r.body.isBlank()) JSONObject() else JSONObject(r.body)
        } catch (e: Exception) {
            JSONObject()
        }
        val token = r.headers["x-token"]?.takeIf { it.isNotBlank() } ?: r.query["t"]
        val device = RemoteAccess.check(this, token)

        // Rotas abertas: informações e pareamento.
        when (path) {
            "/api/info" -> return ok(JSONObject().apply {
                put("name", "HY320")
                put("version", BuildConfig.VERSION_CODE)
                put("paired", device != null)
                put("owner", device?.owner == true)
                put("device", device?.name ?: "")
                put("isHome", DefaultHome.isDefault(this@RemoteService))
                put("wake", RemoteAccess.wakeWord(this@RemoteService))
                put("address", address(this@RemoteService) ?: "")
                put("cloud", RelayClient.link(this@RemoteService))
                put("room", RelayClient.room(this@RemoteService))
                put("cloudOnline", cloudConnected)
                put("notes", notes())
                put("uptimeMin", (android.os.SystemClock.elapsedRealtime() - startedAt) / 60_000)
                getSharedPreferences("remote", Context.MODE_PRIVATE).getString("lastCrash", null)?.let { put("lastCrash", it) }
                if (device != null) put("volume", commands.volumePercent())
            })
            "/api/pair/start" -> {
                RemoteAccess.startPairing(body.optString("name", "Aparelho"))
                return ok(JSONObject().put("message", "Digite o código que apareceu no projetor"))
            }
            "/api/pair/finish" -> {
                val newToken = RemoteAccess.finishPairing(this, body.optString("name"), body.optString("code"))
                    ?: return HttpServer.Response.json(403, "{\"ok\":false,\"message\":\"Código errado ou vencido. Peça outro.\"}")
                return ok(JSONObject().put("token", newToken).put("message", "Aparelho liberado ✓"))
            }
        }

        if (device == null) return HttpServer.Response.json(401, "{\"ok\":false,\"message\":\"Aparelho não liberado\"}")

        return when (path) {
            "/api/apps" -> {
                val list = JSONArray()
                commands.apps().forEach { list.put(JSONObject().put("label", it.label).put("pkg", it.packageName)) }
                ok(JSONObject().put("apps", list))
            }
            "/api/icon" -> HttpServer.Response(200, "image/png", icon(r.query["pkg"].orEmpty()), cache = true)
            "/api/cmd" -> result(run(body.optString("action"), body.optString("value")))
            "/api/youtube" -> {
                // Resultados da pesquisa para o site mostrar com miniaturas (o projetor também mostra).
                val list = JSONArray()
                try {
                    YoutubeResultsActivity.search(r.query["q"].orEmpty()).forEach {
                        list.put(JSONObject().put("id", it.id).put("title", it.title).put("channel", it.channel).put("length", it.length))
                    }
                    ok(JSONObject().put("videos", list))
                } catch (e: Exception) {
                    HttpServer.Response.json(200, "{\"ok\":false,\"message\":\"Não consegui pesquisar agora\"}")
                }
            }
            "/api/say" -> {
                // O celular/site manda as várias opções que o reconhecimento ouviu; usa a mais provável.
                val options = mutableListOf(body.optString("text"))
                body.optJSONArray("alternatives")?.let { arr -> for (i in 0 until arr.length()) options += arr.optString(i) }
                val text = voice.best(options)
                val res = voice.run(text)
                // Mostra no projetor também o que o assistente entendeu e fez.
                val wake = RemoteAccess.wakeWord(this)
                main.post { Toast.makeText(this, "$wake: ${res.message}", Toast.LENGTH_SHORT).show() }
                result(res, text)
            }
            "/api/settings" -> {
                val wake = body.optString("wake")
                if (wake.isNotEmpty() && !RemoteAccess.setWakeWord(this, wake)) {
                    HttpServer.Response.json(400, "{\"ok\":false,\"message\":\"Use de 2 a 20 letras, sem números\"}")
                } else {
                    ok(JSONObject().put("wake", RemoteAccess.wakeWord(this)).put("message", "Agora me chame de ${RemoteAccess.wakeWord(this)}"))
                }
            }
            "/api/devices" -> {
                val list = JSONArray()
                RemoteAccess.devices(this).forEach {
                    list.put(JSONObject().put("id", it.id).put("name", it.name).put("owner", it.owner)
                        .put("you", it.id == device.id).put("lastSeen", it.lastSeen))
                }
                ok(JSONObject().put("devices", list).put("youAreOwner", device.owner))
            }
            "/api/devices/remove" -> {
                val id = body.optString("id")
                if (!device.owner && id != device.id) {
                    HttpServer.Response.json(403, "{\"ok\":false,\"message\":\"Só o dono pode remover outros aparelhos\"}")
                } else {
                    RemoteAccess.remove(this, id)
                    ok(JSONObject().put("message", "Aparelho removido"))
                }
            }
            else -> HttpServer.Response.json(404, "{\"ok\":false}")
        }
    }

    private fun run(action: String, value: String): RemoteCommands.Result {
        // Estes rodam fora da thread principal: setas e "tocar" (que busca o vídeo na internet).
        when (action) {
            "key" -> return commands.key(value)
            "play_youtube" -> return commands.playYoutube(value)
            "play_video" -> return if (YoutubeResultsActivity.playVideo(this, value)) RemoteCommands.Result(true, "Tocando no YouTube")
                else RemoteCommands.Result(false, "Não consegui abrir o vídeo")
        }
        return onMain {
            when (action) {
                "home" -> commands.home()
                "hdmi" -> commands.hdmi()
                "youtube" -> commands.youtube()
                "netflix" -> commands.netflix()
                "open" -> commands.openPackage(value)
                "search_youtube" -> commands.searchYoutube(value)
                "search_netflix" -> commands.searchNetflix(value)
                "settings" -> commands.settings()
                "media" -> commands.media(value)
                "volume" -> commands.volume(value)
                else -> RemoteCommands.Result(false, "Comando desconhecido")
            }
        }
    }

    /** Abrir telas é mais confiável pela thread principal. */
    private fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val lock = Object()
        var value: Result<T>? = null
        main.post {
            val v = runCatching(block)
            synchronized(lock) {
                value = v
                lock.notifyAll()
            }
        }
        synchronized(lock) {
            val until = System.currentTimeMillis() + 5000
            while (value == null && System.currentTimeMillis() < until) lock.wait(200)
        }
        return value?.getOrThrow() ?: throw IllegalStateException("tempo esgotado")
    }

    /** "O que mudou" desta versão: gravado dentro do app pelo GitHub na hora de publicar. */
    private fun notes(): String = try {
        assets.open("notes.txt").bufferedReader().use { it.readText() }.trim()
    } catch (e: Exception) {
        ""
    }

    private fun ok(json: JSONObject) = HttpServer.Response.json(200, json.put("ok", true).toString())

    private fun result(r: RemoteCommands.Result, heard: String? = null): HttpServer.Response {
        val json = JSONObject().put("ok", r.ok).put("message", r.message)
        if (heard != null) json.put("heard", heard)
        return HttpServer.Response.json(200, json.toString())
    }

    private fun asset(name: String, type: String): HttpServer.Response = try {
        HttpServer.Response(200, type, assets.open(name).use { it.readBytes() })
    } catch (e: Exception) {
        HttpServer.Response.json(404, "{\"ok\":false}")
    }

    private fun png(drawable: android.graphics.drawable.Drawable, size: Int): ByteArray {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable
        copy.setBounds(0, 0, size, size)
        copy.draw(canvas)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun icon(pkg: String): ByteArray = synchronized(iconCache) {
        iconCache.getOrPut(pkg) {
            try {
                png(packageManager.getApplicationIcon(pkg), 96)
            } catch (e: Exception) {
                png(getDrawable(R.drawable.ic_launcher)!!, 96)
            }
        }
    }

    private fun appIcon(): ByteArray = synchronized(iconCache) {
        iconCache.getOrPut("__app") { png(getDrawable(R.drawable.ic_launcher)!!, 192) }
    }

    companion object {
        const val PORT = 8320
        const val SERVICE_TYPE = "_hy320._tcp."
        const val ACTION_APPS_CHANGED = "com.hy320.launcher.APPS_CHANGED"
        private const val CHANNEL = "remote"
        private const val NOTIFICATION_ID = 320

        @Volatile private var instance: RemoteService? = null
        private val startedAt = android.os.SystemClock.elapsedRealtime()
        private const val KEEP_ALIVE_MS = 5 * 60 * 1000L
        @Volatile private var crashHookInstalled = false

        /**
         * Vigia: a cada 5 minutos o Android chama o serviço de novo. Se o sistema tiver fechado a
         * HY320 Home (pouca memória, atualização), ele volta sozinho e o site continua funcionando.
         */
        fun scheduleKeepAlive(context: Context) {
            try {
                val alarms = context.getSystemService(android.app.AlarmManager::class.java) ?: return
                val pi = android.app.PendingIntent.getForegroundService(
                    context, 320, Intent(context, RemoteService::class.java).setAction("keepalive"),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                )
                val at = System.currentTimeMillis() + KEEP_ALIVE_MS
                val exact = android.os.Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
                if (exact) alarms.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
                else alarms.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
            } catch (e: Exception) {
            }
        }

        /** Guarda o motivo se o app travar, para dar para ver depois pelo /api/info. */
        private fun recordCrashes(context: Context) {
            if (crashHookInstalled) return
            crashHookInstalled = true
            val app = context.applicationContext
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    val trace = android.util.Log.getStackTraceString(error).take(1500)
                    val stamp = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("pt", "BR")).format(java.util.Date())
                    app.getSharedPreferences("remote", Context.MODE_PRIVATE).edit()
                        .putString("lastCrash", "$stamp v${BuildConfig.VERSION_CODE} [${thread.name}] $trace").commit()
                } catch (e: Throwable) {
                }
                previous?.uncaughtException(thread, error)
            }
        }

        /** O projetor está conectado ao site do Cloudflare agora? */
        val cloudConnected get() = instance?.relay?.connected == true

        fun start(context: Context, action: String? = null) {
            try {
                context.startForegroundService(Intent(context, RemoteService::class.java).setAction(action))
            } catch (e: Exception) {
            }
        }

        /** Endereço do site do controle, ex.: http://192.168.1.12:8320 */
        fun address(context: Context): String? {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val network = cm.activeNetwork ?: return null
            val ip = cm.getLinkProperties(network)?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress ?: return null
            return "http://$ip:$PORT"
        }
    }
}

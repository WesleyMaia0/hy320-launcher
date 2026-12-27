package com.hy320.controle

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Fala com a HY320 Home pelo Wi-Fi (voz, abrir apps, pesquisar). Acha o projetor sozinho na rede
 * e guarda o "crachá" (token) que o projetor deu quando este celular foi liberado.
 */
object Net {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("rede", Context.MODE_PRIVATE)

    var base: String?
        get() = prefs().getString("base", null)
        set(v) = prefs().edit().putString("base", v).apply()

    var token: String?
        get() = prefs().getString("token", null)
        set(v) = prefs().edit().putString("token", v).apply()

    /** Endereço do projetor pela internet (site do Cloudflare): reserva quando o Wi-Fi falha. */
    var cloud: String?
        get() = prefs().getString("cloud", null)
        set(v) = prefs().edit().putString("cloud", v).apply()

    const val CLOUD_HOST = "https://hy320.painel-pessoal.workers.dev"

    /** Código do controle (8 letras/números que aparecem na tela do projetor). */
    fun setRoom(code: String) {
        val c = code.uppercase().replace(Regex("[^A-Z0-9]"), "")
        if (c.length == 8) cloud = "$CLOUD_HOST/r/$c"
    }

    val known get() = base != null || cloud != null
    val ready get() = known && token != null

    @Volatile private var localFailedAt = 0L
    @Volatile private var searching = false

    /** Procura o projetor no Wi-Fi em segundo plano, sem perguntar nada (o IP pode ter mudado). */
    fun refreshLocal() {
        if (searching) return
        searching = true
        main.post {
            find { found ->
                searching = false
                if (found != null) {
                    base = found
                    localFailedAt = 0
                }
            }
        }
    }

    /** Nome do assistente (padrão "Jarvis"); o projetor guarda o oficial. */
    var wake: String
        get() = prefs().getString("wake", "Jarvis") ?: "Jarvis"
        set(v) = prefs().edit().putString("wake", v).apply()

    /**
     * Acha o projetor: primeiro pelo anúncio na rede; se o roteador ou o celular bloquear,
     * testa todos os endereços do Wi-Fi (leva poucos segundos).
     */
    fun find(done: (String?) -> Unit) {
        discover { found ->
            if (found != null) done(found) else io.execute {
                val result = scan()
                main.post { done(result) }
            }
        }
    }

    private fun scan(): String? {
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
        val network = cm.activeNetwork ?: return null
        val mine = cm.getLinkProperties(network)?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress ?: return null
        val prefix = mine.substringBeforeLast('.')
        val pool = Executors.newFixedThreadPool(48)
        val found = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val tasks = (1..254).map { i ->
            pool.submit {
                if (found.get() != null) return@submit
                val root = "http://$prefix.$i:8320"
                try {
                    val c = URL("$root/api/info").openConnection() as HttpURLConnection
                    c.connectTimeout = 700
                    c.readTimeout = 1500
                    val text = c.inputStream.bufferedReader().use { it.readText() }
                    if (text.contains("HY320")) found.compareAndSet(null, root)
                } catch (e: Exception) {
                }
            }
        }
        tasks.forEach {
            try {
                it.get()
            } catch (e: Exception) {
            }
        }
        pool.shutdownNow()
        return found.get()
    }

    /** Procura o projetor na rede por até 6 segundos. */
    fun discover(done: (String?) -> Unit) {
        val nsd = app.getSystemService(NsdManager::class.java)
        var finished = false
        fun finish(result: String?) {
            if (finished) return
            finished = true
            main.post { done(result) }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = finish(null)
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                nsd.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val host = info.host?.hostAddress ?: return
                        if (host.contains(':')) return // só IPv4
                        finish("http://$host:${info.port}")
                    }
                })
            }
        }
        try {
            nsd.discoverServices("_hy320._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            finish(null)
            return
        }
        main.postDelayed({
            try {
                nsd.stopServiceDiscovery(listener)
            } catch (e: Exception) {
            }
            finish(null)
        }, 6000)
    }

    /**
     * Chama a API do projetor em segundo plano; a resposta volta na thread principal.
     * Tenta pelo Wi-Fi; se não responder, usa a internet (Cloudflare) na hora e procura o
     * projetor de novo no Wi-Fi em segundo plano. A pessoa não precisa digitar IP.
     */
    fun call(path: String, body: JSONObject?, done: (Int, JSONObject) -> Unit) {
        io.execute {
            val local = base
            val remote = cloud
            // Se o Wi-Fi falhou há menos de 1 minuto, vai direto pela internet.
            val skipLocal = remote != null && System.currentTimeMillis() - localFailedAt < 60_000
            var result: Pair<Int, JSONObject>? = null
            if (local != null && !skipLocal) {
                result = request(local + path, body, 2500)
                if (result.first == 0) {
                    localFailedAt = System.currentTimeMillis()
                    refreshLocal()
                }
            }
            if ((result == null || result.first == 0) && remote != null) {
                result = request(remote + path, body, 6000)
                if (local == null) refreshLocal()
            }
            val (code, json) = result ?: (0 to JSONObject().put("message", "Procurando o projetor…"))
            if (code == 0) json.put("message", "O projetor não respondeu. Ele está ligado?")
            if (code == 200 && path == "/api/info") json.optString("room").takeIf { it.length == 8 }?.let { setRoom(it) }
            main.post { done(code, json) }
        }
    }

    private fun request(url: String, body: JSONObject?, timeout: Int): Pair<Int, JSONObject> = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeout
        c.readTimeout = 12000
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("X-Token", token.orEmpty())
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
        // O Cloudflare responde 503 quando o projetor está desligado: conta como "sem resposta".
        if (code == 503) 0 to JSONObject() else code to (try { JSONObject(text) } catch (e: Exception) { JSONObject() })
    } catch (e: Exception) {
        0 to JSONObject()
    }
}

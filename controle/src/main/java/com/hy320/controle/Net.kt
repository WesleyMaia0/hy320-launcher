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

    val ready get() = base != null && token != null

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

    /** Chama a API do projetor em segundo plano; a resposta volta na thread principal. */
    fun call(path: String, body: JSONObject?, base: String? = this.base, done: (Int, JSONObject) -> Unit) {
        val root = base ?: return done(0, JSONObject().put("message", "Projetor não encontrado"))
        io.execute {
            var code = 0
            val json = try {
                val c = URL(root + path).openConnection() as HttpURLConnection
                c.connectTimeout = 3000
                c.readTimeout = 8000
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("X-Token", token.orEmpty())
                if (body != null) {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
            } catch (e: Exception) {
                JSONObject().put("message", "Sem conexão com o projetor (mesmo Wi-Fi?)")
            }
            main.post { done(code, json) }
        }
    }
}

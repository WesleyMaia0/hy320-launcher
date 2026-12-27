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

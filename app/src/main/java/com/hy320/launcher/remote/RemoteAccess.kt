package com.hy320.launcher.remote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Quem pode controlar o projetor pela rede.
 * Um aparelho novo só entra digitando o código que aparece NA TELA do projetor
 * (só quem está na sala vê). O primeiro aparelho liberado vira o "dono" e pode remover os outros.
 */
object RemoteAccess {

    class Device(val id: String, val name: String, val owner: Boolean, val createdAt: Long, val lastSeen: Long)

    private val random = SecureRandom()
    private const val PREFS = "remote"
    private const val CODE_TTL_MS = 2 * 60 * 1000L

    @Volatile private var code: String? = null
    @Volatile private var codeFor: String = ""
    @Volatile private var codeUntil = 0L
    @Volatile private var attempts = 0

    /** Chamado quando um código novo deve aparecer na tela do projetor. */
    var onCodeCreated: ((code: String, deviceName: String) -> Unit)? = null
    var onPaired: (() -> Unit)? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(context: Context): JSONArray = try {
        JSONArray(prefs(context).getString("devices", "[]"))
    } catch (e: Exception) {
        JSONArray()
    }

    private fun save(context: Context, list: JSONArray) {
        prefs(context).edit().putString("devices", list.toString()).apply()
    }

    private fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun newToken(): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun devices(context: Context): List<Device> {
        val list = load(context)
        return (0 until list.length()).map {
            val o = list.getJSONObject(it)
            Device(o.getString("id"), o.optString("name", "Aparelho"), o.optBoolean("owner"), o.optLong("created"), o.optLong("seen"))
        }
    }

    /** Devolve o aparelho dono deste token (e anota que ele foi visto), ou nulo. */
    @Synchronized
    fun check(context: Context, token: String?): Device? {
        if (token.isNullOrBlank()) return null
        val h = hash(token)
        val list = load(context)
        for (i in 0 until list.length()) {
            val o = list.getJSONObject(i)
            if (o.optString("hash") == h) {
                val now = System.currentTimeMillis()
                if (now - o.optLong("seen") > 60_000) {
                    o.put("seen", now)
                    save(context, list)
                }
                return Device(o.getString("id"), o.optString("name"), o.optBoolean("owner"), o.optLong("created"), now)
            }
        }
        return null
    }

    /** Gera um código de 4 dígitos e mostra na tela do projetor. */
    @Synchronized
    fun startPairing(deviceName: String) {
        val c = (1000 + random.nextInt(9000)).toString()
        code = c
        codeFor = deviceName.take(40)
        codeUntil = System.currentTimeMillis() + CODE_TTL_MS
        attempts = 0
        onCodeCreated?.invoke(c, codeFor)
    }

    /** @return o token do aparelho liberado, ou nulo se o código estiver errado ou vencido. */
    @Synchronized
    fun finishPairing(context: Context, deviceName: String, typed: String): String? {
        val current = code ?: return null
        if (System.currentTimeMillis() > codeUntil) {
            code = null
            return null
        }
        if (typed.trim() != current) {
            attempts++
            if (attempts >= 5) code = null // muitas tentativas: precisa pedir outro código
            return null
        }
        code = null
        val token = newToken()
        val list = load(context)
        val now = System.currentTimeMillis()
        list.put(JSONObject().apply {
            put("id", newToken().take(8))
            put("name", deviceName.ifBlank { codeFor }.take(40))
            put("hash", hash(token))
            put("owner", list.length() == 0)
            put("created", now)
            put("seen", now)
        })
        save(context, list)
        onPaired?.invoke()
        return token
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        val list = load(context)
        val kept = JSONArray()
        var removedOwner = false
        for (i in 0 until list.length()) {
            val o = list.getJSONObject(i)
            if (o.getString("id") == id) removedOwner = o.optBoolean("owner") else kept.put(o)
        }
        // Se o dono saiu, o aparelho mais antigo que sobrou vira o novo dono.
        if (removedOwner && kept.length() > 0) kept.getJSONObject(0).put("owner", true)
        save(context, kept)
    }

    fun removeAll(context: Context) = save(context, JSONArray())

    /** Nome do assistente de voz (padrão "Jarvis"), igual no site e no app do celular. */
    fun wakeWord(context: Context): String = prefs(context).getString("wake", "Jarvis") ?: "Jarvis"

    fun setWakeWord(context: Context, name: String): Boolean {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.length !in 2..20 || !clean.all { it.isLetter() || it == ' ' }) return false
        prefs(context).edit().putString("wake", clean.replaceFirstChar { it.uppercase() }).apply()
        return true
    }
}

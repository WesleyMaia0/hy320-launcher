package com.hy320.launcher

import android.content.Context

/** O que a pessoa personalizou na tela inicial: destaques fixados e apps ocultos. */
object HomePrefs {

    /** Chaves especiais: "hdmi", "youtube" e "netflix"; as demais são nomes de pacote. */
    val DEFAULT_PINNED = listOf("hdmi", "youtube", "netflix")

    private fun prefs(context: Context) = context.getSharedPreferences("hy320", Context.MODE_PRIVATE)

    fun pinned(context: Context): MutableList<String> {
        val raw = prefs(context).getString("pinned", null) ?: return DEFAULT_PINNED.toMutableList()
        return raw.split(',').filter { it.isNotBlank() }.toMutableList()
    }

    fun setPinned(context: Context, keys: List<String>) {
        prefs(context).edit().putString("pinned", keys.joinToString(",")).apply()
    }

    fun hidden(context: Context): MutableSet<String> =
        prefs(context).getString("hidden", "")!!.split(',').filter { it.isNotBlank() }.toMutableSet()

    fun setHidden(context: Context, packages: Set<String>) {
        prefs(context).edit().putString("hidden", packages.joinToString(",")).apply()
    }
}

package com.hy320.launcher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Guardião da tela inicial. Recebe só o nome do app que veio para a frente
 * (não lê o conteúdo da tela). Se for a tela inicial antiga do fabricante,
 * reabre a HY320 Home.
 */
class HomeGuardService : AccessibilityService() {

    private var otherLaunchers: Set<String> = emptySet()
    private var launchersLoadedAt = 0L
    private var lastBringBack = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        loadLaunchers()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val now = System.currentTimeMillis()
        if (now - launchersLoadedAt > 60_000L) loadLaunchers()
        if (pkg !in otherLaunchers || now - lastBringBack < 700L) return
        lastBringBack = now
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (e: Exception) {
            // sem permissão para abrir agora; tenta no próximo evento
        }
    }

    override fun onInterrupt() = Unit

    private fun loadLaunchers() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        otherLaunchers = packageManager.queryIntentActivities(home, 0)
            .map { it.activityInfo.packageName }
            .toSet() - packageName - IGNORED
        launchersLoadedAt = System.currentTimeMillis()
    }

    companion object {
        // As configurações também têm uma "tela inicial" de emergência; não é a tela antiga.
        private val IGNORED = setOf("com.android.tv.settings", "com.android.settings", "com.android.provision")

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val me = ComponentName(context, HomeGuardService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}

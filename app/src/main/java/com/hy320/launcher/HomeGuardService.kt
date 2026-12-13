package com.hy320.launcher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Guardião da tela inicial.
 * 1. Se a tela inicial antiga do fabricante vier para a frente, reabre a HY320 Home.
 * 2. Quando a pessoa pede uma atualização da HY320 Home pela nossa tela, confirma
 *    sozinho o aviso "Instalar" do Android. Só olha a janela do instalador do sistema.
 */
class HomeGuardService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var otherLaunchers: Set<String> = emptySet()
    private var launchersLoadedAt = 0L
    private var lastBringBack = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        loadLaunchers()
        // O Android religa o guardião logo depois de uma atualização: se a tela antiga
        // estiver na frente nesse momento, volta para a HY320 Home.
        handler.postDelayed({
            val front = rootInActiveWindow?.packageName?.toString()
            if (front != null && front in otherLaunchers) bringBack()
        }, 1_500L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg in INSTALLERS) {
            confirmOwnUpdate()
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (System.currentTimeMillis() - launchersLoadedAt > 60_000L) loadLaunchers()
        if (pkg in otherLaunchers) bringBack()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun bringBack() {
        val now = System.currentTimeMillis()
        if (now - lastBringBack < 700L) return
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

    /** Clica em "Instalar" no aviso do Android, só para a atualização da HY320 Home pedida pela pessoa. */
    private fun confirmOwnUpdate() {
        if (System.currentTimeMillis() > UpdateInstaller.autoConfirmUntil) return
        val root = rootInActiveWindow ?: return
        if ((root.packageName?.toString() ?: "") !in INSTALLERS) return
        // O aviso precisa ser da HY320 Home, e de mais nenhum app.
        if (root.findAccessibilityNodeInfosByText(getString(R.string.app_name)).isNullOrEmpty()) return

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        for (id in BUTTON_IDS) candidates += root.findAccessibilityNodeInfosByViewId(id).orEmpty()
        for (label in BUTTON_LABELS) candidates += root.findAccessibilityNodeInfosByText(label).orEmpty()

        val button = candidates.firstOrNull { node ->
            node.isClickable && node.isEnabled &&
                (node.viewIdResourceName?.endsWith(":id/ok_button") == true ||
                    (node.text?.toString()?.trim()?.lowercase() ?: "") in BUTTON_LABELS)
        } ?: return
        if (button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            UpdateInstaller.autoConfirmUntil = 0L
        }
    }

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
        private val INSTALLERS = setOf("com.android.packageinstaller", "com.google.android.packageinstaller")
        private val BUTTON_IDS = listOf(
            "com.android.packageinstaller:id/ok_button",
            "com.google.android.packageinstaller:id/ok_button",
            "android:id/button1",
        )
        private val BUTTON_LABELS = listOf("instalar", "install", "atualizar", "update")

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val me = ComponentName(context, HomeGuardService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}

package com.hy320.launcher

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast

/** Atalhos para telas do sistema que o fabricante esconde. */
object SystemScreens {

    private const val TV_SETTINGS = "com.android.tv.settings"
    private val tvSettings = ComponentName(TV_SETTINGS, "$TV_SETTINGS.MainSettings")

    fun openTvSettings(context: Context) {
        open(context, Intent().setComponent(tvSettings), Intent(Settings.ACTION_SETTINGS))
    }

    fun openDeveloperOptions(context: Context) {
        open(
            context,
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            Intent().setComponent(tvSettings),
        )
    }

    /** Abre uma tela específica do sistema; se não existir, abre as configurações completas. */
    fun openSetting(context: Context, action: String) {
        open(context, Intent(action), Intent().setComponent(tvSettings), Intent(Settings.ACTION_SETTINGS))
    }

    fun openAppDetails(context: Context, packageName: String) {
        open(
            context,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
            Intent().setComponent(tvSettings),
        )
    }

    /**
     * O projetor tem dois apps "Configurações". Sem escolher, o Android pergunta
     * "Complete a ação usando". Escolhe sempre o do Android TV, que tem todas as telas
     * (inclusive Acessibilidade); o outro só se for o único que abre aquela tela.
     */
    private fun preferTvSettings(context: Context, intent: Intent) {
        if (intent.component != null || intent.`package` != null) return
        val options = context.packageManager.queryIntentActivities(intent, 0)
        if (options.size < 2) return
        val pick = options.firstOrNull { it.activityInfo.packageName == TV_SETTINGS }
            ?: options.firstOrNull { it.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 }
            ?: return
        intent.setClassName(pick.activityInfo.packageName, pick.activityInfo.name)
    }

    /** Acessibilidade (para ligar o guardião), indo direto pelo app de configurações do Android TV. */
    fun openAccessibility(context: Context) {
        open(
            context,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).setPackage(TV_SETTINGS),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent().setClassName(TV_SETTINGS, "$TV_SETTINGS.accessibility.AccessibilityActivity"),
            Intent().setComponent(tvSettings),
        )
    }

    /** Permissão "Sobrepor a outros apps": deixa a HY320 Home reabrir sozinha depois de atualizar. */
    fun openOverlayPermission(context: Context) {
        val uri = Uri.fromParts("package", context.packageName, null)
        open(
            context,
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, uri),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri),
        )
    }

    private fun open(context: Context, vararg intents: Intent) {
        for (intent in intents) {
            // Aberto a partir de uma tela nossa, fica na mesma tarefa:
            // o Voltar retorna para a HY320 Home, e não para a tela do fabricante.
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            preferTvSettings(context, intent)
            try {
                context.startActivity(intent)
                return
            } catch (e: Exception) {
                continue
            }
        }
        Toast.makeText(context, "Tela indisponível neste projetor", Toast.LENGTH_SHORT).show()
    }
}

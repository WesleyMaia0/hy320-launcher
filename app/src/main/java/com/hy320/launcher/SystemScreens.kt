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

    private val tvSettings = ComponentName("com.android.tv.settings", "com.android.tv.settings.MainSettings")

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

    private fun open(context: Context, vararg intents: Intent) {
        for (intent in intents) {
            // Aberto a partir de uma tela nossa, fica na mesma tarefa:
            // o Voltar retorna para a HY320 Home, e não para a tela do fabricante.
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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

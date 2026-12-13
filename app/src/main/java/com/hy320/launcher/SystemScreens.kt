package com.hy320.launcher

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
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
                continue
            }
        }
        Toast.makeText(context, "Tela indisponível neste projetor", Toast.LENGTH_SHORT).show()
    }
}

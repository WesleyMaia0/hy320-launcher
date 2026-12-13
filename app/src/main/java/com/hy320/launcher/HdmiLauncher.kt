package com.hy320.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager

/**
 * Abre a entrada HDMI.
 * 1º tenta as entradas HDMI registradas no Android (TvInputManager).
 * 2º procura o app de "fonte/HDMI" do fabricante pelo nome.
 */
object HdmiLauncher {

    private val nameHint = Regex("hdmi|source|input|signal|sinal|fonte", RegexOption.IGNORE_CASE)

    fun hdmiInputs(context: Context): List<TvInputInfo> {
        val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            ?: return emptyList()
        return try {
            manager.tvInputList.filter { it.type == TvInputInfo.TYPE_HDMI && !it.isHidden(context) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Nome curto da entrada, para mostrar no cartão. */
    fun describe(context: Context, apps: List<AppEntry>): String {
        val inputs = hdmiInputs(context)
        return when {
            inputs.size == 1 -> inputs[0].loadLabel(context).toString()
            inputs.size > 1 -> "${inputs.size} entradas"
            findVendorApp(apps) != null -> "Entrada externa"
            else -> ""
        }
    }

    /** @return false se não encontrou nenhuma forma de abrir o HDMI. */
    fun launch(activity: Activity, apps: List<AppEntry>, open: (AppEntry) -> Unit): Boolean {
        val inputs = hdmiInputs(activity)
        if (inputs.size > 1) {
            val labels = inputs.map { it.loadLabel(activity).toString() }.toTypedArray()
            AlertDialog.Builder(activity)
                .setTitle("Escolha a entrada HDMI")
                .setItems(labels) { _, which -> openInput(activity, inputs[which]) }
                .show()
            return true
        }
        if (inputs.size == 1 && openInput(activity, inputs[0])) return true

        val vendor = findVendorApp(apps) ?: return false
        open(vendor)
        return true
    }

    private fun findVendorApp(apps: List<AppEntry>): AppEntry? =
        apps.firstOrNull { nameHint.containsMatchIn(it.packageName) || nameHint.containsMatchIn(it.label) }

    private fun openInput(activity: Activity, input: TvInputInfo): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            activity.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
}

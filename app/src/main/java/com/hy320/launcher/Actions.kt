package com.hy320.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.view.View
import android.widget.Toast
import java.net.URLEncoder

/** Ações usadas em várias telas: abrir, desinstalar, pesquisar. */
object Actions {

    val YOUTUBE_PACKAGES = listOf("com.google.android.youtube.tv", "com.google.android.youtube", "com.liskovsoft.smarttubetv.beta")
    val NETFLIX_PACKAGES = listOf("com.netflix.ninja", "com.netflix.mediaclient")

    fun launch(activity: Activity, app: AppEntry, source: View?) {
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        // O app "nasce" do cartão escolhido.
        val options = source?.let { ActivityOptions.makeScaleUpAnimation(it, 0, 0, it.width, it.height).toBundle() }
        try {
            activity.startActivity(intent, options)
        } catch (e: Exception) {
            toast(activity, "Não foi possível abrir ${app.label}")
        }
    }

    fun openStore(activity: Activity, title: String, pkg: String) {
        val ok = startFirst(activity, listOf(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))))
        if (!ok) toast(activity, "Instale uma loja (Aurora Store) para baixar o $title")
    }

    fun isSystemApp(activity: Activity, pkg: String): Boolean = try {
        activity.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0
    } catch (e: Exception) {
        false
    }

    /**
     * Desinstala apps instalados pela pessoa. Apps de fábrica ficam na parte do sistema
     * que é somente leitura: o Android não deixa nenhum app removê-los.
     */
    fun uninstall(activity: Activity, app: AppEntry, onHide: () -> Unit) {
        if (isSystemApp(activity, app.packageName)) {
            AlertDialog.Builder(activity)
                .setTitle("${app.label} veio de fábrica")
                .setMessage(
                    "Ele está gravado na parte do sistema que é somente leitura, e o Android não deixa " +
                        "nenhum app apagá-lo. Só dá para remover com o cabo de dados (ADB).\n\n" +
                        "Posso tirá-lo da tela inicial: ele vai para \"Apps ocultos\"."
                )
                .setPositiveButton("Ocultar") { _, _ -> onHide() }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        @Suppress("DEPRECATION")
        val intent = Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.fromParts("package", app.packageName, null))
        if (!startFirst(activity, listOf(intent))) toast(activity, "Não foi possível desinstalar ${app.label}")
    }

    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8")

    fun searchYoutube(activity: Activity, text: String, youtubePackage: String?) {
        val web = "https://www.youtube.com/results?search_query=${encoded(text)}"
        val attempts = buildList {
            if (youtubePackage != null) {
                add(Intent(Intent.ACTION_SEARCH).setPackage(youtubePackage).putExtra(SearchManager.QUERY, text))
                add(Intent(Intent.ACTION_VIEW, Uri.parse(web)).setPackage(youtubePackage))
            }
            add(Intent(Intent.ACTION_VIEW, Uri.parse(web)))
        }
        if (!startFirst(activity, attempts)) toast(activity, "Instale o YouTube para pesquisar vídeos")
    }

    fun searchWeb(activity: Activity, text: String) {
        val attempts = listOf(
            Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${encoded(text)}")),
        )
        if (!startFirst(activity, attempts)) toast(activity, "Instale um navegador para pesquisar na web")
    }

    fun searchStore(activity: Activity, text: String) {
        val attempts = listOf(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${encoded(text)}")))
        if (!startFirst(activity, attempts)) toast(activity, "Instale uma loja (Aurora Store) para buscar apps")
    }

    /** Tenta abrir cada intent na ordem; para no primeiro que funcionar. */
    fun startFirst(activity: Activity, intents: List<Intent>): Boolean {
        for (intent in intents) {
            try {
                activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: ActivityNotFoundException) {
                continue
            } catch (e: SecurityException) {
                continue
            }
        }
        return false
    }

    fun toast(activity: Activity, message: String) =
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
}

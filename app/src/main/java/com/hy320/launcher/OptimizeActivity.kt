package com.hy320.launcher

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Tela "Otimizar": libera memória, aponta apps desnecessários do fabricante
 * (tela inicial antiga, limpadores de memória) e leva aos ajustes do sistema.
 */
class OptimizeActivity : Activity() {

    private class Bloat(
        val packageName: String,
        val label: String,
        val icon: Drawable,
        val isSystem: Boolean,
        val isEnabled: Boolean,
        val isLauncher: Boolean,
    )

    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val ptBr = Locale("pt", "BR")

    private lateinit var memText: TextView
    private lateinit var memSub: TextView
    private lateinit var memBar: ProgressBar
    private lateinit var bloatList: LinearLayout
    private lateinit var animTitle: TextView
    private var pendingUninstall: Bloat? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_optimize)

        memText = findViewById(R.id.memText)
        memSub = findViewById(R.id.memSub)
        memBar = findViewById(R.id.memBar)
        bloatList = findViewById(R.id.bloatList)
        animTitle = findViewById(R.id.animTitle)

        val clean = findViewById<View>(R.id.btnCleanMemory)
        val animations = findViewById<View>(R.id.btnAnimations)
        val background = findViewById<View>(R.id.btnBackground)
        clean.setOnClickListener { cleanMemory() }
        animations.setOnClickListener { SystemScreens.openDeveloperOptions(this) }
        background.setOnClickListener { SystemScreens.openDeveloperOptions(this) }
        listOf(clean, animations, background).forEach { FocusAnim.attach(it, 1.08f) }
        clean.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        refreshMemory()
        refreshAnimations()
        loadBloat()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        io.shutdown()
        super.onDestroy()
    }

    // ---------- Memória ----------

    /** @return memória livre, em bytes. */
    private fun refreshMemory(): Long {
        val info = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        val used = info.totalMem - info.availMem
        val percent = (used * 100 / info.totalMem).toInt()
        memText.text = String.format(
            ptBr, "Em uso: %.1f GB de %.1f GB (%d%%)",
            used / GB, info.totalMem / GB, percent,
        )
        memBar.progress = percent
        return info.availMem
    }

    private fun cleanMemory() {
        val before = refreshMemory()
        memSub.text = "Liberando…"
        io.execute {
            val am = getSystemService(ActivityManager::class.java)
            for (app in packageManager.getInstalledApplications(0)) {
                if (app.packageName == packageName) continue
                try {
                    am.killBackgroundProcesses(app.packageName)
                } catch (e: Exception) {
                    // alguns apps do sistema não deixam; segue para o próximo
                }
            }
            handler.postDelayed({
                val freedMb = (refreshMemory() - before) / MB
                memSub.text = if (freedMb > 0) {
                    "Pronto! $freedMb MB liberados"
                } else {
                    "A memória já estava limpa"
                }
            }, 1_500L)
        }
    }

    // ---------- Apps desnecessários ----------

    private fun loadBloat() {
        if (io.isShutdown) return
        io.execute {
            val found = findBloat()
            handler.post { showBloat(found) }
        }
    }

    private fun findBloat(): List<Bloat> {
        val pm = packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DISABLED_COMPONENTS)
            .map { it.activityInfo.packageName }
            .toSet() - packageName - SYSTEM_HOME_PACKAGES

        val result = mutableListOf<Bloat>()
        for (app in pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)) {
            if (app.packageName == packageName) continue
            val label = app.loadLabel(pm).toString()
            val isLauncher = app.packageName in launchers
            val isCleaner = CLEANER.containsMatchIn(label) || CLEANER.containsMatchIn(app.packageName)
            if (!isLauncher && !isCleaner) continue
            result += Bloat(
                packageName = app.packageName,
                label = label,
                icon = app.loadIcon(pm),
                isSystem = app.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                isEnabled = app.enabled,
                isLauncher = isLauncher,
            )
        }
        return result.sortedBy { !it.isLauncher }
    }

    private fun showBloat(items: List<Bloat>) {
        bloatList.removeAllViews()
        if (items.isEmpty()) {
            val row = LayoutInflater.from(this).inflate(R.layout.item_bloat, bloatList, false)
            row.findViewById<TextView>(R.id.bloatTitle).text = "Nada para remover ✓"
            row.findViewById<TextView>(R.id.bloatSub).text = "Nenhum app desnecessário encontrado"
            row.findViewById<View>(R.id.bloatButton).visibility = View.GONE
            bloatList.addView(row)
            return
        }
        for (item in items) {
            val row = LayoutInflater.from(this).inflate(R.layout.item_bloat, bloatList, false)
            row.findViewById<ImageView>(R.id.bloatIcon).setImageDrawable(item.icon)
            row.findViewById<TextView>(R.id.bloatTitle).text = item.label
            val what = if (item.isLauncher) {
                "Tela inicial antiga: não é mais usada"
            } else {
                "Limpador de memória: a HY320 Home já faz isso"
            }
            row.findViewById<TextView>(R.id.bloatSub).text =
                if (item.isEnabled) what else "Desativado ✓ · ${item.packageName}"
            val button = row.findViewById<TextView>(R.id.bloatButton)
            button.text = if (item.isEnabled) "Desinstalar" else "Detalhes"
            button.setOnClickListener { remove(item) }
            FocusAnim.attach(button, 1.08f)
            bloatList.addView(row)
        }
    }

    private fun remove(item: Bloat) {
        if (!item.isEnabled) {
            SystemScreens.openAppDetails(this, item.packageName)
            return
        }
        if (item.isLauncher && !DefaultHome.isDefault(this)) {
            toast("Antes, defina a HY320 Home como tela inicial")
            return
        }
        if (item.isLauncher) {
            AlertDialog.Builder(this)
                .setTitle("Desinstalar ${item.label}?")
                .setMessage("A HY320 Home já é a sua tela inicial, então a antiga não faz falta.")
                .setPositiveButton("Desinstalar") { _, _ -> requestUninstall(item) }
                .setNegativeButton("Cancelar", null)
                .show()
        } else {
            requestUninstall(item)
        }
    }

    /** Pede ao Android para desinstalar (abre a confirmação do sistema). */
    private fun requestUninstall(item: Bloat) {
        pendingUninstall = item
        @Suppress("DEPRECATION")
        val intent = Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.fromParts("package", item.packageName, null))
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_UNINSTALL)
        } catch (e: Exception) {
            offerDisable(item)
        }
    }

    @Deprecated("Resultado da desinstalação")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_UNINSTALL) return
        val item = pendingUninstall ?: return
        pendingUninstall = null
        when {
            resultCode == RESULT_OK -> toast("${item.label} desinstalado ✓")
            item.isSystem -> offerDisable(item)
        }
    }

    /**
     * Apps que vieram de fábrica (do sistema) o Android não deixa desinstalar
     * sem cabo/ADB. Desativar é o máximo possível por aqui.
     */
    private fun offerDisable(item: Bloat) {
        AlertDialog.Builder(this)
            .setTitle("O Android não deixou desinstalar")
            .setMessage(
                "${item.label} veio de fábrica no sistema do projetor, e o Android só permite " +
                    "desinstalar esse tipo de app com o cabo de dados (ADB).\n\n" +
                    "Por aqui, o máximo é DESATIVAR: o app para de rodar, some da tela e não ocupa memória."
            )
            .setPositiveButton("Desativar") { _, _ ->
                toast("Clique em \"Desativar\" e confirme")
                SystemScreens.openAppDetails(this, item.packageName)
            }
            .setNegativeButton("Manter", null)
            .show()
    }

    // ---------- Ajustes ----------

    private fun refreshAnimations() {
        val scales = listOf(
            Settings.Global.WINDOW_ANIMATION_SCALE,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            Settings.Global.ANIMATOR_DURATION_SCALE,
        ).map { Settings.Global.getFloat(contentResolver, it, 1f) }
        val current = scales.joinToString(" / ") { formatScale(it) }
        animTitle.text = if (scales.all { it in 0.01f..0.5f }) {
            "Animações rápidas ✓ ($current)"
        } else {
            "Animações mais rápidas (hoje: $current)"
        }
    }

    private fun formatScale(value: Float): String =
        if (value == value.toInt().toFloat()) "${value.toInt()}x" else String.format(ptBr, "%.1fx", value)

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private companion object {
        const val GB = 1024.0 * 1024 * 1024
        const val MB = 1024L * 1024
        const val REQUEST_UNINSTALL = 77
        val CLEANER = Regex("clear.?memory|clean.?master|cleaner|booster|cptp.?launcher", RegexOption.IGNORE_CASE)
        val SYSTEM_HOME_PACKAGES = setOf("com.android.tv.settings", "com.android.settings", "com.android.provision")
    }
}

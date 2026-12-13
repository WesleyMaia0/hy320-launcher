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
            Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").setPackage(TV_SETTINGS)
                .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(context, HomeGuardService::class.java).flattenToString()),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).setPackage(TV_SETTINGS),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent().setClassName(TV_SETTINGS, "$TV_SETTINGS.accessibility.AccessibilityActivity"),
            Intent().setComponent(tvSettings),
        )
    }

    class Screen(val label: String, val intent: Intent)

    /**
     * Procura em todo o sistema telas de Acessibilidade que o fabricante tirou do menu
     * mas deixou instaladas. A primeira tenta abrir direto o guardião da HY320 Home.
     */
    fun findAccessibilityScreens(context: Context): List<Screen> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, Screen>()
        fun add(label: String, intent: Intent) {
            val resolved = pm.resolveActivity(intent, 0)?.activityInfo ?: return
            val key = resolved.packageName + "/" + resolved.name
            if (key in found) return
            if (intent.component == null) intent.setClassName(resolved.packageName, resolved.name)
            found[key] = Screen(label, intent)
        }
        val guard = ComponentName(context, HomeGuardService::class.java).flattenToString()
        add(
            "Abrir direto o guardião",
            Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, guard),
        )
        for (info in pm.queryIntentActivities(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), 0)) {
            val a = info.activityInfo
            add("Acessibilidade (${shortPackage(a.packageName)})", Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).setClassName(a.packageName, a.name))
        }
        // Telas escondidas: atividades exportadas com "accessib" no nome, em apps do sistema.
        val packages = try {
            pm.getInstalledPackages(android.content.pm.PackageManager.GET_ACTIVITIES)
        } catch (e: Exception) {
            emptyList()
        }
        for (pkg in packages) {
            val system = (pkg.applicationInfo?.flags ?: 0) and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
            if (!system) continue
            for (a in pkg.activities.orEmpty()) {
                if (!a.exported || !a.enabled || !a.name.contains("ccessib", ignoreCase = true)) continue
                if (a.permission != null) continue
                val name = a.name.substringAfterLast('.').removeSuffix("Activity")
                add("$name (${shortPackage(a.packageName)})", Intent().setClassName(a.packageName, a.name))
            }
        }
        return found.values.toList()
    }

    private fun shortPackage(pkg: String) = when {
        pkg == TV_SETTINGS -> "Android TV"
        pkg.contains("settings") -> "Configurações"
        else -> pkg.substringAfterLast('.')
    }

    fun openScreen(context: Context, screen: Screen) = open(context, screen.intent)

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

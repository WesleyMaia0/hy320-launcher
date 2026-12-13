package com.hy320.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Lê os apps instalados. Prefere o banner de TV (16:9) quando o app tem um. */
class AppRepository(private val context: Context) {

    private val pm = context.packageManager

    fun loadApps(): List<AppEntry> {
        val byPackage = LinkedHashMap<String, AppEntry>()

        fun collect(category: String, preferBanner: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (info in pm.queryIntentActivities(intent, 0)) {
                val activity = info.activityInfo
                val pkg = activity.packageName
                if (pkg == context.packageName || byPackage.containsKey(pkg)) continue
                val banner = if (preferBanner) activity.loadBanner(pm) else null
                byPackage[pkg] = AppEntry(
                    label = info.loadLabel(pm).toString(),
                    packageName = pkg,
                    component = ComponentName(pkg, activity.name),
                    image = banner ?: activity.loadIcon(pm),
                    isBanner = banner != null,
                )
            }
        }

        collect(Intent.CATEGORY_LEANBACK_LAUNCHER, preferBanner = true)
        collect(Intent.CATEGORY_LAUNCHER, preferBanner = false)
        return byPackage.values.sortedBy { it.label.lowercase() }
    }
}

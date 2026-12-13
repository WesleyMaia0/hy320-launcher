package com.hy320.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * O Android avisa aqui logo depois que a HY320 Home é atualizada.
 * Reabre a nossa tela inicial para o projetor não cair na tela antiga do fabricante.
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            HomeReturn.bringBack(context)
        }
    }
}

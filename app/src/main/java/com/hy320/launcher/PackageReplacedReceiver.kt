package com.hy320.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hy320.launcher.remote.RemoteService

/**
 * O Android avisa aqui logo depois que a HY320 Home é atualizada e quando o projetor liga.
 * Religa o controle pela rede/site e, depois de atualizar, reabre a nossa tela inicial.
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                RemoteService.start(context)
                HomeReturn.bringBack(context)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED -> RemoteService.start(context)
        }
    }
}

package com.hy320.launcher

import android.content.Context
import android.content.Intent

/** Volta para a HY320 Home (usado depois de uma atualização). */
object HomeReturn {
    fun bringBack(context: Context) {
        try {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (e: Exception) {
            // Se o Android não deixar abrir agora, a HY320 Home reabre no próximo Home.
        }
    }
}

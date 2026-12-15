package com.magnata.zapguard.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.magnata.zapguard.util.Prefs

/**
 * Depois que o celular liga, roda uma cópia inicial de mídias.
 * Os serviços de acessibilidade e de notificação o próprio Android religa.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            if (Prefs.audioOn(context)) {
                try { MediaSyncService.run(context) } catch (_: Exception) {}
            }
        }
    }
}

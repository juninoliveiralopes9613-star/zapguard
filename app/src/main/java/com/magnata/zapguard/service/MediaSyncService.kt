package com.magnata.zapguard.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.magnata.zapguard.R
import com.magnata.zapguard.ZapGuardApp
import com.magnata.zapguard.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Copia as mensagens de voz e mídias dos dois WhatsApp pra uma pasta própria,
 * pra não sumirem se forem apagadas lá. Roda sob demanda (Parte 3 adiciona o automático).
 */
class MediaSyncService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()
        scope.launch {
            try { if (Prefs.audioOn(this@MediaSyncService)) copyAll() } catch (_: Exception) {}
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun copyAll() {
        val root = Environment.getExternalStorageDirectory()
        val since = Prefs.p(this).getLong("last_sync", 0L)
        val dest = File(File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOCUMENTS), "ZapGuard"), "Audios")
        dest.mkdirs()

        val sources = listOf(
            "Principal" to "Android/media/com.whatsapp/WhatsApp/Media",
            "Business" to "Android/media/com.whatsapp.w4b/WhatsApp Business/Media",
            "Principal" to "WhatsApp/Media",
            "Business" to "WhatsApp Business/Media"
        )
        var maxSeen = since
        for ((label, rel) in sources) {
            val base = File(root, rel)
            if (!base.isDirectory) continue
            base.walkTopDown().maxDepth(3).forEach { f ->
                if (f.isFile && f.lastModified() > since && isMedia(f.name)) {
                    val outDir = File(dest, label)
                    outDir.mkdirs()
                    val out = File(outDir, f.name)
                    if (!out.exists()) {
                        try { f.copyTo(out, overwrite = false) } catch (_: Exception) {}
                    }
                    if (f.lastModified() > maxSeen) maxSeen = f.lastModified()
                }
            }
        }
        Prefs.p(this).edit().putLong("last_sync", maxSeen).apply()
    }

    private fun isMedia(name: String): Boolean {
        val n = name.lowercase()
        return n.endsWith(".opus") || n.endsWith(".mp3") || n.endsWith(".m4a") ||
            n.endsWith(".ogg") || n.endsWith(".aac") || n.endsWith(".jpg") ||
            n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".mp4") ||
            n.endsWith(".webp")
    }

    private fun startForegroundSafe() {
        val n: Notification = NotificationCompat.Builder(this, ZapGuardApp.CH_SYNC)
            .setContentTitle("ZAP GUARD")
            .setContentText("Salvando áudios e mídias...")
            .setSmallIcon(R.drawable.ic_stat_rec)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    companion object {
        private const val NOTIF_ID = 1002
        fun run(c: Context) {
            val i = Intent(c, MediaSyncService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) c.startForegroundService(i)
            else c.startService(i)
        }
    }
}

package com.magnata.zapguard.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.magnata.zapguard.R
import com.magnata.zapguard.ZapGuardApp
import com.magnata.zapguard.util.Wa
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Grava o áudio do microfone enquanto uma ligação do WhatsApp está ativa.
 * Quem liga/desliga é o WaCallAccessibilityService.
 */
class RecorderService : Service() {

    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(
                intent.getStringExtra(EXTRA_PKG) ?: Wa.PKG_MAIN,
                intent.getStringExtra(EXTRA_CONTACT) ?: "Desconhecido"
            )
            ACTION_STOP -> stop()
            else -> stop()
        }
        return START_NOT_STICKY
    }

    private fun start(pkg: String, contact: String) {
        if (recorder != null) return
        startForegroundSafe()
        try {
            val dir = baseDir()
            dir.mkdirs()
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val safe = contact.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40)
                .ifBlank { "contato" }
            val file = File(dir, "${stamp}_${Wa.label(pkg)}_${safe}.m4a")
            currentFile = file

            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()

            // VOICE_COMMUNICATION costuma pegar os dois lados melhor; cai pra MIC se falhar
            var source = MediaRecorder.AudioSource.VOICE_COMMUNICATION
            try {
                rec.setAudioSource(source)
            } catch (e: Exception) {
                source = MediaRecorder.AudioSource.MIC
                rec.setAudioSource(source)
            }
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(96000)
            rec.setAudioSamplingRate(44100)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
        } catch (e: Exception) {
            cleanupFailed()
            stopSelf()
        }
    }

    private fun stop() {
        try {
            recorder?.apply {
                try { stop() } catch (_: Exception) {}
                release()
            }
        } catch (_: Exception) {
        } finally {
            recorder = null
            // apaga arquivo vazio/minúsculo (ligação que nem chegou a atender)
            currentFile?.let { if (it.exists() && it.length() < 2000) it.delete() }
            currentFile = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun cleanupFailed() {
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        currentFile?.let { if (it.exists()) it.delete() }
        currentFile = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun startForegroundSafe() {
        val n: Notification = NotificationCompat.Builder(this, ZapGuardApp.CH_REC)
            .setContentTitle(getString(R.string.rec_notif_title))
            .setContentText(getString(R.string.rec_notif_text))
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun baseDir(): File {
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        return File(File(docs, "ZapGuard"), "Ligacoes")
    }

    companion object {
        const val ACTION_START = "com.magnata.zapguard.REC_START"
        const val ACTION_STOP = "com.magnata.zapguard.REC_STOP"
        const val EXTRA_PKG = "pkg"
        const val EXTRA_CONTACT = "contact"
        private const val NOTIF_ID = 1001

        fun startRec(c: Context, pkg: String, contact: String) {
            val i = Intent(c, RecorderService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PKG, pkg)
                putExtra(EXTRA_CONTACT, contact)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) c.startForegroundService(i)
            else c.startService(i)
        }

        fun stopRec(c: Context) {
            c.startService(Intent(c, RecorderService::class.java).apply { action = ACTION_STOP })
        }
    }
}

package com.magnata.zapguard.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.magnata.zapguard.R
import com.magnata.zapguard.ZapGuardApp
import com.magnata.zapguard.util.Prefs
import com.magnata.zapguard.util.Wa
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Grava o áudio do microfone enquanto uma ligação do WhatsApp está ativa.
 * Quem liga/desliga é o listener de notificações (notificação de "ligação em andamento").
 */
class RecorderService : Service() {

    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var startedAt = 0L
    private var changedSpeaker = false
    private var prevMode = AudioManager.MODE_NORMAL

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(
                intent.getStringExtra(EXTRA_PKG) ?: Wa.PKG_MAIN,
                intent.getStringExtra(EXTRA_CONTACT) ?: "Ligacao"
            )
            else -> stop()
        }
        return START_NOT_STICKY
    }

    private fun start(pkg: String, contact: String) {
        if (recorder != null) return
        startForegroundSafe()
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        // NÃO mexer no modo de áudio: forçar MODE_IN_COMMUNICATION rouba o som pro WhatsApp.
        if (Prefs.speaker(this)) {
            try { am.isSpeakerphoneOn = true; changedSpeaker = true } catch (_: Exception) {}
        }
        try {
            val dir = baseDir(); dir.mkdirs()
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val safe = contact.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40)
                .ifBlank { "contato" }
            val file = File(dir, "${stamp}_${Wa.label(pkg)}_${safe}.m4a")
            currentFile = file

            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
            // UNPROCESSED = microfone CRU, sem cancelamento de eco/ruído — é o que
            // menos "come" palavra no viva-voz. Se o aparelho não suportar, cai pra
            // VOICE_RECOGNITION e depois MIC.
            val unproc = try {
                am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            } catch (_: Exception) { false }
            val ordem = buildList {
                if (unproc) add(MediaRecorder.AudioSource.UNPROCESSED)
                add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                add(MediaRecorder.AudioSource.MIC)
            }
            var ok = false
            for (s in ordem) { try { rec.setAudioSource(s); ok = true; break } catch (_: Exception) {} }
            if (!ok) rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(128000)
            rec.setAudioSamplingRate(44100)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            startedAt = System.currentTimeMillis()
            CallState.recording = true
        } catch (e: Exception) {
            cleanupFailed()
            stopSelf()
        }
    }

    private fun stop() {
        val dur = System.currentTimeMillis() - startedAt
        try {
            recorder?.apply {
                try { stop() } catch (_: Exception) {}
                release()
            }
        } catch (_: Exception) {
        } finally {
            recorder = null
            restoreAudio()
            // só apaga se não gravou NADA (arquivo quebrado) ou ligação de menos de 1s
            currentFile?.let {
                if (it.exists() && (it.length() < 800 || dur < 1000)) it.delete()
            }
            currentFile = null
            CallState.recording = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun restoreAudio() {
        try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            if (changedSpeaker) { am.isSpeakerphoneOn = false; changedSpeaker = false }
            am.mode = prevMode
        } catch (_: Exception) {}
    }

    private fun cleanupFailed() {
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        restoreAudio()
        currentFile?.let { if (it.exists()) it.delete() }
        currentFile = null
        CallState.recording = false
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
            try {
                c.startService(Intent(c, RecorderService::class.java).apply { action = ACTION_STOP })
            } catch (_: Exception) {}
        }
    }
}

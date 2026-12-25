package com.magnata.zapguard.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.magnata.zapguard.R
import com.magnata.zapguard.ZapGuardApp
import com.magnata.zapguard.util.ImportaTela
import java.io.File
import java.nio.ByteBuffer
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Gravador próprio: grava a tela (com a autorização que o Android pede) e o som.
 * O som junta o microfone com o que o Android deixa pegar dos outros apps. A voz que chega
 * na chamada costuma vir muda por aí; com o viva-voz o microfone pode pegar.
 */
class ProprioService : Service() {

    private val tela = Handler(Looper.getMainLooper())
    private var proj: MediaProjection? = null
    private var disp: VirtualDisplay? = null
    private var video: MediaRecorder? = null
    private var som: Thread? = null
    @Volatile private var gravando = false
    @Volatile private var acabando = false
    private var t0Video = 0L
    @Volatile private var t0Som = 0L
    @Volatile private var picoOutro = 0
    private val fVideo by lazy { File(cacheDir, "tela.mp4") }
    private val fSom by lazy { File(cacheDir, "som.m4a") }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        when (i?.action) {
            LIGA -> {
                aviso()
                @Suppress("DEPRECATION")
                val d = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(DADOS, Intent::class.java)
                    else i.getParcelableExtra(DADOS)
                val ok = d != null && try { comeca(i.getIntExtra(CODIGO, 0), d); true } catch (e: Exception) {
                    erro = e.toString(); false
                }
                if (ok) WaCallAccessibilityService.inst?.proprioComecou()
                else { limpa(); WaCallAccessibilityService.inst?.proprioAcabou(null, false); sai() }
            }
            PARA -> termina()
        }
        return START_NOT_STICKY
    }

    private fun aviso() {
        val n = NotificationCompat.Builder(this, ZapGuardApp.CH_REC)
            .setContentTitle("Gravando a tela").setContentText("Toca na bolinha pra terminar")
            .setSmallIcon(R.drawable.ic_stat_rec).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 30) startForeground(1003, n,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else if (Build.VERSION.SDK_INT >= 29) startForeground(1003, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1003, n)
    }

    private fun comeca(codigo: Int, dados: Intent) {
        fVideo.delete(); fSom.delete(); erro = null; picoOutro = 0
        val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(codigo, dados)
            ?: throw IllegalStateException("sem projecao")
        proj = p
        p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { termina() } }, tela)

        val m = resources.displayMetrics
        val real = android.graphics.Point()
        val wm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        @Suppress("DEPRECATION") wm.getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealSize(real)
        val esc = minOf(1f, 720f / minOf(real.x, real.y))
        val w = (real.x * esc).toInt() / 16 * 16
        val h = (real.y * esc).toInt() / 16 * 16

        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        video = r
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        r.setVideoSize(w, h)
        r.setVideoFrameRate(30)
        r.setVideoEncodingBitRate(3_000_000)
        r.setOutputFile(fVideo.path)
        r.prepare()
        disp = p.createVirtualDisplay("zapguard", w, h, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null)
        r.start()
        t0Video = System.nanoTime()
        gravando = true
        som = thread(name = "som") { try { gravaSom(p) } catch (e: Exception) { erro = "som: $e" } }
    }

    @SuppressLint("MissingPermission")
    private fun gravaSom(p: MediaProjection) {
        val hz = 48000
        val lote = hz / 50                                       // 20 ms
        val fmt = AudioFormat.Builder().setSampleRate(hz).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
        val min = AudioRecord.getMinBufferSize(hz, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            .coerceAtLeast(lote * 2) * 4
        // CAMCORDER é o microfone com menos corte de eco: com viva-voz, tem mais chance de pegar os dois
        val mic = listOf(MediaRecorder.AudioSource.CAMCORDER, MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC).firstNotNullOfOrNull { s ->
            try {
                AudioRecord(s, hz, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min)
                    .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            } catch (_: Exception) { null }
        } ?: throw IllegalStateException("microfone ocupado")
        val outro = if (Build.VERSION.SDK_INT >= 29) try {
            val c = AudioPlaybackCaptureConfiguration.Builder(p)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
            AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(min)
                .setAudioPlaybackCaptureConfig(c).build().takeIf { it.state == AudioRecord.STATE_INITIALIZED }
        } catch (_: Exception) { null } else null

        val aac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        aac.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, hz, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, lote * 4)
        }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val mux = MediaMuxer(fSom.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val info = MediaCodec.BufferInfo()
        var trilha = -1
        fun tiraPronto(fim: Boolean) {
            while (true) {
                val k = aac.dequeueOutputBuffer(info, if (fim) 10_000 else 0)
                if (k == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { trilha = mux.addTrack(aac.outputFormat); mux.start(); continue }
                if (k < 0) return
                val b = aac.getOutputBuffer(k)
                if (b != null && info.size > 0 && trilha >= 0 &&
                    info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) mux.writeSampleData(trilha, b, info)
                aac.releaseOutputBuffer(k, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
        val a = ShortArray(lote); val b = ShortArray(lote)
        val bytes = ByteBuffer.allocateDirect(lote * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var amostras = 0L
        try {
            aac.start(); mic.startRecording(); outro?.startRecording()
            t0Som = System.nanoTime()
            while (gravando) {
                val n = mic.read(a, 0, lote)
                if (n <= 0) { if (n < 0) break else continue }
                val q = outro?.read(b, 0, n, AudioRecord.READ_NON_BLOCKING) ?: 0
                bytes.clear()
                for (j in 0 until n) {
                    val y = if (j < q) b[j].toInt() else 0
                    if (abs(y) > picoOutro) picoOutro = abs(y)
                    bytes.putShort((a[j] + y).coerceIn(-32768, 32767).toShort())
                }
                bytes.flip()
                val k = aac.dequeueInputBuffer(20_000)
                if (k >= 0) {
                    aac.getInputBuffer(k)!!.apply { clear(); put(bytes) }
                    aac.queueInputBuffer(k, 0, n * 2, amostras * 1_000_000 / hz, 0)
                }
                amostras += n
                tiraPronto(false)
            }
            val k = aac.dequeueInputBuffer(100_000)
            if (k >= 0) {
                aac.queueInputBuffer(k, 0, 0, amostras * 1_000_000 / hz, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                tiraPronto(true)
            }
        } finally {
            for (x in listOfNotNull(mic, outro)) { try { x.stop() } catch (_: Exception) {}; x.release() }
            try { aac.stop() } catch (_: Exception) {}; aac.release()
            try { if (trilha >= 0) mux.stop() } catch (_: Exception) {}; mux.release()
        }
    }

    private fun termina() {
        if (acabando || !gravando) return
        acabando = true
        thread(name = "junta") {
            limpa()
            val saida = try { junta() } catch (e: Exception) { erro = "juntar: $e"; null }
            val ouviu = picoOutro > 200
            tela.post { WaCallAccessibilityService.inst?.proprioAcabou(saida, ouviu); sai() }
        }
    }

    private fun limpa() {
        gravando = false
        try { som?.join(3000) } catch (_: Exception) {}
        try { video?.stop() } catch (e: Exception) { if (erro == null) erro = "video: $e" }
        try { video?.release() } catch (_: Exception) {}
        try { disp?.release() } catch (_: Exception) {}
        try { proj?.stop() } catch (_: Exception) {}
        video = null; disp = null; proj = null; som = null
    }

    /** vídeo e som foram gravados separados; aqui viram um arquivo só, no tempo certo */
    private fun junta(): File? {
        if (fVideo.length() < 1000) return null
        val s = WaCallAccessibilityService.inst
        val para = ImportaTela.arquivoNovo(s?.pkgDaVez() ?: "", s?.nomeDaVez() ?: "Chamada")
        val mux = MediaMuxer(para.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val entradas = ArrayList<Triple<MediaExtractor, Int, Long>>()
        fun abre(f: File, tipo: String, atraso: Long) {
            val x = MediaExtractor()
            try { x.setDataSource(f.path) } catch (_: Exception) { x.release(); return }
            for (i in 0 until x.trackCount) {
                val g = x.getTrackFormat(i)
                if (g.getString(MediaFormat.KEY_MIME)?.startsWith(tipo) == true) {
                    x.selectTrack(i); entradas.add(Triple(x, mux.addTrack(g), atraso)); return
                }
            }
            x.release()
        }
        abre(fVideo, "video/", 0)
        if (fSom.length() > 0) abre(fSom, "audio/", ((t0Som - t0Video) / 1000).coerceAtLeast(0))
        mux.start()
        val buf = ByteBuffer.allocate(4 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            val e = entradas.filter { it.first.sampleTime >= 0 }.minByOrNull { it.first.sampleTime + it.third } ?: break
            val n = e.first.readSampleData(buf, 0)
            if (n < 0) break
            info.set(0, n, e.first.sampleTime + e.third,
                if (e.first.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            mux.writeSampleData(e.second, buf, info)
            e.first.advance()
        }
        entradas.forEach { it.first.release() }
        mux.stop(); mux.release()
        fVideo.delete(); fSom.delete()
        return para
    }

    private fun sai() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }

    companion object {
        private const val LIGA = "liga"
        private const val PARA = "para"
        private const val CODIGO = "codigo"
        private const val DADOS = "dados"
        @Volatile var erro: String? = null

        fun liga(c: Context, codigo: Int, dados: Intent) = c.startForegroundService(
            Intent(c, ProprioService::class.java).setAction(LIGA).putExtra(CODIGO, codigo).putExtra(DADOS, dados))

        fun para(c: Context) {
            try { c.startService(Intent(c, ProprioService::class.java).setAction(PARA)) } catch (_: Exception) {}
        }
    }
}

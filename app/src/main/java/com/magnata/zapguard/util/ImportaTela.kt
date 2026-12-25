package com.magnata.zapguard.util

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pega o vídeo que o gravador do Samsung acabou de salvar e leva pra aba Chamadas.
 * SO_AUDIO: tira o áudio sem perder qualidade e, se ele saiu inteiro, apaga o vídeo preto.
 * VIDEO: leva o vídeo inteiro. COPIA_AUDIO: tira o áudio e não mexe no vídeo.
 */
object ImportaTela {

    enum class Modo { SO_AUDIO, VIDEO, COPIA_AUDIO }
    enum class Fim { SALVOU, SEM_SOM, NADA, SEM_PERMISSAO }

    private val trava = Mutex()

    /** Procura vídeos feitos depois de [desde]; espera até [espera] segundos o arquivo fechar. */
    suspend fun novos(c: Context, desde: Long, pkg: String, contato: String, espera: Int, modo: Modo): Fim =
        trava.withLock {
            if (!PermUtil.hasMedia(c)) return Fim.SEM_PERMISSAO
            var fim = Fim.NADA
            val tamanhos = HashMap<String, Long>()
            for (s in 0..espera) {
                val lista = videos(desde).filter { it.path !in feitos(c) }
                var abertos = 0
                for (v in lista) {
                    val igual = tamanhos[v.path] == v.length() && v.length() > 0
                    tamanhos[v.path] = v.length()
                    val trilhas = if (igual) trilhasDeAudio(v) else null
                    if (trilhas == null) { abertos++; continue }   // ainda gravando
                    if (trilhas.isEmpty()) {
                        if (fim == Fim.NADA) fim = Fim.SEM_SOM
                        marca(c, v.path)
                    } else if (modo == Modo.VIDEO) {
                        if (leva(v, destino(v, pkg, contato, 0, "mp4"))) { fim = Fim.SALVOU; marca(c, v.path) }
                    } else {
                        var inteiro = true
                        trilhas.forEachIndexed { i, t -> 
                            val a = destino(v, pkg, contato, i, "m4a")
                            if (tira(v, t, a)) { fim = Fim.SALVOU; if (!mesmaDuracao(v, t, a)) inteiro = false }
                            else inteiro = false
                        }
                        if (fim == Fim.SALVOU) {
                            marca(c, v.path)
                            if (modo == Modo.SO_AUDIO && inteiro) v.delete()
                        }
                    }
                }
                if (fim != Fim.NADA && abertos == 0) return fim
                if (s < espera) delay(1000)
            }
            fim
        }

    private fun videos(desde: Long): List<File> {
        val raiz = Environment.getExternalStorageDirectory()
        val out = ArrayList<File>()
        for (mae in listOf("DCIM", "Movies")) {
            File(raiz, mae).listFiles()?.filter { d ->
                val n = d.name.lowercase()
                d.isDirectory && (n.contains("screen rec") || n.contains("screenrec") ||
                    n.contains("grava"))
            }?.forEach { d ->
                d.listFiles()?.filterTo(out) {
                    it.isFile && it.extension.equals("mp4", true) && it.lastModified() >= desde
                }
            }
        }
        return out.sortedBy { it.lastModified() }
    }

    /** null = arquivo ainda não abriu (gravação não terminou). */
    private fun trilhasDeAudio(v: File): List<Int>? {
        val x = MediaExtractor()
        return try {
            x.setDataSource(v.path)
            if (x.trackCount == 0) null
            else (0 until x.trackCount).filter {
                x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
        } catch (_: Exception) { null } finally { x.release() }
    }

    private fun destino(v: File, pkg: String, contato: String, i: Int, ext: String): File {
        val dir = File(File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOCUMENTS), "ZapGuard"), "Ligacoes")
        dir.mkdirs()
        val quando = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(v.lastModified()))
        val nome = contato.replace(Regex("[^\\p{L}\\p{N} -]"), "").trim().take(40).ifBlank { "contato" }
        return File(dir, "${quando}_${Wa.label(pkg)}_$nome${if (i > 0) " ${i + 1}" else ""}.$ext")
    }

    private fun leva(v: File, para: File): Boolean {
        if (v.renameTo(para)) return true
        return try { v.copyTo(para, overwrite = false); para.length() == v.length() } catch (_: Exception) { false }
    }

    /** confere o fim real da trilha nos dois arquivos antes de apagar o vídeo */
    private fun mesmaDuracao(v: File, trilha: Int, a: File): Boolean {
        val x = fimDaTrilha(v, trilha); val y = fimDaTrilha(a, 0)
        return x > 0 && y > 0 && kotlin.math.abs(x - y) < 500_000
    }

    private fun fimDaTrilha(f: File, trilha: Int): Long {
        val x = MediaExtractor()
        return try {
            x.setDataSource(f.path); x.selectTrack(trilha)
            val ini = x.sampleTime
            var ult = ini
            while (x.sampleTime >= 0) { ult = x.sampleTime; if (!x.advance()) break }
            ult - ini
        } catch (_: Exception) { -1 } finally { x.release() }
    }

    private fun tira(v: File, trilha: Int, para: File): Boolean {
        val x = MediaExtractor()
        var m: MediaMuxer? = null
        var ok = false
        try {
            x.setDataSource(v.path)
            x.selectTrack(trilha)
            val f = x.getTrackFormat(trilha)
            m = MediaMuxer(para.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val saida = m.addTrack(f)
            m.start()
            val tam = if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(65536) else 262144
            val buf = ByteBuffer.allocate(tam)
            val info = MediaCodec.BufferInfo()
            var zero = -1L
            while (true) {
                val n = x.readSampleData(buf, 0)
                if (n < 0) break
                if (zero < 0) zero = x.sampleTime
                info.set(0, n, (x.sampleTime - zero).coerceAtLeast(0), MediaCodec.BUFFER_FLAG_KEY_FRAME)
                m.writeSampleData(saida, buf, info)
                x.advance()
            }
            m.stop()
            ok = zero >= 0
        } catch (_: Exception) {
        } finally {
            try { m?.release() } catch (_: Exception) {}
            x.release()
            if (!ok) para.delete()   // só o arquivo novo que não deu certo
        }
        return ok
    }

    private fun feitos(c: Context): Set<String> =
        Prefs.p(c).getStringSet("tela_feitos", emptySet()) ?: emptySet()

    private fun marca(c: Context, p: String) {
        val novo = HashSet(feitos(c).filter { File(it).exists() }); novo.add(p)
        Prefs.p(c).edit().putStringSet("tela_feitos", novo).apply()
    }
}

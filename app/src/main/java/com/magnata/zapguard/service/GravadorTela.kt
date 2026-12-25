package com.magnata.zapguard.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.magnata.zapguard.util.ImportaTela
import com.magnata.zapguard.util.Wa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.Normalizer

/**
 * Liga e desliga o gravador de tela QUE JÁ VEM no celular (Xiaomi/Redmi/POCO e Samsung).
 * App instalado por fora não pode pegar a voz que chega na chamada (o Android entrega
 * silêncio), mesmo compartilhando a tela. Por isso o app só aperta os botões do gravador.
 *
 * Nunca toca em nada das janelas do WhatsApp: um "Encerrar" ali desligaria a chamada.
 */
class GravadorTela(private val svc: AccessibilityService) {

    /** true = está gravando de verdade. [ajuda] é chamada se a pessoa precisar tocar no vermelho. */
    suspend fun liga(desde: Long, ajuda: () -> Unit): Boolean {
        if (rodando(desde)) return true
        if (acha(::ehIniciar) == null && !chamaDireto(desde)) {
            if (!abreEtocaNoAtalho()) return false
            delay(700)
        }
        var tocou = false; var avisou = false
        for (i in 0 until 100) {                         // até 25 segundos
            if (rodando(desde)) return true
            if (!tocou) {
                val ini = acha(::ehIniciar) ?: if (i >= 6) botaoVermelho() else null
                if (ini != null) tocou = toca(ini)
            }
            // já era pra ter passado a contagem de 3 segundos
            if (i == 30 && !avisou) { avisou = true; anotado = anota(); ajuda() }
            delay(250)
        }
        return false
    }

    /** o que tinha na tela quando não deu certo sozinho */
    var anotado: String? = null

    /** true = conseguiu mandar parar. */
    suspend fun desliga(): Boolean {
        if (WaNotificationListenerService.paraGravador()) return true
        for (i in 0 until 4) {
            (acha(::ehParar) ?: botaoFlutuante())?.let { if (toca(it)) return true }
            delay(200)
        }
        return abreEtocaNoAtalho()
    }

    /**
     * Xiaomi: chama o gravador sem passar pelo painel. Nem toda versão aceita, por isso
     * só conta como certo se a gravação começar ou a barrinha dele aparecer.
     */
    private suspend fun chamaDireto(desde: Long): Boolean {
        if (!xiaomi) return false
        val i = Intent("miui.intent.screenrecorder.RECORDER_SERVICE")
            .setPackage("com.miui.screenrecorder").putExtra("is_start_immediately", true)
        val foi = try { svc.startForegroundService(i) != null } catch (_: Exception) { false }
        if (!foi) return false
        for (n in 0 until 16) {                          // 4 segundos
            if (rodando(desde) || daBarrinha().isNotEmpty()) return true
            delay(250)
        }
        return false
    }

    /**
     * Na Xiaomi o lado esquerdo abre as notificações e o DIREITO abre as ferramentas, e o
     * atalho do Android cai no esquerdo. Então puxa a tela pelo direito primeiro.
     */
    private suspend fun abreEtocaNoAtalho(): Boolean {
        val jeitos = if (xiaomi) listOf(true, false) else listOf(false, true)
        for (peloDireito in jeitos) {
            if (peloDireito) puxaPelaDireita()
            else svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            delay(900)
            if (tocaNoAtalho()) return true
            anotado = anota()
            fechaPainel()
            delay(500)
        }
        return false
    }

    private suspend fun puxaPelaDireita() {
        val t = svc.resources.displayMetrics
        val x = t.widthPixels * .88f
        val c = Path().apply { moveTo(x, 2f); lineTo(x, t.heightPixels * .62f) }
        svc.dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(c, 0, 280)).build(), null, null)
        delay(300)
    }

    private val xiaomi = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")

    private suspend fun rodando(desde: Long): Boolean =
        acha(::ehParar) != null || WaNotificationListenerService.gravadorRodando() ||
            withContext(Dispatchers.IO) { ImportaTela.temVideoNovo(desde) }

    /**
     * Anota os nomes que o gravador usa nesse aparelho. Do painel do Android só entram
     * textos que falam de gravar ou de tela, pra não pegar notificação de ninguém.
     */
    fun anota(): String {
        val out = StringBuilder("ZAP GUARD ${Build.MANUFACTURER} ${Build.MODEL} Android ${Build.VERSION.RELEASE}\n")
        val vistos = HashSet<String>()
        acha { p, t, n ->
            val fala = t.length < 60 && (t.contains("grava") || t.contains("record") ||
                t.contains("tela") || t.contains("screen"))
            if (p in GRAVADORES || fala) {
                val r = Rect(); n.getBoundsInScreen(r)
                val l = "${p.substringAfterLast('.')} | ${t.take(60)} | ${n.viewIdResourceName ?: ""} | " +
                    "${n.className} | ${r.toShortString()}${if (n.isClickable) " | clica" else ""}\n"
                if (vistos.add(l)) out.append(l)
            }
            false
        }
        return out.toString()
    }

    private suspend fun tocaNoAtalho(): Boolean {
        for (pagina in 0 until 4) {
            for (i in 0 until 6) {
                acha(::ehAtalho)?.let { if (toca(it)) return true }
                delay(200)
            }
            val rola = acha { p, _, n -> p in PAINEIS && n.isScrollable } ?: return false
            if (!rola.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return false
            delay(500)
        }
        return false
    }

    private suspend fun fechaPainel() {
        svc.performGlobalAction(
            if (Build.VERSION.SDK_INT >= 31)
                AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE
            else AccessibilityService.GLOBAL_ACTION_BACK
        )
        delay(200)
    }

    // ---- reconhecer os botões ----
    private fun ehAtalho(p: String, t: String, n: AccessibilityNodeInfo) = p in PAINEIS && (
        t.startsWith("gravador de tela") || t.startsWith("gravar tela") || t.startsWith("gravar a tela") ||
            t.startsWith("gravacao de tela") || t.startsWith("gravador de ecra") ||
            t.startsWith("screen record") || t.startsWith("record screen"))

    private fun ehIniciar(p: String, t: String, n: AccessibilityNodeInfo): Boolean {
        if (t.startsWith("iniciar grava") || t.startsWith("comecar grava") || t.startsWith("start record")) return true
        if (p !in GRAVADORES) return false
        if (t == "iniciar" || t == "comecar" || t == "gravar" || t == "start" || t == "record") return true
        val id = idDe(n)
        return n.isClickable && id.contains("start") && !id.contains("setting")
    }

    private fun ehParar(p: String, t: String, n: AccessibilityNodeInfo): Boolean {
        val verbo = t.startsWith("parar") || t.startsWith("interromper") ||
            t.startsWith("finalizar") || t.startsWith("stop")
        if (verbo && (p in GRAVADORES || t.contains("gravacao") || t.contains("record"))) return true
        return p in GRAVADORES && n.isClickable && idDe(n).contains("stop")
    }

    private fun idDe(n: AccessibilityNodeInfo) = n.viewIdResourceName?.substringAfter('/')?.lowercase() ?: ""

    /** Botões da barrinha flutuante do gravador, da esquerda pra direita, sem fechar nem ajustes. */
    private fun daBarrinha(): List<AccessibilityNodeInfo> {
        val tela = svc.resources.displayMetrics
        val out = ArrayList<Pair<Int, AccessibilityNodeInfo>>()
        acha { p, t, n ->
            if (p in GRAVADORES && n.isClickable) {
                val r = Rect(); n.getBoundsInScreen(r)
                val nome = "$t ${idDe(n)}"
                val pequeno = r.width() in 1..tela.widthPixels / 2 && r.height() in 1..tela.heightPixels / 6
                val outro = listOf("close", "exit", "fechar", "sair", "setting", "ajuste", "config",
                    "list", "album", "galeria", "home", "inicio").any { nome.contains(it) }
                if (pequeno && !outro && out.none { it.second == n }) out.add((r.left + r.top) to n)
            }
            false
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    private fun botaoVermelho() = daBarrinha().firstOrNull()

    /** gravando, a Xiaomi deixa só uma pílula com o tempo: tocar nela para */
    private fun botaoFlutuante() = daBarrinha().singleOrNull()

    // ---- procurar e tocar ----
    private fun acha(serve: (String, String, AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val janelas = try { svc.windows } catch (_: Exception) { return null }
        for (j in janelas) {
            val raiz = j.root ?: continue
            val pkg = raiz.packageName?.toString() ?: continue
            if (Wa.isWa(pkg) || (pkg !in PAINEIS && pkg !in GRAVADORES)) continue
            val fila = ArrayDeque<AccessibilityNodeInfo>()
            fila.add(raiz)
            var vistos = 0
            while (fila.isNotEmpty() && vistos < 2500) {
                val n = fila.removeFirst(); vistos++
                val txt = limpa(n.text)
                val desc = limpa(n.contentDescription)
                if (n.isVisibleToUser && (serve(pkg, txt, n) || serve(pkg, desc, n))) return n
                for (i in 0 until n.childCount) n.getChild(i)?.let { fila.add(it) }
            }
        }
        return null
    }

    private fun toca(n: AccessibilityNodeInfo): Boolean {
        var a: AccessibilityNodeInfo? = n
        var passos = 0
        while (a != null && passos < 5) {
            if (a.isClickable && a.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            a = a.parent; passos++
        }
        val r = Rect(); n.getBoundsInScreen(r)
        if (r.isEmpty) return false
        val c = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        return svc.dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(c, 0, 60)).build(), null, null)
    }

    companion object {
        private val PAINEIS = setOf("com.android.systemui", "miui.systemui.plugin")
        val GRAVADORES = setOf("com.miui.screenrecorder", "com.samsung.android.app.smartcapture")

        fun limpa(s: CharSequence?): String =
            if (s.isNullOrBlank()) "" else Normalizer.normalize(s, Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "").lowercase().trim()
    }
}

package com.magnata.zapguard.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.magnata.zapguard.util.Wa
import kotlinx.coroutines.delay
import java.text.Normalizer

/**
 * Liga e desliga o gravador de tela DO PRÓPRIO SAMSUNG.
 * App instalado por fora não pode pegar a voz que chega na chamada (o Android entrega
 * silêncio), mesmo compartilhando a tela. O gravador do sistema pode. Por isso o app
 * só aperta os botões dele.
 *
 * Nunca toca em nada das janelas do WhatsApp: um "Encerrar" ali desligaria a chamada.
 */
class GravadorTela(private val svc: AccessibilityService) {

    /** true = o gravador está rodando (achou o botão de parar dele). */
    suspend fun liga(): Boolean {
        if (acha(::ehParar) != null) return true
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
        delay(500)
        if (!tocaNoAtalho()) { fechaPainel(); return false }
        // popup "Iniciar gravação" (em alguns aparelhos começa direto)
        for (i in 0 until 24) {
            if (acha(::ehParar) != null) return true
            val ini = acha(::ehIniciar)
            if (ini != null) { toca(ini); break }
            delay(250)
        }
        // contagem de 3 segundos
        for (i in 0 until 32) {
            if (acha(::ehParar) != null) return true
            delay(250)
        }
        return false
    }

    /** true = conseguiu apertar o parar. */
    suspend fun desliga(): Boolean {
        for (i in 0 until 4) {
            acha(::ehParar)?.let { if (toca(it)) return true }
            delay(200)
        }
        // plano B: o mesmo atalho do painel também para a gravação
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
        delay(600)
        acha(::ehParar)?.let { if (toca(it)) { fechaPainel(); return true } }
        val ok = tocaNoAtalho()
        if (!ok) fechaPainel()
        return ok
    }

    /**
     * Quando não acha um botão, anota os nomes que o gravador usa nesse aparelho.
     * Do painel do Android só entram textos que falam de gravar ou de tela, pra não
     * pegar notificação de ninguém.
     */
    fun anota(): String {
        val out = StringBuilder("ZAP GUARD ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE}\n")
        acha { p, t, n ->
            if (t.isNotEmpty() && t.length < 60 && (p == CAPTURA || t.contains("grava") ||
                    t.contains("record") || t.contains("tela") || t.contains("screen")))
                out.append(p.substringAfterLast('.')).append(" | ").append(t)
                    .append(if (n.isClickable) " | clica" else "").append('\n')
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
            val rola = acha { p, _, n -> p == SYSUI && n.isScrollable } ?: return false
            if (!rola.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return false
            delay(500)
        }
        return false
    }

    private suspend fun fechaPainel() {
        svc.performGlobalAction(
            if (android.os.Build.VERSION.SDK_INT >= 31)
                AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE
            else AccessibilityService.GLOBAL_ACTION_BACK
        )
        delay(200)
    }

    // ---- reconhecer os botões ----
    private fun ehAtalho(p: String, t: String, n: AccessibilityNodeInfo) = p == SYSUI && (
        t.startsWith("gravador de tela") || t.startsWith("gravar tela") ||
            t.startsWith("gravacao de tela") || t.startsWith("gravador de ecra") ||
            t.startsWith("screen record") || t.startsWith("record screen"))

    private fun ehIniciar(p: String, t: String, n: AccessibilityNodeInfo) =
        t.startsWith("iniciar grava") || t.startsWith("comecar grava") ||
            t.startsWith("start record") || (p == CAPTURA && (t == "iniciar" || t == "start"))

    private fun ehParar(p: String, t: String, n: AccessibilityNodeInfo): Boolean {
        val verbo = t.startsWith("parar") || t.startsWith("interromper") ||
            t.startsWith("finalizar") || t.startsWith("stop")
        return verbo && (p == CAPTURA || t.contains("gravacao") || t.contains("record"))
    }

    // ---- procurar e tocar ----
    private fun acha(serve: (String, String, AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val janelas = try { svc.windows } catch (_: Exception) { return null }
        for (j in janelas) {
            val raiz = j.root ?: continue
            val pkg = raiz.packageName?.toString() ?: continue
            if (Wa.isWa(pkg) || (pkg != SYSUI && pkg != CAPTURA)) continue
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

    private fun limpa(s: CharSequence?): String =
        if (s.isNullOrBlank()) "" else Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").lowercase().trim()

    companion object {
        private const val SYSUI = "com.android.systemui"
        private const val CAPTURA = "com.samsung.android.app.smartcapture"
    }
}

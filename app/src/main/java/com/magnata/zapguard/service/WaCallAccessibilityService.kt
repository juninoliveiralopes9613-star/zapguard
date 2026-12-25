package com.magnata.zapguard.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import com.magnata.zapguard.ui.Rosto.Cara
import com.magnata.zapguard.util.ImportaTela
import com.magnata.zapguard.util.Prefs
import com.magnata.zapguard.util.Wa
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Mostra a bolinha quando o WhatsApp está na tela e, quando ela é tocada, liga e desliga
 * o gravador de tela do Samsung. Dos outros apps só olha o NOME do pacote que está
 * aberto, pra saber quando esconder a bolinha: não lê nem guarda nada deles.
 */
class WaCallAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val relogio = Handler(Looper.getMainLooper())
    private val confere = Runnable { atualizaBola() }
    private var bola: Bolinha? = null
    private var preta: TelaPreta? = null
    private var gravador: GravadorTela? = null

    private var emChamada = false
    private var pkgZap = Wa.PKG_MAIN
    private var contato = ""
    private var inicioChamada = 0L
    private var inicioTela = 0L
    private var soAudio = true

    override fun onServiceConnected() {
        super.onServiceConnected()
        gravador = GravadorTela(this)
        preta = TelaPreta(this)
        bola = Bolinha(this, { tocou() }, { trocaModo() })
        inst = this
        atualizaBola()
    }

    override fun onUnbind(intent: Intent?): Boolean { limpa(); return super.onUnbind(intent) }

    override fun onDestroy() { limpa(); scope.cancel(); super.onDestroy() }

    private fun limpa() {
        inst = null
        relogio.removeCallbacksAndMessages(null)
        preta?.esconde(); bola?.esconde()
    }

    // ---------- quando a bolinha aparece ----------
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        relogio.removeCallbacks(confere)
        relogio.postDelayed(confere, 120)
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (Wa.isWa(event.packageName?.toString()) && isVoip(event.className?.toString() ?: ""))
            grabContact()?.let { CallState.lastContact = it }
    }

    fun atualizaBola() {
        val b = bola ?: return
        if (!Prefs.bolaOn(this)) { if (b.cara == Cara.PRONTA) b.esconde(); return }
        val app = appNaTela()
        if (Wa.isWa(app) && b.cara == Cara.PRONTA && !emChamada) pkgZap = app!!
        // enquanto grava ela fica visível em qualquer lugar, senão não dá pra terminar
        if (Wa.isWa(app) || b.cara != Cara.PRONTA) b.mostra() else if (app != null) b.esconde()
    }

    private fun appNaTela(): String? = try {
        windows.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode
        }?.root?.packageName?.toString()
    } catch (_: Exception) { null }

    // ---------- avisos do leitor de notificações ----------
    fun chamadaComecou(pkg: String, nome: String) = scope.launch {
        emChamada = true
        pkgZap = pkg
        contato = nome
        inicioChamada = System.currentTimeMillis()
    }

    fun chamadaAcabou() = scope.launch {
        if (!emChamada) return@launch
        emChamada = false
        when (bola?.cara) {
            Cara.GRAVANDO -> termina()
            Cara.PRONTA -> {
                // gravou na mão pelo painel? guarda o áudio e não mexe no vídeo dele
                if (importa(inicioChamada, 6, ImportaTela.Modo.COPIA_AUDIO) == ImportaTela.Fim.SALVOU)
                    avisa("Guardei o áudio na aba Chamadas")
                contato = ""
            }
            else -> {}
        }
    }

    // ---------- toques ----------
    private fun tocou() {
        when (bola?.cara) {
            Cara.PRONTA -> scope.launch { comeca() }
            Cara.GRAVANDO -> scope.launch { termina() }
            else -> {}
        }
    }

    private fun trocaModo() {
        if (bola?.cara != Cara.PRONTA) return
        val novo = !Prefs.soAudio(this)
        Prefs.setSoAudio(this, novo)
        avisa(if (novo) "Modo tela preta: só o áudio" else "Modo tela normal: vídeo com a pessoa")
    }

    private suspend fun comeca() {
        soAudio = Prefs.soAudio(this)
        bola?.muda(Cara.ABRINDO)
        inicioTela = System.currentTimeMillis()
        if (gravador?.liga() == true) {
            if (soAudio) { preta?.mostra(); bola?.praFrente() }
            bola?.muda(Cara.GRAVANDO)
        } else {
            anota("ligar")
            bola?.muda(Cara.PRONTA)
            avisa("Não consegui ligar o gravador do Samsung. Vê se o botão Gravador de tela está no painel de cima.")
            atualizaBola()
        }
    }

    private suspend fun termina() {
        bola?.muda(Cara.SALVANDO)
        preta?.esconde()
        delay(350)   // o botão de parar do Samsung volta a ficar visível
        val parou = gravador?.desliga() == true
        if (!parou) anota("parar")
        if (!parou) avisa("Toca no quadradinho do gravador do Samsung pra parar. Eu guardo assim que ele terminar.")
        val fim = importa(inicioTela, if (parou) 40 else 180,
            if (soAudio) ImportaTela.Modo.SO_AUDIO else ImportaTela.Modo.VIDEO)
        avisa(when (fim) {
            ImportaTela.Fim.SALVOU -> "Pronto, tá na aba Chamadas"
            ImportaTela.Fim.SEM_SOM -> "Saiu sem som. No gravador do Samsung, escolhe Sons de mídia e microfone."
            ImportaTela.Fim.SEM_PERMISSAO -> "Falta liberar o acesso aos arquivos no ZAP GUARD."
            ImportaTela.Fim.NADA -> "Não achei a gravação. Confere na Galeria, em Gravações de tela."
        })
        if (!emChamada) contato = ""
        bola?.muda(Cara.PRONTA)
        atualizaBola()
    }

    private suspend fun importa(desde: Long, espera: Int, modo: ImportaTela.Modo): ImportaTela.Fim {
        val nome = contato.ifBlank { CallState.lastContact ?: "Chamada" }
        val pkg = pkgZap
        return withContext(Dispatchers.IO) {
            ImportaTela.novos(applicationContext, desde, pkg, nome, espera, modo)
        }
    }

    private fun anota(onde: String) {
        val t = gravador?.anota() ?: return
        try {
            val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOCUMENTS), "ZapGuard")
            dir.mkdirs()
            java.io.File(dir, "diagnostico-$onde.txt").writeText(t)
        } catch (_: Exception) {}
    }

    private fun avisa(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    override fun onInterrupt() {}

    // ---------- nome de quem está na chamada ----------
    private fun isVoip(cls: String): Boolean {
        val l = cls.lowercase()
        return l.contains("voip") || l.contains("callactivity") || l.contains("voicecall") ||
            l.contains("videocall") || l.contains("calling")
    }

    private fun grabContact(): String? {
        val root = rootInActiveWindow ?: return null
        if (!Wa.isWa(root.packageName?.toString())) return null
        val texts = ArrayList<String>()
        collectTexts(root, texts, 0)
        val ignore = setOf("whatsapp", "mudo", "mute", "viva-voz", "alto-falante", "speaker",
            "encerrar", "câmera", "camera", "chamada de voz", "chamada de vídeo", "adicionar",
            "voice call", "video call", "ligando", "calling", "conectando", "connecting",
            "criptografia", "encrypted", "segurando", "toque", "chamando")
        return texts.map { it.trim() }
            .firstOrNull { t ->
                t.length in 2..40 &&
                    !Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(t) &&
                    !Regex("^[\\d +()-]+$").matches(t) &&
                    ignore.none { t.lowercase().contains(it) }
            }
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: ArrayList<String>, depth: Int) {
        node ?: return
        if (depth > 40 || out.size > 120) return
        node.text?.let { if (it.isNotBlank()) out.add(it.toString()) }
        for (i in 0 until node.childCount) collectTexts(node.getChild(i), out, depth + 1)
    }

    companion object {
        @Volatile var inst: WaCallAccessibilityService? = null
    }
}

package com.magnata.zapguard.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.magnata.zapguard.util.Prefs
import com.magnata.zapguard.util.Wa

/**
 * Detecta quando uma ligação (voz/vídeo) do WhatsApp ou WhatsApp Business
 * entra e sai da tela, pra ligar e desligar a gravação automaticamente.
 */
class WaCallAccessibilityService : AccessibilityService() {

    @Volatile private var recording = false
    private var lastContact = "Ligação"

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return

        val pkg = event.packageName?.toString()
        val cls = event.className?.toString() ?: ""

        val isCallScreen = Wa.isWa(pkg) && isVoip(cls)

        if (isCallScreen && !recording) {
            if (!Prefs.recOn(this)) return
            lastContact = grabContact() ?: "Ligação"
            RecorderService.startRec(this, pkg ?: Wa.PKG_MAIN, lastContact)
            recording = true
            return
        }

        // Se estava gravando, confere se a tela de chamada ainda existe
        if (recording && !anyVoipWindowOpen()) {
            RecorderService.stopRec(this)
            recording = false
        }
    }

    override fun onInterrupt() {}

    private fun isVoip(cls: String): Boolean {
        val l = cls.lowercase()
        return l.contains("voip") || l.contains("callactivity") || l.contains("voicecall") ||
            l.contains("videocall")
    }

    private fun anyVoipWindowOpen(): Boolean {
        return try {
            windows?.any { w ->
                val r = w.root ?: return@any false
                val p = r.packageName?.toString()
                Wa.isWa(p) && looksLikeCall(r)
            } ?: false
        } catch (e: Exception) {
            // se não conseguir ler as janelas, assume que acabou
            false
        }
    }

    // procura marcas de tela de chamada: botão de encerrar, mudo, viva-voz, timer
    private fun looksLikeCall(root: AccessibilityNodeInfo): Boolean {
        val marks = listOf("mudo", "mute", "viva-voz", "alto-falante", "speaker",
            "encerrar", "end call", "câmera", "camera", "virar", "flip")
        val texts = ArrayList<String>()
        collectTexts(root, texts, 0)
        val joined = texts.joinToString(" ").lowercase()
        if (marks.any { joined.contains(it) }) return true
        // timer tipo 00:12 / 1:05
        return texts.any { Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(it.trim()) }
    }

    private fun grabContact(): String? {
        val root = rootInActiveWindow ?: return null
        val texts = ArrayList<String>()
        collectTexts(root, texts, 0)
        val ignore = setOf("whatsapp", "mudo", "mute", "viva-voz", "alto-falante", "speaker",
            "encerrar", "câmera", "camera", "chamada de voz", "chamada de vídeo",
            "voice call", "video call", "ligando", "calling", "conectando", "connecting")
        return texts.map { it.trim() }
            .firstOrNull { t ->
                t.length in 2..40 &&
                    !Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(t) &&
                    ignore.none { t.lowercase().contains(it) }
            }
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: ArrayList<String>, depth: Int) {
        node ?: return
        if (depth > 40 || out.size > 120) return
        node.text?.let { if (it.isNotBlank()) out.add(it.toString()) }
        for (i in 0 until node.childCount) collectTexts(node.getChild(i), out, depth + 1)
    }
}

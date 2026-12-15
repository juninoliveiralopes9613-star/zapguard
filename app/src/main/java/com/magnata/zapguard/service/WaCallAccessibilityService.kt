package com.magnata.zapguard.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.magnata.zapguard.util.Wa

/**
 * Enquanto a tela de ligação do WhatsApp/Business está aberta, pega o nome do
 * contato e guarda em CallState. Quem liga/desliga a gravação é o listener de
 * notificações (notificação de "ligação em andamento").
 */
class WaCallAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString()
        if (!Wa.isWa(pkg)) return
        val cls = event.className?.toString() ?: ""
        if (!isVoip(cls)) return
        grabContact()?.let { CallState.lastContact = it }
    }

    override fun onInterrupt() {}

    private fun isVoip(cls: String): Boolean {
        val l = cls.lowercase()
        return l.contains("voip") || l.contains("callactivity") || l.contains("voicecall") ||
            l.contains("videocall") || l.contains("calling")
    }

    private fun grabContact(): String? {
        val root = rootInActiveWindow ?: return null
        val texts = ArrayList<String>()
        collectTexts(root, texts, 0)
        val ignore = setOf("whatsapp", "mudo", "mute", "viva-voz", "alto-falante", "speaker",
            "encerrar", "câmera", "camera", "chamada de voz", "chamada de vídeo", "adicionar",
            "voice call", "video call", "ligando", "calling", "conectando", "connecting",
            "criptografia", "encrypted", "segurando", "toque")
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
}

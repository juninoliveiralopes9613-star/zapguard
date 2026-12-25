package com.magnata.zapguard.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.magnata.zapguard.data.AppDatabase
import com.magnata.zapguard.data.MessageEntity
import com.magnata.zapguard.util.Prefs
import com.magnata.zapguard.util.Wa
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 1) Liga/desliga a gravação pela notificação de "ligação em andamento".
 * 2) Guarda as mensagens que chegam (só contato, grupo é ignorado) pra ver as apagadas.
 */
class WaNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var callKey: String? = null

    override fun onListenerConnected() { super.onListenerConnected(); inst = this }
    override fun onListenerDisconnected() { inst = null; super.onListenerDisconnected() }
    override fun onDestroy() { inst = null; super.onDestroy() }

    companion object {
        @Volatile private var inst: WaNotificationListenerService? = null

        /** aviso fixo do gravador de tela do celular, só se ele estiver gravando agora */
        private fun avisoGravando(): Notification? = try {
            inst?.activeNotifications?.firstOrNull { s ->
                s.packageName in GravadorTela.GRAVADORES && s.isOngoing && s.notification.let { n ->
                    val t = GravadorTela.limpa("${n.extras.getCharSequence(Notification.EXTRA_TITLE)} " +
                        "${n.extras.getCharSequence(Notification.EXTRA_TEXT)}")
                    n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) || acaoParar(n) != null ||
                        listOf("gravando", "em andamento", "recording", "parar", "stop").any { t.contains(it) }
                }
            }?.notification
        } catch (_: Exception) { null }

        private fun acaoParar(n: Notification) = n.actions?.firstOrNull {
            val t = GravadorTela.limpa(it.title)
            t.startsWith("parar") || t.startsWith("interromper") || t.startsWith("finalizar") || t.startsWith("stop")
        }

        fun gravadorRodando() = avisoGravando() != null

        /** aperta o Parar do próprio aviso, quando ele tem esse botão */
        fun paraGravador(): Boolean = try {
            val pi = avisoGravando()?.let { acaoParar(it) }?.actionIntent
            pi?.send(); pi != null
        } catch (_: Exception) { false }
    }

    private val deletedMarks = listOf(
        "esta mensagem foi apagada", "você apagou esta mensagem",
        "this message was deleted", "you deleted this message"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName
        if (!Wa.isWa(pkg)) return
        val n = sbn.notification ?: return
        val ex = n.extras ?: return

        // ---- LIGAÇÃO ----
        if (n.category == Notification.CATEGORY_CALL) {
            val body = textOf(ex).lowercase()
            val ringing = listOf("recebida", "incoming", "tocando", "chamando", "perdida", "missed")
                .any { body.contains(it) }
            val active = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) ||
                ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0 && !ringing)
            if (active && callKey != sbn.key) {
                val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
                val contact = (title?.takeIf { it.isNotBlank() && !it.contains("whatsapp", true) }
                    ?: CallState.lastContact ?: "Ligacao")
                    .takeIf { it.isNotBlank() && !it.equals("WhatsApp", true) } ?: "Ligacao"
                callKey = sbn.key
                if (Prefs.bolaOn(this) && WaCallAccessibilityService.inst != null) {
                    WaCallAccessibilityService.inst?.chamadaComecou(pkg, contact)
                } else if (Prefs.recOn(this) && !CallState.recording) {
                    RecorderService.startRec(this, pkg, contact)
                }
            }
            return
        }

        // ---- MENSAGEM ----
        if (!Prefs.msgOn(this)) return
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return
        if (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null) return

        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return
        if (title.isEmpty()) return
        if (title.equals("WhatsApp", true) || title.equals("WhatsApp Business", true)) return

        val body = textOf(ex)
        if (body.isEmpty()) return
        if (Regex("^\\d+\\s+(mensage|new message)").containsMatchIn(body.lowercase())) return
        if (body.lowercase().contains("verificando novas mensagens")) return

        val key = "$pkg|$title"
        if (deletedMarks.any { body.lowercase().contains(it) }) {
            scope.launch {
                val dao = AppDatabase.get(applicationContext).messageDao()
                dao.lastLive(key)?.let { dao.markDeleted(it.id) }
            }
            return
        }

        val m = MessageEntity(
            pkg = pkg, contact = title, body = body,
            postedAt = System.currentTimeMillis(), deleted = false, matchKey = key
        )
        scope.launch {
            val dao = AppDatabase.get(applicationContext).messageDao()
            // evita duplicar a mesma mensagem (a notificação às vezes é reenviada)
            val last = dao.lastLive(key)
            if (last == null || last.body != m.body || System.currentTimeMillis() - last.postedAt > 2000) {
                dao.insert(m)
            }
            dao.purgeOld(System.currentTimeMillis() - 60L * 24 * 3600 * 1000)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        if (callKey != null && sbn.key == callKey) {
            callKey = null
            CallState.lastContact = null
            WaCallAccessibilityService.inst?.chamadaAcabou()
            if (CallState.recording) RecorderService.stopRec(this)
        }
    }

    private fun textOf(ex: android.os.Bundle): String {
        return (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_SUB_TEXT))?.toString()?.trim() ?: ""
    }
}

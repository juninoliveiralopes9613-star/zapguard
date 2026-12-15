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
 * Guarda as mensagens que chegam no WhatsApp/Business pra conseguir ver
 * depois mesmo se a pessoa apagar. SÓ conversa de contato — grupo é ignorado.
 */
class WaNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val deletedMarks = listOf(
        "esta mensagem foi apagada",
        "você apagou esta mensagem",
        "this message was deleted",
        "you deleted this message"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (!Prefs.msgOn(this)) return
        val pkg = sbn.packageName
        if (!Wa.isWa(pkg)) return

        val n = sbn.notification ?: return
        if (n.category == Notification.CATEGORY_CALL) return
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val ex = n.extras ?: return

        // grupo? ignora
        if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return
        if (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null) return

        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return
        if (title.isEmpty()) return
        if (title.equals("WhatsApp", true) || title.equals("WhatsApp Business", true)) return

        var body = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim() ?: return
        if (body.isEmpty()) return

        // resumo tipo "5 mensagens de 2 conversas" -> ignora
        if (Regex("^\\d+\\s+(mensage|new message|mensagens)").containsMatchIn(body.lowercase())) return

        val key = "$pkg|$title"

        // se for o aviso de apagada, marca a última mensagem viva do contato
        if (deletedMarks.any { body.lowercase().contains(it) }) {
            scope.launch {
                val dao = AppDatabase.get(applicationContext).messageDao()
                dao.lastLive(key)?.let { dao.markDeleted(it.id) }
            }
            return
        }

        val m = MessageEntity(
            pkg = pkg,
            contact = title,
            body = body,
            postedAt = System.currentTimeMillis(),
            deleted = false,
            matchKey = key
        )
        scope.launch {
            val dao = AppDatabase.get(applicationContext).messageDao()
            dao.insert(m)
            // limpeza: mais de 60 dias
            dao.purgeOld(System.currentTimeMillis() - 60L * 24 * 3600 * 1000)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) { /* nada por enquanto */ }
}

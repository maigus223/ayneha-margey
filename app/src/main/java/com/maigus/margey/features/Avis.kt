// SPDX-License-Identifier: GPL-3.0-or-later
// Margey - notifications : alertes, messages de groupe, messages apportés par le relais
// Concepteur et créateur : Mahamadou Issiaka MAIGA (MAIGUS)
package com.maigus.margey.features

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.maigus.margey.security.AppLock
import com.maigus.margey.text.Lang

object Avis {
    private const val ALERTS = "margey_alerts"
    private const val MESSAGES = "margey_messages"
    private var ctx: Context? = null

    /** Groupe ouvert à l'écran : ses messages ne sonnent pas. */
    @Volatile var openGroup: String? = null

    /** Essais automatiques uniquement : (sorte, titre). */
    internal var probe: ((String, String) -> Unit)? = null

    fun init(c: Context) { ctx = c.applicationContext }

    private fun en() = Lang.current == Lang.EN

    /** Les notifications d'Android n'ont pas la police AYNEHA : un texte en AYNEHA y serait illisible. */
    private fun readable(t: String) = t.none { it.isSurrogate() && it.code in 0xDBC0..0xDBFF }

    private fun body(type: String, text: String): String = when {
        type == "image" -> if (en()) "Photo" else "Photo"
        type == "audio" -> if (en()) "Voice message" else "Message vocal"
        AppLock.enabled || !readable(text) -> if (en()) "New message" else "Nouveau message"
        else -> text
    }

    private fun who(nick: String, fr: String, en: String) = if (nick.isNotBlank() && readable(nick)) nick else if (en()) en else fr

    fun alert(a: Alert) {
        val nick = who(a.nick, "un proche", "someone nearby")
        val title = if (en()) "Margey - Alert from $nick" else "Margey - Alerte de $nick"
        val what = listOfNotNull(
            a.text.takeIf { it.isNotBlank() && readable(it) },
            (if (en()) "Voice message" else "Message vocal").takeIf { a.voiceHash.isNotBlank() }
        ).joinToString(" - ")
        show(ALERTS, a.id.hashCode(), title, (Alerts.timeLabel(a.ts) + "\n" + what).trim(), true)
    }

    fun cancelAlert(id: String) { runCatching { nm()?.cancel(id.hashCode()) } }

    fun message(conversation: String, nick: String, type: String, text: String) =
        show(MESSAGES, ("p$conversation").hashCode(), who(nick, "Margey", "Margey"), body(type, text), false)

    fun group(gid: String, name: String, nick: String, type: String, text: String) {
        if (openGroup == gid) return
        val t = body(type, text)
        show(MESSAGES, ("g$gid").hashCode(), who(name, "Margey - Groupe", "Margey - Group"), if (nick.isNotBlank() && readable(nick)) "$nick : $t" else t, false)
    }

    private fun nm() = ctx?.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private fun show(channel: String, id: Int, title: String, text: String, urgent: Boolean) {
        probe?.invoke(channel, title)
        val c = ctx ?: return
        try {
            val nm = nm() ?: return
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(channel) == null) {
                nm.createNotificationChannel(NotificationChannel(channel, if (urgent) "Margey - Alertes / Alerts" else "Margey - Messages", NotificationManager.IMPORTANCE_HIGH))
            }
            val open = PendingIntent.getActivity(c, 0, Intent(c, com.bitchat.android.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            nm.notify(id, NotificationCompat.Builder(c, channel)
                .setSmallIcon(if (urgent) android.R.drawable.stat_sys_warning else android.R.drawable.stat_notify_chat)
                .setContentTitle(title)
                .setContentText(text.lineSequence().last())
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(if (urgent) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build())
        } catch (_: Exception) { }
    }
}

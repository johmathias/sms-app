package com.johmathias.sms

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput

object Notif {
    const val EXTRA_ADDRESS = "address"
    const val ACTION_READ = "com.johmathias.sms.MARK_READ"
    const val ACTION_COPY = "com.johmathias.sms.COPY_CODE"
    const val ACTION_REPLY = "com.johmathias.sms.REPLY"
    const val KEY_REPLY = "reply_text"

    private fun channelFor(ctx: Context, prefs: Prefs): String {
        val sound = prefs.sounds.value && prefs.sound.value == "default"
        val vib = prefs.vibrate.value
        val id = "msg_${if (sound) "s" else "n"}${if (vib) "v" else "n"}"
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(id) == null) {
            val imp = if (sound) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            val ch = NotificationChannel(id, "Messages", imp)
            if (!sound) ch.setSound(null, null)
            ch.enableVibration(vib)
            nm.createNotificationChannel(ch)
        }
        return id
    }

    fun show(ctx: Context, title: String, address: String, body: String, threadId: Long) {
        try {
            val prefs = Prefs(ctx)
            val store = Store(ctx)
            if (prefs.look(threadId).mute) return
            val secret = threadId in store.locked || threadId in store.hidden
            val hideText = secret || !prefs.preview.value
            val open = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_ADDRESS, address)
            }
            val rc = (threadId % 100000).toInt()
            val pi = PendingIntent.getActivity(ctx, rc, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val b = NotificationCompat.Builder(ctx, channelFor(ctx, prefs))
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(pi)
            if (secret) {
                b.setContentTitle("New message").setContentText("Open the app to read it")
            } else {
                b.setContentTitle(title).setContentText(if (hideText) "New message" else body)
                if (!hideText) b.setStyle(NotificationCompat.BigTextStyle().bigText(body))
                // a version that is safe to show on the lock screen
                if (hideText) {
                    b.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    b.setPublicVersion(
                        NotificationCompat.Builder(ctx, channelFor(ctx, prefs))
                            .setSmallIcon(android.R.drawable.stat_notify_chat)
                            .setContentTitle("New message").build(),
                    )
                }
                if (!hideText) {
                    findCode(body)?.let { code ->
                        val ci = Intent(ctx, NotifActionReceiver::class.java).setAction(ACTION_COPY).putExtra("code", code)
                        b.addAction(
                            0, "Copy code",
                            PendingIntent.getBroadcast(ctx, rc + 1, ci, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                        )
                    }
                    val ri = Intent(ctx, NotifActionReceiver::class.java).setAction(ACTION_REPLY)
                        .putExtra("thread", threadId).putExtra("address", address)
                    val reply = androidx.core.app.NotificationCompat.Action.Builder(
                        0, "Reply",
                        PendingIntent.getBroadcast(ctx, rc + 2, ri, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE),
                    ).addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply").build()).build()
                    b.addAction(reply)
                    val mi = Intent(ctx, NotifActionReceiver::class.java).setAction(ACTION_READ).putExtra("thread", threadId)
                    b.addAction(
                        0, "Mark as read",
                        PendingIntent.getBroadcast(ctx, rc + 3, mi, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                    )
                }
            }
            NotificationManagerCompat.from(ctx).notify(threadId.toInt(), b.build())
        } catch (e: SecurityException) {
            // notification permission not granted
        } catch (e: Exception) {
            // never crash the receiver
        }
    }

    fun cancel(ctx: Context, threadId: Long) {
        try {
            NotificationManagerCompat.from(ctx).cancel(threadId.toInt())
        } catch (e: Exception) {
            // ignore
        }
    }
}

/** Handles the buttons on a notification: Copy code, Reply, Mark as read. */
class NotifActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Notif.ACTION_COPY -> {
                val code = intent.getStringExtra("code") ?: return
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("code", code))
                Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
            }

            Notif.ACTION_READ -> {
                val t = intent.getLongExtra("thread", -1L)
                if (t >= 0) {
                    SmsRepo.markRead(context, t)
                    Notif.cancel(context, t)
                }
            }

            Notif.ACTION_REPLY -> {
                val t = intent.getLongExtra("thread", -1L)
                val addr = intent.getStringExtra("address") ?: return
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notif.KEY_REPLY)?.toString()
                if (!text.isNullOrBlank()) {
                    val ok = SmsRepo.send(context, addr, text.trim())
                    if (!ok) Toast.makeText(context, "Could not send the reply", Toast.LENGTH_SHORT).show()
                    if (t >= 0) {
                        SmsRepo.markRead(context, t)
                        Notif.cancel(context, t)
                    }
                }
            }
        }
    }
}

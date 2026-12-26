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

    /** The channel the current sound and vibration settings use. Created on first use. */
    fun channelFor(ctx: Context, prefs: Prefs): String {
        val sound = prefs.sounds.value && prefs.sound.value == "default"
        val vib = prefs.vibrate.value
        val id = "msg_${if (sound) "s" else "n"}${if (vib) "v" else "n"}"
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(id) == null) {
            val imp = if (sound) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            val ch = NotificationChannel(id, "Messages", imp)
            if (!sound) ch.setSound(null, null)
            ch.enableVibration(vib)
            ch.lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            nm.createNotificationChannel(ch)
        }
        return id
    }

    /** What the phone currently allows, for the notification check in Settings. */
    class Status(val enabled: Boolean, val popup: Boolean, val channelOn: Boolean, val batteryFree: Boolean)

    fun status(ctx: Context, prefs: Prefs): Status {
        val enabled = try { NotificationManagerCompat.from(ctx).areNotificationsEnabled() } catch (e: Exception) { true }
        var popup = true
        var channelOn = true
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val ch = nm.getNotificationChannel(channelFor(ctx, prefs))
            if (ch != null) {
                channelOn = ch.importance != NotificationManager.IMPORTANCE_NONE
                popup = ch.importance >= NotificationManager.IMPORTANCE_HIGH
            }
        } catch (e: Exception) {
            // keep the defaults
        }
        val battery = try {
            ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
        } catch (e: Exception) {
            true
        }
        return Status(enabled, popup, channelOn, battery)
    }

    private fun actionPi(ctx: Context, code: Int, i: Intent, mutable: Boolean = false): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code, i,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE),
        )

    private fun build(
        ctx: Context, prefs: Prefs, title: String, address: String, body: String,
        threadId: Long, secret: Boolean, hideText: Boolean, rich: Boolean,
    ): android.app.Notification {
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ADDRESS, address)
        }
        val rc = (threadId % 100000).toInt()
        val pi = PendingIntent.getActivity(ctx, rc, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val channel = channelFor(ctx, prefs)
        val b = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notif)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(pi)
        if (secret) {
            b.setContentTitle("New message").setContentText("Open the app to read it")
            b.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            b.setPublicVersion(
                NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_notif).setContentTitle("New message").build(),
            )
            return b.build()
        }
        b.setContentTitle(title).setContentText(if (hideText) "New message" else body)
        if (hideText) {
            b.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            b.setPublicVersion(
                NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_notif).setContentTitle("New message").build(),
            )
            return b.build()
        }
        if (!prefs.notifCompact.value) {
            if (rich) {
                // keep the earlier texts of this chat in one notification, like a conversation
                val me = androidx.core.app.Person.Builder().setName("Me").build()
                val them = androidx.core.app.Person.Builder().setName(title).build()
                val old = try {
                    val nm = ctx.getSystemService(NotificationManager::class.java)
                    nm.activeNotifications.firstOrNull { it.id == threadId.toInt() }?.notification
                } catch (e: Exception) {
                    null
                }
                val style = (old?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) }
                    ?: NotificationCompat.MessagingStyle(me))
                style.addMessage(body, System.currentTimeMillis(), them)
                b.setStyle(style)
            } else {
                b.setStyle(NotificationCompat.BigTextStyle().bigText(body))
            }
        }
        if (prefs.notifButtons.value) {
            findCode(body)?.let { code ->
                val ci = Intent(ctx, NotifActionReceiver::class.java).setAction(ACTION_COPY).putExtra("code", code)
                b.addAction(0, "Copy code", actionPi(ctx, rc + 1, ci))
            }
            val ri = Intent(ctx, NotifActionReceiver::class.java).setAction(ACTION_REPLY)
                .putExtra("thread", threadId).putExtra("address", address)
            b.addAction(
                NotificationCompat.Action.Builder(0, "Reply", actionPi(ctx, rc + 2, ri, true))
                    .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply").build()).build(),
            )
            val mi = Intent(ctx, NotifActionReceiver::class.java).setAction(ACTION_READ).putExtra("thread", threadId)
            b.addAction(0, "Mark as read", actionPi(ctx, rc + 3, mi))
        }
        return b.build()
    }

    fun show(ctx: Context, title: String, address: String, body: String, threadId: Long) {
        try {
            val prefs = Prefs(ctx)
            val store = Store(ctx)
            if (prefs.look(threadId).mute) return
            val secret = threadId in store.locked || threadId in store.hidden
            val hideText = secret || !prefs.preview.value
            val nm = NotificationManagerCompat.from(ctx)
            try {
                nm.notify(threadId.toInt(), build(ctx, prefs, title, address, body, threadId, secret, hideText, true))
            } catch (e: SecurityException) {
                throw e
            } catch (e: Exception) {
                // the rich version failed on this phone: send the plain one instead
                nm.notify(threadId.toInt(), build(ctx, prefs, title, address, body, threadId, secret, hideText, false))
            }
        } catch (e: SecurityException) {
            // notification permission not granted
        } catch (e: Exception) {
            // never crash the receiver
        }
    }

    /** A test notification, so you can check it appears and pops up. Returns false if the phone blocked it. */
    fun test(ctx: Context): Boolean {
        return try {
            val prefs = Prefs(ctx)
            val nm = NotificationManagerCompat.from(ctx)
            if (!nm.areNotificationsEnabled()) return false
            val open = Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
            val pi = PendingIntent.getActivity(ctx, 7, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, channelFor(ctx, prefs))
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("Test message")
                .setContentText("If you can see this, notifications work.")
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(990001, n)
            true
        } catch (e: Exception) {
            false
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

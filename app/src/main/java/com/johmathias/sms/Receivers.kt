package com.johmathias.sms

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony

/** Called by Android when a text arrives (only while this is the default messaging app). */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (parts.isNullOrEmpty()) return
        val address = parts[0].displayOriginatingAddress ?: return
        val body = parts.joinToString("") { it.displayMessageBody ?: "" }
        // numbers you blocked never reach you
        if (Prefs(context).isBlocked(address)) return
        val threadId = SmsRepo.saveIncoming(context, address, body, parts[0].timestampMillis)
        val shown = SmsRepo.contactName(context, address) ?: address
        Notif.show(context, shown, address, body, threadId)
    }
}

/** Android requires this receiver for a default messaging app. This app is SMS only, so it does nothing. */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // SMS only: picture messages are not supported.
    }
}

/** Android requires this service for "reply by message" from the call screen. */
class RespondService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}

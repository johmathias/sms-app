package com.johmathias.sms

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat

/** One conversation in the Home list. */
data class ThreadItem(
    val id: Long,
    val address: String,
    val name: String,
    val snippet: String,
    val date: Long,
    val unread: Int,
)

/** One text inside a conversation. */
data class Msg(
    val id: Long,
    val body: String,
    val date: Long,
    val mine: Boolean,
)

/** Everything that touches the phone's SMS database lives here. */
object SmsRepo {

    fun isDefault(ctx: Context): Boolean =
        Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName

    fun hasContactsPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /** Name saved in the phone's contacts, or null if the number is not saved. */
    fun contactName(ctx: Context, address: String): String? {
        if (address.isBlank() || !hasContactsPermission(ctx)) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(address),
            )
            ctx.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (e: Exception) {
            null
        }
    }

    /** All conversations, newest first. */
    fun threads(ctx: Context): List<ThreadItem> {
        val order = LinkedHashMap<Long, ThreadItem>()
        val unread = HashMap<Long, Int>()
        val names = HashMap<String, String>()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(
                    Telephony.Sms.THREAD_ID,
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                    Telephony.Sms.TYPE,
                    Telephony.Sms.READ,
                ),
                null, null, "date DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val tid = c.getLong(0)
                    val addr = c.getString(1) ?: ""
                    val body = c.getString(2) ?: ""
                    val date = c.getLong(3)
                    val type = c.getInt(4)
                    val read = c.getInt(5)
                    if (type == Telephony.Sms.MESSAGE_TYPE_INBOX && read == 0) {
                        unread[tid] = (unread[tid] ?: 0) + 1
                    }
                    if (!order.containsKey(tid)) {
                        val name = names.getOrPut(addr) { contactName(ctx, addr) ?: addr }
                        order[tid] = ThreadItem(tid, addr, name, body, date, 0)
                    }
                }
            }
        } catch (e: Exception) {
            return emptyList()
        }
        return order.values.map { it.copy(unread = unread[it.id] ?: 0) }
    }

    /** Texts of one conversation, oldest first. */
    fun messages(ctx: Context, threadId: Long): List<Msg> {
        val out = ArrayList<Msg>()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(
                    Telephony.Sms._ID,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                    Telephony.Sms.TYPE,
                ),
                "thread_id = ?", arrayOf(threadId.toString()), "date ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    out.add(
                        Msg(
                            id = c.getLong(0),
                            body = c.getString(1) ?: "",
                            date = c.getLong(2),
                            mine = c.getInt(3) != Telephony.Sms.MESSAGE_TYPE_INBOX,
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            // no permission yet: show nothing
        }
        return out
    }

    /** Marks every text in the conversation as read. Works only when this is the default app. */
    fun markRead(ctx: Context, threadId: Long) {
        try {
            val v = ContentValues().apply {
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            ctx.contentResolver.update(
                Telephony.Sms.CONTENT_URI, v,
                "thread_id = ? AND read = 0", arrayOf(threadId.toString()),
            )
        } catch (e: Exception) {
            // not the default app
        }
    }

    /** Sends a real SMS and saves it in the Sent box. */
    fun send(ctx: Context, address: String, body: String): Boolean {
        val to = address.trim()
        if (to.isEmpty() || body.isBlank()) return false
        return try {
            val sms: SmsManager = if (Build.VERSION.SDK_INT >= 31) {
                ctx.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = sms.divideMessage(body)
            if (parts.size > 1) {
                sms.sendMultipartTextMessage(to, null, parts, null, null)
            } else {
                sms.sendTextMessage(to, null, body, null, null)
            }
            val v = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, to)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            ctx.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, v)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Saves a text that just arrived. Returns the conversation id, or 0 if unknown. */
    fun saveIncoming(ctx: Context, address: String, body: String, date: Long): Long {
        try {
            val v = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.DATE_SENT, date)
                put(Telephony.Sms.READ, 0)
                put(Telephony.Sms.SEEN, 0)
            }
            ctx.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, v)
        } catch (e: Exception) {
            // ignore
        }
        return try {
            Telephony.Threads.getOrCreateThreadId(ctx, address)
        } catch (e: Exception) {
            0L
        }
    }

    /** True when two addresses are the same phone number (ignores +255 / 0 prefixes). */
    fun sameAddress(a: String, b: String): Boolean {
        if (a == b) return true
        val da = a.filter { it.isDigit() }
        val db = b.filter { it.isDigit() }
        if (da.length < 7 || db.length < 7) return false
        return da.takeLast(9) == db.takeLast(9)
    }

    /** Erase a whole conversation from the phone. Only works while this is the default SMS app. */
    fun deleteThread(ctx: Context, threadId: Long): Boolean = try {
        ctx.contentResolver.delete(
            Telephony.Sms.CONTENT_URI, "thread_id = ?", arrayOf(threadId.toString()),
        )
        true
    } catch (e: Exception) {
        false
    }
}

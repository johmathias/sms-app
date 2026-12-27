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
    val photo: String? = null,
)

/** One text inside a conversation. */
data class Msg(
    val id: Long,
    val body: String,
    val date: Long,
    val mine: Boolean,
    val failed: Boolean = false,
)

/** One SIM card of the phone. */
data class Sim(val subId: Int, val slot: Int, val carrier: String)

/** Everything that touches the phone's SMS database lives here. */
object SmsRepo {

    /** The name of the app your phone currently uses for texts, for the banner. */
    fun defaultAppName(ctx: Context): String = try {
        val pkg = Telephony.Sms.getDefaultSmsPackage(ctx)
        if (pkg == null) "none" else ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        "unknown"
    }

    /** True when this app is the phone's default messaging app (checked two ways, because some phones answer only one). */
    fun isDefault(ctx: Context): Boolean {
        val byPackage = try {
            Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName
        } catch (e: Exception) {
            false
        }
        if (byPackage) return true
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                val rm = ctx.getSystemService(android.app.role.RoleManager::class.java)
                if (rm != null && rm.isRoleHeld(android.app.role.RoleManager.ROLE_SMS)) return true
            } catch (e: Exception) {
                // ignore
            }
        }
        return false
    }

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

    /** Name and photo of a saved contact, or null when the number is not saved. */
    fun contactInfo(ctx: Context, address: String): Pair<String, String?>? {
        if (address.isBlank() || !hasContactsPermission(ctx)) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(address),
            )
            ctx.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI,
                ),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) Pair(c.getString(0) ?: address, c.getString(1)) else null }
        } catch (e: Exception) {
            null
        }
    }

    /** All conversations, newest first. */
    fun threads(ctx: Context): List<ThreadItem> {
        val order = LinkedHashMap<Long, ThreadItem>()
        val unread = HashMap<Long, Int>()
        val infos = HashMap<String, Pair<String, String?>?>()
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
                        val info = infos.getOrPut(addr) { contactInfo(ctx, addr) }
                        order[tid] = ThreadItem(tid, addr, info?.first ?: addr, body, date, 0, info?.second)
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
                            failed = c.getInt(3) == Telephony.Sms.MESSAGE_TYPE_FAILED,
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

    /** The SIM cards found in the phone (empty or one entry when the phone has one SIM). */
    fun sims(ctx: Context): List<Sim> {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) return emptyList()
        return try {
            val sm = ctx.getSystemService(android.telephony.SubscriptionManager::class.java)
            @Suppress("MissingPermission")
            val list = sm?.activeSubscriptionInfoList ?: emptyList()
            list.sortedBy { it.simSlotIndex }.map {
                Sim(it.subscriptionId, it.simSlotIndex + 1, (it.carrierName ?: "").toString())
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Sends a real SMS and saves it in the Sent box. subId -1 means the phone's default SIM. */
    fun send(ctx: Context, address: String, body: String, subId: Int = -1): Boolean {
        val to = address.trim()
        if (to.isEmpty() || body.isBlank()) return false
        try {
            val sms: SmsManager = if (Build.VERSION.SDK_INT >= 31) {
                val base = ctx.getSystemService(SmsManager::class.java)
                if (subId >= 0) base.createForSubscriptionId(subId) else base
            } else {
                @Suppress("DEPRECATION")
                if (subId >= 0) SmsManager.getSmsManagerForSubscriptionId(subId) else SmsManager.getDefault()
            }
            val parts = sms.divideMessage(body)
            if (parts.size > 1) {
                sms.sendMultipartTextMessage(to, null, parts, null, null)
            } else {
                sms.sendTextMessage(to, null, body, null, null)
            }
        } catch (e: Exception) {
            return false
        }
        try {
            val v = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, to)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            ctx.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, v)
        } catch (e: Exception) {
            // sent, but could not be saved (not the default app)
        }
        return true
    }

    /** Erase one text from the phone. Only works while this is the default SMS app. */
    fun deleteMessage(ctx: Context, id: Long): Boolean = try {
        ctx.contentResolver.delete(Telephony.Sms.CONTENT_URI, "_id = ?", arrayOf(id.toString()))
        true
    } catch (e: Exception) {
        false
    }

    /** Erase texts older than the given time, except in the listed conversations. */
    fun deleteOlderThan(ctx: Context, before: Long, keepThreads: Set<Long>, keepIds: Set<Long>): Int {
        var n = 0
        try {
            val ids = ArrayList<Long>()
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.THREAD_ID),
                "date < ?", arrayOf(before.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getLong(1) !in keepThreads && c.getLong(0) !in keepIds) ids.add(c.getLong(0))
                }
            }
            for (id in ids) if (deleteMessage(ctx, id)) n++
        } catch (e: Exception) {
            // not the default app
        }
        return n
    }

    /** All texts as JSON text, for a backup file. */
    fun exportJson(ctx: Context): String {
        val a = org.json.JSONArray()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ),
                null, null, "date ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    a.put(
                        org.json.JSONObject().put("a", c.getString(0) ?: "").put("b", c.getString(1) ?: "")
                            .put("d", c.getLong(2)).put("t", c.getInt(3)).put("r", c.getInt(4)),
                    )
                }
            }
        } catch (e: Exception) {
            // nothing to export
        }
        return org.json.JSONObject().put("app", "sms-app").put("version", 1).put("messages", a).toString()
    }

    /** Puts texts from a backup file back. Returns how many were added. Needs the default app. */
    fun importJson(ctx: Context, json: String): Int {
        var added = 0
        try {
            val a = org.json.JSONObject(json).getJSONArray("messages")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val addr = o.getString("a")
                val body = o.getString("b")
                val date = o.getLong("d")
                var exists = false
                ctx.contentResolver.query(
                    Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID),
                    "date = ? AND address = ? AND body = ?", arrayOf(date.toString(), addr, body), null,
                )?.use { c -> exists = c.moveToFirst() }
                if (exists) continue
                val v = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, addr)
                    put(Telephony.Sms.BODY, body)
                    put(Telephony.Sms.DATE, date)
                    put(Telephony.Sms.TYPE, o.optInt("t", 1))
                    put(Telephony.Sms.READ, o.optInt("r", 1))
                    put(Telephony.Sms.SEEN, 1)
                }
                if (ctx.contentResolver.insert(Telephony.Sms.CONTENT_URI, v) != null) added++
            }
        } catch (e: Exception) {
            // bad file or not the default app
        }
        return added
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

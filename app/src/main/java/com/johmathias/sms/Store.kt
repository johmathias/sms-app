package com.johmathias.sms

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class PinnedMsg(val id: Long, val text: String)
data class DelMsg(val id: Long, val thread: Long, val body: String, val date: Long, val mine: Boolean, val at: Long)

/**
 * Things the app remembers about conversations. Stored on the phone in SharedPreferences.
 * A delete here is soft: the texts stay in the phone's database until "Delete forever".
 */
class Store(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("sms_store", Context.MODE_PRIVATE)

    var pinned by mutableStateOf(readList("pinned"))
        private set
    var archived by mutableStateOf(readList("archived").toSet())
        private set
    var deleted by mutableStateOf(readMap("deleted"))
        private set
    var locked by mutableStateOf(readList("locked").toSet())
        private set
    var hidden by mutableStateOf(readList("hidden").toSet())
        private set
    var notSpam by mutableStateOf(readList("notSpam").toSet())
        private set
    var banDone by mutableStateOf(readList("banDone").toSet())
        private set
    var starred by mutableStateOf(readList("starred").toSet())
        private set
    var pinMsg by mutableStateOf(readPins())
        private set
    var delMsgs by mutableStateOf(readDelMsgs())
        private set

    private fun readList(key: String): List<Long> =
        (sp.getString(key, "") ?: "").split(",").mapNotNull { it.toLongOrNull() }

    private fun readMap(key: String): Map<Long, Long> {
        val out = LinkedHashMap<Long, Long>()
        for (part in (sp.getString(key, "") ?: "").split(",")) {
            val a = part.split(":")
            if (a.size == 2) {
                val k = a[0].toLongOrNull()
                val v = a[1].toLongOrNull()
                if (k != null && v != null) out[k] = v
            }
        }
        return out
    }

    private fun readPins(): Map<Long, PinnedMsg> {
        val out = LinkedHashMap<Long, PinnedMsg>()
        try {
            val o = JSONObject(sp.getString("pinMsg", "{}") ?: "{}")
            for (k in o.keys()) {
                val id = k.toLongOrNull() ?: continue
                val e = o.getJSONObject(k)
                out[id] = PinnedMsg(e.getLong("id"), e.getString("text"))
            }
        } catch (e: Exception) {
            // start fresh
        }
        return out
    }

    private fun readDelMsgs(): List<DelMsg> {
        val out = ArrayList<DelMsg>()
        try {
            val a = JSONArray(sp.getString("delMsgs", "[]") ?: "[]")
            for (i in 0 until a.length()) {
                val e = a.getJSONObject(i)
                out.add(
                    DelMsg(
                        e.getLong("id"), e.getLong("thread"), e.getString("body"),
                        e.getLong("date"), e.getBoolean("mine"), e.getLong("at"),
                    ),
                )
            }
        } catch (e: Exception) {
            // start fresh
        }
        return out
    }

    private fun save() {
        val pins = JSONObject()
        for ((k, v) in pinMsg) pins.put(k.toString(), JSONObject().put("id", v.id).put("text", v.text))
        val dm = JSONArray()
        for (d in delMsgs) {
            dm.put(
                JSONObject().put("id", d.id).put("thread", d.thread).put("body", d.body)
                    .put("date", d.date).put("mine", d.mine).put("at", d.at),
            )
        }
        sp.edit()
            .putString("pinned", pinned.joinToString(","))
            .putString("archived", archived.joinToString(","))
            .putString("deleted", deleted.entries.joinToString(",") { "${it.key}:${it.value}" })
            .putString("locked", locked.joinToString(","))
            .putString("hidden", hidden.joinToString(","))
            .putString("notSpam", notSpam.joinToString(","))
            .putString("banDone", banDone.joinToString(","))
            .putString("starred", starred.joinToString(","))
            .putString("pinMsg", pins.toString())
            .putString("delMsgs", dm.toString())
            .apply()
    }

    fun togglePin(id: Long) {
        pinned = if (id in pinned) pinned - id else pinned + id
        save()
    }

    fun archive(id: Long) {
        archived = archived + id
        pinned = pinned - id
        save()
    }

    fun unarchive(id: Long) {
        archived = archived - id
        save()
    }

    fun delete(id: Long) {
        deleted = deleted + (id to System.currentTimeMillis())
        pinned = pinned - id
        archived = archived - id
        save()
    }

    fun restore(id: Long) {
        deleted = deleted - id
        save()
    }

    /** Forget a conversation completely (after it was erased from the phone's database). */
    fun purge(id: Long) {
        deleted = deleted - id
        pinned = pinned - id
        archived = archived - id
        locked = locked - id
        hidden = hidden - id
        pinMsg = pinMsg - id
        save()
    }

    fun setLocked(id: Long, on: Boolean) {
        locked = if (on) locked + id else locked - id
        save()
    }

    fun setHidden(id: Long, on: Boolean) {
        hidden = if (on) hidden + id else hidden - id
        if (on) pinned = pinned - id
        save()
    }

    fun markNotSpam(id: Long) {
        notSpam = notSpam + id
        banDone = banDone + id
        save()
    }

    fun doneBanner(id: Long) {
        banDone = banDone + id
        save()
    }

    fun reopenBanner(id: Long) {
        banDone = banDone - id
        save()
    }

    fun toggleStar(msgId: Long) {
        starred = if (msgId in starred) starred - msgId else starred + msgId
        save()
    }

    fun setPinMsg(thread: Long, msg: PinnedMsg?) {
        pinMsg = if (msg == null) pinMsg - thread else pinMsg + (thread to msg)
        save()
    }

    fun deleteMsg(d: DelMsg) {
        delMsgs = delMsgs.filter { it.id != d.id } + d
        if (pinMsg[d.thread]?.id == d.id) pinMsg = pinMsg - d.thread
        save()
    }

    fun restoreMsg(id: Long) {
        delMsgs = delMsgs.filter { it.id != id }
        save()
    }

    fun purgeMsg(id: Long) = restoreMsg(id)
}

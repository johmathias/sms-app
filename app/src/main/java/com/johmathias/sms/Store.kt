package com.johmathias.sms

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Things the app remembers about conversations (pinned, archived, recently deleted).
 * Stored on the phone in SharedPreferences. A delete here is soft: the texts stay in the
 * phone's database until "Delete forever".
 */
class Store(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("sms_store", Context.MODE_PRIVATE)

    var pinned by mutableStateOf(readList("pinned"))
        private set
    var archived by mutableStateOf(readList("archived").toSet())
        private set
    var deleted by mutableStateOf(readMap("deleted"))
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

    private fun save() {
        sp.edit()
            .putString("pinned", pinned.joinToString(","))
            .putString("archived", archived.joinToString(","))
            .putString("deleted", deleted.entries.joinToString(",") { "${it.key}:${it.value}" })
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
        save()
    }
}

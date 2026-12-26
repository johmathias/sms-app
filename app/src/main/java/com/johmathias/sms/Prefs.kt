package com.johmathias.sms

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class SPref(private val sp: SharedPreferences, private val key: String, def: String) {
    private val st = mutableStateOf(sp.getString(key, def) ?: def)
    var value: String
        get() = st.value
        set(x) {
            st.value = x
            sp.edit().putString(key, x).apply()
        }
}

class BPref(private val sp: SharedPreferences, private val key: String, def: Boolean) {
    private val st = mutableStateOf(sp.getBoolean(key, def))
    var value: Boolean
        get() = st.value
        set(x) {
            st.value = x
            sp.edit().putBoolean(key, x).apply()
        }
}

/** How a chat background looks. kind: plain, graphite, silver, gradient, photo. */
data class WallCfg(
    val kind: String = "plain",
    val preset: String = "ocean",
    val c1: Int = 0xFF1F3C88.toInt(),
    val c2: Int = 0xFF8EC5FF.toInt(),
    val move: Boolean = true,
    val speed: String = "normal",
    val dim: Int = 0,
    val photo: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("kind", kind).put("preset", preset).put("c1", c1).put("c2", c2)
        .put("move", move).put("speed", speed).put("dim", dim).put("photo", photo)

    companion object {
        fun from(o: JSONObject?): WallCfg? {
            if (o == null) return null
            return WallCfg(
                o.optString("kind", "plain"), o.optString("preset", "ocean"),
                o.optInt("c1", 0xFF1F3C88.toInt()), o.optInt("c2", 0xFF8EC5FF.toInt()),
                o.optBoolean("move", true), o.optString("speed", "normal"),
                o.optInt("dim", 0), o.optString("photo", ""),
            )
        }
    }
}

/** Bubble colors and shape. A color of 0 means "automatic". */
data class BubCfg(
    val sent: Int = 0,
    val recv: Int = 0,
    val sentText: Int = 0,
    val recvText: Int = 0,
    val look: String = "glass",
    val corner: String = "soft",
    val size: Int = 0,
    val tail: Boolean = true,
    val pad: String = "normal",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("sent", sent).put("recv", recv).put("sentText", sentText).put("recvText", recvText)
        .put("look", look).put("corner", corner).put("size", size).put("tail", tail).put("pad", pad)

    companion object {
        fun from(o: JSONObject?): BubCfg? {
            if (o == null) return null
            return BubCfg(
                o.optInt("sent", 0), o.optInt("recv", 0), o.optInt("sentText", 0), o.optInt("recvText", 0),
                o.optString("look", "glass"), o.optString("corner", "soft"), o.optInt("size", 0),
                o.optBoolean("tail", true), o.optString("pad", "normal"),
            )
        }
    }
}

/** What one chat overrides. A null wall or bubble means "use the app default". */
data class ChatLook(val wall: WallCfg? = null, val bub: BubCfg? = null, val mute: Boolean = false)

fun sha(s: String): String =
    MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

/** Every setting of the app. Saved on the phone; the screens update by themselves when a value changes. */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("sms_prefs", Context.MODE_PRIVATE)

    val theme = SPref(sp, "theme", "system")
    val textSize = SPref(sp, "textSize", "system")
    val font = SPref(sp, "font", "system")
    val anim = BPref(sp, "anim", true)
    val glass = SPref(sp, "glass", "medium")
    val uiScale = SPref(sp, "uiScale", "phone")
    val notifCompact = BPref(sp, "notifCompact", false)
    val notifButtons = BPref(sp, "notifButtons", true)
    val sounds = BPref(sp, "sounds", true)
    val vibrate = BPref(sp, "vibrate", true)
    val preview = BPref(sp, "preview", true)
    val sound = SPref(sp, "sound", "default")
    val appLock = BPref(sp, "appLock", false)
    val spam = BPref(sp, "spam", true)
    val autoDel = SPref(sp, "autoDel", "never")
    val codeHash = SPref(sp, "codeHash", "")
    val simDef = SPref(sp, "simDef", "ask")

    var wall by mutableStateOf(WallCfg.from(parse(sp.getString("wall", null))) ?: WallCfg())
        private set
    var bub by mutableStateOf(BubCfg.from(parse(sp.getString("bub", null))) ?: BubCfg())
        private set
    var quick by mutableStateOf(loadQuick())
        private set
    var blocked by mutableStateOf(sp.getStringSet("blocked", emptySet())?.toSet() ?: emptySet())
        private set

    val looks = mutableStateMapOf<Long, ChatLook>()

    init {
        try {
            val o = JSONObject(sp.getString("looks", "{}") ?: "{}")
            for (k in o.keys()) {
                val id = k.toLongOrNull() ?: continue
                val e = o.getJSONObject(k)
                looks[id] = ChatLook(
                    WallCfg.from(e.optJSONObject("w")), BubCfg.from(e.optJSONObject("b")), e.optBoolean("m", false),
                )
            }
        } catch (e: Exception) {
            // start fresh
        }
    }

    private fun parse(s: String?): JSONObject? = try {
        if (s.isNullOrBlank()) null else JSONObject(s)
    } catch (e: Exception) {
        null
    }

    private fun loadQuick(): List<String> {
        val s = sp.getString("quick", null) ?: return listOf("Sawa", "Asante", "Nakupigia baadaye", "Niko njiani")
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { a.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun updateWall(w: WallCfg) {
        wall = w
        sp.edit().putString("wall", w.toJson().toString()).apply()
    }

    fun updateBub(b: BubCfg) {
        bub = b
        sp.edit().putString("bub", b.toJson().toString()).apply()
    }

    fun updateQuick(list: List<String>) {
        quick = list
        sp.edit().putString("quick", JSONArray(list).toString()).apply()
    }

    fun look(id: Long): ChatLook = looks[id] ?: ChatLook()

    fun setLook(id: Long, l: ChatLook) {
        looks[id] = l
        val o = JSONObject()
        for ((k, v) in looks) {
            val e = JSONObject()
            if (v.wall != null) e.put("w", v.wall.toJson())
            if (v.bub != null) e.put("b", v.bub.toJson())
            e.put("m", v.mute)
            o.put(k.toString(), e)
        }
        sp.edit().putString("looks", o.toString()).apply()
    }

    fun isBlocked(address: String): Boolean = blocked.any { SmsRepo.sameAddress(it, address) }

    fun block(address: String) {
        blocked = blocked + address
        sp.edit().putStringSet("blocked", blocked).apply()
    }

    fun unblock(address: String) {
        blocked = blocked.filter { !SmsRepo.sameAddress(it, address) }.toSet()
        sp.edit().putStringSet("blocked", blocked).apply()
    }

    fun hasCode(): Boolean = codeHash.value.isNotEmpty()
    fun setCode(c: String) {
        codeHash.value = sha(c.trim())
    }

    fun codeMatches(c: String): Boolean = hasCode() && sha(c.trim()) == codeHash.value
}

val LocalPrefs = staticCompositionLocalOf<Prefs> { error("Prefs not provided") }
val LocalStore = staticCompositionLocalOf<Store> { error("Store not provided") }

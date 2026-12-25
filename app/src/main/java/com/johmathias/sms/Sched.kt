package com.johmathias.sms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/** A text waiting to be sent at a chosen time. */
data class Sched(val id: Long, val address: String, val name: String, val body: String, val at: Long, val subId: Int)

object Scheduler {
    private const val ACTION = "com.johmathias.sms.SEND_SCHEDULED"
    val items = mutableStateOf(emptyList<Sched>())

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("sms_sched", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<Sched> {
        val out = ArrayList<Sched>()
        try {
            val a = JSONArray(sp(ctx).getString("list", "[]") ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(
                    Sched(
                        o.getLong("id"), o.getString("a"), o.getString("n"), o.getString("b"),
                        o.getLong("at"), o.optInt("s", -1),
                    ),
                )
            }
        } catch (e: Exception) {
            // empty
        }
        items.value = out
        return out
    }

    private fun save(ctx: Context, list: List<Sched>) {
        val a = JSONArray()
        for (s in list) {
            a.put(
                JSONObject().put("id", s.id).put("a", s.address).put("n", s.name).put("b", s.body)
                    .put("at", s.at).put("s", s.subId),
            )
        }
        sp(ctx).edit().putString("list", a.toString()).apply()
        items.value = list
    }

    private fun pending(ctx: Context, id: Long): PendingIntent {
        val i = Intent(ctx, SchedReceiver::class.java).setAction(ACTION).putExtra("id", id)
        return PendingIntent.getBroadcast(
            ctx, (id % 1_000_000).toInt(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun arm(ctx: Context, s: Sched) {
        try {
            val am = ctx.getSystemService(AlarmManager::class.java)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.at, pending(ctx, s.id))
        } catch (e: Exception) {
            // alarm not allowed
        }
    }

    fun add(ctx: Context, s: Sched) {
        save(ctx, load(ctx) + s)
        arm(ctx, s)
    }

    fun cancel(ctx: Context, id: Long) {
        try {
            ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, id))
        } catch (e: Exception) {
            // ignore
        }
        save(ctx, load(ctx).filter { it.id != id })
    }

    fun reschedule(ctx: Context, id: Long, at: Long) {
        val list = load(ctx)
        val s = list.firstOrNull { it.id == id } ?: return
        val n = s.copy(at = at)
        save(ctx, list.map { if (it.id == id) n else it })
        arm(ctx, n)
    }

    fun rearmAll(ctx: Context) {
        for (s in load(ctx)) {
            if (s.at <= System.currentTimeMillis()) sendNow(ctx, s.id) else arm(ctx, s)
        }
    }

    /** Sends a waiting text now and removes it from the list. */
    fun sendNow(ctx: Context, id: Long): Boolean {
        val s = load(ctx).firstOrNull { it.id == id } ?: return false
        val ok = SmsRepo.send(ctx, s.address, s.body, s.subId)
        if (ok) cancel(ctx, id)
        return ok
    }
}

class SchedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1L)
        if (id >= 0) Scheduler.sendNow(context, id)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Scheduler.rearmAll(context)
    }
}

// ---------- the time picker ----------

fun dayLabel(offset: Int): String {
    if (offset == 0) return "Today"
    if (offset == 1) return "Tomorrow"
    val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
    val d = c.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault()) ?: ""
    val m = c.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.getDefault()) ?: ""
    return "$d ${c.get(Calendar.DAY_OF_MONTH)} $m"
}

fun whenLabel(at: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = at }
    val diff = (c.get(Calendar.YEAR) - now.get(Calendar.YEAR)) * 366 + (c.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR))
    val t = "%02d:%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    val day = when (diff) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> dayLabel(diff.coerceAtLeast(0)).let { if (diff < 0) "Earlier" else it }
    }
    return "$day, $t"
}

@Composable
private fun Wheel(labels: List<String>, initial: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val p = LocalPal.current
    val itemH = 44.dp
    val state = rememberLazyListState(initialFirstVisibleItemIndex = initial)
    val fling = rememberSnapFlingBehavior(state)
    val sel by remember {
        derivedStateOf {
            val info = state.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: initial
        }
    }
    LaunchedEffect(sel) { onSelect(sel.coerceIn(0, labels.lastIndex)) }
    Box(modifier.height(itemH * 5)) {
        LazyColumn(
            state = state, flingBehavior = fling,
            contentPadding = PaddingValues(vertical = itemH * 2),
        ) {
            itemsIndexed(labels) { i, l ->
                Box(Modifier.fillMaxWidth().height(itemH), contentAlignment = Alignment.Center) {
                    Txt(l, if (i == sel) 22 else 18, if (i == sel) FontWeight.Medium else FontWeight.Normal, if (i == sel) p.fg else p.sub)
                }
            }
        }
    }
}

/** Hold the send button to get this: choose the day and time, then Schedule. */
@Composable
fun ScheduleDialog(title: String, startAt: Long?, onConfirm: (Long) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPal.current
    val now = Calendar.getInstance()
    val start = Calendar.getInstance().apply {
        if (startAt != null) {
            timeInMillis = startAt
        } else {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
        }
    }
    val startDay = if (startAt == null) 1 else
        ((start.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR)) + (start.get(Calendar.YEAR) - now.get(Calendar.YEAR)) * 365).coerceIn(0, 6)
    var day by remember { mutableIntStateOf(startDay) }
    var hour by remember { mutableIntStateOf(start.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableIntStateOf((start.get(Calendar.MINUTE) / 5).coerceIn(0, 11)) }
    val chosen = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute * 5)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val future = chosen.timeInMillis > System.currentTimeMillis() + 30_000L
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(p.card)
                    .border(0.5.dp, p.fg.copy(alpha = 0.12f), shape)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Txt(title, 20, FontWeight.Medium)
                Box {
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.track),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Wheel((0..6).map { dayLabel(it) }, startDay, { day = it }, Modifier.weight(1.6f))
                        Wheel((0..23).map { "%02d".format(it) }, hour, { hour = it }, Modifier.weight(1f))
                        Wheel((0..11).map { "%02d".format(it * 5) }, minute, { minute = it }, Modifier.weight(1f))
                    }
                }
                if (!future) Txt("Pick a later time.", 13, color = p.sub)
                PillButton(
                    "Schedule for ${dayLabel(day).substringBefore(' ')}, %02d:%02d".format(hour, minute * 5),
                    { onConfirm(chosen.timeInMillis) },
                    Modifier.fillMaxWidth(),
                    enabled = future,
                )
            }
        }
    }
}

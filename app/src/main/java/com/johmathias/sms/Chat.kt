package com.johmathias.sms

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One line in the chat: a time label, or a text (a real one, or one waiting to be sent). */
sealed interface ChatItem {
    val key: String

    data class Sep(val label: String, val at: Long) : ChatItem {
        override val key: String get() = "s$at"
    }

    data class M(val m: Msg, val sched: Sched? = null, val last: Boolean = true) : ChatItem {
        override val key: String get() = if (sched != null) "p${sched.id}" else "m${m.id}"
    }
}

private fun sepLabel(ctx: android.content.Context, ms: Long): String {
    val time = android.text.format.DateFormat.getTimeFormat(ctx).format(Date(ms))
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    fun same(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (same(now, c)) return "Today $time"
    val y = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (same(y, c)) return "Yesterday $time"
    return SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms)) + " " + time
}

/** Texts in time order, with a time label before each new group, then texts waiting to be sent. */
fun buildItems(ctx: android.content.Context, msgs: List<Msg>, waiting: List<Sched>): List<ChatItem> {
    val out = ArrayList<ChatItem>()
    var last = 0L
    for (m in msgs) {
        if (last == 0L || m.date - last > 60 * 60 * 1000L) out.add(ChatItem.Sep(sepLabel(ctx, m.date), m.date))
        out.add(ChatItem.M(m))
        last = m.date
    }
    if (waiting.isNotEmpty()) {
        out.add(ChatItem.Sep("Scheduled", -1L))
        for (s in waiting.sortedBy { it.at }) out.add(ChatItem.M(Msg(-s.id, s.body, s.at, true), s))
    }
    // the last text of a run from the same person gets the little tail
    for (i in out.indices) {
        val cur = out[i] as? ChatItem.M ?: continue
        val next = out.getOrNull(i + 1) as? ChatItem.M
        out[i] = cur.copy(last = next == null || next.m.mine != cur.m.mine)
    }
    return out
}

fun isEmojiOnly(s: String): Boolean {
    val t = s.trim()
    if (t.isEmpty() || t.length > 12) return false
    var i = 0
    while (i < t.length) {
        val cp = t.codePointAt(i)
        val ok = cp >= 0x1F000 || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp == 0xFE0F || cp == 0x200D
        if (!ok) return false
        i += Character.charCount(cp)
    }
    return true
}

// ---------- one message ----------

@Composable
fun MsgBubble(
    item: ChatItem.M,
    style: BubStyle,
    highlight: Boolean,
    starred: Boolean,
    interactive: Boolean,
    onLong: () -> Unit,
    onNumber: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val m = item.m
    val body = m.body
    val smart = remember(body, m.mine) { if (!m.mine) parseSmart(body) else null }
    val nums = remember(body) { findNumbers(body) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val longCb by rememberUpdatedState(onLong)
    val numCb by rememberUpdatedState(onNumber)
    val retryCb by rememberUpdatedState(onRetry)
    val tailW = if (style.tail) TAIL_DP else 0
    val padStart = style.padH + if (!m.mine) tailW else 0
    val padEnd = style.padH + if (m.mine) tailW else 0
    val padH = with(density) { padStart.dp.toPx() }
    val padV = with(density) { style.padV.dp.toPx() }

    val gestures = if (interactive) {
        Modifier.pointerInput(body, m.failed) {
            detectTapGestures(
                onLongPress = { longCb() },
                onTap = { pos ->
                    if (m.failed) {
                        retryCb()
                    } else {
                        val l = layout
                        if (l != null) {
                            val off = l.getOffsetForPosition(Offset(pos.x - padH, pos.y - padV))
                            val hit = nums.firstOrNull { off >= it.first && off <= it.second }
                            if (hit != null) numCb(hit.third)
                        }
                    }
                },
            )
        }
    } else {
        Modifier
    }
    val edge = if (highlight) Modifier.border(2.dp, p.fg, RoundedCornerShape(20.dp)) else Modifier

    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start,
    ) {
        if (smart != null) {
            val time = android.text.format.DateFormat.getTimeFormat(ctx).format(Date(m.date))
            Box(edge.then(if (interactive) Modifier.pointerInput(body) { detectTapGestures(onLongPress = { longCb() }) } else Modifier)) {
                SmartCard(smart, time)
            }
        } else if (isEmojiOnly(body)) {
            Box(Modifier.padding(horizontal = 6.dp).then(gestures)) { Txt(body.trim(), 44) }
        } else {
            val shape = remember(m.mine, style.radius, style.tail, item.last) {
                BubbleShape(m.mine, style.radius.toFloat(), tailW.toFloat(), style.tail && item.last)
            }
            val box = Modifier.widthIn(max = 300.dp).clip(shape).then(
                if (m.mine) Modifier.background(style.sent) else
                    Modifier.background(style.recvFill).border(0.5.dp, style.recvLine, shape),
            ).then(edge).then(gestures)
                .padding(start = padStart.dp, end = padEnd.dp, top = style.padV.dp, bottom = style.padV.dp)
            val text: AnnotatedString = remember(body, nums) {
                buildAnnotatedString {
                    append(body)
                    nums.forEach { addStyle(SpanStyle(textDecoration = TextDecoration.Underline), it.first, it.second) }
                }
            }
            Box(box) {
                Text(
                    text = text,
                    fontSize = style.textSize.sp,
                    fontFamily = LocalFont.current,
                    color = if (m.mine) style.sentText else style.recvText,
                    onTextLayout = { layout = it },
                )
            }
        }
        if (starred) Txt("★ Starred", 11, color = p.sub)
        if (m.failed) Txt("Not sent · Tap to retry", 12, color = p.danger)
        if (item.sched != null) Txt("Scheduled · ${whenLabel(item.sched.at)}", 12, color = p.sub)
    }
}

// ---------- the popup when you hold a message ----------

@Composable
private fun MessageMenu(
    item: ChatItem.M,
    style: BubStyle,
    pinnedHere: Boolean,
    starred: Boolean,
    canSend: Boolean,
    hasNumbers: Boolean,
    onDismiss: () -> Unit,
    onAction: (String) -> Unit,
    onQuick: (String) -> Unit,
) {
    val p = LocalPal.current
    val prefs = LocalPrefs.current
    val shape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 24.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MsgBubble(item, style, false, false, false, {}, {}, {})
                Column(
                    Modifier
                        .widthIn(max = 260.dp)
                        .clip(shape)
                        .background(p.card)
                        .border(0.5.dp, p.fg.copy(alpha = 0.12f), shape)
                        .align(if (item.m.mine) Alignment.End else Alignment.Start),
                ) {
                    @Composable
                    fun row(label: String, key: String, color: Color = p.fg) {
                        MenuItem(label, color) { onDismiss(); onAction(key) }
                    }
                    if (item.sched != null) {
                        row("Reschedule", "resched")
                        row("Send now", "sendnow")
                        row("Cancel scheduled", "cancelsched", p.danger)
                    } else {
                        if (item.m.failed) row("Retry", "retry")
                        row("Copy", "copy")
                        row("Select text", "select")
                        if (hasNumbers) row("Select number", "number")
                        row("Forward", "forward")
                        row(if (pinnedHere) "Unpin message" else "Pin message", "pin")
                        row(if (starred) "Remove star" else "Star", "star")
                        row("Delete", "delete", p.danger)
                    }
                }
                if (canSend && item.sched == null && prefs.quick.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        prefs.quick.forEach { q ->
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(p.card)
                                    .border(0.5.dp, p.fg.copy(alpha = 0.10f), RoundedCornerShape(50))
                                    .clickable { onDismiss(); onQuick(q) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) { Txt(q, 14, FontWeight.Medium) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(p.card)
                    .border(0.5.dp, p.fg.copy(alpha = 0.12f), shape)
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { content() }
        }
    }
}

private fun dial(ctx: android.content.Context, number: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
    } catch (e: Exception) {
        // no dialer available
    }
}

fun addContact(ctx: android.content.Context, number: String, forceNew: Boolean) {
    try {
        val i = Intent(ContactsContract.Intents.SHOW_OR_CREATE_CONTACT, Uri.fromParts("tel", number, null))
        if (forceNew) i.putExtra(ContactsContract.Intents.EXTRA_FORCE_CREATE, true)
        ctx.startActivity(i)
    } catch (e: Exception) {
        // no contacts app
    }
}

// ---------- the chat ----------

@Composable
fun ChatScreen(
    thread: ThreadItem,
    msgs: List<Msg>,
    isDefault: Boolean,
    sims: List<Sim>,
    onMakeDefault: () -> Unit,
    onBack: () -> Unit,
    onSend: (String, Int) -> Unit,
    onSchedule: (String, Long, Int) -> Unit,
    onRetry: (Msg) -> Unit,
    onDeleteMsg: (Msg) -> Unit,
    onComposeTo: (String, String) -> Unit,
    onAction: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val prefs = LocalPrefs.current
    val store = LocalStore.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var text by remember { mutableStateOf("") }
    var panel by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<ChatItem.M?>(null) }
    var selText by remember { mutableStateOf<String?>(null) }
    var numList by remember { mutableStateOf<List<String>?>(null) }
    var numSheet by remember { mutableStateOf<String?>(null) }
    var schedOpen by remember { mutableStateOf(false) }
    var reschedId by remember { mutableStateOf<Long?>(null) }
    var flash by remember { mutableStateOf<Long?>(null) }
    var simPick by remember { mutableIntStateOf(0) }

    BackHandler(enabled = panel != null) { panel = if (panel == "main") null else "main" }

    val gone = store.delMsgs.map { it.id }.toSet()
    val waiting = Scheduler.items.value.filter { SmsRepo.sameAddress(it.address, thread.address) }
    val items = remember(msgs, gone, waiting) { buildItems(ctx, msgs.filter { it.id !in gone }, waiting) }
    val rev = items.asReversed()
    val canCall = thread.address.any { it.isDigit() }
    val look = prefs.look(thread.id)
    val wall = look.wall ?: prefs.wall
    val style = rememberBubStyle(look.bub ?: prefs.bub, prefs.glass.value)
    val blocked = prefs.isBlocked(thread.address)
    val pin = store.pinMsg[thread.id]?.takeIf { pm -> msgs.any { it.id == pm.id && it.id !in gone } }
    val spamBan = prefs.spam.value && thread.id !in store.notSpam && isSpam(thread)
    val showBan = !blocked && thread.id !in store.banDone && (isUnknown(thread) || spamBan)

    val subs = sims
    val dual = subs.size > 1
    val subId: Int = when {
        !dual -> -1
        prefs.simDef.value == "ask" -> subs[simPick % subs.size].subId
        else -> prefs.simDef.value.toIntOrNull() ?: subs[0].subId
    }

    fun doSend() {
        val t = text.trim()
        if (t.isEmpty()) return
        onSend(t, subId)
        text = ""
    }

    fun jumpToPin() {
        val pm = pin ?: return
        val idx = rev.indexOfFirst { it.key == "m${pm.id}" }
        if (idx >= 0) {
            scope.launch {
                listState.animateScrollToItem(idx)
                flash = pm.id
                delay(1500)
                flash = null
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Wallpaper(wall, Modifier.fillMaxSize(), glow = true)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = p.fg) }
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).clickable { panel = "main" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(thread.name, 40.dp, thread.photo)
                    Spacer(Modifier.size(12.dp))
                    Txt(thread.name, 19, FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
                }
                if (canCall) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable { dial(ctx, thread.address) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Call, "Call", tint = p.fg, modifier = Modifier.size(22.dp)) }
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable { panel = "main" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.MoreVert, "More", tint = p.fg) }
            }
            if (pin != null) {
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (p.dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.8f))
                        .border(0.5.dp, p.fg.copy(alpha = 0.10f), shape)
                        .clickable { jumpToPin() }
                        .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt("Pinned message", 11, FontWeight.Medium, p.sub)
                        Txt(pin.text.replace("\n", " "), 14, maxLines = 1)
                    }
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable { store.setPinMsg(thread.id, null) },
                        contentAlignment = Alignment.Center,
                    ) { Txt("✕", 15, color = p.sub) }
                }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                items(rev, key = { it.key }) { item ->
                    when (item) {
                        is ChatItem.Sep -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (p.dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f))
                                    .padding(horizontal = 14.dp, vertical = 5.dp),
                            ) { Txt(item.label, 13, color = p.sub) }
                        }

                        is ChatItem.M -> Box(Modifier.padding(bottom = if (item.last) 8.dp else 2.dp)) {
                            MsgBubble(
                                item, style,
                                highlight = flash == item.m.id,
                                starred = item.m.id in store.starred,
                                interactive = true,
                                onLong = { menuFor = item },
                                onNumber = { numSheet = it },
                                onRetry = { onRetry(item.m) },
                            )
                        }
                    }
                }
            }
            // warnings above the typing bar
            if (showBan) {
                val shape = RoundedCornerShape(24.dp)
                Column(
                    Modifier
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(p.card)
                        .border(0.5.dp, p.fg.copy(alpha = 0.12f), shape)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Txt(if (spamBan) "This looks like spam" else "Not in your contacts", 17, FontWeight.Medium)
                    Txt(
                        if (spamBan) "Don't tap links or share codes and money." else "Do you know this number? Choose what to do.",
                        14, color = p.sub,
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (spamBan) {
                            PillButton("Not spam", { store.markNotSpam(thread.id) })
                            PillButton("Block", { prefs.block(thread.address); onToast("Number blocked") })
                            PillButton("Report", { prefs.block(thread.address); store.doneBanner(thread.id); onToast("Reported and blocked") })
                        } else {
                            PillButton("Add contact", { addContact(ctx, thread.address, true); store.doneBanner(thread.id) })
                            PillButton("Block", { prefs.block(thread.address); onToast("Number blocked") })
                            PillButton("Delete", { onAction("delete") })
                        }
                    }
                }
            }
            if (blocked) {
                val shape = RoundedCornerShape(24.dp)
                Row(
                    Modifier
                        .navigationBarsPadding()
                        .padding(12.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(p.card)
                        .border(0.5.dp, p.fg.copy(alpha = 0.12f), shape)
                        .padding(start = 18.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt("You blocked this number", 16, FontWeight.Medium)
                        Txt("You can't send messages to this number.", 13, color = p.sub)
                    }
                    PillButton("Unblock", { prefs.unblock(thread.address); store.reopenBanner(thread.id); onToast("Number unblocked") })
                }
            } else if (isDefault) {
                val pill = RoundedCornerShape(26.dp)
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (dual && prefs.simDef.value == "ask") {
                            val s = subs[simPick % subs.size]
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(p.track)
                                    .clickable { simPick = (simPick + 1) % subs.size }
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                            ) { Txt("SIM ${s.slot} ${s.carrier}".trim() + "  ⇄", 12, FontWeight.Medium) }
                        }
                        PillField(
                            text, { text = it }, "Text message",
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(pill)
                                .background(if (p.dark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.8f))
                                .border(0.5.dp, p.fg.copy(alpha = 0.14f), pill)
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            maxLines = 5,
                        )
                    }
                    val can = text.isNotBlank()
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(if (can) p.accentBg else p.track)
                            .pointerInput(can) {
                                detectTapGestures(
                                    onTap = { if (can) doSend() },
                                    onLongPress = { if (can) schedOpen = true },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = if (can) p.accentFg else p.sub)
                    }
                }
            } else {
                Box(Modifier.navigationBarsPadding()) { DefaultBanner(onMakeDefault) }
            }
        }

        if (panel != null) {
            ChatPanel(
                thread = thread, page = panel ?: "main", canCall = canCall,
                onPage = { panel = it }, onClose = { panel = null },
                onAction = { onAction(it) }, onToast = onToast,
            )
        }
    }

    // ----- popups -----
    menuFor?.let { it0 ->
        val body = it0.m.body
        MessageMenu(
            item = it0, style = style,
            pinnedHere = pin?.id == it0.m.id,
            starred = it0.m.id in store.starred,
            canSend = isDefault && !blocked,
            hasNumbers = findNumbers(body).isNotEmpty(),
            onDismiss = { menuFor = null },
            onQuick = { q -> onSend(q, subId) },
            onAction = { act ->
                when (act) {
                    "copy" -> {
                        clip.setText(AnnotatedString(body))
                        onToast("Message copied")
                    }
                    "select" -> selText = body
                    "number" -> {
                        val n = findNumbers(body).map { it.third }
                        if (n.size == 1) numSheet = n[0] else numList = n
                    }
                    "forward" -> onComposeTo("", body)
                    "pin" -> {
                        if (pin?.id == it0.m.id) {
                            store.setPinMsg(thread.id, null)
                            onToast("Message unpinned")
                        } else {
                            store.setPinMsg(thread.id, PinnedMsg(it0.m.id, body))
                            onToast("Message pinned to top")
                        }
                    }
                    "star" -> store.toggleStar(it0.m.id)
                    "delete" -> onDeleteMsg(it0.m)
                    "retry" -> onRetry(it0.m)
                    "resched" -> reschedId = it0.sched?.id
                    "sendnow" -> it0.sched?.let { s -> if (!Scheduler.sendNow(ctx, s.id)) onToast("Could not send") }
                    "cancelsched" -> it0.sched?.let { s ->
                        Scheduler.cancel(ctx, s.id)
                        onToast("Scheduled text cancelled")
                    }
                }
            },
        )
    }
    selText?.let { t ->
        SimpleDialog({ selText = null }) {
            Txt("Select text", 20, FontWeight.Medium)
            Txt("Touch and hold a word to select it", 13, color = p.sub)
            SelectionContainer {
                Box(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) { Txt(t, 17) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Copy all", { clip.setText(AnnotatedString(t)); onToast("Message copied") })
                PillButton("Done", { selText = null })
            }
        }
    }
    numList?.let { list ->
        SimpleDialog({ numList = null }) {
            Txt("Phone numbers", 20, FontWeight.Medium)
            Txt("Choose one", 13, color = p.sub)
            list.forEach { n ->
                PillButton(n, { numList = null; numSheet = n }, Modifier.fillMaxWidth())
            }
        }
    }
    numSheet?.let { n ->
        SimpleDialog({ numSheet = null }) {
            Txt(n, 22, FontWeight.Medium)
            PillButton("Call", { numSheet = null; dial(ctx, n) }, Modifier.fillMaxWidth())
            PillButton("Send message", { numSheet = null; onComposeTo(n, "") }, Modifier.fillMaxWidth())
            PillButton("Copy", { clip.setText(AnnotatedString(n)); numSheet = null; onToast("Number copied") }, Modifier.fillMaxWidth())
            PillButton("Add contact", { numSheet = null; addContact(ctx, n, true) }, Modifier.fillMaxWidth())
        }
    }
    if (schedOpen) {
        ScheduleDialog("Schedule send", null, onConfirm = { at ->
            val t = text.trim()
            schedOpen = false
            if (t.isNotEmpty()) {
                onSchedule(t, at, subId)
                text = ""
                onToast("Scheduled for ${whenLabel(at)}")
            }
        }, onDismiss = { schedOpen = false })
    }
    reschedId?.let { id ->
        val cur = Scheduler.items.value.firstOrNull { it.id == id }
        ScheduleDialog("Reschedule", cur?.at, onConfirm = { at ->
            Scheduler.reschedule(ctx, id, at)
            reschedId = null
            onToast("Rescheduled · ${whenLabel(at)}")
        }, onDismiss = { reschedId = null })
    }
}

// ---------- chat details (tap the name) ----------

@Composable
private fun PanelRow(title: String, value: String? = null, color: Color = LocalPal.current.fg, onClick: (() -> Unit)?) {
    val p = LocalPal.current
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(title, 17, color = color, modifier = Modifier.weight(1f))
        if (value != null) Txt(value, 15, color = p.sub)
        if (onClick != null && color == p.fg) {
            Spacer(Modifier.size(8.dp))
            Txt("›", 20, color = p.sub)
        }
    }
}

@Composable
private fun ChatPanel(
    thread: ThreadItem,
    page: String,
    canCall: Boolean,
    onPage: (String) -> Unit,
    onClose: () -> Unit,
    onAction: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val prefs = LocalPrefs.current
    val store = LocalStore.current
    val look = prefs.look(thread.id)
    val known = !isUnknown(thread) && thread.name.trim() != thread.address.trim()
    val blocked = prefs.isBlocked(thread.address)
    Column(Modifier.fillMaxSize().background(p.bg)) {
        ScreenHeader(
            when (page) {
                "bg" -> "Background"
                "bub" -> "Bubble style"
                else -> "Details"
            },
        ) { if (page == "main") onClose() else onPage("main") }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            when (page) {
                "bg" -> {
                    CardColumn {
                        SwitchRow("Use the app default", "Turn off to give this chat its own background", look.wall == null) {
                            prefs.setLook(thread.id, look.copy(wall = if (it) null else prefs.wall))
                        }
                    }
                    if (look.wall != null) {
                        WallPicker(look.wall, "chat${thread.id}") { prefs.setLook(thread.id, look.copy(wall = it)) }
                    }
                }

                "bub" -> {
                    CardColumn {
                        SwitchRow("Use the app default", "Turn off to give this chat its own bubbles", look.bub == null) {
                            prefs.setLook(thread.id, look.copy(bub = if (it) null else prefs.bub))
                        }
                    }
                    if (look.bub != null) {
                        BubblePicker(look.bub) { prefs.setLook(thread.id, look.copy(bub = it)) }
                    }
                }

                else -> {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Avatar(thread.name, 96.dp, thread.photo)
                        Txt(thread.name, 24, FontWeight.Medium, maxLines = 2)
                        if (thread.name.trim() != thread.address.trim()) Txt(thread.address, 15, color = p.sub)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (canCall) PillButton("Call", { dial(ctx, thread.address) })
                            PillButton(if (known) "Contacts" else "Add contact", { addContact(ctx, thread.address, !known) })
                        }
                    }
                    SectionLabel("This chat")
                    CardColumn {
                        PanelRow("Background", if (look.wall == null) "App default" else "Custom") { onPage("bg") }
                        PanelRow("Bubble style", if (look.bub == null) "App default" else "Custom") { onPage("bub") }
                        SwitchRow("Mute notifications", null, look.mute) { prefs.setLook(thread.id, look.copy(mute = it)) }
                        SwitchRow("Pin to top", null, thread.id in store.pinned) { store.togglePin(thread.id) }
                    }
                    Spacer(Modifier.height(8.dp))
                    CardColumn {
                        PanelRow(if (thread.id in store.locked) "Remove lock" else "Lock chat", null) { onAction(if (thread.id in store.locked) "unlock" else "lock"); onClose() }
                        PanelRow(if (thread.id in store.hidden) "Unhide chat" else "Hide chat", null) { onAction(if (thread.id in store.hidden) "unhide" else "hide"); onClose() }
                        PanelRow("Archive", null) { onAction("archive") }
                        PanelRow(
                            if (blocked) "Unblock this number" else "Block this number", null,
                        ) {
                            if (blocked) prefs.unblock(thread.address) else prefs.block(thread.address)
                            onToast(if (blocked) "Number unblocked" else "Number blocked")
                        }
                        PanelRow("Delete conversation", null, p.danger) { onAction("delete") }
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

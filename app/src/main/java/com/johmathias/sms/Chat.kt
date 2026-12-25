package com.johmathias.sms

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One line in the chat: either a time label or a text. */
sealed interface ChatItem {
    val key: String

    data class Sep(val label: String, val at: Long) : ChatItem {
        override val key: String get() = "s$at"
    }

    data class M(val m: Msg) : ChatItem {
        override val key: String get() = "m${m.id}"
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

/** Texts in time order, with a time label before each new group (gap of an hour or more). */
fun buildItems(ctx: android.content.Context, msgs: List<Msg>): List<ChatItem> {
    val out = ArrayList<ChatItem>()
    var last = 0L
    for (m in msgs) {
        if (last == 0L || m.date - last > 60 * 60 * 1000L) out.add(ChatItem.Sep(sepLabel(ctx, m.date), m.date))
        out.add(ChatItem.M(m))
        last = m.date
    }
    return out
}

fun isEmojiOnly(s: String): Boolean {
    val t = s.trim()
    if (t.isEmpty() || t.length > 12) return false
    var i = 0
    while (i < t.length) {
        val cp = t.codePointAt(i)
        val ok = cp >= 0x1F000 || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF ||
            cp == 0xFE0F || cp == 0x200D
        if (!ok) return false
        i += Character.charCount(cp)
    }
    return true
}

@Composable
fun ChatBubble(m: Msg) {
    val p = LocalPal.current
    val received = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp)
    val sent = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start,
    ) {
        if (isEmojiOnly(m.body)) {
            Box(Modifier.padding(horizontal = 6.dp)) { Txt(m.body.trim(), 44) }
            return@Row
        }
        val base = Modifier.widthIn(max = 300.dp)
        if (m.mine) {
            val brush = if (p.dark) {
                Brush.verticalGradient(listOf(Color(0xFFF4F4F6), Color(0xFFC9C9CE)))
            } else {
                Brush.verticalGradient(listOf(Color(0xFFDADADF), Color(0xFFC4C4CA)))
            }
            Box(base.clip(sent).background(brush).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Txt(m.body, 16, color = p.sentFg)
            }
        } else {
            val fill = if (p.dark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.78f)
            val line = if (p.dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
            Box(
                base
                    .clip(received)
                    .background(fill)
                    .border(0.5.dp, line, received)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) { Txt(m.body, 16, color = p.fg) }
        }
    }
}

@Composable
private fun DetailsDialog(
    t: ThreadItem,
    pinned: Boolean,
    onDismiss: () -> Unit,
    onCall: (() -> Unit)?,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss,
            ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 28.dp)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(p.card)
                    .border(0.5.dp, p.fg.copy(alpha = 0.12f), shape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Avatar(t.name, 84.dp)
                Spacer(Modifier.height(6.dp))
                Txt(t.name, 22, FontWeight.Medium, maxLines = 2, modifier = Modifier.fillMaxWidth())
                if (t.name.trim() != t.address.trim()) Txt(t.address, 15, color = p.sub)
                Spacer(Modifier.height(10.dp))
                if (onCall != null) PillButton("Call", { onDismiss(); onCall() }, Modifier.fillMaxWidth())
                PillButton(if (pinned) "Unpin" else "Pin to top", { onDismiss(); onPin() }, Modifier.fillMaxWidth())
                PillButton("Archive", { onDismiss(); onArchive() }, Modifier.fillMaxWidth())
                PillButton("Delete", { onDismiss(); onDelete() }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun ChatScreen(
    thread: ThreadItem,
    msgs: List<Msg>,
    isDefault: Boolean,
    pinned: Boolean,
    onMakeDefault: () -> Unit,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var details by remember { mutableStateOf(false) }
    val items = remember(msgs) { buildItems(ctx, msgs) }
    val canCall = thread.address.any { it.isDigit() }
    val wallpaper = if (p.dark) {
        Brush.linearGradient(
            listOf(Color(0xFF050506), Color(0xFF000000), Color(0xFF2A2C32)),
            start = Offset.Zero, end = Offset.Infinite,
        )
    } else {
        Brush.linearGradient(
            listOf(Color(0xFFE6E6EA), Color(0xFFF4F4F6), Color(0xFFD2D3D9)),
            start = Offset.Zero, end = Offset.Infinite,
        )
    }

    Column(Modifier.fillMaxSize().background(wallpaper)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = p.fg) }
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).clickable { details = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(thread.name, 40.dp)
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
                Modifier.size(48.dp).clip(CircleShape).clickable { details = true },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.MoreVert, "More", tint = p.fg) }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(items.asReversed(), key = { it.key }) { item ->
                when (item) {
                    is ChatItem.Sep -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (p.dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f))
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                        ) { Txt(item.label, 13, color = p.sub) }
                    }

                    is ChatItem.M -> ChatBubble(item.m)
                }
            }
        }
        if (isDefault) {
            val pill = RoundedCornerShape(26.dp)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PillField(
                    text, { text = it }, "Text message",
                    Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(pill)
                        .background(if (p.dark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.8f))
                        .border(0.5.dp, p.fg.copy(alpha = 0.14f), pill)
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    maxLines = 5,
                )
                val can = text.isNotBlank()
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(if (can) p.accentBg else p.track)
                        .clickable(enabled = can) {
                            onSend(text.trim())
                            text = ""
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

    if (details) {
        DetailsDialog(
            t = thread,
            pinned = pinned,
            onDismiss = { details = false },
            onCall = if (canCall) ({ dial(ctx, thread.address) }) else null,
            onPin = onPin,
            onArchive = onArchive,
            onDelete = onDelete,
        )
    }
}

private fun dial(ctx: android.content.Context, number: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
    } catch (e: Exception) {
        // no dialer available
    }
}

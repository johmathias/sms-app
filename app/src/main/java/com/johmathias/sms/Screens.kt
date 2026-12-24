package com.johmathias.sms

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ---------- small building blocks ----------

@Composable
fun Txt(
    text: String,
    size: Int = 16,
    weight: FontWeight = FontWeight.Normal,
    color: Color = LocalPal.current.fg,
    maxLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        fontSize = size.sp,
        fontWeight = weight,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

private fun initials(name: String): String {
    val n = name.trim()
    if (n.isEmpty() || n[0].isDigit() || n[0] == '+') return "#"
    val words = n.split(" ").filter { it.isNotEmpty() }
    return if (words.size >= 2) {
        (words[0].take(1) + words[1].take(1)).uppercase()
    } else {
        n.take(2).uppercase()
    }
}

@Composable
fun Avatar(name: String, size: Dp = 52.dp) {
    val tones = listOf(
        Color(0xFF3A3A40), Color(0xFF55555C), Color(0xFF6E6E76),
        Color(0xFF85858D), Color(0xFF9A9AA2),
    )
    val tone = tones[(name.hashCode() and 0x7fffffff) % tones.size]
    Box(
        Modifier.size(size).clip(CircleShape).background(tone),
        contentAlignment = Alignment.Center,
    ) {
        Txt(initials(name), (size.value * 0.34f).toInt(), FontWeight.Medium, Color.White)
    }
}

fun formatTime(ctx: android.content.Context, ms: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (sameDay(now, c)) {
        return android.text.format.DateFormat.getTimeFormat(ctx).format(Date(ms))
    }
    val y = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (sameDay(y, c)) return "Yesterday"
    val days = (now.timeInMillis - ms) / 86_400_000L
    return if (days < 7) {
        SimpleDateFormat("EEE", Locale.getDefault()).format(Date(ms))
    } else {
        SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms))
    }
}

@Composable
fun PillField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    maxLines: Int = 1,
) {
    val p = LocalPal.current
    val fr = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            try {
                fr.requestFocus()
            } catch (e: Exception) {
                // ignore
            }
        }
    }
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Txt(hint, 16, color = p.sub)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = maxLines == 1,
            maxLines = maxLines,
            textStyle = TextStyle(color = p.fg, fontSize = 16.sp),
            cursorBrush = SolidColor(p.fg),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            modifier = Modifier.fillMaxWidth().focusRequester(fr),
        )
    }
}

@Composable
fun PillButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalPal.current
    Box(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (enabled) p.accentBg else p.track)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(label, 15, FontWeight.Medium, if (enabled) p.accentFg else p.sub)
    }
}

@Composable
fun DefaultBanner(onMakeDefault: () -> Unit) {
    val p = LocalPal.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(p.card)
            .border(0.5.dp, p.fg.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Txt("Make this your messaging app", 17, FontWeight.Medium)
        Txt(
            "To send and receive texts here, set this app as your default messaging app. You can switch back any time in Android settings.",
            14, color = p.sub,
        )
        PillButton("Set as default", onMakeDefault)
    }
}

// ---------- screens ----------

@Composable
fun PermissionScreen(onAllow: () -> Unit) {
    val p = LocalPal.current
    Column(
        Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt("Messages", 34, FontWeight.Medium)
        Spacer(Modifier.height(12.dp))
        Txt(
            "To show your texts and send new ones, the app needs permission to use SMS and your contacts. Everything stays on your phone.",
            15, color = p.sub,
        )
        Spacer(Modifier.height(24.dp))
        PillButton("Allow", onAllow)
    }
}

@Composable
fun ThreadRow(t: ThreadItem, onClick: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(t.name)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(
                    t.name, 16,
                    if (t.unread > 0) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1, modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Txt(formatTime(ctx, t.date), 12, color = p.sub)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(t.snippet, 14, color = p.sub, maxLines = 2, modifier = Modifier.weight(1f))
                if (t.unread > 0) {
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(p.fg))
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    threads: List<ThreadItem>,
    isDefault: Boolean,
    onMakeDefault: () -> Unit,
    onOpen: (ThreadItem) -> Unit,
    onCompose: () -> Unit,
) {
    val p = LocalPal.current
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    androidx.activity.compose.BackHandler(enabled = searching) {
        searching = false
        query = ""
    }
    val shown = if (query.isBlank()) {
        threads
    } else {
        threads.filter {
            it.name.contains(query, true) || it.snippet.contains(query, true) || it.address.contains(query)
        }
    }
    val pill = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.padding(start = 24.dp, top = 16.dp, bottom = 12.dp)) {
                Txt("Messages", 34, FontWeight.Medium)
            }
            if (!isDefault) DefaultBanner(onMakeDefault)
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 120.dp)) {
                items(shown, key = { it.id }) { t -> ThreadRow(t) { onOpen(t) } }
                if (shown.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            Txt(
                                if (threads.isEmpty()) "No messages yet" else "No results",
                                15, color = p.sub,
                            )
                        }
                    }
                }
            }
        }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(pill)
                    .background(p.card)
                    .border(0.5.dp, p.fg.copy(alpha = 0.12f), pill)
                    .clickable { searching = true }
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = p.sub, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                if (searching) {
                    PillField(query, { query = it }, "Search messages", Modifier.weight(1f), autoFocus = true)
                } else {
                    Txt("Search", 16, color = p.sub)
                }
            }
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(p.accentBg).clickable(onClick = onCompose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Edit, "New message", tint = p.accentFg)
            }
        }
    }
}

@Composable
fun Bubble(m: Msg) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start,
    ) {
        val base = Modifier.widthIn(max = 300.dp)
        val styled = if (m.mine) base.clip(shape).background(p.sentBg) else base
        Box(styled.padding(horizontal = if (m.mine) 14.dp else 4.dp, vertical = 8.dp)) {
            Txt(m.body, 16, color = if (m.mine) p.sentFg else p.fg)
        }
    }
}

@Composable
fun ChatScreen(
    thread: ThreadItem,
    msgs: List<Msg>,
    isDefault: Boolean,
    onMakeDefault: () -> Unit,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
) {
    val p = LocalPal.current
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = p.fg)
            }
            Avatar(thread.name, 40.dp)
            Spacer(Modifier.width(12.dp))
            Txt(thread.name, 18, FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(msgs.asReversed(), key = { it.id }) { m -> Bubble(m) }
        }
        if (isDefault) {
            val pill = RoundedCornerShape(24.dp)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PillField(
                    text, { text = it }, "Text message",
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(pill)
                        .background(p.card)
                        .border(0.5.dp, p.fg.copy(alpha = 0.12f), pill)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    maxLines = 5,
                )
                val can = text.isNotBlank()
                Box(
                    Modifier
                        .size(48.dp)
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
}

@Composable
fun ComposeScreen(
    startTo: String,
    startBody: String,
    isDefault: Boolean,
    onMakeDefault: () -> Unit,
    onBack: () -> Unit,
    onSend: (String, String) -> Unit,
) {
    val p = LocalPal.current
    var to by remember { mutableStateOf(startTo) }
    var body by remember { mutableStateOf(startBody) }
    val box = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = p.fg)
            }
            Spacer(Modifier.width(8.dp))
            Txt("New message", 20, FontWeight.Medium)
        }
        if (!isDefault) DefaultBanner(onMakeDefault)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PillField(
                to, { to = it }, "To (phone number)",
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(box)
                    .background(p.card)
                    .border(0.5.dp, p.fg.copy(alpha = 0.12f), box)
                    .padding(horizontal = 18.dp),
                autoFocus = startTo.isEmpty(),
                keyboard = KeyboardType.Phone,
            )
            PillField(
                body, { body = it }, "Text message",
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp)
                    .clip(box)
                    .background(p.card)
                    .border(0.5.dp, p.fg.copy(alpha = 0.12f), box)
                    .padding(18.dp),
                maxLines = 8,
            )
            PillButton(
                "Send",
                { onSend(to, body) },
                Modifier.fillMaxWidth(),
                enabled = isDefault && to.isNotBlank() && body.isNotBlank(),
            )
        }
    }
}

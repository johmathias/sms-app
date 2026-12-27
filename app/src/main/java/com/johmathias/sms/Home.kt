@file:OptIn(ExperimentalFoundationApi::class)

package com.johmathias.sms

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ---------- labels ----------

/** A number that is not saved in your contacts. */
fun isUnknown(t: ThreadItem): Boolean {
    val n = t.name.trim()
    return n.startsWith("+") || (n.firstOrNull()?.isDigit() == true)
}

private val spamWords = listOf(
    "umeshinda", "ushindi", "you have won", "congratulations", "jackpot", "claim your", "bonus",
)

/** A simple guess: not in contacts and the text sounds like a prize or bonus offer. */
fun isSpam(t: ThreadItem): Boolean =
    t.name.trim() == t.address.trim() && spamWords.any { t.snippet.contains(it, ignoreCase = true) }

fun labelOf(t: ThreadItem, spamOn: Boolean, store: Store): String? = when {
    spamOn && t.id !in store.notSpam && isSpam(t) -> "Spam"
    isUnknown(t) -> "Unknown"
    else -> null
}

// ---------- small drawings ----------

@Composable
fun ArchiveIcon(color: Color, dim: Dp = 20.dp) {
    Canvas(Modifier.size(dim)) {
        val s = this.size.minDimension
        val w = s * 0.09f
        drawRoundRect(
            color = color,
            topLeft = Offset(s * 0.08f, s * 0.12f),
            size = Size(s * 0.84f, s * 0.24f),
            cornerRadius = CornerRadius(s * 0.06f),
            style = Stroke(w),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(s * 0.15f, s * 0.36f),
            size = Size(s * 0.70f, s * 0.50f),
            cornerRadius = CornerRadius(s * 0.06f),
            style = Stroke(w),
        )
        drawLine(
            color = color,
            start = Offset(s * 0.38f, s * 0.54f),
            end = Offset(s * 0.62f, s * 0.54f),
            strokeWidth = w,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun Logo(count: Int) {
    val p = LocalPal.current
    Box(Modifier.size(width = 70.dp, height = 62.dp)) {
        Canvas(Modifier.size(width = 56.dp, height = 50.dp).align(Alignment.BottomStart)) {
            val body = if (p.dark) Color(0xFFD9D9DE) else Color(0xFF111114)
            val bar = if (p.dark) Color(0xFF0D0D0F) else Color.White
            val w = size.width
            val h = size.height
            val bodyH = h * 0.82f
            drawRoundRect(color = body, size = Size(w, bodyH), cornerRadius = CornerRadius(h * 0.28f))
            val tail = Path().apply {
                moveTo(w * 0.12f, bodyH - 2f)
                lineTo(w * 0.14f, h)
                lineTo(w * 0.36f, bodyH - 2f)
                close()
            }
            drawPath(tail, body)
            drawRoundRect(
                color = bar,
                topLeft = Offset(w * 0.2f, bodyH * 0.30f),
                size = Size(w * 0.6f, bodyH * 0.14f),
                cornerRadius = CornerRadius(100f),
            )
            drawRoundRect(
                color = bar,
                topLeft = Offset(w * 0.2f, bodyH * 0.56f),
                size = Size(w * 0.38f, bodyH * 0.14f),
                cornerRadius = CornerRadius(100f),
            )
        }
        if (count > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF111114))
                    .border(1.5.dp, if (p.dark) Color.White.copy(alpha = 0.9f) else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Txt(if (count > 99) "99+" else "$count", if (count > 99) 10 else 13, FontWeight.Medium, Color.White)
            }
        }
    }
}

/** Soft, slowly moving light at the top of Home. */
@Composable
fun GradientHeader(modifier: Modifier) {
    val p = LocalPal.current
    val t = rememberInfiniteTransition(label = "header")
    val a by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse),
        label = "a",
    )
    val b by t.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse),
        label = "b",
    )
    val tint = if (p.dark) Color(0xFFB8BCC8) else Color(0xFF8C919E)
    val alpha = if (p.dark) 0.22f else 0.32f
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun blob(cx: Float, cy: Float, r: Float, c: Color) {
            drawCircle(
                brush = Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(cx, cy), radius = r),
                radius = r,
                center = Offset(cx, cy),
            )
        }
        blob(w * (0.15f + 0.5f * a), h * 0.25f, w * 0.75f, tint.copy(alpha = alpha))
        blob(w * (0.95f - 0.6f * b), h * 0.45f, w * 0.65f, Color(0xFF6C7A99).copy(alpha = alpha * 0.8f))
        blob(
            w * (0.4f + 0.3f * a), h * 0.08f, w * 0.55f,
            Color.White.copy(alpha = if (p.dark) 0.10f else 0.55f),
        )
    }
}

@Composable
private fun UnreadDot(modifier: Modifier = Modifier, dim: Dp = 20.dp) {
    val p = LocalPal.current
    Box(modifier.size(dim).clip(CircleShape).background(p.fg).border(3.dp, p.bg, CircleShape))
}

// ---------- the conversation card ----------

@Composable
fun CardBody(
    t: ThreadItem,
    modifier: Modifier = Modifier,
    label: String? = null,
    locked: Boolean = false,
    hiddenMark: Boolean = false,
    selectMode: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit = {},
    onLong: (() -> Unit)? = null,
) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(22.dp)
    val tag = if (hiddenMark) "Hidden" else label
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.card)
            .border(if (selected) 1.5.dp else 0.5.dp, if (selected) p.fg else p.fg.copy(alpha = 0.10f), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selectMode) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (selected) p.accentBg else Color.Transparent)
                    .border(1.5.dp, if (selected) p.accentBg else p.sub, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (selected) Txt("✓", 14, FontWeight.Bold, p.accentFg) }
        }
        Box {
            Avatar(t.name, 44.dp, if (locked) null else t.photo)
            if (t.unread > 0) UnreadDot(Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp), 14.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Txt(t.name, 16, FontWeight.Bold, maxLines = 1)
            if (locked) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, tint = p.sub, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Txt("Locked chat", 14, color = p.sub, maxLines = 1)
                }
            } else {
                Txt(t.snippet, 14, color = p.sub, maxLines = 2)
            }
        }
        Column(
            Modifier.align(Alignment.Top),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Txt(formatTime(ctx, t.date), 12, color = p.sub)
            if (tag != null) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(p.track)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) { Txt(tag, 12, color = p.sub) }
            }
        }
    }
}

@Composable
private fun ActionBubble(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(64.dp).clip(CircleShape).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Txt(label, 12, FontWeight.Medium, fg) }
}

/** A card you can swipe left to reveal Archive and Delete. */
@Composable
fun SwipeCard(
    t: ThreadItem,
    label: String?,
    locked: Boolean,
    hiddenMark: Boolean,
    selectMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLong: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = LocalPal.current
    val maxPx = with(LocalDensity.current) { 148.dp.toPx() }
    val anim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
        if (!selectMode) {
            Row(
                Modifier.matchParentSize().padding(end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionBubble("Archive", p.track, p.fg) {
                    scope.launch { anim.snapTo(0f) }
                    onArchive()
                }
                ActionBubble("Delete", p.danger, Color.White) {
                    scope.launch { anim.snapTo(0f) }
                    onDelete()
                }
            }
        }
        val drag = if (selectMode) {
            Modifier
        } else {
            Modifier
                .offset { IntOffset(anim.value.roundToInt(), 0) }
                .draggable(
                    state = rememberDraggableState { d ->
                        scope.launch { anim.snapTo((anim.value + d).coerceIn(-maxPx, 0f)) }
                    },
                    orientation = Orientation.Horizontal,
                    onDragStopped = {
                        scope.launch { anim.animateTo(if (anim.value < -maxPx / 2f) -maxPx else 0f) }
                    },
                )
        }
        CardBody(
            t, drag, label, locked, hiddenMark, selectMode, selected,
            onClick = {
                if (anim.value < -1f) scope.launch { anim.animateTo(0f) } else onClick()
            },
            onLong = onLong,
        )
    }
}

// ---------- pinned row ----------

@Composable
private fun PinnedItem(t: ThreadItem, locked: Boolean, modifier: Modifier, onClick: () -> Unit, onLong: () -> Unit) {
    val p = LocalPal.current
    Column(
        modifier.combinedClickable(onClick = onClick, onLongClick = onLong),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (t.unread > 0 && !locked) {
            Box(
                Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(p.card)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Txt(t.snippet.replace("\n", " "), 12, color = p.fg, maxLines = 1) }
        } else {
            Spacer(Modifier.height(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Box {
            Avatar(t.name, 68.dp, if (locked) null else t.photo)
            if (t.unread > 0) UnreadDot(Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp), 22.dp)
        }
        Spacer(Modifier.height(6.dp))
        Txt(t.name, 14, FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun PinnedRow(items: List<ThreadItem>, store: Store, onOpen: (ThreadItem) -> Unit, onLong: (ThreadItem) -> Unit) {
    if (items.size <= 3) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            items.forEach { t ->
                PinnedItem(t, t.id in store.locked, Modifier.weight(1f), { onOpen(t) }, { onLong(t) })
            }
        }
    } else {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            items.forEach { t ->
                PinnedItem(t, t.id in store.locked, Modifier.width(112.dp), { onOpen(t) }, { onLong(t) })
            }
        }
    }
}

// ---------- long-press menu ----------

@Composable
fun ThreadMenu(
    t: ThreadItem,
    pinned: Boolean,
    archived: Boolean,
    locked: Boolean,
    hidden: Boolean,
    showSecret: Boolean,
    onDismiss: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onSecret: (String) -> Unit,
    onQuick: (String) -> Unit,
) {
    val p = LocalPal.current
    val prefs = LocalPrefs.current
    val none = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(interactionSource = none, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 24.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CardBody(t, locked = locked)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(p.card)
                        .border(0.5.dp, p.fg.copy(alpha = 0.10f), shape),
                ) {
                    MenuItem(if (pinned) "Unpin" else "Pin to top", p.fg) { onDismiss(); onPin() }
                    MenuItem(if (archived) "Unarchive" else "Archive", p.fg) { onDismiss(); onArchive() }
                    if (showSecret) {
                        MenuItem(if (locked) "Remove lock" else "Lock chat", p.fg) { onDismiss(); onSecret(if (locked) "unlock" else "lock") }
                        MenuItem(if (hidden) "Unhide chat" else "Hide chat", p.fg) { onDismiss(); onSecret(if (hidden) "unhide" else "hide") }
                    }
                    MenuItem("Delete", p.danger) { onDismiss(); onDelete() }
                }
                if (prefs.quick.isNotEmpty() && !locked) {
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
fun MenuItem(label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(54.dp).clickable(onClick = onClick).padding(horizontal = 22.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Txt(label, 17, color = color) }
}

// ---------- Home ----------

@Composable
private fun TopMenu(onDismiss: () -> Unit, items: List<Pair<String, () -> Unit>>) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 96.dp),
            contentAlignment = Alignment.BottomEnd,
        ) {
            Column(
                Modifier
                    .width(250.dp)
                    .clip(shape)
                    .background(p.card)
                    .border(0.5.dp, p.fg.copy(alpha = 0.12f), shape),
            ) {
                items.forEach { (label, act) -> MenuItem(label, p.fg) { onDismiss(); act() } }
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
    onSettings: () -> Unit,
    onArchived: () -> Unit,
    onDeleted: () -> Unit,
    onSecretCode: () -> Unit,
    onMarkAllRead: () -> Unit,
    onMarkRead: (Set<Long>) -> Unit,
    onSecret: (ThreadItem, String) -> Unit,
    onQuickSend: (ThreadItem, String) -> Unit,
    onToast: (String) -> Unit,
    notifOff: Boolean = false,
    onFixNotif: () -> Unit = {},
) {
    val p = LocalPal.current
    val store = LocalStore.current
    val prefs = LocalPrefs.current
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<ThreadItem?>(null) }
    var topMenu by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf(setOf<Long>()) }
    BackHandler(enabled = searching || selecting) {
        if (selecting) {
            selecting = false
            sel = emptySet()
        } else {
            searching = false
            query = ""
        }
    }
    // typing the secret code in Search shows the hidden chats
    LaunchedEffect(query) {
        if (query.isNotBlank() && prefs.hasCode() && prefs.codeMatches(query)) {
            reveal = true
            query = ""
            searching = false
        }
    }

    val visible = threads.filter {
        it.id !in store.deleted && it.id !in store.archived && (it.id !in store.hidden || reveal)
    }
    val pinned = store.pinned.mapNotNull { id -> visible.firstOrNull { it.id == id } }
    val rest = visible.filter { it.id !in store.pinned }
    val unreadChats = visible.count { it.unread > 0 && it.id !in store.hidden }
    val found = if (query.isBlank()) emptyList() else visible.filter {
        it.name.contains(query, true) || it.address.contains(query) ||
            (it.id !in store.locked && it.snippet.contains(query, true))
    }
    val doArchive = { t: ThreadItem ->
        store.archive(t.id)
        onToast("Archived")
    }
    val doDelete = { t: ThreadItem ->
        store.delete(t.id)
        onToast("Moved to Recently deleted")
    }
    val toggleSel = { t: ThreadItem -> sel = if (t.id in sel) sel - t.id else sel + t.id }
    val pill = RoundedCornerShape(28.dp)

    @Composable
    fun Row1(t: ThreadItem) {
        SwipeCard(
            t,
            label = labelOf(t, prefs.spam.value, store),
            locked = t.id in store.locked,
            hiddenMark = reveal && t.id in store.hidden,
            selectMode = selecting,
            selected = t.id in sel,
            onClick = { if (selecting) toggleSel(t) else onOpen(t) },
            onLong = { if (!selecting) menuFor = t },
            onArchive = { doArchive(t) },
            onDelete = { doDelete(t) },
        )
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        if (prefs.wall.kind != "plain") {
            // the chosen wallpaper covers the whole screen, with a light veil so the text stays easy to read
            Wallpaper(prefs.wall, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = if (p.dark) 0.25f else 0.18f)))
        } else {
            Box(Modifier.fillMaxWidth().height(380.dp)) {
                GradientHeader(Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, p.bg))))
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 150.dp)) {
            if (query.isNotBlank()) {
                item { Spacer(Modifier.statusBarsPadding().height(16.dp)) }
                items(found, key = { it.id }) { t -> Row1(t) }
                if (found.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            Txt("No results", 15, color = p.sub)
                        }
                    }
                }
            } else {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 24.dp, end = 20.dp, top = 14.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Logo(unreadChats)
                        Spacer(Modifier.width(10.dp))
                        Txt(
                            if (selecting) "${sel.size} selected" else "Messages",
                            if (selecting) 26 else 32, FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1,
                        )
                        if (!selecting) {
                            Row(
                                Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(p.card)
                                    .border(0.5.dp, p.fg.copy(alpha = 0.10f), RoundedCornerShape(50))
                                    .clickable(onClick = onArchived)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArchiveIcon(p.fg, 18.dp)
                                Spacer(Modifier.width(8.dp))
                                Txt("Archived", 15, FontWeight.Medium)
                            }
                        }
                    }
                }
                if (reveal) {
                    item {
                        Row(
                            Modifier
                                .padding(horizontal = 24.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(p.card)
                                .border(0.5.dp, p.fg.copy(alpha = 0.10f), RoundedCornerShape(50))
                                .clickable { reveal = false }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Txt("Hidden chats showing · ", 14, color = p.sub)
                            Txt("Hide again", 14, FontWeight.Medium)
                        }
                    }
                }
                if (!isDefault) item { DefaultBanner(onMakeDefault) }
                if (notifOff) item { NotifBanner(onFixNotif) }
                if (pinned.isNotEmpty()) {
                    item {
                        PinnedRow(pinned, store, { if (selecting) toggleSel(it) else onOpen(it) }) { if (!selecting) menuFor = it }
                    }
                    item { Spacer(Modifier.height(6.dp)) }
                }
                items(rest, key = { it.id }) { t -> Row1(t) }
                if (visible.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            Txt(if (threads.isEmpty()) "No messages yet" else "Nothing here", 15, color = p.sub)
                        }
                    }
                }
            }
        }

        // soft fade behind the bottom bar (only on the plain background, so a wallpaper never shows a band)
        if (prefs.wall.kind == "plain") Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(170.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, p.bg.copy(alpha = 0.92f), p.bg))),
        )
        if (selecting) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val on = sel.isNotEmpty()
                PillButton("Read", {
                    onMarkRead(sel)
                    selecting = false
                    sel = emptySet()
                }, Modifier.weight(1f), enabled = on)
                PillButton("Archive", {
                    sel.forEach { store.archive(it) }
                    onToast("Archived")
                    selecting = false
                    sel = emptySet()
                }, Modifier.weight(1f), enabled = on)
                PillButton("Delete", {
                    sel.forEach { store.delete(it) }
                    onToast("Moved to Recently deleted")
                    selecting = false
                    sel = emptySet()
                }, Modifier.weight(1f), enabled = on)
                PillButton("Cancel", {
                    selecting = false
                    sel = emptySet()
                }, Modifier.weight(1f))
            }
        } else {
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
                        .padding(start = 18.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, null, tint = p.sub, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    if (searching) {
                        PillField(query, { query = it }, "Search messages", Modifier.weight(1f), autoFocus = true)
                    } else {
                        Txt("Search", 16, color = p.sub, modifier = Modifier.weight(1f))
                    }
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable { topMenu = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.MoreVert, "More", tint = p.fg) }
                }
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(p.card)
                        .border(0.5.dp, p.fg.copy(alpha = 0.12f), CircleShape)
                        .clickable(onClick = onSettings),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Settings, "Settings", tint = p.fg, modifier = Modifier.size(24.dp)) }
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(p.accentBg).clickable(onClick = onCompose),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Edit, "New message", tint = p.accentFg) }
            }
        }
    }

    if (topMenu) {
        TopMenu(
            { topMenu = false },
            listOf(
                "Mark all as read" to { onMarkAllRead() },
                "Select chats" to { selecting = true; sel = emptySet() },
                "Recently deleted" to onDeleted,
                "Secret code" to onSecretCode,
                "Settings" to onSettings,
            ),
        )
    }
    menuFor?.let { t ->
        ThreadMenu(
            t = t,
            pinned = t.id in store.pinned,
            archived = false,
            locked = t.id in store.locked,
            hidden = t.id in store.hidden,
            showSecret = true,
            onDismiss = { menuFor = null },
            onPin = { store.togglePin(t.id) },
            onArchive = { doArchive(t) },
            onDelete = { doDelete(t) },
            onSecret = { onSecret(t, it) },
            onQuick = { onQuickSend(t, it) },
        )
    }
}

// ---------- other lists ----------

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = p.fg) }
        Spacer(Modifier.width(8.dp))
        Txt(title, 24, FontWeight.Medium)
    }
}

@Composable
fun ArchivedScreen(
    threads: List<ThreadItem>,
    onBack: () -> Unit,
    onOpen: (ThreadItem) -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalPal.current
    val store = LocalStore.current
    var menuFor by remember { mutableStateOf<ThreadItem?>(null) }
    val list = threads.filter { it.id in store.archived && it.id !in store.deleted }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        ScreenHeader("Archived", onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(list, key = { it.id }) { t ->
                Box(Modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
                    CardBody(t, onClick = { onOpen(t) }, onLong = { menuFor = t })
                }
            }
            if (list.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        Txt("No archived chats", 15, color = p.sub)
                    }
                }
            }
        }
    }
    menuFor?.let { t ->
        ThreadMenu(
            t = t,
            pinned = false,
            archived = true,
            locked = false,
            hidden = false,
            showSecret = false,
            onDismiss = { menuFor = null },
            onPin = { store.unarchive(t.id); store.togglePin(t.id) },
            onArchive = { store.unarchive(t.id); onToast("Moved back to Home") },
            onDelete = { store.delete(t.id); onToast("Moved to Recently deleted") },
            onSecret = {},
            onQuick = {},
        )
    }
}

@Composable
fun DeletedScreen(
    threads: List<ThreadItem>,
    isDefault: Boolean,
    onBack: () -> Unit,
    onDeleteForever: (ThreadItem) -> Unit,
    onDeleteMsgForever: (DelMsg) -> Unit,
) {
    val p = LocalPal.current
    val store = LocalStore.current
    val list = threads.filter { it.id in store.deleted }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        ScreenHeader("Recently deleted", onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                    Txt(
                        "Kept for 30 days, then removed. Restore them, or delete them forever from this phone.",
                        14, color = p.sub,
                    )
                }
            }
            items(list, key = { it.id }) { t ->
                val days = ((System.currentTimeMillis() - (store.deleted[t.id] ?: 0L)) / 86_400_000L).toInt()
                Column(
                    Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CardBody(t)
                    Row(
                        Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Txt(
                            if (days <= 0) "Deleted today" else "Deleted $days d ago",
                            13, color = p.sub, modifier = Modifier.weight(1f),
                        )
                        PillButton("Restore", { store.restore(t.id) })
                        PillButton("Delete forever", { onDeleteForever(t) }, enabled = isDefault)
                    }
                }
            }
            items(store.delMsgs, key = { "m${it.id}" }) { d ->
                val shape = RoundedCornerShape(24.dp)
                val who = threads.firstOrNull { it.id == d.thread }?.name ?: "a chat"
                Column(
                    Modifier
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(p.card)
                        .border(0.5.dp, p.fg.copy(alpha = 0.10f), shape)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Txt("Message in $who", 13, color = p.sub)
                    Txt(d.body, 16, maxLines = 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Restore", { store.restoreMsg(d.id) })
                        PillButton("Delete forever", { onDeleteMsgForever(d) }, enabled = isDefault)
                    }
                }
            }
            if (list.isEmpty() && store.delMsgs.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        Txt("Nothing deleted", 15, color = p.sub)
                    }
                }
            }
        }
    }
}


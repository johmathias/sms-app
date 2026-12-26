package com.johmathias.sms

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------- small controls ----------

@Composable
fun GreenSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = Color(0xFF34C759),
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = if (p.dark) Color(0xFF39393D) else Color(0xFFB9B9BF),
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
fun SwitchRow(title: String, sub: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(title, 17)
            if (sub != null) Txt(sub, 13, color = LocalPal.current.sub)
        }
        Spacer(Modifier.width(12.dp))
        GreenSwitch(checked, onChange)
    }
}

@Composable
fun Chips(options: List<Pair<String, String>>, selected: String, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    val p = LocalPal.current
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (key, label) ->
            val on = key == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) p.accentBg else p.track)
                    .clickable { onSelect(key) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) { Txt(label, 14, FontWeight.Medium, if (on) p.accentFg else p.fg) }
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Box(Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 6.dp)) {
        Txt(text, 13, FontWeight.Medium, LocalPal.current.sub)
    }
}

@Composable
fun CardColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(shape)
            .background(p.card)
            .border(0.5.dp, p.fg.copy(alpha = 0.10f), shape)
            .padding(vertical = 6.dp),
    ) { content() }
}

// ---------- colors ----------

private val swatches = listOf(
    0xFFF2F2F5, 0xFFC9C9CF, 0xFF8A8A92, 0xFF26262A, 0xFF0A0A0C,
    0xFF34C759, 0xFF1F7A3D, 0xFF0A84FF, 0xFF003266, 0xFF8A5AE6, 0xFFE0569A, 0xFFEC7040,
)

@Composable
fun ColorDialog(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPal.current
    val c0 = if (initial != 0) Color(initial) else Color(0xFF8A8A92)
    var r by remember { mutableFloatStateOf(c0.red * 255f) }
    var g by remember { mutableFloatStateOf(c0.green * 255f) }
    var b by remember { mutableFloatStateOf(c0.blue * 255f) }
    val cur = Color(r.toInt(), g.toInt(), b.toInt())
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
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Txt("Custom color", 20, FontWeight.Medium)
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(cur))
                val cols = SliderDefaults.colors(thumbColor = p.fg, activeTrackColor = p.fg, inactiveTrackColor = p.track)
                Slider(r, { r = it }, valueRange = 0f..255f, colors = cols)
                Slider(g, { g = it }, valueRange = 0f..255f, colors = cols)
                Slider(b, { b = it }, valueRange = 0f..255f, colors = cols)
                PillButton("Use this color", { onPick(cur.toArgbInt()); onDismiss() }, Modifier.fillMaxWidth())
            }
        }
    }
}

fun Color.toArgbInt(): Int =
    (0xFF shl 24) or ((red * 255f).toInt() shl 16) or ((green * 255f).toInt() shl 8) or (blue * 255f).toInt()

/** A row of color circles. 0 = automatic. */
@Composable
fun ColorRow(current: Int, autoLabel: String = "Auto", onPick: (Int) -> Unit) {
    val p = LocalPal.current
    var custom by remember { mutableStateOf(false) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(if (current == 0) p.accentBg else p.track)
                .clickable { onPick(0) }
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) { Txt(autoLabel, 13, FontWeight.Medium, if (current == 0) p.accentFg else p.fg) }
        swatches.forEach { sw ->
            val ci = Color(sw).toArgbInt()
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(sw))
                    .border(if (current == ci) 3.dp else 0.5.dp, if (current == ci) p.fg else p.fg.copy(alpha = 0.25f), CircleShape)
                    .clickable { onPick(ci) },
            )
        }
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                .clickable { custom = true },
        )
    }
    if (custom) ColorDialog(current, onPick, { custom = false })
}

// ---------- wallpaper picker (used in Settings and in each chat) ----------

@Composable
fun WallPicker(cfg: WallCfg, key: String, onChange: (WallCfg) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var colorFor by remember { mutableStateOf(0) }
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val path = withContext(Dispatchers.IO) { savePhoto(ctx, uri, key) }
                if (path != null) onChange(cfg.copy(kind = "photo", photo = path))
            }
        }
    }
    val kinds = listOf("plain" to "Plain", "graphite" to "Graphite", "silver" to "Silver", "gradient" to "Gradient", "photo" to "Photo")
    Column(Modifier.fillMaxWidth()) {
        Chips(kinds, cfg.kind, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { k ->
            if (k == "photo") {
                if (cfg.photo.isNotEmpty()) onChange(cfg.copy(kind = "photo")) else photoLauncher.launch("image/*")
            } else {
                onChange(cfg.copy(kind = k))
            }
        }
        if (cfg.kind == "photo") {
            Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                PillButton(if (cfg.photo.isEmpty()) "Choose a photo" else "Change photo", { photoLauncher.launch("image/*") })
            }
        }
        if (cfg.kind == "gradient") {
            SectionLabel("Gradient colors")
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                gradPresetNames.forEach { n ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onChange(cfg.copy(preset = n)) }) {
                        Box(
                            Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(presetSwatch(n, p.dark))
                                .border(if (cfg.preset == n) 3.dp else 0.5.dp, if (cfg.preset == n) p.fg else p.fg.copy(alpha = 0.25f), CircleShape),
                        )
                        Txt(presetTitle(n), 12, color = p.sub)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onChange(cfg.copy(preset = "custom")) }) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(cfg.c1), Color(cfg.c2))))
                            .border(if (cfg.preset == "custom") 3.dp else 0.5.dp, if (cfg.preset == "custom") p.fg else p.fg.copy(alpha = 0.25f), CircleShape),
                    )
                    Txt("Custom", 12, color = p.sub)
                }
            }
            if (cfg.preset == "custom") {
                SectionLabel("Color 1")
                ColorRow(cfg.c1, "None") { if (it != 0) onChange(cfg.copy(c1 = it)) }
                SectionLabel("Color 2")
                ColorRow(cfg.c2, "None") { if (it != 0) onChange(cfg.copy(c2 = it)) }
            }
            SectionLabel("Motion")
            Chips(listOf("on" to "Moving", "off" to "Still"), if (cfg.move) "on" else "off", Modifier.padding(horizontal = 20.dp)) {
                onChange(cfg.copy(move = it == "on"))
            }
            if (cfg.move) {
                SectionLabel("Speed")
                Chips(listOf("slow" to "Slow", "normal" to "Normal", "fast" to "Fast"), cfg.speed, Modifier.padding(horizontal = 20.dp)) {
                    onChange(cfg.copy(speed = it))
                }
            }
        }
        if (cfg.kind == "photo" || cfg.kind == "gradient" || cfg.kind == "silver") {
            SectionLabel("Dim background")
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    cfg.dim.toFloat(), { onChange(cfg.copy(dim = it.toInt())) }, Modifier.weight(1f), valueRange = 0f..100f,
                    colors = SliderDefaults.colors(thumbColor = p.fg, activeTrackColor = p.fg, inactiveTrackColor = p.track),
                )
                Spacer(Modifier.width(10.dp))
                Txt("${cfg.dim}%", 14, color = p.sub)
            }
            Box(Modifier.padding(horizontal = 24.dp)) {
                Txt("Makes a photo or light color darker so the messages are easier to read.", 12, color = p.sub)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

// ---------- bubble picker ----------

@Composable
fun BubblePicker(cfg: BubCfg, onChange: (BubCfg) -> Unit) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth()) {
        SectionLabel("Sent bubble")
        ColorRow(cfg.sent) { onChange(cfg.copy(sent = it)) }
        SectionLabel("Received bubble")
        ColorRow(cfg.recv) { onChange(cfg.copy(recv = it)) }
        SectionLabel("Sent text color")
        ColorRow(cfg.sentText) { onChange(cfg.copy(sentText = it)) }
        SectionLabel("Received text color")
        ColorRow(cfg.recvText) { onChange(cfg.copy(recvText = it)) }
        SectionLabel("Sent bubble look")
        Chips(listOf("glass" to "Glass", "clear" to "Clear", "solid" to "Solid"), cfg.look, Modifier.padding(horizontal = 20.dp)) {
            onChange(cfg.copy(look = it))
        }
        Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
            Txt("Glass is softly see-through. Clear shows even more of the background. Solid is fully colored.", 12, color = p.sub)
        }
        SectionLabel("Corner shape")
        Chips(listOf("square" to "Square", "soft" to "Soft", "round" to "Round"), cfg.corner, Modifier.padding(horizontal = 20.dp)) {
            onChange(cfg.copy(corner = it))
        }
        Spacer(Modifier.height(8.dp))
        CardColumn { SwitchRow("Bubble tail", "The small curl on the last bubble, like Apple Messages", cfg.tail) { onChange(cfg.copy(tail = it)) } }
        SectionLabel("Bubble size")
        Chips(listOf("compact" to "Compact", "normal" to "Normal", "roomy" to "Roomy"), cfg.pad, Modifier.padding(horizontal = 20.dp)) {
            onChange(cfg.copy(pad = it))
        }
        Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
            Txt("Compact makes bubbles tighter around the words. Use it if your phone makes them look big.", 12, color = p.sub)
        }
        SectionLabel("Text size")
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton("−") { if (cfg.size > -3) onChange(cfg.copy(size = cfg.size - 1)) }
            Box(Modifier.width(80.dp), contentAlignment = Alignment.Center) {
                Txt(
                    when {
                        cfg.size == 0 -> "Normal"
                        cfg.size > 0 -> "+${cfg.size}"
                        else -> "${cfg.size}"
                    },
                    15,
                )
            }
            StepButton("+") { if (cfg.size < 6) onChange(cfg.copy(size = cfg.size + 1)) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(p.track).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Txt(label, 22) }
}

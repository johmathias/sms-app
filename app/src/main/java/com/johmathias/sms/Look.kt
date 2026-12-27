package com.johmathias.sms

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

// ---------- gradient presets (from the design) ----------

val gradPresetNames = listOf("ocean", "silver", "violet", "forest", "sunset", "rose")

fun presetTitle(k: String) = k.replaceFirstChar { it.uppercase() }

private val darkSets = mapOf(
    "ocean" to listOf(Color(0xFF050A14), Color(0xFF0B3A66), Color(0xFF2F77AD), Color(0xFF6FA3C9)),
    "silver" to listOf(Color(0xFF08080A), Color(0xFF34343C), Color(0xFF5A5A64), Color(0xFFA0A0AA)),
    "violet" to listOf(Color(0xFF08040F), Color(0xFF42208F), Color(0xFF8A5AE6), Color(0xFFC0A2F5)),
    "forest" to listOf(Color(0xFF030A06), Color(0xFF0F4A2A), Color(0xFF3AA36B), Color(0xFF86D4A8)),
    "sunset" to listOf(Color(0xFF0D0504), Color(0xFF8A2514), Color(0xFFEC7040), Color(0xFFF5B080)),
    "rose" to listOf(Color(0xFF0D0408), Color(0xFF7A1D44), Color(0xFFE0569A), Color(0xFFF5A0C6)),
)
private val lightSets = mapOf(
    "ocean" to listOf(Color(0xFFE9EFF6), Color(0xFF9CC3E3), Color(0xFF6AA4D2), Color(0xFFCFE2F1)),
    "silver" to listOf(Color(0xFFEFEFF2), Color(0xFFC9C9D0), Color(0xFFB4B4BC), Color(0xFFF6F6F8)),
    "violet" to listOf(Color(0xFFF0EBF8), Color(0xFFC2A8EE), Color(0xFF9A78E0), Color(0xFFE0D2F7)),
    "forest" to listOf(Color(0xFFEAF3EE), Color(0xFF9FD3B5), Color(0xFF5FB286), Color(0xFFCFE9D9)),
    "sunset" to listOf(Color(0xFFF8EEE9), Color(0xFFF2A98C), Color(0xFFEC8157), Color(0xFFF9D3BD)),
    "rose" to listOf(Color(0xFFF8ECF1), Color(0xFFEEAAC8), Color(0xFFE07AA6), Color(0xFFF7D0E0)),
)

/** base, blob1, blob2, blob3 */
fun gradPalette(cfg: WallCfg, dark: Boolean): List<Color> {
    if (cfg.preset == "custom") {
        val a = Color(cfg.c1)
        val b = Color(cfg.c2)
        return listOf(if (dark) Color(0xFF050505) else Color(0xFFEFEFF2), a, b, lerp(a, b, 0.5f))
    }
    val set = if (dark) darkSets else lightSets
    return set[cfg.preset] ?: set.getValue("ocean")
}

fun presetSwatch(name: String, dark: Boolean): Brush {
    val c = (if (dark) darkSets else lightSets).getValue(name)
    return Brush.linearGradient(listOf(c[1], c[3]))
}

// ---------- wallpapers ----------

@Composable
fun GradientWall(cfg: WallCfg, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    val pal = gradPalette(cfg, p.dark)
    val animate = LocalAnim.current && cfg.move
    val dur = when (cfg.speed) {
        "slow" -> 18000
        "fast" -> 6000
        else -> 11000
    }
    val phase: Float = if (animate) {
        val tr = rememberInfiniteTransition(label = "wall")
        val v by tr.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(dur, easing = LinearEasing), RepeatMode.Reverse),
            label = "phase",
        )
        v
    } else {
        0.35f
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(pal[0])
        fun blob(color: Color, cx: Float, cy: Float, r: Float) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(color.copy(alpha = if (p.dark) 0.85f else 0.8f), Color.Transparent),
                    center = Offset(cx, cy), radius = r,
                ),
                radius = r, center = Offset(cx, cy),
            )
        }
        val t = (phase * 2f * PI).toFloat()
        blob(pal[1], w * (0.25f + 0.25f * sin(t)), h * (0.25f + 0.1f * sin(t * 0.7f + 1f)), w * 1.1f)
        blob(pal[2], w * (0.8f - 0.25f * sin(t + 1.3f)), h * (0.6f + 0.12f * sin(t * 0.8f)), w * 1.0f)
        blob(pal[3], w * (0.45f + 0.3f * sin(t * 0.6f + 2.4f)), h * (0.95f - 0.1f * sin(t)), w * 0.9f)
    }
}

@Composable
private fun PhotoWall(path: String) {
    val bmp by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try {
                BitmapFactory.decodeFile(path)?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }
    val img = bmp
    if (img != null) {
        Image(
            bitmap = img, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The background behind the messages. glow = the soft default light used in chats. */
@Composable
fun Wallpaper(cfg: WallCfg, modifier: Modifier = Modifier, glow: Boolean = false) {
    val p = LocalPal.current
    Box(modifier) {
        when (cfg.kind) {
            "graphite" -> Box(Modifier.fillMaxSize().background(if (p.dark) Color(0xFF1F1F23) else Color(0xFFD9D9DD)))
            "silver" -> Box(Modifier.fillMaxSize().background(if (p.dark) Color(0xFF3A3A40) else Color(0xFFC9C9CF)))
            "gradient" -> GradientWall(cfg, Modifier.fillMaxSize())
            "photo" -> {
                Box(Modifier.fillMaxSize().background(p.bg))
                PhotoWall(cfg.photo)
            }
            else -> {
                val brush = if (!glow) {
                    SolidColor(p.bg)
                } else if (p.dark) {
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
                Box(Modifier.fillMaxSize().background(brush))
            }
        }
        if (cfg.dim > 0 && (cfg.kind == "photo" || cfg.kind == "gradient" || cfg.kind == "silver")) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = cfg.dim / 100f * 0.7f)))
        }
    }
}

/** Copies a picked picture into the app (smaller), so it keeps working later. Returns the file path. */
fun savePhoto(ctx: Context, uri: Uri, key: String): String? = try {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (opts.outWidth / sample > 1800 || opts.outHeight / sample > 1800) sample *= 2
    val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
    if (bmp == null) {
        null
    } else {
        ctx.filesDir.listFiles()?.filter { it.name.startsWith("wall_${key}_") }?.forEach { it.delete() }
        val f = File(ctx.filesDir, "wall_${key}_${System.currentTimeMillis()}.jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        f.absolutePath
    }
} catch (e: Exception) {
    null
}

// ---------- bubbles ----------

class BubStyle(
    val sent: Brush,
    val sentText: Color,
    val recvFill: Color,
    val recvLine: Color,
    val recvText: Color,
    val radius: Int,
    val tail: Boolean,
    val padH: Int,
    val padV: Int,
    val textSize: Int,
)

private fun cornerDp(c: String) = when (c) {
    "square" -> 8
    "round" -> 24
    else -> 18
}

/** Width of the little tail, reserved on that side of every bubble so a run of bubbles lines up. */
const val TAIL_DP = 10

/**
 * An iMessage-style bubble. The tail is on the right for sent texts and on the left for received ones.
 * The body is always [tailW] narrower than the box; [drawTail] says whether the curl is drawn.
 */
class BubbleShape(
    private val mine: Boolean,
    private val radiusDp: Float,
    private val tailDp: Float,
    private val drawTail: Boolean,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val d = density.density
        val w = size.width
        val h = size.height
        val tw = tailDp * d
        val bw = w - tw
        val r = minOf(radiusDp * d, h / 2f, bw / 2f)
        val path = android.graphics.Path()
        path.moveTo(r, 0f)
        path.lineTo(bw - r, 0f)
        path.arcTo(android.graphics.RectF(bw - 2 * r, 0f, bw, 2 * r), -90f, 90f)
        if (drawTail && tw > 0f) {
            val up = maxOf(r, h - 18f * d)
            path.lineTo(bw, up)
            path.cubicTo(bw, h - 8f * d, bw + tw * 0.2f, h - 2.5f * d, w - 0.5f * d, h - 0.5f * d)
            path.cubicTo(w - tw * 0.2f, h, bw + tw * 0.1f, h, bw - tw * 0.9f, h)
        } else {
            path.lineTo(bw, h - r)
            path.arcTo(android.graphics.RectF(bw - 2 * r, h - 2 * r, bw, h), 0f, 90f)
        }
        path.lineTo(r, h)
        path.arcTo(android.graphics.RectF(0f, h - 2 * r, 2 * r, h), 90f, 90f)
        path.lineTo(0f, r)
        path.arcTo(android.graphics.RectF(0f, 0f, 2 * r, 2 * r), 180f, 90f)
        path.close()
        if (!mine) {
            val m = android.graphics.Matrix()
            m.setScale(-1f, 1f, w / 2f, 0f)
            path.transform(m)
        }
        return Outline.Generic(path.asComposePath())
    }
}

@Composable
fun rememberBubStyle(b: BubCfg, glass: String): BubStyle {
    val p = LocalPal.current
    val gf = when (glass) {
        "low" -> 0.6f
        "high" -> 1.6f
        else -> 1f
    }
    val sentBase = if (b.sent != 0) Color(b.sent) else if (p.dark) Color(0xFFF2F2F5) else Color(0xFFD4D4D9)
    val sentBrush: Brush = when {
        b.look == "solid" -> SolidColor(sentBase)
        b.look == "clear" -> SolidColor(sentBase.copy(alpha = 0.42f))
        b.sent == 0 && p.dark -> Brush.verticalGradient(listOf(Color(0xFFF4F4F6), Color(0xFFC9C9CE)))
        b.sent == 0 -> Brush.verticalGradient(listOf(Color(0xFFDADADF), Color(0xFFC4C4CA)))
        else -> Brush.verticalGradient(listOf(sentBase.copy(alpha = 0.96f), sentBase.copy(alpha = 0.74f)))
    }
    val sentText = when {
        b.sentText != 0 -> Color(b.sentText)
        b.look == "clear" -> p.fg
        sentBase.luminance() > 0.5f -> Color(0xFF0D0D0F)
        else -> Color.White
    }
    val recvFill = when {
        b.recv != 0 && b.look == "solid" -> Color(b.recv)
        b.recv != 0 -> Color(b.recv).copy(alpha = 0.6f)
        p.dark -> Color.White.copy(alpha = (0.09f * gf).coerceAtMost(0.4f))
        else -> Color.White.copy(alpha = (0.78f * gf).coerceAtMost(0.96f))
    }
    val recvText = when {
        b.recvText != 0 -> Color(b.recvText)
        b.recv != 0 -> if (Color(b.recv).luminance() > 0.5f) Color(0xFF0D0D0F) else Color.White
        else -> p.fg
    }
    val line = if (p.dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    val r = cornerDp(b.corner)
    val ph = when (b.pad) { "compact" -> 12 to 6; "roomy" -> 18 to 11; else -> 14 to 8 }
    return remember(b, glass, p.dark) {
        BubStyle(
            sent = sentBrush,
            sentText = sentText,
            recvFill = recvFill,
            recvLine = line,
            recvText = recvText,
            radius = r,
            tail = b.tail,
            padH = ph.first,
            padV = ph.second,
            textSize = 16 + b.size,
        )
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

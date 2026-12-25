package com.johmathias.sms

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** What a service text (money, code, bundle) looks like as a card. */
sealed interface Smart {
    data class Money(val incoming: Boolean, val amount: String, val who: String, val foot: String) : Smart
    data class Code(val code: String, val foot: String) : Smart
    data class Bundle(val title: String, val items: List<Pair<String, String>>, val foot: String) : Smart
}

private val moneyAmount = Regex("""(?i)(?:(?:TZS|TSH)\s?([\d][\d,]*(?:\.\d{1,2})?)|([\d][\d,]*(?:\.\d{1,2})?)\s?(?:TZS|TSH))""")
private val balanceRe = Regex("""(?i)(?:new balance|salio jipya|balance)\s*[:\-]?\s*(?:TZS|TSH)?\s?([\d][\d,]*(?:\.\d{1,2})?)""")
private val feeRe = Regex("""(?i)(?:fee|ada)\s*[:\-]?\s*(?:TZS|TSH)?\s?([\d][\d,]*(?:\.\d{1,2})?)""")
private val whoIn = Regex("""(?i)\bfrom\s+([A-Za-z][A-Za-z\s.'-]{1,40}?)\s*(?:\(|\bat\b|\.|,|$)""")
private val whoOut = Regex("""(?i)\bto\s+([A-Za-z][A-Za-z\s.'-]{1,40}?)\s*(?:\(|\bat\b|\.|,|$)""")
private val codeRe = Regex("""(?i)(?:verification code|confirmation code|code|otp|pin|namba ya siri|nambari ya uthibitisho|uthibitisho)\D{0,30}?(\d{4,8})\b""")
private val codeRe2 = Regex("""\b(\d{4,8})\s+is your\b""", RegexOption.IGNORE_CASE)

private fun title(s: String) =
    s.trim().lowercase().split(" ").filter { it.isNotEmpty() }.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

/** The verification code in a text, or null. */
fun findCode(body: String): String? =
    codeRe.find(body)?.groupValues?.get(1) ?: codeRe2.find(body)?.groupValues?.get(1)

fun parseSmart(body: String): Smart? {
    val low = body.lowercase()
    // 1) money: needs an amount and a balance line
    val bal = balanceRe.find(body)
    val amount = moneyAmount.find(body)
    if (bal != null && amount != null && !low.contains("verification code")) {
        val incoming = low.contains("received") || low.contains("umepokea")
        val outgoing = low.contains("sent") || low.contains("umetuma") || low.contains("paid") ||
            low.contains("withdraw") || low.contains("umelipa") || low.contains("umetoa")
        if (incoming || outgoing) {
            val a = amount.groupValues[1].ifEmpty { amount.groupValues[2] }
            val whoM = (if (incoming) whoIn else whoOut).find(body)
            val who = whoM?.groupValues?.get(1)?.let { title(it) } ?: ""
            val parts = ArrayList<String>()
            feeRe.find(body)?.let { parts.add("Fee TZS ${it.groupValues[1]}") }
            parts.add("Balance TZS ${bal.groupValues[1]}")
            return Smart.Money(
                incoming, "TZS $a",
                if (who.isEmpty()) "" else (if (incoming) "from " else "to ") + who,
                parts.joinToString(" · "),
            )
        }
    }
    // 2) verification code
    val code = findCode(body)
    if (code != null) {
        val foot = body.split(Regex("""(?<=[.!])\s+"""))
            .filter { !it.contains(code) }
            .joinToString(" · ") { it.trim().trimEnd('.') }
            .take(110)
        return Smart.Code(code, foot)
    }
    // 3) bundle / balance texts
    val items = ArrayList<Pair<String, String>>()
    Regex("""(?i)salio(?: kuu)?\s*:?\s*(?:tsh|tzs)\s?([\d,\.]+)""").find(body)
        ?.let { items.add("TSh ${it.groupValues[1].trimEnd('.')}" to "Balance") }
    Regex("""(?i)(\d+(?:\.\d+)?)\s?(GB|MB)""").find(body)
        ?.let { items.add("${it.groupValues[1]} ${it.groupValues[2].uppercase()}" to "Data") }
    (
        Regex("""(?i)\b(?:dk|dakika)\s?(\d+)""").find(body)?.groupValues?.get(1)
            ?: Regex("""(?i)(\d+)\s?(?:dk|dakika|min)\b""").find(body)?.groupValues?.get(1)
        )?.let { items.add("$it min" to "Minutes") }
    Regex("""(?i)\bSMS\s?:?\s?(\d+)""").find(body)?.let {
        val n = it.groupValues[1].toLongOrNull()
        items.add((if (n != null) "%,d".format(n) else it.groupValues[1]) to "SMS")
    }
    if (items.size >= 2) {
        val until = Regex("""(?i)hadi\s+([\d:]+\s+)?(\d{1,2}/\d{1,2}/\d{2,4})""").find(body)
        val foot = if (until != null) "Valid until ${until.groupValues[1].trim()} ${until.groupValues[2]}".replace("  ", " ") else ""
        val t = if (low.contains("hongera") || low.contains("umepokea")) "Bundle received" else "Bundle balance"
        return Smart.Bundle(t, items, foot.trim())
    }
    return null
}

@Composable
fun SmartCard(s: Smart, time: String, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(24.dp)
    val fill = if (p.dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.85f)
    val line = if (p.dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    Column(
        modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth(0.92f)
            .clip(shape)
            .background(fill)
            .border(0.5.dp, line, shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (s) {
            is Smart.Money -> {
                Txt(if (s.incoming) "↓  Received" else "↑  Sent", 14, FontWeight.Medium, p.sub)
                Txt(s.amount, 32, FontWeight.Medium)
                if (s.who.isNotEmpty()) Txt(s.who, 16)
                Txt(s.foot, 13, color = p.sub)
            }

            is Smart.Code -> {
                val clip = LocalClipboardManager.current
                var copied by remember { mutableStateOf(false) }
                LaunchedEffect(copied) {
                    if (copied) {
                        delay(2000)
                        copied = false
                    }
                }
                Txt("Verification code", 14, FontWeight.Medium, p.sub)
                Txt(s.code.toList().joinToString(" "), 34, FontWeight.Medium)
                Box(
                    Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(p.accentBg)
                        .clickable {
                            clip.setText(AnnotatedString(s.code))
                            copied = true
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) { Txt(if (copied) "Copied" else "Copy code", 15, FontWeight.Medium, p.accentFg) }
                if (s.foot.isNotEmpty()) Txt(s.foot, 13, color = p.sub)
            }

            is Smart.Bundle -> {
                Txt(s.title, 14, FontWeight.Medium, p.sub)
                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    s.items.forEach { (v, l) ->
                        Column {
                            Txt(v, 20, FontWeight.Medium)
                            Txt(l, 12, color = p.sub)
                        }
                    }
                }
                if (s.foot.isNotEmpty()) Txt(s.foot, 13, color = p.sub)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Txt(time, 12, color = p.sub) }
    }
}

// ---------- phone numbers inside a text ----------

private val numberRe = Regex("""(?<!\d)(\+?\d[\d \-]{7,13}\d)(?!\d)""")

/** Phone numbers found in a text: (start, end, cleaned number). */
fun findNumbers(body: String): List<Triple<Int, Int, String>> =
    numberRe.findAll(body).mapNotNull { m ->
        val digits = m.value.filter { it.isDigit() }
        if (digits.length in 9..13) Triple(m.range.first, m.range.last + 1, m.value.replace(" ", "").replace("-", "")) else null
    }.toList()

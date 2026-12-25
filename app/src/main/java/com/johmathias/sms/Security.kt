package com.johmathias.sms

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

fun Context.findActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

private fun authenticators(deviceCredential: Boolean): Int =
    if (deviceCredential && Build.VERSION.SDK_INT >= 30) {
        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    } else {
        BiometricManager.Authenticators.BIOMETRIC_WEAK
    }

/** True when the phone has a fingerprint, face or screen lock this app can ask for. */
fun canAuthenticate(ctx: Context, deviceCredential: Boolean = true): Boolean =
    try {
        BiometricManager.from(ctx).canAuthenticate(authenticators(deviceCredential)) ==
            BiometricManager.BIOMETRIC_SUCCESS
    } catch (e: Exception) {
        false
    }

/** Shows Android's own fingerprint / face / PIN prompt. */
fun authenticate(
    ctx: Context,
    title: String,
    subtitle: String,
    deviceCredential: Boolean,
    onOk: () -> Unit,
    onFail: () -> Unit = {},
) {
    val act = ctx.findActivity()
    if (act == null || !canAuthenticate(ctx, deviceCredential)) {
        onFail()
        return
    }
    val exec = ContextCompat.getMainExecutor(ctx)
    val prompt = BiometricPrompt(
        act, exec,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFail()
        },
    )
    val b = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(authenticators(deviceCredential))
    if (!(deviceCredential && Build.VERSION.SDK_INT >= 30)) b.setNegativeButtonText("Cancel")
    try {
        prompt.authenticate(b.build())
    } catch (e: Exception) {
        onFail()
    }
}

private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

fun generateCode(): String = (1..6).map { CODE_CHARS.random() }.joinToString("")

@Composable
private fun CodeField(value: String, onChange: (String) -> Unit, hint: String) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(20.dp)
    PillField(
        value, onChange, hint,
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(shape)
            .background(p.track)
            .border(0.5.dp, p.fg.copy(alpha = 0.12f), shape)
            .padding(horizontal = 18.dp),
        autoFocus = true,
        keyboard = KeyboardType.Text,
    )
}

@Composable
private fun SheetDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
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
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) { content() }
        }
    }
}

/** Asks for the secret code, or the fingerprint / face when the phone has one. */
@Composable
fun CodeDialog(
    title: String,
    sub: String,
    prefs: Prefs,
    allowBiometric: Boolean,
    onOk: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    var code by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    SheetDialog(onDismiss) {
        Txt(title, 20, FontWeight.Medium)
        Txt(sub, 14, color = p.sub)
        CodeField(code, { code = it; err = false }, "Secret code")
        if (err) Txt("That is not your secret code.", 14, color = p.danger)
        PillButton("Open", {
            if (prefs.codeMatches(code)) onOk() else err = true
        }, Modifier.fillMaxWidth(), enabled = code.isNotBlank())
        if (allowBiometric && canAuthenticate(ctx, true)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable {
                        authenticate(ctx, title, "Confirm it is you", true, onOk = { onOk() })
                    },
                contentAlignment = Alignment.Center,
            ) { Txt("Use fingerprint or face", 15, FontWeight.Medium) }
        }
    }
}

/** Choose (or change) the secret code. */
@Composable
fun SetCodeDialog(prefs: Prefs, changing: Boolean, onDone: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPal.current
    var code by remember { mutableStateOf("") }
    SheetDialog(onDismiss) {
        Txt(if (changing) "Choose a new code" else "Choose a secret code", 20, FontWeight.Medium)
        Txt(
            "Type this code in the Search bar on Home to show hidden chats. It also opens locked chats. " +
                "One code for all of them.",
            14, color = p.sub,
        )
        CodeField(code, { code = it }, "At least 4 letters or numbers")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(p.track)
                    .clickable { code = generateCode() }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) { Txt("Generate", 14, FontWeight.Medium) }
        }
        if (code.isNotEmpty() && code.length >= 4) Txt("Write it down: $code", 13, color = p.sub)
        PillButton("Save code", {
            prefs.setCode(code)
            onDone()
        }, Modifier.fillMaxWidth(), enabled = code.trim().length >= 4)
    }
}

/** Full-screen lock shown when App lock is on. */
@Composable
fun AppLockScreen(onUnlocked: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val ask = {
        failed = false
        authenticate(ctx, "Messages", "Unlock the app", true, onOk = onUnlocked, onFail = { failed = true })
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { ask() }
    Column(
        Modifier.fillMaxSize().background(p.bg).statusBarsPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt("Messages is locked", 24, FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        Txt("Use your fingerprint, face or phone PIN.", 15, color = p.sub)
        Spacer(Modifier.height(24.dp))
        PillButton("Unlock", { ask() })
        if (failed && !canAuthenticate(ctx, true)) {
            Spacer(Modifier.height(16.dp))
            Txt("This phone has no screen lock set up, so App lock can't ask for it.", 13, color = p.sub)
            Spacer(Modifier.height(12.dp))
            PillButton("Open without lock", onUnlocked)
        }
    }
}

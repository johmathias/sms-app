package com.johmathias.sms

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.net.Uri
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
private fun NavRow(title: String, sub: String? = null, value: String? = null, onClick: (() -> Unit)?) {
    val p = LocalPal.current
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(title, 17)
            if (sub != null) Txt(sub, 13, color = p.sub)
        }
        if (value != null) Txt(value, 15, color = p.sub)
        if (onClick != null) {
            Spacer(Modifier.width(8.dp))
            Txt("›", 20, color = p.sub)
        }
    }
}

@Composable
private fun Note(text: String) {
    Box(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) { Txt(text, 13, color = LocalPal.current.sub) }
}

@Composable
fun SettingsScreen(
    prefs: Prefs,
    store: Store,
    threads: List<ThreadItem>,
    sims: List<Sim>,
    isDefault: Boolean,
    onBack: () -> Unit,
    onMakeDefault: () -> Unit,
    onArchived: () -> Unit,
    onDeleted: () -> Unit,
    onSetCode: (Boolean) -> Unit,
    onForgotCode: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val sysDark = isSystemInDarkTheme()
    var page by remember { mutableStateOf("home") }
    BackHandler(enabled = page != "home") { page = if (page in listOf("quick", "sched", "blocked", "sims", "autodel")) "messages" else "home" }
    val titles = mapOf(
        "home" to "Settings", "appearance" to "Appearance", "chat" to "Chat style",
        "notif" to "Notifications and sounds", "messages" to "Messages", "privacy" to "Privacy and safety",
        "backup" to "Backup and app", "quick" to "Quick replies", "sched" to "Scheduled messages",
        "blocked" to "Blocked numbers", "sims" to "SIM cards", "autodel" to "Auto-delete",
    )
    Column(Modifier.fillMaxSize().background(p.bg).navigationBarsPadding()) {
        ScreenHeader(titles[page] ?: "Settings") {
            if (page == "home") onBack() else page = if (page in listOf("quick", "sched", "blocked", "sims", "autodel")) "messages" else "home"
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (page) {
                "home" -> {
                    SectionLabel("Quick settings")
                    CardColumn {
                        SwitchRow("Dark", null, isDarkChoice(prefs, sysDark)) { prefs.theme.value = if (it) "dark" else "light" }
                        SwitchRow("Sounds", null, prefs.sounds.value) { prefs.sounds.value = it }
                        SwitchRow("App lock", "Ask for fingerprint, face or PIN to open the app", prefs.appLock.value) {
                            if (!it) {
                                prefs.appLock.value = false
                            } else if (canAuthenticate(ctx, true)) {
                                prefs.appLock.value = true
                            } else {
                                Toast.makeText(ctx, "Set a screen lock on your phone first", Toast.LENGTH_LONG).show()
                            }
                        }
                        SwitchRow("Spam", "Show spam labels and warnings", prefs.spam.value) { prefs.spam.value = it }
                    }
                    Spacer(Modifier.height(8.dp))
                    CardColumn {
                        NavRow("Appearance", "Theme, text size, font, glass, animations") { page = "appearance" }
                        NavRow("Chat style", "Background, bubbles, corners") { page = "chat" }
                        NavRow("Notifications and sounds", "Sounds, vibration, lock screen") { page = "notif" }
                        NavRow("Messages", "Quick replies, scheduled, blocked, auto-delete") { page = "messages" }
                        NavRow("Privacy and safety", "App lock, spam, secret code") { page = "privacy" }
                        NavRow("Backup and app", "Backup, default app, about") { page = "backup" }
                    }
                    Note("Each chat can have its own background and bubbles. Open a chat and tap its name at the top.")
                }

                "appearance" -> {
                    SectionLabel("Theme")
                    Chips(listOf("system" to "System", "light" to "Light", "dark" to "Dark"), prefs.theme.value, Modifier.padding(horizontal = 20.dp)) { prefs.theme.value = it }
                    SectionLabel("Text size")
                    Chips(
                        listOf("system" to "Phone", "small" to "Small", "default" to "Default", "large" to "Large", "largest" to "Largest"),
                        prefs.textSize.value, Modifier.padding(horizontal = 20.dp),
                    ) { prefs.textSize.value = it }
                    Box(Modifier.padding(horizontal = 24.dp, vertical = 10.dp)) { Txt("Habari! Tutaonana kesho saa tatu.", 16) }
                    Note(if (prefs.textSize.value == "system") "Follows the text size in your phone settings, like your other apps." else "Overrides the phone setting for this app only.")
                    SectionLabel("Display size")
                    Chips(
                        listOf("80" to "80%", "90" to "90%", "phone" to "Phone", "110" to "110%", "120" to "120%"),
                        prefs.uiScale.value, Modifier.padding(horizontal = 20.dp),
                    ) { prefs.uiScale.value = it }
                    Note("Some phones, like OriginOS, make apps look bigger. Choose 90% or 80% to make everything here smaller: bubbles, menus and pop-ups. Text size above works on top of this.")
                    SectionLabel("Font")
                    Chips(
                        listOf("system" to "System", "rounded" to "Rounded", "serif" to "Serif", "mono" to "Mono"),
                        prefs.font.value, Modifier.padding(horizontal = 20.dp),
                    ) { prefs.font.value = it }
                    Note("Applies to every chat, even when you change the phone font.")
                    SectionLabel("Glass strength")
                    Chips(listOf("low" to "Low", "medium" to "Medium", "high" to "High"), prefs.glass.value, Modifier.padding(horizontal = 20.dp)) { prefs.glass.value = it }
                    Spacer(Modifier.height(8.dp))
                    CardColumn { SwitchRow("Animations", "Turn off for a calmer app. Swipes and menus still work.", prefs.anim.value) { prefs.anim.value = it } }
                }

                "chat" -> {
                    SectionLabel("Default background")
                    WallPicker(prefs.wall, "global") { prefs.updateWall(it) }
                    SectionLabel("Bubbles")
                    BubblePicker(prefs.bub) { prefs.updateBub(it) }
                    Note("A chat with its own background or bubbles keeps them. Change those inside the chat.")
                }

                "notif" -> {
                    var chk by remember { mutableIntStateOf(0) }
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { chk++ }
                    val st = remember(chk, prefs.sounds.value, prefs.vibrate.value, prefs.sound.value) { Notif.status(ctx, prefs) }
                    fun open(i: Intent) {
                        try { ctx.startActivity(i) } catch (e: Exception) {
                            Toast.makeText(ctx, "Your phone could not open that page", Toast.LENGTH_SHORT).show()
                        }
                    }
                    SectionLabel("Notification check")
                    CardColumn {
                        NavRow("Notifications", if (st.enabled) "Allowed" else "Blocked. Tap to allow", if (st.enabled) "On" else "Off") {
                            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }
                        NavRow(
                            "Pop-up on screen",
                            if (!st.channelOn) "This channel is switched off. Tap to turn it on" else if (st.popup) "Messages pop up at the top" else "Off. Tap, then allow pop-up (floating) notifications",
                            if (st.channelOn && st.popup) "On" else "Off",
                        ) {
                            open(
                                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                    .putExtra(Settings.EXTRA_CHANNEL_ID, Notif.channelFor(ctx, prefs)),
                            )
                        }
                        NavRow(
                            "Battery", if (st.batteryFree) "Not restricted" else "Your phone may stop this app in the background. Tap to allow",
                            if (st.batteryFree) "OK" else "Limited",
                        ) {
                            if (st.batteryFree) {
                                open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                            } else {
                                open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
                            }
                        }
                        NavRow("Send a test notification", "Check that it shows and pops up") {
                            val ok = Notif.test(ctx)
                            Toast.makeText(ctx, if (ok) "Test sent. Look at the top of the screen" else "Blocked by your phone. Allow notifications first", Toast.LENGTH_LONG).show()
                            chk++
                        }
                    }
                    Note("On iQOO and OriginOS, also open App info for this app. Turn on Autostart, set Battery to No restrictions (or Allow background activity), and allow Floating notifications and Lock screen notifications.")
                    Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        PillButton("Open App info", {
                            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                        })
                    }
                    SectionLabel("Sound and vibration")
                    CardColumn {
                        SwitchRow("Sounds", null, prefs.sounds.value) { prefs.sounds.value = it }
                        SwitchRow("Vibration", null, prefs.vibrate.value) { prefs.vibrate.value = it }
                        SwitchRow("Show text on the lock screen", "Off shows only \"New message\"", prefs.preview.value) { prefs.preview.value = it }
                    }
                    SectionLabel("Notification sound")
                    Chips(listOf("default" to "Phone default", "vibrate" to "Vibrate only"), prefs.sound.value, Modifier.padding(horizontal = 20.dp)) { prefs.sound.value = it }
                    SectionLabel("Size")
                    CardColumn {
                        SwitchRow("Compact notifications", "One short line, no expanding text. Makes the pop-up smaller", prefs.notifCompact.value) { prefs.notifCompact.value = it }
                        SwitchRow("Buttons", "Copy code, Reply and Mark as read. Turn off for a smaller pop-up", prefs.notifButtons.value) { prefs.notifButtons.value = it }
                    }
                    Note("The pop-up itself is drawn by your phone, so I can't change its width. These two switches make it shorter. Locked and hidden chats always show only \"New message\".")
                    Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        PillButton("Open Android notification settings", {
                            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        })
                    }
                }

                "messages" -> {
                    CardColumn {
                        NavRow("Quick replies", "Replies when you hold a message", "${prefs.quick.size}") { page = "quick" }
                        NavRow("Scheduled messages", "Texts waiting to be sent", "${Scheduler.items.value.size}") { page = "sched" }
                        NavRow("Blocked numbers", "Messages from these are hidden", "${prefs.blocked.size}") { page = "blocked" }
                        if (sims.size > 1) NavRow("SIM cards", "Choose which SIM sends your texts") { page = "sims" }
                        NavRow(
                            "Auto-delete old messages", "Free up space automatically",
                            when (prefs.autoDel.value) { "year" -> "1 year"; "half" -> "6 months"; else -> "Never" },
                        ) { page = "autodel" }
                        NavRow("Archived chats", null) { onArchived() }
                        NavRow("Recently deleted", "Deleted chats and messages are kept for 30 days") { onDeleted() }
                        NavRow("Language", "Menus and dates follow your phone. This app is in English for now.", "English", null)
                    }
                }

                "quick" -> {
                    var draft by remember { mutableStateOf("") }
                    Note("These appear under the menu when you hold a message in a chat. Tap one to send it straight away. Up to 8.")
                    CardColumn {
                        if (prefs.quick.isEmpty()) Note("No quick replies yet.")
                        prefs.quick.forEachIndexed { i, q ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Txt(q, 16, modifier = Modifier.weight(1f))
                                Box(
                                    Modifier.clip(RoundedCornerShape(50)).clickable { prefs.updateQuick(prefs.quick.filterIndexed { j, _ -> j != i }) }.padding(10.dp),
                                ) { Txt("✕", 15, color = p.sub) }
                            }
                        }
                    }
                    if (prefs.quick.size < 8) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val shape = RoundedCornerShape(24.dp)
                            PillField(
                                draft, { draft = it }, "New quick reply",
                                Modifier.weight(1f).height(52.dp).clip(shape).background(p.card).border(0.5.dp, p.fg.copy(alpha = 0.12f), shape).padding(horizontal = 18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            PillButton("Add", {
                                prefs.updateQuick(prefs.quick + draft.trim())
                                draft = ""
                            }, enabled = draft.isNotBlank())
                        }
                    }
                }

                "sched" -> {
                    val list = Scheduler.items.value
                    if (list.isEmpty()) Note("No scheduled texts. Hold the send button in a chat to schedule one.")
                    list.sortedBy { it.at }.forEach { s ->
                        CardColumn {
                            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Txt(s.name, 17, FontWeight.Medium)
                                Txt(s.body, 15, color = p.sub, maxLines = 3)
                                Txt("Sends ${whenLabel(s.at)}", 13, color = p.sub)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PillButton("Send now", {
                                        if (!Scheduler.sendNow(ctx, s.id)) Toast.makeText(ctx, "Could not send", Toast.LENGTH_SHORT).show()
                                    })
                                    PillButton("Cancel", { Scheduler.cancel(ctx, s.id) })
                                }
                            }
                        }
                    }
                }

                "blocked" -> {
                    if (prefs.blocked.isEmpty()) Note("No blocked numbers.")
                    CardColumn {
                        prefs.blocked.forEach { n ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Txt(n, 16, modifier = Modifier.weight(1f))
                                PillButton("Unblock", { prefs.unblock(n) })
                            }
                        }
                    }
                    Note("Texts from these numbers are not saved, and you can't send to them until you unblock.")
                }

                "sims" -> {
                    Note("The SIM that sends your texts. Change it here whenever you need a different one.")
                    val opts = sims.map { it.subId.toString() to "SIM ${it.slot} ${it.carrier}".trim() }
                    val cur = prefs.simDef.value.takeIf { v -> opts.any { it.first == v } } ?: opts.firstOrNull()?.first ?: ""
                    Chips(opts, cur, Modifier.padding(horizontal = 20.dp)) { prefs.simDef.value = it }
                }

                "autodel" -> {
                    Chips(
                        listOf("never" to "Keep everything", "year" to "1 year", "half" to "6 months"),
                        prefs.autoDel.value, Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    ) { prefs.autoDel.value = it }
                    Note("Old messages are removed from this phone. Starred messages and pinned chats are kept. Not recommended for important chats. Works only while this is your default SMS app.")
                }

                "privacy" -> {
                    CardColumn {
                        SwitchRow("App lock", "Ask for fingerprint, face or PIN to open the app", prefs.appLock.value) {
                            if (!it) {
                                prefs.appLock.value = false
                            } else if (canAuthenticate(ctx, true)) {
                                prefs.appLock.value = true
                            } else {
                                Toast.makeText(ctx, "Set a screen lock on your phone first", Toast.LENGTH_LONG).show()
                            }
                        }
                        SwitchRow("Spam", "Show spam labels and warnings", prefs.spam.value) { prefs.spam.value = it }
                        NavRow("Secret code", if (prefs.hasCode()) "Change the code for locked and hidden chats" else "Choose one code for locked and hidden chats") { onSetCode(prefs.hasCode()) }
                        if (prefs.hasCode()) NavRow("Forgot your secret code", "Reset it with your fingerprint or phone PIN") { onForgotCode() }
                        NavRow("Blocked numbers", "Messages from these are hidden", "${prefs.blocked.size}") { page = "blocked" }
                    }
                    Note("Lock a chat or hide it: press and hold it on Home. Type the secret code in Search to show hidden chats.")
                }

                "backup" -> {
                    CardColumn {
                        NavRow("Default SMS app", "Needed so this app can send and receive", if (isDefault) "Yes" else "No", if (isDefault) null else onMakeDefault)
                    }
                    SectionLabel("Backup")
                    Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { PillButton("Back up messages", onBackup) }
                    Note("Save a copy to a file on your phone. Nothing is uploaded anywhere.")
                    Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { PillButton("Restore from a backup", onRestore, enabled = isDefault) }
                    Note("Bring messages back after a new phone. Needs this app to be your default SMS app.")
                    SectionLabel("About")
                    CardColumn { NavRow("Version", "Messages is SMS only: no internet, no accounts.", try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }, null) }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

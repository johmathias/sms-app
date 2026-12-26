package com.johmathias.sms

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data class Chat(val thread: ThreadItem) : Screen
    data class Compose(val to: String, val body: String) : Screen
    data object Settings : Screen
    data object Archived : Screen
    data object Deleted : Screen
}

sealed interface AppDialog {
    data class AskCode(val title: String, val sub: String, val onOk: () -> Unit) : AppDialog
    data class SetCode(val changing: Boolean, val then: (() -> Unit)?) : AppDialog
}

class MainActivity : FragmentActivity() {

    private val openAddress = mutableStateOf<String?>(null)
    private val composeTo = mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = Prefs(this)
        val store = Store(this)
        handleIntent(intent)
        setContent {
            val dark = isDarkChoice(prefs, isSystemInDarkTheme())
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                )
                onDispose { }
            }
            SmsTheme(prefs) {
                CompositionLocalProvider(LocalPrefs provides prefs, LocalStore provides store) {
                    App(openAddress, composeTo)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        i.getStringExtra(Notif.EXTRA_ADDRESS)?.let { openAddress.value = it }
        val d: Uri? = i.data
        val act = i.action
        val isSendLike = act == Intent.ACTION_SENDTO || act == Intent.ACTION_VIEW || act == Intent.ACTION_SEND
        if (isSendLike && d != null && (d.scheme == "sms" || d.scheme == "smsto")) {
            val number = Uri.decode(d.schemeSpecificPart ?: "").substringBefore('?')
            composeTo.value = Pair(number, i.getStringExtra("sms_body") ?: "")
        }
    }
}

private fun neededPermissions(): Array<String> {
    val list = mutableListOf(
        Manifest.permission.READ_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.READ_PHONE_STATE,
    )
    if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
    return list.toTypedArray()
}

private fun hasCorePermissions(ctx: Context): Boolean =
    listOf(
        Manifest.permission.READ_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.RECEIVE_SMS,
    ).all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

private fun requestDefault(ctx: Context, launcher: ActivityResultLauncher<Intent>) {
    if (Build.VERSION.SDK_INT >= 29) {
        val rm = ctx.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)) {
            launcher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_SMS))
            return
        }
    }
    val i = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
        .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, ctx.packageName)
    launcher.launch(i)
}

@Composable
fun App(
    openAddress: MutableState<String?>,
    composeTo: MutableState<Pair<String, String>?>,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = LocalStore.current
    val prefs = LocalPrefs.current
    val toast = { msg: String -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

    var granted by remember { mutableStateOf(hasCorePermissions(ctx)) }
    var isDefault by remember { mutableStateOf(SmsRepo.isDefault(ctx)) }
    var tick by remember { mutableIntStateOf(0) }
    var notifOff by remember { mutableStateOf(false) }
    var notifAsked by remember { mutableStateOf(false) }
    var threads by remember { mutableStateOf(emptyList<ThreadItem>()) }
    var sims by remember { mutableStateOf(emptyList<Sim>()) }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var dialog by remember { mutableStateOf<AppDialog?>(null) }
    var appUnlocked by remember { mutableStateOf(!prefs.appLock.value) }
    val unlocked = remember { mutableStateListOf<Long>() }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        granted = hasCorePermissions(ctx)
        tick++
    }
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { _: ActivityResult ->
        isDefault = SmsRepo.isDefault(ctx)
        tick++
    }
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openOutputStream(uri)?.use { it.write(SmsRepo.exportJson(ctx).toByteArray()) }
                        true
                    } catch (e: Exception) {
                        false
                    }
                }
                toast(if (ok) "Backup saved" else "Could not save the backup")
            }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    try {
                        val txt = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                        SmsRepo.importJson(ctx, txt)
                    } catch (e: Exception) {
                        -1
                    }
                }
                toast(if (n < 0) "Could not read that file" else "$n messages restored")
                tick++
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!granted) permLauncher.launch(neededPermissions())
        Scheduler.load(ctx)
        Scheduler.rearmAll(ctx)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isDefault = SmsRepo.isDefault(ctx)
        granted = hasCorePermissions(ctx)
        sims = SmsRepo.sims(ctx)
        notifOff = !Notif.status(ctx, prefs).enabled
        tick++
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (prefs.appLock.value) appUnlocked = false
        unlocked.clear()
    }

    // Reload the lists whenever the phone's SMS database changes.
    DisposableEffect(granted) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                tick++
            }
        }
        if (granted) {
            ctx.contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, obs)
        }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }

    LaunchedEffect(tick, granted) {
        if (granted) {
            threads = withContext(Dispatchers.IO) { SmsRepo.threads(ctx) }
        }
    }

    // Tidy up once the app is the default: auto-delete, and empty Recently deleted after 30 days.
    LaunchedEffect(isDefault, granted) {
        if (isDefault && granted) {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val day = 86_400_000L
                val span = when (prefs.autoDel.value) {
                    "year" -> 365 * day
                    "half" -> 182 * day
                    else -> 0L
                }
                if (span > 0) SmsRepo.deleteOlderThan(ctx, now - span, store.pinned.toSet(), store.starred)
                for ((id, at) in store.deleted) {
                    if (now - at > 30 * day && SmsRepo.deleteThread(ctx, id)) store.purge(id)
                }
                for (d in store.delMsgs) {
                    if (now - d.at > 30 * day && SmsRepo.deleteMessage(ctx, d.id)) store.purgeMsg(d.id)
                }
            }
            tick++
        }
    }

    // ----- the secret code: lock chat, hide chat -----
    val withCode = { title: String, sub: String, then: () -> Unit ->
        dialog = AppDialog.AskCode(title, sub) { dialog = null; then() }
    }
    val ensureCode = { then: () -> Unit ->
        if (prefs.hasCode()) then() else dialog = AppDialog.SetCode(false, then)
    }
    val secretAction = { t: ThreadItem, act: String ->
        when (act) {
            "lock" -> ensureCode {
                store.setLocked(t.id, true)
                toast("Chat locked")
            }

            "unlock" -> withCode("Remove lock", "Enter your secret code to remove the lock.") {
                store.setLocked(t.id, false)
                toast("Lock removed")
            }

            "hide" -> ensureCode {
                store.setHidden(t.id, true)
                toast("Chat hidden. Type your secret code in Search to see it.")
                screen = Screen.Home
            }

            "unhide" -> {
                store.setHidden(t.id, false)
                toast("Chat is no longer hidden")
            }
        }
    }
    val requestOpen = { t: ThreadItem, fromNotification: Boolean ->
        val needs = (t.id in store.locked && t.id !in unlocked) || (fromNotification && t.id in store.hidden && t.id !in unlocked)
        if (needs) {
            withCode("Locked chat", "Enter your secret code to open this chat.") {
                unlocked.add(t.id)
                screen = Screen.Chat(t)
            }
        } else {
            screen = Screen.Chat(t)
        }
    }

    // Open a chat when a notification is tapped.
    LaunchedEffect(openAddress.value, threads) {
        val a = openAddress.value
        if (a != null && threads.isNotEmpty()) {
            val hit = threads.firstOrNull { SmsRepo.sameAddress(it.address, a) }
            if (hit != null) requestOpen(hit, true)
            openAddress.value = null
        }
    }

    // Open the writing screen when another app asks to send a text.
    LaunchedEffect(composeTo.value) {
        val c = composeTo.value
        if (c != null) {
            screen = Screen.Compose(c.first, c.second)
            composeTo.value = null
        }
    }

    BackHandler(enabled = screen !is Screen.Home) {
        screen = if (screen is Screen.Deleted) Screen.Settings else Screen.Home
    }

    val makeDefault = { requestDefault(ctx, roleLauncher) }
    val sendText = { address: String, body: String, sub: Int ->
        scope.launch {
            val ok = withContext(Dispatchers.IO) { SmsRepo.send(ctx, address, body, sub) }
            if (!ok) toast("Could not send the text")
            tick++
        }
        Unit
    }

    if (!granted) {
        PermissionScreen { permLauncher.launch(neededPermissions()) }
        return
    }
    if (!appUnlocked && prefs.appLock.value) {
        AppLockScreen { appUnlocked = true }
        return
    }

    when (val s = screen) {
        is Screen.Home -> HomeScreen(
            notifOff = notifOff,
            onFixNotif = {
                if (Build.VERSION.SDK_INT >= 33 && !notifAsked) {
                    notifAsked = true
                    permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    try {
                        ctx.startActivity(
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName),
                        )
                    } catch (e: Exception) {
                        // no settings app
                    }
                }
            },
            threads = threads,
            isDefault = isDefault,
            onMakeDefault = makeDefault,
            onOpen = { requestOpen(it, false) },
            onCompose = { screen = Screen.Compose("", "") },
            onSettings = { screen = Screen.Settings },
            onArchived = { screen = Screen.Archived },
            onDeleted = { screen = Screen.Deleted },
            onSecretCode = {
                if (prefs.hasCode()) {
                    withCode("Change secret code", "Enter your current code first.") { dialog = AppDialog.SetCode(true, null) }
                } else {
                    dialog = AppDialog.SetCode(false, null)
                }
            },
            onMarkAllRead = {
                scope.launch {
                    withContext(Dispatchers.IO) { threads.filter { it.unread > 0 }.forEach { SmsRepo.markRead(ctx, it.id); Notif.cancel(ctx, it.id) } }
                    tick++
                    toast("All marked as read")
                }
            },
            onMarkRead = { ids ->
                scope.launch {
                    withContext(Dispatchers.IO) { ids.forEach { SmsRepo.markRead(ctx, it); Notif.cancel(ctx, it) } }
                    tick++
                }
            },
            onSecret = { t, act -> secretAction(t, act) },
            onQuickSend = { t, q -> sendText(t.address, q, -1) },
            onToast = toast,
        )

        is Screen.Chat -> {
            var msgs by remember(s.thread.id) { mutableStateOf(emptyList<Msg>()) }
            LaunchedEffect(s.thread.id, tick) {
                msgs = withContext(Dispatchers.IO) {
                    SmsRepo.markRead(ctx, s.thread.id)
                    SmsRepo.messages(ctx, s.thread.id)
                }
                Notif.cancel(ctx, s.thread.id)
            }
            ChatScreen(
                thread = s.thread,
                msgs = msgs,
                isDefault = isDefault,
                sims = sims,
                onMakeDefault = makeDefault,
                onBack = { screen = Screen.Home },
                onSend = { body, sub -> sendText(s.thread.address, body, sub) },
                onSchedule = { body, at, sub ->
                    Scheduler.add(ctx, Sched(System.currentTimeMillis(), s.thread.address, s.thread.name, body, at, sub))
                },
                onRetry = { m ->
                    scope.launch {
                        withContext(Dispatchers.IO) { SmsRepo.deleteMessage(ctx, m.id) }
                        sendText(s.thread.address, m.body, -1)
                    }
                },
                onDeleteMsg = { m ->
                    store.deleteMsg(DelMsg(m.id, s.thread.id, m.body, m.date, m.mine, System.currentTimeMillis()))
                    toast("Moved to Recently deleted")
                },
                onComposeTo = { to, body -> screen = Screen.Compose(to, body) },
                onAction = { act ->
                    when (act) {
                        "archive" -> {
                            store.archive(s.thread.id)
                            toast("Archived")
                            screen = Screen.Home
                        }

                        "delete" -> {
                            store.delete(s.thread.id)
                            toast("Moved to Recently deleted")
                            screen = Screen.Home
                        }

                        else -> secretAction(s.thread, act)
                    }
                },
                onToast = toast,
            )
        }

        is Screen.Compose -> ComposeScreen(
            startTo = s.to,
            startBody = s.body,
            isDefault = isDefault,
            onMakeDefault = makeDefault,
            onBack = { screen = Screen.Home },
            onSend = { to, body ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { SmsRepo.send(ctx, to, body) }
                    if (ok) {
                        screen = Screen.Home
                    } else {
                        toast("Could not send the text")
                    }
                    tick++
                }
            },
        )

        is Screen.Settings -> SettingsScreen(
            prefs = prefs,
            store = store,
            threads = threads,
            sims = sims,
            isDefault = isDefault,
            onBack = { screen = Screen.Home },
            onMakeDefault = makeDefault,
            onArchived = { screen = Screen.Archived },
            onDeleted = { screen = Screen.Deleted },
            onSetCode = { changing ->
                if (changing) {
                    withCode("Change secret code", "Enter your current code first.") { dialog = AppDialog.SetCode(true, null) }
                } else {
                    dialog = AppDialog.SetCode(false, null)
                }
            },
            onForgotCode = {
                authenticate(
                    ctx, "Reset secret code", "Confirm it is you", true,
                    onOk = { dialog = AppDialog.SetCode(true, null) },
                    onFail = { toast("Could not confirm it is you") },
                )
            },
            onBackup = { backupLauncher.launch("messages-backup.json") },
            onRestore = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
        )

        is Screen.Archived -> ArchivedScreen(
            threads = threads,
            onBack = { screen = Screen.Home },
            onOpen = { requestOpen(it, false) },
            onToast = toast,
        )

        is Screen.Deleted -> DeletedScreen(
            threads = threads,
            isDefault = isDefault,
            onBack = { screen = Screen.Settings },
            onDeleteForever = { t ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { SmsRepo.deleteThread(ctx, t.id) }
                    if (ok) store.purge(t.id) else toast("Could not delete")
                    tick++
                }
            },
            onDeleteMsgForever = { d ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { SmsRepo.deleteMessage(ctx, d.id) }
                    if (ok) store.purgeMsg(d.id) else toast("Could not delete")
                    tick++
                }
            },
        )
    }

    when (val d = dialog) {
        is AppDialog.AskCode -> CodeDialog(
            title = d.title, sub = d.sub, prefs = prefs, allowBiometric = true,
            onOk = d.onOk, onDismiss = { dialog = null },
        )

        is AppDialog.SetCode -> SetCodeDialog(
            prefs = prefs, changing = d.changing,
            onDone = {
                dialog = null
                toast("Secret code saved")
                d.then?.invoke()
            },
            onDismiss = { dialog = null },
        )

        null -> {}
    }
}

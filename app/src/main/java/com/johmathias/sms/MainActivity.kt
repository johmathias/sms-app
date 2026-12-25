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
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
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

class MainActivity : ComponentActivity() {

    private val openAddress = mutableStateOf<String?>(null)
    private val composeTo = mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            SmsTheme { App(openAddress, composeTo) }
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
    val store = remember { Store(ctx) }
    val toast = { msg: String -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

    var granted by remember { mutableStateOf(hasCorePermissions(ctx)) }
    var isDefault by remember { mutableStateOf(SmsRepo.isDefault(ctx)) }
    var tick by remember { mutableIntStateOf(0) }
    var threads by remember { mutableStateOf(emptyList<ThreadItem>()) }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }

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

    LaunchedEffect(Unit) {
        if (!granted) permLauncher.launch(neededPermissions())
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isDefault = SmsRepo.isDefault(ctx)
        granted = hasCorePermissions(ctx)
        tick++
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

    // Open a chat when a notification is tapped.
    LaunchedEffect(openAddress.value, threads) {
        val a = openAddress.value
        if (a != null && threads.isNotEmpty()) {
            val hit = threads.firstOrNull { SmsRepo.sameAddress(it.address, a) }
            if (hit != null) screen = Screen.Chat(hit)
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

    if (!granted) {
        PermissionScreen { permLauncher.launch(neededPermissions()) }
        return
    }

    when (val s = screen) {
        is Screen.Home -> HomeScreen(
            threads = threads,
            store = store,
            isDefault = isDefault,
            onMakeDefault = makeDefault,
            onOpen = { screen = Screen.Chat(it) },
            onCompose = { screen = Screen.Compose("", "") },
            onSettings = { screen = Screen.Settings },
            onArchived = { screen = Screen.Archived },
            onToast = toast,
        )

        is Screen.Chat -> {
            var msgs by remember(s.thread.id) { mutableStateOf(emptyList<Msg>()) }
            LaunchedEffect(s.thread.id, tick) {
                msgs = withContext(Dispatchers.IO) {
                    SmsRepo.markRead(ctx, s.thread.id)
                    SmsRepo.messages(ctx, s.thread.id)
                }
            }
            ChatScreen(
                thread = s.thread,
                msgs = msgs,
                isDefault = isDefault,
                pinned = s.thread.id in store.pinned,
                onMakeDefault = makeDefault,
                onBack = { screen = Screen.Home },
                onSend = { body ->
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { SmsRepo.send(ctx, s.thread.address, body) }
                        if (!ok) toast("Could not send the text")
                        tick++
                    }
                },
                onPin = { store.togglePin(s.thread.id) },
                onArchive = {
                    store.archive(s.thread.id)
                    toast("Archived")
                    screen = Screen.Home
                },
                onDelete = {
                    store.delete(s.thread.id)
                    toast("Moved to Recently deleted")
                    screen = Screen.Home
                },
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
            isDefault = isDefault,
            onBack = { screen = Screen.Home },
            onMakeDefault = makeDefault,
            onArchived = { screen = Screen.Archived },
            onDeleted = { screen = Screen.Deleted },
        )

        is Screen.Archived -> ArchivedScreen(
            threads = threads,
            store = store,
            onBack = { screen = Screen.Home },
            onOpen = { screen = Screen.Chat(it) },
            onToast = toast,
        )

        is Screen.Deleted -> DeletedScreen(
            threads = threads,
            store = store,
            isDefault = isDefault,
            onBack = { screen = Screen.Settings },
            onDeleteForever = { t ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { SmsRepo.deleteThread(ctx, t.id) }
                    if (ok) store.purge(t.id) else toast("Could not delete")
                    tick++
                }
            },
        )
    }
}

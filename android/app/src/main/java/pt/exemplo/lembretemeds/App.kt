@file:OptIn(ExperimentalMaterial3Api::class)

package pt.exemplo.lembretemeds

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

private fun Context.safeStart(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(this, "Não foi possível abrir as definições.", Toast.LENGTH_SHORT).show()
    }
}

private fun openAppNotificationSettings(ctx: Context) {
    ctx.safeStart(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    )
}

private fun openChannelSettings(ctx: Context) {
    ctx.safeStart(
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CHANNEL_DOSES)
    )
}

private fun openExactAlarmSettings(ctx: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ctx.safeStart(
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
        )
    }
}

private fun openBatterySettings(ctx: Context) {
    ctx.safeStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

@Composable
fun App(vm: MainViewModel) {
    val ctx = LocalContext.current
    val meds by vm.meds.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(0) }
    var showForm by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf(-1L) }
    var tick by remember { mutableStateOf(0) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var snooze by remember { mutableStateOf(Prefs.snoozeMinutes(ctx)) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.onResume()
        tick++
        now = System.currentTimeMillis()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        tick++
        vm.refreshSchedule()
    }

    fun requestNotifications() {
        val needsRuntime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsRuntime && !Prefs.askedNotificationPermission(ctx)) {
            Prefs.setAskedNotificationPermission(ctx)
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppNotificationSettings(ctx)
        }
    }

    val notificationsOk = remember(tick) { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val exactOk = remember(tick) { Scheduler.canScheduleExact(ctx) }

    if (showForm) {
        BackHandler { showForm = false }
        key(editId) {
            MedicationFormScreen(
                initial = meds.firstOrNull { it.id == editId },
                onBack = { showForm = false },
                onSave = { m ->
                    vm.save(m)
                    showForm = false
                    // A permissão é pedida no contexto certo: ao guardar um medicamento.
                    if (!notificationsOk &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !Prefs.askedNotificationPermission(ctx)
                    ) {
                        Prefs.setAskedNotificationPermission(ctx)
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
        }
        return
    }

    val titles = listOf("Hoje", "Medicamentos", "Histórico")

    Scaffold(
        topBar = { TopAppBar(title = { Text(titles[tab]) }) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text("Hoje") }
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                    label = { Text("Medicamentos") }
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                    label = { Text("Histórico") }
                )
            }
        },
        floatingActionButton = {
            if (tab == 1) {
                ExtendedFloatingActionButton(
                    onClick = { editId = -1L; showForm = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Adicionar") }
                )
            }
        }
    ) { padding ->
        val mod = Modifier.padding(padding).fillMaxSize()
        when (tab) {
            0 -> TodayScreen(
                meds = meds, logs = logs, now = now,
                notificationsOk = notificationsOk, exactOk = exactOk,
                onEnableNotifications = { requestNotifications() },
                onEnableExact = { openExactAlarmSettings(ctx) },
                onTake = { m, at -> vm.take(m, at) },
                onUndo = { m, at -> vm.undo(m, at) },
                onSnooze = { m, at -> vm.snooze(m, at) },
                onSkip = { m, at -> vm.skip(m, at) },
                modifier = mod
            )
            1 -> MedicationsScreen(
                meds = meds,
                snoozeMinutes = snooze,
                onSnoozeChange = { Prefs.setSnoozeMinutes(ctx, it); snooze = it },
                onEdit = { m -> editId = m.id; showForm = true },
                onToggle = { m, active -> vm.setActive(m, active) },
                onDelete = { m -> vm.delete(m) },
                onRefill = { m -> vm.refill(m) },
                onTestAlert = {
                    Scheduler.scheduleTest(ctx)
                    Toast.makeText(
                        ctx, "Alerta de teste daqui a 5 segundos. Bloqueie o ecrã.", Toast.LENGTH_LONG
                    ).show()
                },
                onSoundSettings = { openChannelSettings(ctx) },
                onBatterySettings = { openBatterySettings(ctx) },
                modifier = mod
            )
            else -> HistoryScreen(logs = logs, now = now, modifier = mod)
        }
    }
}

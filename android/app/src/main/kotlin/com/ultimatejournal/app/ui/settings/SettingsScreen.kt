package com.ultimatejournal.app.ui.settings

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.notify.ReminderLogic
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val user by vm.user.collectAsState()
    val line by vm.syncLine.collectAsState()
    val pending by vm.pending.collectAsState()
    val enabled by vm.enabled.collectAsState()
    val morning by vm.morning.collectAsState()
    val evening by vm.evening.collectAsState()
    val message by vm.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) vm.notificationPermissionDenied()
    }
    // First run: reminders default to on, so ask once up front rather than waiting for a switch flip.
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (ReminderLogic.shouldRequestNotificationPermission(vm.enabled.value, granted, Build.VERSION.SDK_INT)) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun pickTime(current: LocalTime, onPicked: (LocalTime) -> Unit) {
        TimePickerDialog(context, { _, h, m -> onPicked(LocalTime.of(h, m)) }, current.hour, current.minute, true).show()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Account", style = MaterialTheme.typography.titleMedium)
            val u = user
            if (u == null) {
                Button(
                    onClick = { (context as? Activity)?.let(vm::signIn) },
                    enabled = vm.syncConfigured,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text(if (vm.syncConfigured) "Sign in with Google" else "Sync isn't set up") }
            } else {
                Text(u.email ?: u.uid, Modifier.padding(top = 8.dp))
                OutlinedButton(onClick = vm::signOut, Modifier.padding(top = 8.dp)) { Text("Sign out") }
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            Text("Sync", style = MaterialTheme.typography.titleMedium)
            Text(line.text, Modifier.padding(top = 8.dp))
            line.error?.let { Text("Last error: $it", color = MaterialTheme.colorScheme.error) }
            Text(if (pending == 1) "1 change waiting to sync" else "$pending changes waiting to sync")
            OutlinedButton(onClick = vm::syncNow, enabled = u != null, modifier = Modifier.padding(top = 8.dp)) {
                Text("Sync now")
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            Text("Reminders", style = MaterialTheme.typography.titleMedium)
            ListItem(
                headlineContent = { Text("Daily reminders") },
                trailingContent = {
                    Switch(checked = enabled, onCheckedChange = { on ->
                        vm.setEnabled(on)
                        if (on && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    })
                },
            )
            ListItem(
                headlineContent = { Text("Morning check-in") },
                trailingContent = {
                    TextButton(onClick = { pickTime(morning) { vm.setTime(Slot.MORNING, it) } }, enabled = enabled) {
                        Text(morning.toString())
                    }
                },
            )
            ListItem(
                headlineContent = { Text("Evening check-in") },
                trailingContent = {
                    TextButton(onClick = { pickTime(evening) { vm.setTime(Slot.EVENING, it) } }, enabled = enabled) {
                        Text(evening.toString())
                    }
                },
            )
        }
    }
}

package com.ultimatejournal.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

@Composable
fun DictationField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    multiline: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val speech = remember { SpeechInput(context) }
    val available = remember { speech.available() }
    var listening by remember { mutableStateOf(false) }
    val currentValue by rememberUpdatedState(value)
    val currentChange by rememberUpdatedState(onValueChange)
    DisposableEffect(Unit) { onDispose { speech.cancel() } }

    fun start() {
        listening = true
        speech.listen(
            onText = { text ->
                val sep = if (currentValue.isBlank() || currentValue.endsWith(" ")) "" else " "
                currentChange(currentValue + sep + text)
            },
            onEnd = { listening = false },
        )
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start()
    }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = !multiline,
        minLines = if (multiline) 3 else 1,
        trailingIcon = if (!available) null else ({
            IconButton(onClick = {
                when {
                    listening -> { speech.stop(); listening = false }
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED -> start()
                    else -> permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }) {
                Icon(
                    if (listening) Icons.Filled.MicOff else Icons.Filled.Mic,
                    contentDescription = if (listening) "Stop dictating $label" else "Dictate $label",
                )
            }
        }),
    )
}

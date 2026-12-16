package com.ultimatejournal.app.ui.thought

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ultimatejournal.app.ui.components.DictationField

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThoughtEditorScreen(onDone: () -> Unit, vm: ThoughtViewModel = hiltViewModel()) {
    val f by vm.form.collectAsState()
    LaunchedEffect(f.saved) { if (f.saved) onDone() }
    // Leaving with unsaved edits asks first (toolbar Back and system back alike).
    var confirmDiscard by remember { mutableStateOf(false) }
    val dirty = vm.isDirty(f)
    val leave = { if (dirty) confirmDiscard = true else onDone() }
    BackHandler(enabled = dirty) { confirmDiscard = true }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("This thought record has unsaved changes.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDone() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Thought record") },
                navigationIcon = { IconButton(onClick = leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (f.loadFailed) {
                Text(
                    "This thought record could not be loaded, so it can't be saved here.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            DictationField("What happened", f.situation, { v -> vm.edit { it.copy(situation = v) } }, multiline = true)
            DictationField("Automatic thought", f.automaticThought, { v -> vm.edit { it.copy(automaticThought = v) } }, multiline = true)

            Text("Emotions (0-100)", style = MaterialTheme.typography.titleMedium)
            f.emotions.forEachIndexed { i, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DictationField("Emotion", row.name, { v -> vm.edit { it.copy(emotions = it.emotions.set(i) { r -> r.copy(name = v) }) } }, multiline = false, modifier = Modifier.weight(2f))
                    RatingField("Before", row.before, Modifier.weight(1f)) { v -> vm.edit { it.copy(emotions = it.emotions.set(i) { r -> r.copy(before = v) }) } }
                    RatingField("After", row.after, Modifier.weight(1f)) { v -> vm.edit { it.copy(emotions = it.emotions.set(i) { r -> r.copy(after = v) }) } }
                    IconButton(onClick = { vm.edit { it.copy(emotions = it.emotions.filterIndexed { j, _ -> j != i }) } }) {
                        Icon(Icons.Filled.Close, "Remove emotion")
                    }
                }
            }
            OutlinedButton(onClick = { vm.edit { it.copy(emotions = it.emotions + EmotionRow()) } }) {
                Icon(Icons.Filled.Add, null); Text("Add emotion")
            }

            Text("Thinking traps", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.distortionList.forEach { d ->
                    FilterChip(selected = d.id in f.distortions, onClick = { vm.toggleDistortion(d.id) }, label = { Text(d.name) })
                }
            }
            f.distortions.mapNotNull { id -> vm.distortionList.find { it.id == id } }.forEach {
                Text("${it.name}: ${it.description}", style = MaterialTheme.typography.bodySmall)
            }

            DictationField("Evidence for", f.evidenceFor, { v -> vm.edit { it.copy(evidenceFor = v) } }, multiline = true)
            DictationField("Evidence against", f.evidenceAgainst, { v -> vm.edit { it.copy(evidenceAgainst = v) } }, multiline = true)
            DictationField("Balanced thought", f.balancedThought, { v -> vm.edit { it.copy(balancedThought = v) } }, multiline = true)

            Button(onClick = vm::save, enabled = vm.canSave(f), modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
}

private fun <T> List<T>.set(i: Int, f: (T) -> T): List<T> = mapIndexed { j, x -> if (j == i) f(x) else x }

@Composable
private fun RatingField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> if (v.length <= 3 && v.all { it in '0'..'9' }) onChange(v) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

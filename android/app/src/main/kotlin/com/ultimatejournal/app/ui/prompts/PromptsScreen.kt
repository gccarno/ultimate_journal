package com.ultimatejournal.app.ui.prompts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.data.PromptEntity
import com.ultimatejournal.app.ui.components.DictationField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PromptsScreen(onBack: () -> Unit, vm: PromptsViewModel = hiltViewModel()) {
    val custom by vm.custom.collectAsStateWithLifecycle()
    val form by vm.form.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var openSlots by rememberSaveable { mutableStateOf(setOf<String>()) }

    custom?.firstOrNull { it.id == editingId }?.let { p -> EditDialog(p, onSave = { vm.setText(p.id, it); editingId = null }, onDismiss = { editingId = null }) }
    custom?.firstOrNull { it.id == deletingId }?.let { p ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("Delete this prompt?") },
            text = { Text("Entries that already used it keep its text.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(p.id); deletingId = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingId = null }) { Text("Keep it") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Prompts") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Each check-in shows the prompt you've gone longest without. Your own prompts join the rotation.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { AddPrompt(form, vm) }
            item { Text("Your prompts", style = MaterialTheme.typography.titleMedium) }
            val mine = custom
            if (mine != null && mine.isEmpty()) item { Text("None yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(mine.orEmpty(), key = { it.id }) { p ->
                OutlinedCard(Modifier.fillMaxWidth().alpha(if (p.active) 1f else 0.7f)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(p.text, style = MaterialTheme.typography.bodyLarge)
                        Text(PromptLogic.detail(p.slot, p.technique, p.active), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            TextButton(onClick = { editingId = p.id }) { Text("Edit") }
                            TextButton(onClick = { vm.setActive(p.id, !p.active) }) { Text(if (p.active) "Pause" else "Resume") }
                            TextButton(onClick = { deletingId = p.id }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            Slot.entries.forEach { slot ->
                val list = vm.builtin.filter { it.slot == slot.key }
                val open = slot.key in openSlots
                item(key = "builtin-${slot.key}") {
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { openSlots = if (open) openSlots - slot.key else openSlots + slot.key }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Built-in ${slot.key} prompts (${list.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (open) "Hide" else "Show")
                    }
                }
                if (open) {
                    items(list, key = { it.id }) { p ->
                        Column(Modifier.padding(start = 8.dp, bottom = 4.dp)) {
                            Text(p.text)
                            Text(PromptLogic.label(p.technique), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddPrompt(form: NewPrompt, vm: PromptsViewModel) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DictationField("New prompt", form.text, { v -> vm.editForm { it.copy(text = v) } }, multiline = true)
            Text("For", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Slot.entries.forEach { s ->
                    FilterChip(selected = form.slot == s, onClick = { vm.editForm { it.copy(slot = s) } }, label = { Text(PromptLogic.label(s.key)) })
                }
            }
            Text("Technique", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PromptLogic.TECHNIQUES.forEach { t ->
                    FilterChip(selected = form.technique == t, onClick = { vm.editForm { it.copy(technique = t) } }, label = { Text(PromptLogic.label(t)) })
                }
            }
            form.error?.let { Text("The prompt wasn't added: $it", color = MaterialTheme.colorScheme.error) }
            Button(onClick = vm::add, enabled = form.text.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Add prompt") }
        }
    }
}

@Composable
private fun EditDialog(prompt: PromptEntity, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable(prompt.id) { mutableStateOf(prompt.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit prompt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Prompt") })
                Text("Entries that already used it keep the old text.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

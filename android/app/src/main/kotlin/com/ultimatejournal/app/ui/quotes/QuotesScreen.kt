package com.ultimatejournal.app.ui.quotes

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.ultimatejournal.app.data.QuoteEntity
import com.ultimatejournal.app.data.QuoteInput
import com.ultimatejournal.app.ui.components.DictationField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotesScreen(onBack: () -> Unit, vm: QuotesViewModel = hiltViewModel()) {
    val own by vm.own.collectAsStateWithLifecycle()
    val form by vm.form.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var openSlots by rememberSaveable { mutableStateOf(setOf<String>()) }

    own?.firstOrNull { it.id == editingId }?.let { q ->
        EditDialog(q, onSave = { vm.save(q.id, it); editingId = null }, onDismiss = { editingId = null })
    }
    own?.firstOrNull { it.id == deletingId }?.let { q ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("Delete this quote?") },
            text = { Text("If you sync, it goes from your other devices too.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(q.id); deletingId = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingId = null }) { Text("Keep it") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Quotes") },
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
                    "Each check-in opens with one. A quote you add shows that same day, then takes its turn with the rest.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DictationField("New quote", form.input.text, { vm.editForm(form.input.copy(text = it)) }, multiline = true)
                        AuthorAndSlot(form.input, vm::editForm)
                        form.error?.let { Text("The quote wasn't added: $it", color = MaterialTheme.colorScheme.error) }
                        Button(onClick = vm::add, enabled = form.input.text.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Add quote") }
                    }
                }
            }
            item { Text("Your quotes", style = MaterialTheme.typography.titleMedium) }
            if (own?.isEmpty() == true) item { Text("None yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(own.orEmpty(), key = { it.id }) { q ->
                OutlinedCard(Modifier.fillMaxWidth().alpha(if (q.active) 1f else 0.7f)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(q.text, style = MaterialTheme.typography.bodyLarge)
                        Text(QuoteLogic.detail(q.author, q.slot, q.active), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            TextButton(onClick = { editingId = q.id }) { Text("Edit") }
                            TextButton(onClick = { vm.setActive(q.id, !q.active) }) { Text(if (q.active) "Pause" else "Resume") }
                            TextButton(onClick = { deletingId = q.id }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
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
                        Text("Built-in ${slot.key} quotes (${list.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (open) "Hide" else "Show")
                    }
                }
                if (open) {
                    items(list, key = { it.id }) { q ->
                        Column(Modifier.padding(start = 8.dp, bottom = 4.dp)) {
                            Text(q.text)
                            Text(q.credit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthorAndSlot(input: QuoteInput, onChange: (QuoteInput) -> Unit) {
    OutlinedTextField(
        input.author, { onChange(input.copy(author = it)) }, Modifier.fillMaxWidth(),
        label = { Text("Who said it (optional)") }, singleLine = true,
    )
    Text("For", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuoteLogic.SLOTS.forEach { s ->
            FilterChip(selected = input.slot == s, onClick = { onChange(input.copy(slot = s)) }, label = { Text(QuoteLogic.whenLabel(s)) })
        }
    }
}

@Composable
private fun EditDialog(quote: QuoteEntity, onSave: (QuoteInput) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable(quote.id) { mutableStateOf(quote.text) }
    var author by rememberSaveable(quote.id) { mutableStateOf(quote.author) }
    var slot by rememberSaveable(quote.id) { mutableStateOf(quote.slot) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit quote") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Quote") })
                AuthorAndSlot(QuoteInput(text, author, slot)) { author = it.author; slot = it.slot }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(QuoteInput(text, author, slot)) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

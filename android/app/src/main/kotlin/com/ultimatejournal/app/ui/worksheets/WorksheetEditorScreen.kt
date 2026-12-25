package com.ultimatejournal.app.ui.worksheets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ultimatejournal.app.core.WorksheetField
import com.ultimatejournal.app.core.WorksheetTemplate
import com.ultimatejournal.app.ui.components.DictationField
import kotlin.math.roundToInt

private enum class Confirm(val title: String, val text: String, val yes: String, val no: String) {
    DISCARD("Discard changes?", "This worksheet has unsaved changes.", "Discard", "Keep editing"),
    DELETE("Delete this worksheet?", "If you sync, it goes from your other devices too.", "Delete", "Keep it"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorksheetEditorScreen(onDone: () -> Unit, vm: WorksheetViewModel = hiltViewModel()) {
    val f by vm.form.collectAsState()
    LaunchedEffect(f.status) { if (f.status == WorksheetForm.Status.DONE) onDone() }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    // Leaving with unsaved edits asks first (toolbar Back and system back alike).
    val dirty = vm.isDirty(f)
    BackHandler(enabled = dirty) { confirm = Confirm.DISCARD }
    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(c.title) },
            text = { Text(c.text) },
            confirmButton = {
                TextButton(onClick = { confirm = null; if (c == Confirm.DELETE) vm.delete() else onDone() }) { Text(c.yes) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(c.no) } },
        )
    }
    val loaded = f.status != WorksheetForm.Status.LOADING && f.status != WorksheetForm.Status.LOAD_FAILED
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(f.template?.name ?: if (loaded) WorksheetLogic.UNKNOWN else "") },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) confirm = Confirm.DISCARD else onDone() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (!vm.isNew && loaded && f.template != null) {
                        IconButton(onClick = { confirm = Confirm.DELETE }) { Icon(Icons.Filled.Delete, "Delete worksheet") }
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).imePadding().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            val template = f.template
            when {
                f.status == WorksheetForm.Status.LOADING -> Unit
                !loaded -> Text("This worksheet could not be opened.", color = MaterialTheme.colorScheme.error)
                template == null -> Unknown(f)
                else -> Questions(template, f, vm)
            }
        }
    }
}

@Composable
private fun Questions(template: WorksheetTemplate, f: WorksheetForm, vm: WorksheetViewModel) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Text("${f.date}. ${template.whenToUse}", color = soft)
    template.fields.forEachIndexed { i, field ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${i + 1}. ${field.label}", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (field.hint.isNotEmpty()) Text(field.hint, style = MaterialTheme.typography.bodySmall, color = soft)
            when (field.kind) {
                "split" -> Split(field, WorksheetLogic.points(f.answers, field.id)) { vm.setPoints(field.id, it) }
                else -> DictationField(
                    "Your answer", WorksheetLogic.text(f.answers, field.id), { vm.setText(field.id, it) }, multiline = true,
                )
            }
        }
    }
    f.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (!WorksheetLogic.canSave(template, f.answers)) {
        val step = template.fields.indexOfFirst { it.id == template.titleField } + 1
        Text("Fill in step $step to save.", style = MaterialTheme.typography.bodySmall, color = soft)
    }
    Button(onClick = vm::save, enabled = vm.canSave(f), modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) { Text("Save") }
}

@Composable
private fun Split(field: WorksheetField, points: Int?, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("${field.left} ${points ?: "–"}")
        Slider(
            value = (points ?: 50).toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            // Letting go at 50 reports no change, but it is still an answer.
            onValueChangeFinished = { if (points == null) onChange(50) },
            valueRange = 0f..100f,
            steps = 19,
            modifier = Modifier.weight(1f).alpha(if (points == null) 0.45f else 1f).semantics {
                contentDescription = field.label
                stateDescription = WorksheetLogic.splitDescription(field, points)
            },
        )
        Text("${field.right} ${points?.let { 100 - it } ?: "–"}")
    }
}

@Composable
private fun Unknown(f: WorksheetForm) {
    Text(
        "${f.date}. This was made in a newer version of the app, so you can read it here but not change it.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    WorksheetLogic.readable(f.answers).forEach { (label, text) ->
        Column {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(text)
        }
    }
}

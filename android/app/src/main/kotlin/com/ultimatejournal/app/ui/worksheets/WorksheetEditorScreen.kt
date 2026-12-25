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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import kotlinx.serialization.json.JsonObject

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
    val steps = WorksheetLogic.steps(template)
    steps.forEachIndexed { i, step ->
        val field = step.field
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${i + 1}. ${step.label}", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (step.hint.isNotEmpty()) Text(step.hint, style = MaterialTheme.typography.bodySmall, color = soft)
            when (field.kind) {
                "rows" -> if (step.later) {
                    RowsLater(field, WorksheetLogic.rows(f.answers, field)) { vm.setRows(field, it) }
                } else {
                    RowsInput(field, WorksheetLogic.rows(f.answers, field)) { vm.setRows(field, it) }
                }
                "split" -> Split(field, WorksheetLogic.points(f.answers, field.id)) { vm.setPoints(field.id, it) }
                else -> DictationField(
                    "Your answer", WorksheetLogic.text(f.answers, field.id), { vm.setText(field.id, it) }, multiline = true,
                )
            }
        }
    }
    f.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (!WorksheetLogic.canSave(template, f.answers)) {
        val step = steps.indexOfFirst { it.field.id == template.titleField } + 1
        Text("Fill in step $step to save.", style = MaterialTheme.typography.bodySmall, color = soft)
    }
    Button(onClick = vm::save, enabled = vm.canSave(f), modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) { Text("Save") }
}

@Composable
private fun Split(field: WorksheetField, points: Int?, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("${field.left} ${points ?: "–"}")
        PointsSlider(field.label, WorksheetLogic.splitDescription(field, points), points, Modifier.weight(1f), onChange)
        Text("${field.right} ${points?.let { 100 - it } ?: "–"}")
    }
}

/** The list itself: add, fill in and remove rows. An empty list shows one row to start in. */
@Composable
private fun RowsInput(field: WorksheetField, saved: List<JsonObject>, onChange: (List<JsonObject>) -> Unit) {
    val rows = saved.ifEmpty { listOf(JsonObject(emptyMap())) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEachIndexed { i, row ->
            fun set(changed: JsonObject) = onChange(rows.mapIndexed { j, r -> if (j == i) changed else r })
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    field.columns.forEach { c ->
                        if (c.kind == "rating") {
                            Rating(c.label, WorksheetLogic.points(row, c.id)) { set(WorksheetLogic.answer(row, c.id, it)) }
                        } else {
                            DictationField(c.label, WorksheetLogic.text(row, c.id), { set(WorksheetLogic.answer(row, c.id, it)) }, multiline = false)
                        }
                    }
                    if (saved.isNotEmpty()) {
                        val name = WorksheetLogic.rowName(row, field).ifEmpty { "row ${i + 1}" }
                        TextButton(
                            onClick = { onChange(rows.filterIndexed { j, _ -> j != i }) },
                            modifier = Modifier.semantics { contentDescription = "Remove $name" },
                        ) { Text("Remove") }
                    }
                }
            }
        }
        OutlinedButton(onClick = { onChange(rows + JsonObject(emptyMap())) }) {
            Icon(Icons.Filled.Add, null)
            Text(field.add)
        }
    }
}

/** The step you come back to: each named row's later ratings, next to what was expected. */
@Composable
private fun RowsLater(field: WorksheetField, rows: List<JsonObject>, onChange: (List<JsonObject>) -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    if (rows.none { WorksheetLogic.rowName(it, field).isNotEmpty() }) {
        Text("Fill in the step above first.", color = soft)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        rows.forEachIndexed { i, row ->
            val name = WorksheetLogic.rowName(row, field)
            if (name.isEmpty()) return@forEachIndexed
            Column {
                Text(name, style = MaterialTheme.typography.titleSmall)
                field.columns.filter { it.kind == "rating" }.forEach { c ->
                    WorksheetLogic.points(row, c.id)?.let {
                        Text("${c.label}: $it", style = MaterialTheme.typography.bodySmall, color = soft)
                    }
                }
                field.later?.columns.orEmpty().forEach { c ->
                    Rating(c.label, WorksheetLogic.points(row, c.id)) { v ->
                        onChange(rows.mapIndexed { j, r -> if (j == i) WorksheetLogic.answer(r, c.id, v) else r })
                    }
                }
            }
        }
    }
}

@Composable
private fun Rating(label: String, points: Int?, onChange: (Int) -> Unit) {
    Column {
        Text("$label: ${points ?: "–"}", style = MaterialTheme.typography.bodyMedium)
        PointsSlider(label, points?.toString() ?: "Not set", points, Modifier.fillMaxWidth(), onChange)
    }
}

/** 0 to 100 in steps of 5. Until it's answered it rests faded at 50. */
@Composable
private fun PointsSlider(label: String, state: String, points: Int?, modifier: Modifier, onChange: (Int) -> Unit) {
    // `points` can still be the old null when the finger lifts, so remember whether this touch set a value.
    var moved by remember { mutableStateOf(false) }
    Slider(
        value = (points ?: 50).toFloat(),
        onValueChange = { moved = true; onChange(it.roundToInt()) },
        // Letting go at 50 reports no change, but it is still an answer.
        onValueChangeFinished = { if (points == null && !moved) onChange(50); moved = false },
        valueRange = 0f..100f,
        steps = 19,
        modifier = modifier.alpha(if (points == null) 0.45f else 1f).semantics {
            contentDescription = label
            stateDescription = state
        },
    )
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

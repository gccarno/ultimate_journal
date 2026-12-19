package com.ultimatejournal.app.ui.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultimatejournal.app.core.Habits
import com.ultimatejournal.app.ui.theme.HabitColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HabitEditorScreen(dusk: Boolean, onDone: () -> Unit, vm: HabitEditorViewModel = hiltViewModel()) {
    val ui by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(ui.saved) { if (ui.saved) onDone() }
    val f = ui.form
    val bad = f.bad

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (ui.editing) "Edit habit" else "Add a habit") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        if (ui.missing) {
            Text("This habit was deleted.", Modifier.padding(pad).padding(16.dp))
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                f.name, { v -> vm.edit { it.copy(name = v) } }, Modifier.fillMaxWidth(),
                label = { Text("Name") }, placeholder = { Text("Meditate, Read, Walk…") }, singleLine = true,
            )

            Choice(
                "This habit is",
                listOf("good" to "Good (build it)", "bad" to "Bad (break it)"), f.polarity,
            ) { v -> vm.edit { it.copy(polarity = v) } }

            Choice(
                "Track it as",
                listOf("boolean" to if (bad) "Slipped or not" else "Done or not done", "numeric" to "An amount"), f.kind,
                enabled = !ui.editing,
            ) { v -> vm.edit { it.copy(kind = v) } }

            if (f.kind == "numeric") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        f.target, { v -> vm.edit { it.copy(target = v) } }, Modifier.weight(1f),
                        label = { Text(if (bad) "Limit" else "Target") },
                        supportingText = { Text("Leave empty to just track") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                    )
                    OutlinedTextField(
                        f.unit, { v -> vm.edit { it.copy(unit = v) } }, Modifier.weight(1f),
                        label = { Text("Unit") }, placeholder = { Text("pages, minutes…") }, singleLine = true,
                    )
                }
            }

            Choice(
                "How often",
                listOf("daily" to "Every day", "weekly" to "Some days each week"), f.frequency,
            ) { v -> vm.edit { it.copy(frequency = v) } }

            if (f.frequency == "weekly") {
                Text(if (bad) "At most this many slip days a week" else "Times per week", style = MaterialTheme.typography.titleSmall)
                val current = HabitLogic.perWeekValue(f)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HabitLogic.perWeekOptions(bad).forEach { n ->
                        FilterChip(selected = n == current, onClick = { vm.edit { it.copy(perWeek = n) } }, label = { Text("$n") })
                    }
                }
            }

            Text("Color", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Habits.SWATCHES.forEach { sw ->
                    Swatch(HabitColors.of(sw, dusk), sw, selected = f.color == sw) { vm.edit { it.copy(color = sw) } }
                }
                FilterChip(selected = f.color == null, onClick = { vm.edit { it.copy(color = null) } }, label = { Text("Default") })
            }

            ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = vm::save, enabled = !ui.saving && !ui.loading, modifier = Modifier.fillMaxWidth()) {
                Text(if (ui.editing) "Save habit" else "Add habit")
            }
        }
    }
}

@Composable
private fun Choice(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        options.forEach { (value, label) ->
            Row(
                Modifier.fillMaxWidth()
                    .selectable(selected = value == selected, enabled = enabled, role = Role.RadioButton) { onSelect(value) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = value == selected, onClick = null, enabled = enabled)
                Text(label, Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, name: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp)
            .border(if (selected) 3.dp else 0.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
            .padding(4.dp)
            .background(color, CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

package com.ultimatejournal.app.ui.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultimatejournal.app.core.GridCell
import com.ultimatejournal.app.data.HabitCard
import com.ultimatejournal.app.ui.theme.HabitColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitsScreen(
    dusk: Boolean,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    vm: HabitsViewModel = hiltViewModel(),
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<HabitCard?>(null) }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) vm.refreshToday() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    deleting?.let { card ->
        val name = card.row.habit.name
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete $name?") },
            text = { Text("This deletes $name and its history. Archive it instead to keep the history.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(card.row.habit.id); deleting = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep it") } },
        )
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Habits") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add a habit") })
        },
    ) { pad ->
        val cards = ui.cards
        LazyColumn(
            Modifier.padding(pad).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Check these off in your evening check-in. Archiving a habit keeps its history.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (cards != null && cards.isEmpty()) {
                item { Text(if (ui.showArchived) "No habits yet." else "No habits yet. Add your first one.") }
            }
            val (good, bad) = cards.orEmpty().partition { it.row.habit.polarity != "bad" }
            listOf("Good habits" to good, "Bad habits" to bad).filter { it.second.isNotEmpty() }.forEach { (title, group) ->
                item(key = title) { Text(title, style = MaterialTheme.typography.titleMedium) }
                items(group, key = { it.row.habit.id }) { card ->
                    HabitCardView(
                        card, dusk,
                        onEdit = { onEdit(card.row.habit.id) },
                        onArchive = { vm.setArchived(card.row.habit.id, !card.row.habit.archived) },
                        onDelete = { deleting = card },
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show archived habits", Modifier.weight(1f))
                    Switch(checked = ui.showArchived, onCheckedChange = vm::setShowArchived)
                }
            }
        }
    }
}

@Composable
private fun HabitCardView(card: HabitCard, dusk: Boolean, onEdit: () -> Unit, onArchive: () -> Unit, onDelete: () -> Unit) {
    val h = card.row.habit
    val color = HabitColors.of(HabitColors.resolve(h.polarity, h.color), dusk)
    OutlinedCard(Modifier.fillMaxWidth().alpha(if (h.archived) 0.7f else 1f)) {
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(color))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(h.name, style = MaterialTheme.typography.titleMedium)
                    if (h.archived) {
                        Text("  Archived", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(HabitLogic.goalText(h), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    HabitLogic.stats(card.row).forEach { (label, value) ->
                        Column {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                Grid(card, color)
                Row {
                    TextButton(onClick = onEdit, Modifier.semantics { contentDescription = "Edit ${h.name}" }) { Text("Edit") }
                    TextButton(onClick = onArchive) { Text(if (h.archived) "Unarchive" else "Archive") }
                    TextButton(onClick = onDelete, Modifier.semantics { contentDescription = "Delete ${h.name}" }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/** The last 5 weeks, a row per week, oldest first; colored cells are days met (for a bad habit: slip days). */
@Composable
private fun Grid(card: HabitCard, color: Color) {
    val h = card.row.habit
    val bad = h.polarity == "bad"
    val hasGoal = h.kind == "boolean" || h.target != null
    val marked = card.grid.count { if (bad) !it.beforeStart && hasGoal && !it.met else it.met }
    val label = if (bad) "Last 5 weeks of ${h.name}: $marked slip days" else "Last 5 weeks of ${h.name}: $marked days met"
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val outline = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        card.grid.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                week.forEach { c -> Cell(c, bad, hasGoal, color, empty, outline) }
            }
        }
    }
}

@Composable
private fun Cell(c: GridCell, bad: Boolean, hasGoal: Boolean, color: Color, empty: Color, outline: Color) {
    val shape = RoundedCornerShape(3.dp)
    val base = Modifier.size(16.dp)
    val m = when {
        c.beforeStart -> base.border(1.dp, outline, shape)
        bad -> base.background(if (hasGoal && !c.met) color else empty, shape)
        c.met -> base.background(color, shape)
        (c.value ?: 0.0) > 0.0 -> base.background(color.copy(alpha = 0.4f), shape)
        else -> base.background(empty, shape)
    }
    Spacer(m)
}

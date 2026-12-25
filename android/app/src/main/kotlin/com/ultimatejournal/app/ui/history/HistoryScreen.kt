package com.ultimatejournal.app.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ultimatejournal.app.ui.theme.SeriesColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    dusk: Boolean,
    onOpenDay: (String) -> Unit,
    onOpenThought: (String) -> Unit,
    onOpenWorksheet: (String) -> Unit,
    vm: HistoryViewModel = hiltViewModel(),
) {
    val ui by vm.state.collectAsState()
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) vm.refreshToday() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val morning = SeriesColors.morning(dusk)
    val evening = SeriesColors.evening(dusk)
    val thought = MaterialTheme.colorScheme.onBackground

    Scaffold(topBar = { TopAppBar(title = { Text("History") }) }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                    Text(
                        HistoryLogic.title(ui.month),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).semantics { heading() },
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    IconButton(onClick = { vm.shift(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
                }
                FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Legend("Morning", morning)
                    Legend("Evening", evening)
                    Legend("Thought record", thought)
                    Legend("Worksheet", thought, hollow = true)
                }
            }
            item { Calendar(ui, morning, evening, thought, onOpenDay) }
            item {
                Text(
                    "Thought records this month",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() },
                )
                if (ui.days != null && ui.thoughts.isEmpty()) {
                    Text("None this month.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(ui.thoughts, key = { it.id }) { t ->
                ListItem(
                    overlineContent = { Text(t.date) },
                    headlineContent = { Text(t.automaticThought, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onOpenThought(t.id) },
                )
            }
            item {
                Text(
                    "Worksheets this month",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() },
                )
                if (ui.days != null && ui.worksheets.isEmpty()) {
                    Text("None this month.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(ui.worksheets, key = { "worksheet-${it.id}" }) { w ->
                ListItem(
                    overlineContent = { Text(if (w.subject.isEmpty()) w.date else "${w.name}, ${w.date}") },
                    headlineContent = { Text(w.subject.ifEmpty { w.name }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onOpenWorksheet(w.id) },
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun Legend(label: String, color: Color, hollow: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(color, hollow)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Dot(color: Color, hollow: Boolean = false) = Box(
    Modifier.size(7.dp).then(if (hollow) Modifier.border(1.5.dp, color, CircleShape) else Modifier.background(color, CircleShape)),
)

@Composable
private fun Calendar(ui: HistoryUi, morning: Color, evening: Color, thought: Color, onOpenDay: (String) -> Unit) {
    val days = ui.days ?: return
    val cells: List<CalDay?> = List(HistoryLogic.lead(ui.month)) { null } + days
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            HistoryLogic.WEEKDAYS.forEach { d ->
                Text(
                    d, Modifier.weight(1f).clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        cells.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(0.8f)) {
                        if (d != null) DayCell(d, morning, evening, thought) { onOpenDay(d.date) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(d: CalDay, morning: Color, evening: Color, thought: Color, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(6.dp)
    val label = HistoryLogic.label(d)
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.8f)
            .alpha(if (d.future) 0.5f else 1f)
            .background(scheme.surface, shape)
            .border(if (d.isToday) 2.dp else 1.dp, if (d.isToday) scheme.primary else scheme.outlineVariant, shape)
            .clickable(enabled = !d.future, onClick = onClick)
            .clearAndSetSemantics { contentDescription = label }
            .padding(4.dp),
    ) {
        Text(d.day.toString(), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            d.mood?.let {
                Text(it.toString(), fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (d.morning) Dot(morning)
            if (d.evening) Dot(evening)
            if (d.thought) Dot(thought)
            if (d.worksheet) Dot(thought, hollow = true)
        }
    }
}

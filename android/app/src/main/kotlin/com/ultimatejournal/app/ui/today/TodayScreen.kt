package com.ultimatejournal.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import com.ultimatejournal.app.ui.theme.HabitColors
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultimatejournal.app.core.Quote
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.data.HabitRow
import com.ultimatejournal.app.ui.components.DictationField
import com.ultimatejournal.app.ui.components.MoodPicker
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LONG_DATE = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    requestedSlot: Slot?,
    requestedDate: String?,
    onDateHandled: () -> Unit,
    onSlot: (Slot) -> Unit,
    onManageHabits: () -> Unit,
    onOpenThoughtRecord: (entryId: String) -> Unit,
    onOpenWorksheet: (templateId: String, entryId: String) -> Unit,
    vm: TodayViewModel = hiltViewModel(),
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val quote by vm.quote.collectAsStateWithLifecycle()

    LaunchedEffect(requestedSlot) { vm.refreshToday(); requestedSlot?.let(vm::setSlot) }
    LaunchedEffect(requestedDate) { requestedDate?.let { vm.openDate(it); onDateHandled() } }
    LaunchedEffect(ui.slot) { onSlot(ui.slot) }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> 
            when (event) {
                Lifecycle.Event.ON_STOP -> vm.flush()
                Lifecycle.Event.ON_START -> vm.refreshToday()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Ultimate Journal") })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::prevDay) { Text("‹") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (ui.date == ui.today) "Today" else "Past day",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(LocalDate.parse(ui.date).format(LONG_DATE), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = vm::nextDay, enabled = ui.canGoForward) { Text("›") }
            }
            TabRow(selectedTabIndex = ui.slot.ordinal) {
                Tab(selected = ui.slot == Slot.MORNING, onClick = { vm.setSlot(Slot.MORNING) }, text = { Text("Morning") })
                Tab(selected = ui.slot == Slot.EVENING, onClick = { vm.setSlot(Slot.EVENING) }, text = { Text("Evening") })
            }
            Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                quote?.let { DayQuote(it) }
                MoodPicker(ui.mood, vm::onMood)
                val evening = ui.slot == Slot.EVENING
                if (!evening) {
                    DictationField("Intention", ui.fields["intention"].orEmpty(), { vm.onField("intention", it) }, multiline = false)
                } else {
                    Habits(ui.day?.habits, editable = true, dusk = true, vm = vm, onManage = onManageHabits)
                    DictationField("What went well", ui.fields["went_well"].orEmpty(), { vm.onField("went_well", it) }, multiline = true)
                }
                ui.promptText?.let { prompt ->
                    Text(prompt, style = MaterialTheme.typography.titleMedium)
                    DictationField("Your answer", ui.fields["answer"].orEmpty(), { vm.onField("answer", it) }, multiline = true)
                    vm.worksheetFor(ui.promptId)?.let { w ->
                        Text("Want to go further?", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { onOpenWorksheet(w.id, "${ui.date}_${ui.slot.key}") }) { Text("Open ${w.name}") }
                    }
                }
                if (!evening) Habits(ui.day?.habits, editable = false, dusk = false, vm = vm, onManage = onManageHabits)
                if (evening) {
                    Text("Had a hard moment today?", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { onOpenThoughtRecord("${ui.date}_evening") }) { Text("Open a thought record") }
                }
            }
        }
    }
}

@Composable
private fun DayQuote(quote: Quote) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(quote.text, style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic)
            if (quote.credit.isNotEmpty()) {
                Text(quote.credit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Habits(rows: List<HabitRow>?, editable: Boolean, dusk: Boolean, vm: TodayViewModel, onManage: () -> Unit) {
    if (rows == null) return // still loading
    if (rows.isEmpty()) {
        OutlinedButton(onClick = onManage) { Text("Add your first habit") }
        return
    }
    val (good, bad) = TodayLogic.groups(rows)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("Good habits" to good, "Bad habits" to bad).filter { it.second.isNotEmpty() }.forEach { (title, group) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                group.forEach { row -> HabitLine(row, editable, dusk, vm) }
            }
        }
        TextButton(onClick = onManage) { Text("Manage habits") }
    }
}

@Composable
private fun HabitLine(row: HabitRow, editable: Boolean, dusk: Boolean, vm: TodayViewModel) {
    val h = row.habit
    val color = HabitColors.of(HabitColors.resolve(h.polarity, h.color), dusk)
    val bad = h.polarity == "bad"
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(color))
        Spacer(Modifier.width(8.dp))
        if (editable && h.kind != "numeric") {
            // Ticked = the stored value (for a bad habit: a slip), never "goal met".
            Checkbox(
                checked = (row.value ?: 0.0) >= 1.0,
                onCheckedChange = { vm.toggle(h.id) },
                colors = CheckboxDefaults.colors(checkedColor = color),
                modifier = Modifier.semantics { contentDescription = if (bad) "${h.name}: slipped" else h.name },
            )
        }
        Column(Modifier.weight(1f)) {
            Text(h.name)
            Text(
                TodayLogic.habitLabel(row),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (editable && bad && h.kind != "numeric") {
            Text("Slipped", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (editable && h.kind == "numeric") {
            OutlinedButton(onClick = { vm.step(h.id, -1.0) }) { Text("−") }
            Text(TodayLogic.number(row.value ?: 0.0), Modifier.padding(horizontal = 12.dp))
            Button(onClick = { vm.step(h.id, 1.0) }) { Text("+") }
        }
    }
}

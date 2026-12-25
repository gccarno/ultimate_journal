package com.ultimatejournal.app.ui.worksheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorksheetsScreen(
    onBack: () -> Unit,
    onNewThought: () -> Unit,
    onNew: (templateId: String) -> Unit,
    onOpen: (id: String) -> Unit,
    vm: WorksheetsViewModel = hiltViewModel(),
) {
    val recent by vm.recent.collectAsState()
    val (unfinished, done) = recent.orEmpty().partition { it.left > 0 }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Worksheets") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            if (unfinished.isNotEmpty()) {
                item { Heading("To finish") }
                items(unfinished, key = { it.id }) { SavedItem(it, onOpen) }
            }
            item { Heading("Start one") }
            item {
                ListItem(
                    headlineContent = { Text("Thought record") },
                    supportingContent = { Text("For one upsetting moment you want to look at from a few angles.") },
                    modifier = Modifier.clickable(onClick = onNewThought),
                )
            }
            items(vm.templates, key = { "new-${it.id}" }) { t ->
                ListItem(
                    headlineContent = { Text(t.name) },
                    supportingContent = { Text(t.whenToUse) },
                    modifier = Modifier.clickable { onNew(t.id) },
                )
            }
            item { Heading("Last 90 days") }
            if (recent != null && done.isEmpty()) {
                item {
                    Text(
                        if (unfinished.isEmpty()) "Nothing yet. Worksheets you save show up here and in History." else "Nothing finished yet.",
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(done, key = { it.id }) { SavedItem(it, onOpen) }
        }
    }
}

@Composable
private fun SavedItem(w: WorksheetRow, onOpen: (String) -> Unit) = ListItem(
    overlineContent = { Text(w.detail) },
    headlineContent = { Text(w.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    modifier = Modifier.clickable { onOpen(w.id) },
)

@Composable
private fun Heading(text: String) = Text(
    text,
    Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
)

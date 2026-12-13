package com.ultimatejournal.app.ui.thought

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThoughtListScreen(onBack: () -> Unit, onNew: () -> Unit, onOpen: (String) -> Unit, vm: ThoughtListViewModel = hiltViewModel()) {
    val records by vm.records.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Thought records") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onNew, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New thought record") })
        },
    ) { pad ->
        if (records.isEmpty()) {
            Text("No thought records in the last 30 days.", Modifier.padding(pad).padding(16.dp))
        } else {
            LazyColumn(Modifier.padding(pad)) {
                items(records, key = { it.id }) { r ->
                    val traps = runCatching { Json.decodeFromString(ListSerializer(String.serializer()), r.distortions).size }.getOrDefault(0)
                    ListItem(
                        overlineContent = { Text(r.date) },
                        headlineContent = { Text(r.automaticThought, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(if (traps == 1) "1 thinking trap" else "$traps thinking traps") },
                        modifier = Modifier.clickable { onOpen(r.id) },
                    )
                }
            }
        }
    }
}

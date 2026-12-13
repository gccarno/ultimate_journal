package com.ultimatejournal.app.ui.navigation

import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.ui.theme.JournalTheme
import com.ultimatejournal.app.ui.thought.ThoughtEditorScreen
import com.ultimatejournal.app.ui.thought.ThoughtListScreen
import com.ultimatejournal.app.ui.today.TodayScreen

object Routes {
    const val TODAY = "today"
    const val THOUGHTS = "thoughts"
    const val THOUGHT = "thought?id={id}&entryId={entryId}"
    const val SETTINGS = "settings"

    fun thought(id: String? = null, entryId: String? = null) =
        "thought?id=${id.orEmpty()}&entryId=${entryId.orEmpty()}"
}

@Composable
fun JournalNavGraph(requestedSlot: Slot?) {
    val nav = rememberNavController()
    var themeSlot by rememberSaveable { mutableStateOf(Slot.MORNING) }
    JournalTheme(themeSlot) {
        Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
            NavHost(nav, startDestination = Routes.TODAY) {
                composable(Routes.TODAY) {
                    TodayScreen(
                        requestedSlot = requestedSlot,
                        onSlot = { themeSlot = it },
                        onThoughts = { nav.navigate(Routes.THOUGHTS) },
                        onSettings = { nav.navigate(Routes.SETTINGS) },
                        onOpenThoughtRecord = { nav.navigate(Routes.thought(entryId = it)) },
                    )
                }
                composable(Routes.THOUGHTS) {
                    ThoughtListScreen(
                        onBack = { nav.popBackStack() },
                        onNew = { nav.navigate(Routes.thought()) },
                        onOpen = { nav.navigate(Routes.thought(id = it)) },
                    )
                }
                composable(
                    Routes.THOUGHT,
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType; defaultValue = "" },
                        navArgument("entryId") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { ThoughtEditorScreen(onDone = { nav.popBackStack() }) }
                // Placeholder: Task 9 replaces this.
                composable(Routes.SETTINGS) { Text("Settings") }
            }
        }
    }
}

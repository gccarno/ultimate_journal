package com.ultimatejournal.app.ui.navigation

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.ui.habits.HabitEditorScreen
import com.ultimatejournal.app.ui.habits.HabitsScreen
import com.ultimatejournal.app.ui.history.HistoryScreen
import com.ultimatejournal.app.ui.more.MoreItem
import com.ultimatejournal.app.ui.more.MoreScreen
import com.ultimatejournal.app.ui.prompts.PromptsScreen
import com.ultimatejournal.app.ui.quotes.QuotesScreen
import com.ultimatejournal.app.ui.settings.SettingsScreen
import com.ultimatejournal.app.ui.theme.JournalTheme
import com.ultimatejournal.app.ui.thought.ThoughtEditorScreen
import com.ultimatejournal.app.ui.thought.ThoughtListScreen
import com.ultimatejournal.app.ui.today.TodayScreen
import com.ultimatejournal.app.ui.worksheets.WorksheetEditorScreen
import com.ultimatejournal.app.ui.worksheets.WorksheetsScreen

object Routes {
    const val TODAY = "today"
    const val HABITS = "habits"
    const val HABIT = "habit?id={id}"
    const val HISTORY = "history"
    const val MORE = "more"
    const val PROMPTS = "prompts"
    const val QUOTES = "quotes"
    const val THOUGHTS = "thoughts"
    const val THOUGHT = "thought?id={id}&entryId={entryId}"
    const val WORKSHEETS = "worksheets"
    const val WORKSHEET = "worksheet?id={id}&templateId={templateId}&entryId={entryId}"
    const val SETTINGS = "settings"

    fun thought(id: String? = null, entryId: String? = null) =
        "thought?id=${id.orEmpty()}&entryId=${entryId.orEmpty()}"

    fun worksheet(id: String? = null, templateId: String? = null, entryId: String? = null) =
        "worksheet?id=${id.orEmpty()}&templateId=${templateId.orEmpty()}&entryId=${entryId.orEmpty()}"

    fun habit(id: String? = null) = "habit?id=${id.orEmpty()}"
}

/** The bottom bar's top-level destinations. */
private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.TODAY, "Today", Icons.Filled.WbSunny),
    Tab(Routes.HABITS, "Habits", Icons.Filled.CheckCircle),
    Tab(Routes.HISTORY, "History", Icons.Filled.CalendarMonth),
    Tab(Routes.MORE, "More", Icons.Filled.Menu),
)

private fun NavHostController.switchTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun JournalNavGraph(requestedSlot: Slot?) {
    val nav = rememberNavController()
    var themeSlot by rememberSaveable { mutableStateOf(Slot.MORNING) }
    val dusk = themeSlot == Slot.EVENING
    // A day picked in History, for Today to open.
    var openDate by rememberSaveable { mutableStateOf<String?>(null) }
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination
    // A reminder opens the check-in, whichever tab was showing.
    LaunchedEffect(requestedSlot) { if (requestedSlot != null) nav.switchTab(Routes.TODAY) }

    JournalTheme(themeSlot) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (TABS.any { t -> current?.hierarchy?.any { it.route == t.route } == true }) {
                    NavigationBar {
                        TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = current?.hierarchy?.any { it.route == tab.route } == true,
                                onClick = { nav.switchTab(tab.route) },
                                icon = { Icon(tab.icon, null) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
        ) { pad ->
            NavHost(nav, startDestination = Routes.TODAY, modifier = Modifier.padding(pad).consumeWindowInsets(pad)) {
                composable(Routes.TODAY) {
                    TodayScreen(
                        requestedSlot = requestedSlot,
                        requestedDate = openDate,
                        onDateHandled = { openDate = null },
                        onSlot = { themeSlot = it },
                        onManageHabits = { nav.switchTab(Routes.HABITS) },
                        onOpenThoughtRecord = { nav.navigate(Routes.thought(entryId = it)) },
                        onOpenWorksheet = { template, entry -> nav.navigate(Routes.worksheet(templateId = template, entryId = entry)) },
                    )
                }
                composable(Routes.HABITS) {
                    HabitsScreen(
                        dusk = dusk,
                        onAdd = { nav.navigate(Routes.habit()) },
                        onEdit = { nav.navigate(Routes.habit(it)) },
                    )
                }
                composable(
                    Routes.HABIT,
                    arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" }),
                ) { HabitEditorScreen(dusk = dusk, onDone = { nav.popBackStack() }) }
                composable(Routes.HISTORY) {
                    HistoryScreen(
                        dusk = dusk,
                        onOpenDay = { openDate = it; nav.switchTab(Routes.TODAY) },
                        onOpenThought = { nav.navigate(Routes.thought(id = it)) },
                        onOpenWorksheet = { nav.navigate(Routes.worksheet(id = it)) },
                    )
                }
                composable(Routes.MORE) {
                    MoreScreen(
                        listOf(
                            MoreItem("Prompts", Icons.Filled.Lightbulb) { nav.navigate(Routes.PROMPTS) },
                            MoreItem("Quotes", Icons.Filled.FormatQuote) { nav.navigate(Routes.QUOTES) },
                            MoreItem("Worksheets", Icons.AutoMirrored.Filled.Assignment) { nav.navigate(Routes.WORKSHEETS) },
                            MoreItem("Thought records", Icons.Filled.Psychology) { nav.navigate(Routes.THOUGHTS) },
                            MoreItem("Settings", Icons.Filled.Settings) { nav.navigate(Routes.SETTINGS) },
                        ),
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
                composable(Routes.WORKSHEETS) {
                    WorksheetsScreen(
                        onBack = { nav.popBackStack() },
                        onNewThought = { nav.navigate(Routes.thought()) },
                        onNew = { nav.navigate(Routes.worksheet(templateId = it)) },
                        onOpen = { nav.navigate(Routes.worksheet(id = it)) },
                    )
                }
                composable(
                    Routes.WORKSHEET,
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType; defaultValue = "" },
                        navArgument("templateId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("entryId") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { WorksheetEditorScreen(onDone = { nav.popBackStack() }) }
                composable(Routes.PROMPTS) { PromptsScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.QUOTES) { QuotesScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }) }
            }
        }
    }
}

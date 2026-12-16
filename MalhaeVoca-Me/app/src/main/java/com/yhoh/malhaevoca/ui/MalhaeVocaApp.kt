package com.yhoh.malhaevoca.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

private data class Tab(val route: String, val label: String, val icon: String)

private val tabs = listOf(
    Tab("today", "오늘", "📖"),
    Tab("words", "단어장", "🗂"),
    Tab("history", "기록", "📅"),
)

/** 아래 탭 3개(오늘 / 단어장 / 기록)와 코스·설정 화면 */
@Composable
fun MalhaeVocaApp(vm: StudyViewModel = viewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showTabs = tabs.any { it.route == route }

    Scaffold(
        bottomBar = {
            if (showTabs) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Text(tab.icon) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "today", modifier = Modifier.padding(padding)) {
            composable("today") {
                TodayScreen(
                    vm = vm,
                    onStartCourse = { reviewOnly ->
                        vm.startCourse(reviewOnly)
                        nav.navigate("course")
                    },
                    onResume = {
                        vm.resumeCourse()
                        nav.navigate("course")
                    },
                    onOpenSettings = { nav.navigate("settings") },
                )
            }
            composable("words") { WordBookScreen(vm) }
            composable("history") { HistoryScreen(vm) }
            composable("course") {
                CourseScreen(vm, onExit = {
                    vm.closeCourse()
                    nav.popBackStack()
                })
            }
            composable("settings") { SettingsScreen(vm, onBack = { nav.popBackStack() }) }
        }
    }
}

package com.yhoh.goodnight.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yhoh.goodnight.recording.RecordingService
import com.yhoh.goodnight.recording.RecordingState

/** 화면 이동: 홈 → 수면 중 → 결과 */
@Composable
fun GoodNightApp(vm: SleepViewModel = viewModel()) {
    val nav = rememberNavController()
    val status by RecordingState.status.collectAsStateWithLifecycle()

    // 녹음 중이면 항상 "수면 중" 화면을, 녹음이 막 끝나면 결과 화면을 보여준다
    LaunchedEffect(status.recording, status.lastFinishedSessionId) {
        val current = nav.currentDestination?.route
        if (status.recording && current != "sleeping") {
            nav.navigate("sleeping") { launchSingleTop = true }
        } else if (!status.recording && current == "sleeping") {
            val finished = status.lastFinishedSessionId
            nav.popBackStack("home", inclusive = false)
            if (finished != null) nav.navigate("session/$finished")
        }
    }

    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                vm = vm,
                onStart = { RecordingService.start(nav.context) },
                onOpenSession = { nav.navigate("session/$it") },
            )
        }
        composable("sleeping") {
            SleepingScreen(status = status, onStop = { RecordingService.stop(nav.context) })
        }
        composable(
            "session/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { entry ->
            val id = entry.arguments?.getLong("id") ?: return@composable
            SessionScreen(
                vm = vm,
                sessionId = id,
                onBack = { nav.popBackStack() },
                onDeleted = { nav.popBackStack() },
            )
        }
    }
}

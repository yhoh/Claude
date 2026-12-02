package com.yhoh.workout

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yhoh.workout.data.ExerciseCatalog
import com.yhoh.workout.ui.ExerciseDetailScreen
import com.yhoh.workout.ui.ExerciseListScreen
import com.yhoh.workout.ui.HomeScreen
import com.yhoh.workout.ui.WorkoutViewModel
import com.yhoh.workout.ui.theme.WorkoutTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WorkoutTheme {
                WorkoutApp()
            }
        }
    }
}

// 화면 이동: 홈 → 운동 목록 → 운동 상세
@Composable
fun WorkoutApp(viewModel: WorkoutViewModel = viewModel()) {
    val navController = rememberNavController()
    val summaries by viewModel.todaySummaries.collectAsStateWithLifecycle()

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                today = viewModel.today,
                summaries = summaries,
                onAddWorkout = { navController.navigate("exercises") },
                onOpenExercise = { id -> navController.navigate("exercise/$id") },
            )
        }
        composable("exercises") {
            ExerciseListScreen(
                onBack = { navController.popBackStack() },
                onOpenExercise = { id -> navController.navigate("exercise/$id") },
            )
        }
        composable("exercise/{id}") { entry ->
            val exercise = entry.arguments?.getString("id")?.let { ExerciseCatalog.find(it) }
            if (exercise == null) {
                // 없는 운동이면 이전 화면으로 돌아간다.
                LaunchedEffect(Unit) { navController.popBackStack() }
                return@composable
            }
            ExerciseDetailScreen(
                exercise = exercise,
                todaySummary = summaries.firstOrNull { it.exercise.id == exercise.id },
                onBack = { navController.popBackStack() },
                onAddSet = { amount -> viewModel.addSet(exercise.id, amount) },
                onDeleteSet = { id -> viewModel.deleteSet(id) },
            )
        }
    }
}

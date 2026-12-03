package com.yhoh.workout

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yhoh.workout.data.ExerciseCatalog
import com.yhoh.workout.data.dayLabel
import com.yhoh.workout.reminder.ReminderNotifier
import com.yhoh.workout.ui.ExerciseDetailScreen
import com.yhoh.workout.ui.ExerciseListScreen
import com.yhoh.workout.ui.HomeScreen
import com.yhoh.workout.ui.RoutineScreen
import com.yhoh.workout.ui.WorkoutViewModel
import com.yhoh.workout.ui.theme.WorkoutTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ReminderNotifier.ensureChannel(this)
        setContent {
            WorkoutTheme {
                WorkoutApp()
            }
        }
    }
}

// 화면 이동: 홈 → 운동 목록 → 운동 상세 / 홈 → 주간 루틴 → 운동 추가
@Composable
fun WorkoutApp(viewModel: WorkoutViewModel = viewModel()) {
    val navController = rememberNavController()
    val summaries by viewModel.todaySummaries.collectAsStateWithLifecycle()
    val todayRoutine by viewModel.todayRoutine.collectAsStateWithLifecycle()
    val routineByDay by viewModel.routineByDay.collectAsStateWithLifecycle()
    val reminder by viewModel.reminder.collectAsStateWithLifecycle()
    // 루틴 화면에서 고른 요일 (처음에는 오늘)
    var routineDay by rememberSaveable { mutableIntStateOf(viewModel.today.dayOfWeek.value) }

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                today = viewModel.today,
                summaries = summaries,
                todayRoutine = todayRoutine,
                onOpenRoutine = { navController.navigate("routine") },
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
                routineTarget = todayRoutine.firstOrNull { it.exercise.id == exercise.id }?.item,
                onBack = { navController.popBackStack() },
                onAddSet = { amount -> viewModel.addSet(exercise.id, amount) },
                onDeleteSet = { id -> viewModel.deleteSet(id) },
            )
        }
        composable("routine") {
            RoutineScreen(
                selectedDay = routineDay,
                onSelectDay = { routineDay = it },
                routineByDay = routineByDay,
                reminder = reminder,
                onReminderChange = viewModel::setReminder,
                onBack = { navController.popBackStack() },
                onAddExercise = { day -> navController.navigate("routine/pick/$day") },
                onUpdateItem = viewModel::updateRoutineItem,
                onDeleteItem = viewModel::deleteRoutineItem,
            )
        }
        composable("routine/pick/{day}") { entry ->
            val day = entry.arguments?.getString("day")?.toIntOrNull()?.takeIf { it in 1..7 }
            if (day == null) {
                LaunchedEffect(Unit) { navController.popBackStack() }
                return@composable
            }
            ExerciseListScreen(
                title = "${dayLabel(day)}요일에 추가할 운동",
                onBack = { navController.popBackStack() },
                onOpenExercise = { id ->
                    viewModel.addRoutineItem(day, id)
                    navController.popBackStack()
                },
            )
        }
    }
}

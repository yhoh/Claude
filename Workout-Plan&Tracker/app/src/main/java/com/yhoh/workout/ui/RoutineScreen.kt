package com.yhoh.workout.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.yhoh.workout.data.ExerciseCatalog
import com.yhoh.workout.data.MeasureType
import com.yhoh.workout.data.ReminderConfig
import com.yhoh.workout.data.RoutineItem
import com.yhoh.workout.data.dayLabel
import com.yhoh.workout.data.formatAmount
import com.yhoh.workout.data.formatTime

// 주간 루틴 짜기: 알림 설정, 요일 선택, 그 요일의 운동 목록
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutineScreen(
    selectedDay: Int,
    onSelectDay: (Int) -> Unit,
    routineByDay: Map<Int, List<RoutineItem>>,
    reminder: ReminderConfig,
    onReminderChange: (ReminderConfig) -> Unit,
    onBack: () -> Unit,
    onAddExercise: (Int) -> Unit,
    onAddAllExercises: (Int) -> Unit,
    onApplyToWeek: (Int) -> Unit,
    onUpdateItem: (RoutineItem) -> Unit,
    onDeleteItem: (Long) -> Unit,
) {
    val items = routineByDay[selectedDay].orEmpty()
    var confirmApply by remember { mutableStateOf(false) }
    if (confirmApply) {
        val othersHaveRoutine = (1..7).any { it != selectedDay && !routineByDay[it].isNullOrEmpty() }
        AlertDialog(
            onDismissRequest = { confirmApply = false },
            title = { Text("매일 똑같이 적용할까요?") },
            text = {
                Text(
                    "${dayLabel(selectedDay)}요일 루틴(${items.size}개)을 나머지 모든 요일에 똑같이 넣어요." +
                        if (othersHaveRoutine) "\n다른 요일에 있던 루틴은 지워져요." else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmApply = false
                    onApplyToWeek(selectedDay)
                }) { Text("적용") }
            },
            dismissButton = { TextButton(onClick = { confirmApply = false }) { Text("취소") } },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("주간 루틴") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ReminderCard(reminder, onReminderChange) }
            item {
                // 요일 고르기. 루틴이 있는 요일은 이름 옆에 운동 개수를 보여 준다.
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    (1..7).forEach { day ->
                        val count = routineByDay[day]?.size ?: 0
                        FilterChip(
                            selected = day == selectedDay,
                            onClick = { onSelectDay(day) },
                            label = { Text(if (count > 0) "${dayLabel(day)}$count" else dayLabel(day)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            item {
                Text("${dayLabel(selectedDay)}요일 운동", style = MaterialTheme.typography.titleMedium)
            }
            if (items.isEmpty()) {
                item {
                    Text(
                        "이 요일에는 운동이 없어요. 쉬는 날로 두거나 아래에서 추가하세요.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(items, key = { it.id }) { item ->
                RoutineItemCard(item, onUpdateItem, onDeleteItem)
            }
            item {
                OutlinedButton(onClick = { onAddExercise(selectedDay) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("${dayLabel(selectedDay)}요일에 운동 추가")
                }
                OutlinedButton(onClick = { onAddAllExercises(selectedDay) }, modifier = Modifier.fillMaxWidth()) {
                    Text("모든 운동 한번에 추가 (3세트 기본)")
                }
                OutlinedButton(
                    onClick = { confirmApply = true },
                    enabled = items.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("이 루틴을 매일 똑같이 적용")
                }
            }
        }
    }
}

@Composable
private fun ReminderCard(reminder: ReminderConfig, onChange: (ReminderConfig) -> Unit) {
    val context = LocalContext.current
    // 안드로이드 13 이상에서는 알림을 켤 때 권한을 물어본다.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> onChange(reminder.copy(enabled = granted)) }

    fun enable() {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onChange(reminder.copy(enabled = true))
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("운동 알림", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "루틴이 있는 날, 남은 운동이 있으면 알려 드려요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = reminder.enabled,
                    onCheckedChange = { on -> if (on) enable() else onChange(reminder.copy(enabled = false)) },
                )
            }
            TextButton(
                onClick = {
                    TimePickerDialog(
                        context,
                        { _, hour, minute -> onChange(reminder.copy(hour = hour, minute = minute)) },
                        reminder.hour,
                        reminder.minute,
                        false,
                    ).show()
                },
            ) {
                Text("알림 시각: ${formatTime(reminder.hour, reminder.minute)}")
            }
        }
    }
}

@Composable
private fun RoutineItemCard(
    item: RoutineItem,
    onUpdate: (RoutineItem) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val exercise = ExerciseCatalog.find(item.exerciseId) ?: return
    val amountStep = if (exercise.measure == MeasureType.REPS) 1 else 5
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExerciseFigure(exercise, Modifier.size(48.dp), animate = false)
                Spacer(Modifier.width(12.dp))
                Text(exercise.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { onDelete(item.id) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "${exercise.name} 빼기")
                }
            }
            Stepper(
                label = "세트",
                value = "${item.targetSets}세트",
                onMinus = { onUpdate(item.copy(targetSets = item.targetSets - 1)) },
                onPlus = { onUpdate(item.copy(targetSets = item.targetSets + 1)) },
            )
            Stepper(
                label = if (exercise.measure == MeasureType.REPS) "세트당 횟수" else "세트당 시간",
                value = formatAmount(exercise.measure, item.targetAmount),
                onMinus = { onUpdate(item.copy(targetAmount = item.targetAmount - amountStep)) },
                onPlus = { onUpdate(item.copy(targetAmount = item.targetAmount + amountStep)) },
            )
        }
    }
}

// 이름, - 값 + 한 줄
@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = onMinus) { Text("−") }
        Text(value, modifier = Modifier.width(88.dp).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall)
        FilledTonalButton(onClick = onPlus) { Text("+") }
    }
}

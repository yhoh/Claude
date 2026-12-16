package com.yhoh.malhaevoca.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yhoh.malhaevoca.learn.SpeakMode
import com.yhoh.malhaevoca.learn.SpeakSentenceQuestion
import com.yhoh.malhaevoca.learn.SpeechGrader
import com.yhoh.malhaevoca.speech.Listener
import com.yhoh.malhaevoca.ui.theme.Correct
import com.yhoh.malhaevoca.ui.theme.Wrong

/**
 * 문장 말하기 문제: 따라 말하기, 영어로 말하기, 대화 B 역할.
 * 말하는 동안 들린 말을 바로 보여 주고, 끝나면 정답 문장 단어별로 맞은 것은 초록, 빠진 것은 빨강으로 표시한다.
 */
@Composable
fun SpeakSentenceView(vm: StudyViewModel, q: SpeakSentenceQuestion, onNext: () -> Unit) {
    val context = LocalContext.current
    val listenState by vm.listener.state.collectAsStateWithLifecycle()

    var tries by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<SpeechGrader.SentenceResult?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var graded by remember { mutableStateOf<Boolean?>(null) }
    var awaiting by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var showHint by remember { mutableStateOf(false) }

    // 문제가 나오면 들려줄 것: 따라 말하기는 그 문장, 대화 역할은 A가 방금 한 말
    LaunchedEffect(Unit) {
        when (q.mode) {
            SpeakMode.REPEAT -> vm.speak(q.sentence.en)
            SpeakMode.ROLEPLAY -> q.context.lastOrNull()?.let { vm.speak(it.en) }
            SpeakMode.TRANSLATE -> {}
        }
    }
    DisposableEffect(Unit) { onDispose { vm.listener.reset() } }

    fun handle(r: SpeechGrader.SentenceResult) {
        if (r.empty) {
            message = "잘 들리지 않았어요. 다시 말해 주세요."
            return
        }
        result = r
        when {
            r.correct -> {
                graded = true
                message = null
                vm.answer(true)
            }
            else -> {
                tries++
                if (tries < q.maxTries) {
                    message = "빨간 단어가 들리지 않았어요 (일치 ${r.score}%). 한 번 더 말해 보세요."
                } else {
                    graded = false
                    message = null
                    vm.answer(false)
                    vm.speak(q.sentence.en)
                }
            }
        }
    }

    LaunchedEffect(listenState) {
        val s = listenState
        if (!awaiting) return@LaunchedEffect
        when (s) {
            is Listener.State.Done -> {
                awaiting = false
                handle(SpeechGrader.gradeSentence(q.sentence.en, s.candidates))
                vm.listener.reset()
            }
            is Listener.State.Failed -> {
                awaiting = false
                message = s.message
            }
            else -> {}
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            awaiting = true
            vm.startListening()
        } else {
            message = "마이크 권한이 없어서 말하기를 쓸 수 없어요. 직접 입력으로 풀어 주세요."
            typing = true
        }
    }

    fun startSpeaking() {
        message = null
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) {
            awaiting = true
            vm.startListening()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(q.mode.instruction, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))

        // 대화 역할: 앞의 대화 (최근 두 줄)
        if (q.mode == SpeakMode.ROLEPLAY) {
            q.context.takeLast(2).forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Text("${line.speaker}: ", fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f)) {
                        Text(line.en, style = MaterialTheme.typography.bodyLarge)
                        Text(line.ko, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    }
                    TextButton(onClick = { vm.speak(line.en) }) { Text("🔊") }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("B (나):", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }

        // 말할 문장
        val revealEnglish = q.mode == SpeakMode.REPEAT || showHint || graded != null
        val r = result
        if (revealEnglish) {
            if (r != null && !awaiting) {
                // 정답 문장: 들린 단어 초록, 빠진 단어 빨강
                val words = SpeechGrader.normalize(q.sentence.en)
                Text(
                    buildAnnotatedString {
                        words.forEachIndexed { i, w ->
                            withStyle(SpanStyle(color = if (r.matched.getOrElse(i) { false }) Correct else Wrong)) { append(w) }
                            append(" ")
                        }
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Text(q.sentence.en, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(
            q.sentence.ko,
            style = if (revealEnglish) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.headlineSmall,
            color = if (revealEnglish) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
        )
        Row {
            if (q.mode == SpeakMode.REPEAT) SpeakButton(vm, q.sentence.en, "다시 듣기")
            if (!revealEnglish) TextButton(onClick = { showHint = true }) { Text("💡 영어 문장 보기") }
        }
        Spacer(Modifier.height(16.dp))

        // 말하는 동안 들린 말 / 마지막으로 들린 말
        val live = if (awaiting) (listenState as? Listener.State.Listening)?.partial.orEmpty() else ""
        if (awaiting && listenState is Listener.State.Listening) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("🎤 들리는 말", style = MaterialTheme.typography.labelMedium)
                    Text(live.ifBlank { "말해 보세요…" }, style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.height(12.dp))
        } else if (r != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("들린 말 · 일치 ${r.score}%", style = MaterialTheme.typography.labelMedium)
                    Text(r.heard, style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        message?.let {
            Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
        }

        when (graded) {
            true, false -> {
                Text(
                    if (graded == true) "잘 말했어요! 👏" else "아쉬워요. 정답 문장을 듣고 따라 해 보세요. 이 문제는 끝에 한 번 더 나와요.",
                    color = if (graded == true) Correct else Wrong,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                SpeakButton(vm, q.sentence.en, "정답 문장 듣기")
                Spacer(Modifier.height(16.dp))
                Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("다음") }
            }
            null -> if (typing) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("영어 문장") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (typed.isNotBlank()) handle(SpeechGrader.gradeSentence(q.sentence.en, listOf(typed)))
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { handle(SpeechGrader.gradeSentence(q.sentence.en, listOf(typed))) },
                    enabled = typed.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("확인") }
                TextButton(onClick = { typing = false }) { Text("🎤 말하기로 돌아가기") }
            } else {
                if (awaiting && listenState is Listener.State.Listening) {
                    val level = (listenState as? Listener.State.Listening)?.level ?: 0f
                    LinearProgressIndicator(progress = { level }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { vm.listener.stop() },
                        colors = ButtonDefaults.buttonColors(containerColor = Wrong),
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                    ) { Text("■ 다 말했어요") }
                } else {
                    Button(onClick = { startSpeaking() }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                        Text(if (result != null) "🎤 다시 말하기" else "🎤 말하기")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        vm.listener.reset()
                        awaiting = false
                        typing = true
                    }) { Text("⌨ 직접 입력") }
                    Spacer(Modifier.width(12.dp))
                    if (tries > 0) Text("남은 기회 ${q.maxTries - tries}번", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

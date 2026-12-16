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
import com.yhoh.malhaevoca.learn.SpeakClozeQuestion
import com.yhoh.malhaevoca.learn.SpeechGrader
import com.yhoh.malhaevoca.speech.Listener
import com.yhoh.malhaevoca.ui.theme.Correct
import com.yhoh.malhaevoca.ui.theme.Wrong

/**
 * 단어 빈칸 말하기 문제.
 * 빈칸 문장과 뜻을 보고 문장 전체를 말하면 음성 인식으로 빈칸 단어를 채점한다.
 * 첫 번째가 틀리면 한 번 더 말할 수 있고, 마이크를 못 쓰면 직접 입력한다.
 */
@Composable
fun SpeakClozeView(vm: StudyViewModel, q: SpeakClozeQuestion, onNext: () -> Unit) {
    val context = LocalContext.current
    val listenState by vm.listener.state.collectAsStateWithLifecycle()

    var tries by remember { mutableIntStateOf(0) }
    var lastResult by remember { mutableStateOf<SpeechGrader.ClozeResult?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var graded by remember { mutableStateOf<Boolean?>(null) } // null = 아직, true/false = 채점 끝
    var awaiting by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }

    // 다른 문제로 넘어가면 듣던 것을 멈춘다
    DisposableEffect(Unit) { onDispose { vm.listener.reset() } }

    fun handle(result: SpeechGrader.ClozeResult) {
        lastResult = result
        when {
            result.tooShort -> message = if (result.heard.isBlank()) {
                "잘 들리지 않았어요. 문장 전체를 또박또박 말해 주세요."
            } else {
                "문장 전체를 말해 주세요. (들린 말: \"${result.heard}\")"
            }
            result.correct -> {
                graded = true
                message = null
                vm.answer(true)
                vm.speak(q.sentence.en)
            }
            else -> {
                tries++
                val heardWord = result.blankHeard.ifBlank { "다른 말" }
                if (tries < q.maxTries) {
                    message = "빈칸이 \"$heardWord\"(으)로 들렸어요. 한 번 더 말해 보세요."
                } else {
                    graded = false
                    message = "빈칸이 \"$heardWord\"(으)로 들렸어요."
                    vm.answer(false)
                    vm.speak(q.sentence.en)
                }
            }
        }
    }

    // 음성 인식 결과가 오면 채점한다
    LaunchedEffect(listenState) {
        val s = listenState
        if (!awaiting) return@LaunchedEffect
        when (s) {
            is Listener.State.Done -> {
                awaiting = false
                handle(SpeechGrader.gradeCloze(q.sentence.en, q.answer, s.candidates))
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
        Text("빈칸을 채워 문장 전체를 소리 내어 말하세요", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        Text(
            if (graded != null) q.sentence.en else q.prompt,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(q.sentence.ko, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(20.dp))

        // 들린 문장: 정답 문장 단어 중 못 들은 단어는 빨간색
        lastResult?.let { r ->
            if (r.heard.isNotBlank()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("들린 말: ${r.heard}", style = MaterialTheme.typography.bodyMedium)
                        if (!r.singleWordAnswer) {
                            val words = SpeechGrader.normalize(q.sentence.en)
                            Text(
                                buildAnnotatedString {
                                    words.forEachIndexed { i, w ->
                                        withStyle(SpanStyle(color = if (r.matched.getOrElse(i) { false }) Correct else Wrong)) { append(w) }
                                        append(" ")
                                    }
                                },
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text("문장 일치 ${r.sentenceScore}%", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        message?.let {
            Text(it, color = if (graded == false) Wrong else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
        }

        when (graded) {
            true, false -> {
                Text(
                    if (graded == true) "정답이에요! 👏" else "아쉬워요. 정답은 \"${q.answer}\"예요. 이 문제는 끝에 한 번 더 나와요.",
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
                    label = { Text("빈칸 단어 (또는 문장 전체)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (typed.isNotBlank()) handle(SpeechGrader.gradeTyped(q.sentence.en, q.answer, typed))
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { handle(SpeechGrader.gradeTyped(q.sentence.en, q.answer, typed)) },
                    enabled = typed.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("확인") }
                TextButton(onClick = { typing = false }) { Text("🎤 말하기로 돌아가기") }
            } else {
                val listening = listenState is Listener.State.Listening && awaiting
                if (listening) {
                    val level = (listenState as? Listener.State.Listening)?.level ?: 0f
                    Text("듣고 있어요… 다 말했으면 버튼을 누르세요", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { level }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { vm.listener.stop() },
                        colors = ButtonDefaults.buttonColors(containerColor = Wrong),
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                    ) { Text("■ 다 말했어요") }
                } else {
                    Button(onClick = { startSpeaking() }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                        Text(if (tries > 0 || lastResult != null) "🎤 다시 말하기" else "🎤 말하기")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    OutlinedButton(onClick = {
                        vm.listener.reset()
                        awaiting = false
                        typing = true
                    }) { Text("⌨ 직접 입력") }
                }
                if (tries > 0) Text("남은 기회 ${q.maxTries - tries}번", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

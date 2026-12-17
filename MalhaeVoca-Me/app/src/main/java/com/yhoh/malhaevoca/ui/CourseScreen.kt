package com.yhoh.malhaevoca.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yhoh.malhaevoca.learn.Area
import com.yhoh.malhaevoca.learn.AreaScore
import com.yhoh.malhaevoca.learn.ArrangeQuestion
import com.yhoh.malhaevoca.learn.ChoiceQuestion
import com.yhoh.malhaevoca.learn.Difficulty
import com.yhoh.malhaevoca.learn.GrammarCard
import com.yhoh.malhaevoca.learn.Question
import com.yhoh.malhaevoca.learn.QuestionType
import com.yhoh.malhaevoca.learn.Sentence
import com.yhoh.malhaevoca.learn.SpeakClozeQuestion
import com.yhoh.malhaevoca.learn.SpeakSentenceQuestion
import com.yhoh.malhaevoca.learn.Step
import com.yhoh.malhaevoca.learn.WordCard
import com.yhoh.malhaevoca.ui.theme.Correct
import com.yhoh.malhaevoca.ui.theme.Wrong

/** 하루 코스 진행 화면 */
@Composable
fun CourseScreen(vm: StudyViewModel, onExit: () -> Unit) {
    val ui by vm.course.collectAsStateWithLifecycle()
    BackHandler(onBack = onExit)

    val course = ui
    if (course == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    course.result?.let {
        ResultView(it, course.unit, onExit)
        return
    }
    val session = course.session
    val step = session.current ?: return

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onExit) { Text("✕ 그만하기") }
            Spacer(Modifier.weight(1f))
            Text(
                if (session.isRetry) "다시 풀기" else step.section.label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            // 문제 난이도 표시 (쉬움·보통·어려움)
            (step as? Question)?.let { q ->
                Spacer(Modifier.padding(3.dp))
                Text(
                    q.difficulty.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = difficultyColor(q.difficulty),
                )
            }
            Spacer(Modifier.padding(4.dp))
            Text("${session.index + 1} / ${session.total}", style = MaterialTheme.typography.labelMedium)
        }
        LinearProgressIndicator(
            progress = { session.index.toFloat() / session.total },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        // 화면마다 선택 상태를 새로 만든다 (같은 문제를 다시 풀 때도 index가 달라 새로 시작)
        androidx.compose.runtime.key(session.index) {
            StepView(vm, step)
        }
    }
}

@Composable
private fun StepView(vm: StudyViewModel, step: Step) {
    when (step) {
        is WordCard -> WordCardView(vm, step)
        is GrammarCard -> GrammarCardView(vm, step)
        is ChoiceQuestion -> ChoiceView(vm, step)
        is ArrangeQuestion -> ArrangeView(vm, step)
        is SpeakClozeQuestion -> SpeakClozeView(vm, step, onNext = { vm.next() })
        is SpeakSentenceQuestion -> SpeakSentenceView(vm, step, onNext = { vm.next() })
    }
}

// ---------- 소개 카드 ----------

@Composable
private fun WordCardView(vm: StudyViewModel, card: WordCard) {
    val w = card.word
    LaunchedEffect(w.id) { vm.speak(w.en) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("새 단어", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(12.dp))
        Text(w.en, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Text(w.ko, style = MaterialTheme.typography.titleLarge)
        Text(posLabel(w.pos), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(8.dp))
        SpeakButton(vm, w.en, "단어 듣기")
        Spacer(Modifier.height(24.dp))
        SentenceBox(vm, w.sentence)
        Spacer(Modifier.height(24.dp))
        NextButton { vm.next() }
    }
}

@Composable
private fun GrammarCardView(vm: StudyViewModel, card: GrammarCard) {
    val g = card.lesson.grammar
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("오늘의 문법", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(8.dp))
        Text(g.pattern, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(g.explainKo, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        g.examples.forEach {
            SentenceBox(vm, it)
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(24.dp))
        NextButton { vm.next() }
    }
}

// ---------- 고르기 문제 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceView(vm: StudyViewModel, q: ChoiceQuestion) {
    var selected by remember { mutableStateOf<Int?>(null) }
    var checked by remember { mutableStateOf(false) }
    if (q.listen) LaunchedEffect(Unit) { vm.speak(q.prompt) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(q.instruction, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        if (q.listen) {
            SpeakButton(vm, q.prompt, "다시 듣기")
            if (checked) Text(q.prompt, style = MaterialTheme.typography.headlineSmall)
        } else {
            Text(q.prompt, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
        q.hint?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.outline) }
        Spacer(Modifier.height(20.dp))

        fun colorOf(i: Int): Color? = when {
            checked && i == q.answerIndex -> Correct
            checked && i == selected -> Wrong
            else -> null
        }

        if (q.type == QuestionType.FIND_ERROR) {
            // 단어 하나하나를 버튼으로
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                q.options.forEachIndexed { i, option ->
                    OptionButton(option, selected == i, colorOf(i), enabled = !checked) { selected = i }
                }
            }
        } else {
            q.options.forEachIndexed { i, option ->
                OptionButton(option, selected == i, colorOf(i), enabled = !checked, modifier = Modifier.fillMaxWidth()) { selected = i }
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        if (checked) {
            Feedback(vm, selected == q.answerIndex, q.fullSentence)
            Spacer(Modifier.height(16.dp))
            NextButton { vm.next() }
        } else {
            Button(
                onClick = {
                    checked = true
                    vm.answer(q.isCorrect(selected ?: -1))
                    vm.speak(q.fullSentence.en)
                },
                enabled = selected != null,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("확인") }
        }
    }
}

@Composable
private fun OptionButton(
    text: String,
    isSelected: Boolean,
    resultColor: Color?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val border = when {
        resultColor != null -> BorderStroke(2.dp, resultColor)
        isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = border,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = resultColor ?: if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

// ---------- 단어 카드 배열 문제 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArrangeView(vm: StudyViewModel, q: ArrangeQuestion) {
    // 고른 카드의 번호 (q.cards 안의 위치)
    val chosen = remember { mutableStateListOf<Int>() }
    var checked by remember { mutableStateOf(false) }
    var correct by remember { mutableStateOf(false) }
    if (q.listen) LaunchedEffect(Unit) { vm.speak(q.sentence.en) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(q.instruction, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        if (q.listen) SpeakButton(vm, q.sentence.en, "다시 듣기")
        else Text(q.sentence.ko, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(16.dp))

        if (q.distractors > 0) {
            Text("필요 없는 카드도 섞여 있어요", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(8.dp))
        }
        // 만든 문장 (쉬움 문제는 앞부분 단어가 미리 놓여 있다)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        ) {
            FlowRow(
                Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                q.prefilled.forEach { word ->
                    OutlinedButton(onClick = {}, enabled = false) { Text(word) }
                }
                chosen.forEach { idx ->
                    OutlinedButton(onClick = { if (!checked) chosen.remove(idx) }) { Text(q.cards[idx]) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        // 남은 카드
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            q.cards.forEachIndexed { idx, card ->
                if (idx !in chosen) {
                    Button(onClick = { if (!checked && chosen.size < q.needed) chosen.add(idx) }) { Text(card) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        if (checked) {
            Feedback(vm, correct, q.sentence)
            Spacer(Modifier.height(16.dp))
            NextButton { vm.next() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { chosen.clear() }, modifier = Modifier.height(52.dp)) { Text("다시") }
                Button(
                    onClick = {
                        correct = q.isCorrect(chosen.map { q.cards[it] })
                        checked = true
                        vm.answer(correct)
                        vm.speak(q.sentence.en)
                    },
                    enabled = chosen.size == q.needed,
                    modifier = Modifier.weight(1f).height(52.dp),
                ) { Text("확인") }
            }
        }
    }
}

// ---------- 공통 ----------

@Composable
private fun Feedback(vm: StudyViewModel, correct: Boolean, sentence: Sentence) {
    Text(
        if (correct) "정답이에요! 👏" else "아쉬워요. 이 문제는 끝에 한 번 더 나와요.",
        color = if (correct) Correct else Wrong,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )
    Spacer(Modifier.height(8.dp))
    SentenceBox(vm, sentence)
}

@Composable
private fun SentenceBox(vm: StudyViewModel, sentence: Sentence) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(sentence.en, style = MaterialTheme.typography.titleMedium)
            Text(sentence.ko, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(6.dp))
            SpeakButton(vm, sentence.en)
        }
    }
}

@Composable
private fun NextButton(onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("다음") }
}

@Composable
private fun ResultView(scores: Map<Area, AreaScore>, unit: Int?, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("🎉 코스 완료!", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (unit != null) Text("유닛 $unit 을 마쳤어요.", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        Area.entries.forEach { area ->
            val s = scores[area] ?: return@forEach
            if (s.total == 0) return@forEach
            Text("${area.label}  ${s.correct} / ${s.total}  (${percent(s.correct, s.total)})", style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress = { s.accuracy.toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("닫기") }
    }
}

private fun posLabel(pos: String) = when (pos) {
    "noun" -> "명사"
    "verb" -> "동사"
    "adjective" -> "형용사"
    "adverb" -> "부사"
    "preposition" -> "전치사"
    "interjection" -> "감탄사"
    "number" -> "숫자"
    else -> pos
}

/** 난이도 글자 색 */
@Composable
private fun difficultyColor(d: Difficulty): Color = when (d) {
    Difficulty.EASY -> Correct
    Difficulty.NORMAL -> MaterialTheme.colorScheme.primary
    Difficulty.HARD -> Wrong
}

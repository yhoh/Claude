package com.yhoh.malhaevoca.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yhoh.malhaevoca.data.ReviewItem
import com.yhoh.malhaevoca.learn.ItemKind
import com.yhoh.malhaevoca.learn.Srs
import com.yhoh.malhaevoca.learn.Word

private enum class WordFilter(val label: String) {
    ALL("전체"),
    LEARNING("학습 중"),
    MASTERED("익힌 단어"),
    OFTEN_WRONG("자주 틀린 단어"),
    STARRED("별표"),
}

/** 단어장 탭: 배운 단어 목록 */
@Composable
fun WordBookScreen(vm: StudyViewModel) {
    val items by vm.items.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(WordFilter.ALL) }

    val wordItems = items.filter { it.kind == ItemKind.WORD.name }
    val rows: List<Pair<Word, ReviewItem>> = wordItems
        .mapNotNull { item -> vm.curriculum.word(item.itemId)?.let { it to item } }
        .filter { (_, item) ->
            when (filter) {
                WordFilter.ALL -> true
                WordFilter.LEARNING -> !Srs.isMastered(item.stage)
                WordFilter.MASTERED -> Srs.isMastered(item.stage)
                WordFilter.OFTEN_WRONG -> item.wrongCount >= 2
                WordFilter.STARRED -> item.starred
            }
        }
        .sortedBy { it.first.id }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("단어장", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "배운 단어 ${wordItems.size}개 · 익힌 단어 ${wordItems.count { Srs.isMastered(it.stage) }}개",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        LazyRow {
            items(WordFilter.entries) { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) },
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) {
            Text(
                if (wordItems.isEmpty()) "아직 배운 단어가 없어요. 오늘의 코스를 시작해 보세요." else "이 조건에 맞는 단어가 없어요.",
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
        LazyColumn {
            items(rows, key = { it.first.id }) { (word, item) ->
                WordRow(vm, word, item)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun WordRow(vm: StudyViewModel, word: Word, item: ReviewItem) {
    var open by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable { open = !open }) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(word.en, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(word.ko, style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    if (Srs.isMastered(item.stage)) "익힘" else "복습 ${item.stage}단계",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = { vm.setStarred(item.itemId, !item.starred) }) {
                    Text(if (item.starred) "★" else "☆")
                }
            }
            if (open) {
                Spacer(Modifier.height(6.dp))
                Text(word.sentence.en, style = MaterialTheme.typography.bodyLarge)
                Text(word.sentence.ko, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
                Text("맞힘 ${item.correctCount} · 틀림 ${item.wrongCount}", style = MaterialTheme.typography.labelSmall)
                Row {
                    SpeakButton(vm, word.en, "단어")
                    Spacer(Modifier.padding(4.dp))
                    SpeakButton(vm, word.sentence.en, "예문")
                }
            }
        }
    }
}

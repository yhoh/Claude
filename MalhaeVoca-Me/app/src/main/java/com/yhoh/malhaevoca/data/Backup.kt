package com.yhoh.malhaevoca.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 학습 기록 백업 파일 (JSON).
 * 휴대폰을 바꾸거나 앱을 다시 설치할 때 내보낸 파일을 가져오면 기록이 그대로 돌아온다.
 */
data class BackupData(
    val items: List<ReviewItem>,
    val days: List<StudyDay>,
    val logs: List<AnswerLog>,
    val currentUnit: Int,
) {
    fun toJson(): String = JSONObject().apply {
        put("app", APP)
        put("version", VERSION)
        put("currentUnit", currentUnit)
        put("items", JSONArray(items.map {
            JSONObject().put("itemId", it.itemId).put("kind", it.kind).put("stage", it.stage).put("dueAt", it.dueAt)
                .put("correctCount", it.correctCount).put("wrongCount", it.wrongCount)
                .put("starred", it.starred).put("lastAnsweredAt", it.lastAnsweredAt)
        }))
        put("days", JSONArray(days.map {
            JSONObject().put("date", it.date).put("seconds", it.seconds).put("unitsDone", it.unitsDone)
                .put("wordCorrect", it.wordCorrect).put("wordTotal", it.wordTotal)
                .put("grammarCorrect", it.grammarCorrect).put("grammarTotal", it.grammarTotal)
                .put("listeningCorrect", it.listeningCorrect).put("listeningTotal", it.listeningTotal)
                .put("speakingCorrect", it.speakingCorrect).put("speakingTotal", it.speakingTotal)
        }))
        put("logs", JSONArray(logs.map {
            JSONObject().put("at", it.at).put("itemId", it.itemId ?: JSONObject.NULL).put("area", it.area)
                .put("type", it.type).put("correct", it.correct)
        }))
    }.toString()

    companion object {
        const val APP = "MalhaeVocaMe"
        const val VERSION = 1

        /** 백업 파일을 읽는다. 이 앱의 백업이 아니면 IllegalArgumentException */
        fun fromJson(json: String): BackupData {
            val o = try {
                JSONObject(json)
            } catch (e: Exception) {
                throw IllegalArgumentException("백업 파일 형식이 아니에요.")
            }
            require(o.optString("app") == APP) { "말해보카Me 백업 파일이 아니에요." }
            fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
            return BackupData(
                items = o.getJSONArray("items").objects().map {
                    ReviewItem(
                        itemId = it.getString("itemId"), kind = it.getString("kind"), stage = it.getInt("stage"),
                        dueAt = it.getLong("dueAt"), correctCount = it.optInt("correctCount"),
                        wrongCount = it.optInt("wrongCount"), starred = it.optBoolean("starred"),
                        lastAnsweredAt = it.optLong("lastAnsweredAt"),
                    )
                },
                days = o.getJSONArray("days").objects().map {
                    StudyDay(
                        date = it.getString("date"), seconds = it.optLong("seconds"), unitsDone = it.optString("unitsDone"),
                        wordCorrect = it.optInt("wordCorrect"), wordTotal = it.optInt("wordTotal"),
                        grammarCorrect = it.optInt("grammarCorrect"), grammarTotal = it.optInt("grammarTotal"),
                        listeningCorrect = it.optInt("listeningCorrect"), listeningTotal = it.optInt("listeningTotal"),
                        speakingCorrect = it.optInt("speakingCorrect"), speakingTotal = it.optInt("speakingTotal"),
                    )
                },
                logs = o.optJSONArray("logs")?.objects()?.map {
                    AnswerLog(
                        at = it.getLong("at"), itemId = if (it.isNull("itemId")) null else it.getString("itemId"),
                        area = it.getString("area"), type = it.getString("type"), correct = it.getBoolean("correct"),
                    )
                } ?: emptyList(),
                currentUnit = o.optInt("currentUnit", 1),
            )
        }
    }
}

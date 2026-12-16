package com.yhoh.malhaevoca.learn

import org.json.JSONArray
import org.json.JSONObject

/**
 * 진행 중인 코스를 저장해 두는 값. 앱을 닫았다가 다시 열어도 이어 할 수 있다.
 * 문제 목록 자체가 아니라 "같은 문제 목록을 다시 만들 재료"(난수 씨앗, 복습 항목, 유닛)와 지나온 답을 저장한다.
 */
data class CourseSnapshot(
    /** 코스를 시작한 날 (yyyy-MM-dd). 날이 바뀌면 이어 하지 않는다 */
    val date: String,
    val seed: Long,
    /** null이면 복습만 하는 코스 */
    val unit: Int?,
    val due: List<DueItem>,
    val weakArea: Area?,
    /** 지금까지 공부한 시간 (밀리초) */
    val elapsedMs: Long,
    val history: List<Boolean?>,
    val pending: Boolean?,
) {
    fun toJson(): String = JSONObject().apply {
        put("date", date)
        put("seed", seed)
        put("unit", unit ?: JSONObject.NULL)
        put("due", JSONArray(due.map { JSONObject().put("id", it.itemId).put("kind", it.kind.name) }))
        put("weakArea", weakArea?.name ?: JSONObject.NULL)
        put("elapsedMs", elapsedMs)
        put("history", JSONArray(history.map { it ?: JSONObject.NULL }))
        put("pending", pending ?: JSONObject.NULL)
    }.toString()

    companion object {
        /** 저장한 문자열을 읽는다. 형식이 맞지 않으면 null */
        fun fromJson(json: String): CourseSnapshot? = try {
            val o = JSONObject(json)
            val due = o.getJSONArray("due")
            val history = o.getJSONArray("history")
            CourseSnapshot(
                date = o.getString("date"),
                seed = o.getLong("seed"),
                unit = if (o.isNull("unit")) null else o.getInt("unit"),
                due = (0 until due.length()).map {
                    val d = due.getJSONObject(it)
                    DueItem(d.getString("id"), ItemKind.valueOf(d.getString("kind")))
                },
                weakArea = if (o.isNull("weakArea")) null else Area.valueOf(o.getString("weakArea")),
                elapsedMs = o.getLong("elapsedMs"),
                history = (0 until history.length()).map { if (history.isNull(it)) null else history.getBoolean(it) },
                pending = if (o.isNull("pending")) null else o.getBoolean("pending"),
            )
        } catch (e: Exception) {
            null
        }
    }
}

package com.yhoh.workout.data

// 운동을 어떻게 셀지: 횟수(회) 또는 시간(초)
enum class MeasureType { REPS, SECONDS }

enum class Category(val label: String) {
    UPPER("상체"),
    LOWER("하체"),
    CORE("코어"),
    FULL_BODY("전신"),
}

// 0~1 사이 좌표 (왼쪽 위가 0,0 / 오른쪽 아래가 1,1)
data class Point(val x: Float, val y: Float)

// 선 하나 (철봉, 벤치, 벽 같은 소품)
data class Segment(val from: Point, val to: Point)

// 막대 인형 자세. 팔다리는 왼쪽/오른쪽을 따로 가진다.
data class Pose(
    val head: Point,
    val shoulder: Point,
    val hip: Point,
    val elbowL: Point,
    val handL: Point,
    val elbowR: Point,
    val handR: Point,
    val kneeL: Point,
    val footL: Point,
    val kneeR: Point,
    val footR: Point,
) {
    fun points(): List<Point> =
        listOf(head, shoulder, hip, elbowL, handL, elbowR, handR, kneeL, footL, kneeR, footR)
}

// 옆에서 본 자세처럼 양쪽 팔다리가 겹칠 때 쓰는 간단한 생성 함수
fun sidePose(
    head: Point,
    shoulder: Point,
    hip: Point,
    elbow: Point,
    hand: Point,
    knee: Point,
    foot: Point,
) = Pose(head, shoulder, hip, elbow, hand, elbow, hand, knee, foot, knee, foot)

data class Exercise(
    val id: String,
    val name: String,
    val category: Category,
    val measure: MeasureType,
    val summary: String,
    val steps: List<String>,
    val videoQuery: String,
    val startPose: Pose,
    // 움직임의 끝 자세. 버티는 운동은 startPose와 같다.
    val endPose: Pose = startPose,
    val props: List<Segment> = emptyList(),
) {
    // 유튜브에서 자세 영상을 찾아보는 주소
    fun videoUrl(): String =
        "https://www.youtube.com/results?search_query=" +
            java.net.URLEncoder.encode(videoQuery, "UTF-8")
}

package com.yhoh.workout.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.yhoh.workout.data.Exercise
import com.yhoh.workout.data.Point
import com.yhoh.workout.data.Pose

// 두 자세 사이를 t(0~1) 비율로 섞는다.
fun lerpPose(a: Pose, b: Pose, t: Float): Pose {
    fun l(p: Point, q: Point) = Point(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t)
    return Pose(
        head = l(a.head, b.head), shoulder = l(a.shoulder, b.shoulder), hip = l(a.hip, b.hip),
        elbowL = l(a.elbowL, b.elbowL), handL = l(a.handL, b.handL),
        elbowR = l(a.elbowR, b.elbowR), handR = l(a.handR, b.handR),
        kneeL = l(a.kneeL, b.kneeL), footL = l(a.footL, b.footL),
        kneeR = l(a.kneeR, b.kneeR), footR = l(a.footR, b.footR),
    )
}

// 운동 동작을 막대 인형으로 그린다. animate가 true면 시작 자세와 끝 자세를 오가며 움직인다.
@Composable
fun ExerciseFigure(exercise: Exercise, modifier: Modifier = Modifier, animate: Boolean = true) {
    val t = if (animate && exercise.startPose != exercise.endPose) {
        val transition = rememberInfiniteTransition(label = "figure")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pose",
        )
        value
    } else {
        0f
    }
    val bodyColor = MaterialTheme.colorScheme.primary
    val propColor = MaterialTheme.colorScheme.outline
    val pose = lerpPose(exercise.startPose, exercise.endPose, t)
    Canvas(modifier = modifier) {
        val unit = minOf(size.width, size.height)
        // 정사각형 영역을 가운데에 두고 그린다.
        val left = (size.width - unit) / 2
        val top = (size.height - unit) / 2
        fun o(p: Point) = Offset(left + p.x * unit, top + p.y * unit)
        val stroke = unit * 0.035f

        // 바닥
        drawLine(propColor, o(Point(0.03f, 0.92f)), o(Point(0.97f, 0.92f)), stroke * 0.6f, StrokeCap.Round)
        exercise.props.forEach { drawLine(propColor, o(it.from), o(it.to), stroke * 0.8f, StrokeCap.Round) }
        drawBody(pose, bodyColor, stroke, unit, ::o)
    }
}

private fun DrawScope.drawBody(
    pose: Pose,
    color: Color,
    stroke: Float,
    unit: Float,
    o: (Point) -> Offset,
) {
    fun line(a: Point, b: Point) = drawLine(color, o(a), o(b), stroke, StrokeCap.Round)
    // 몸통
    line(pose.shoulder, pose.hip)
    // 팔
    line(pose.shoulder, pose.elbowL); line(pose.elbowL, pose.handL)
    line(pose.shoulder, pose.elbowR); line(pose.elbowR, pose.handR)
    // 다리
    line(pose.hip, pose.kneeL); line(pose.kneeL, pose.footL)
    line(pose.hip, pose.kneeR); line(pose.kneeR, pose.footR)
    // 목과 머리
    line(pose.shoulder, pose.head)
    drawCircle(color, radius = unit * 0.06f, center = o(pose.head))
}

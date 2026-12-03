package com.yhoh.workout.data

private fun p(x: Double, y: Double) = Point(x.toFloat(), y.toFloat())

// 서 있는 기본 자세 (옆모습, 팔은 아래로)
private val standing = sidePose(
    head = p(0.5, 0.15), shoulder = p(0.5, 0.27), hip = p(0.5, 0.52),
    elbow = p(0.5, 0.4), hand = p(0.5, 0.52),
    knee = p(0.5, 0.71), foot = p(0.5, 0.9),
)

// 앱에 들어 있는 기본 맨몸 운동 목록
object ExerciseCatalog {
    val all: List<Exercise> = listOf(
        Exercise(
            id = "push_up",
            name = "푸시업",
            category = Category.UPPER,
            measure = MeasureType.REPS,
            summary = "가슴, 어깨, 팔 뒤쪽을 함께 쓰는 대표 상체 운동",
            steps = listOf(
                "손을 어깨너비보다 조금 넓게 바닥에 짚고, 머리부터 발끝까지 일직선을 만듭니다.",
                "팔꿈치를 몸 쪽으로 45도 정도 굽히며 가슴이 바닥 가까이 갈 때까지 내려갑니다.",
                "바닥을 밀어 처음 자세로 올라옵니다.",
                "힘들면 무릎을 바닥에 대고 해도 됩니다.",
            ),
            videoQuery = "푸시업 올바른 자세",
            startPose = sidePose(
                head = p(0.86, 0.53), shoulder = p(0.75, 0.6), hip = p(0.45, 0.73),
                elbow = p(0.75, 0.75), hand = p(0.75, 0.9),
                knee = p(0.28, 0.81), foot = p(0.1, 0.9),
            ),
            endPose = sidePose(
                head = p(0.87, 0.73), shoulder = p(0.76, 0.79), hip = p(0.45, 0.83),
                elbow = p(0.66, 0.72), hand = p(0.75, 0.9),
                knee = p(0.28, 0.86), foot = p(0.1, 0.9),
            ),
        ),
        Exercise(
            id = "squat",
            name = "스쿼트",
            category = Category.LOWER,
            measure = MeasureType.REPS,
            summary = "허벅지와 엉덩이를 키우는 기본 하체 운동",
            steps = listOf(
                "발을 어깨너비로 벌리고 발끝을 살짝 바깥으로 둡니다.",
                "의자에 앉듯 엉덩이를 뒤로 빼면서 허벅지가 바닥과 평행할 때까지 앉습니다.",
                "무릎이 발끝 방향과 같은 쪽을 향하게 하고, 허리를 곧게 폅니다.",
                "발바닥 전체로 바닥을 밀며 일어섭니다.",
            ),
            videoQuery = "맨몸 스쿼트 올바른 자세",
            startPose = sidePose(
                head = p(0.5, 0.15), shoulder = p(0.5, 0.27), hip = p(0.5, 0.52),
                elbow = p(0.62, 0.3), hand = p(0.75, 0.3),
                knee = p(0.5, 0.71), foot = p(0.5, 0.9),
            ),
            endPose = sidePose(
                head = p(0.6, 0.36), shoulder = p(0.55, 0.46), hip = p(0.38, 0.68),
                elbow = p(0.68, 0.46), hand = p(0.82, 0.46),
                knee = p(0.62, 0.7), foot = p(0.52, 0.9),
            ),
        ),
        Exercise(
            id = "lunge",
            name = "런지",
            category = Category.LOWER,
            measure = MeasureType.REPS,
            summary = "한 다리씩 단련해 균형감과 하체 힘을 기르는 운동",
            steps = listOf(
                "바로 서서 손을 허리에 둡니다.",
                "한 발을 크게 앞으로 내딛고, 양 무릎이 90도가 될 때까지 몸을 내립니다.",
                "뒷무릎은 바닥에 닿기 직전까지만 내려갑니다.",
                "앞발로 바닥을 밀어 돌아오고, 다리를 바꿔 반복합니다. (양쪽 1번을 1회로 셉니다)",
            ),
            videoQuery = "런지 올바른 자세",
            startPose = standing.copy(
                elbowL = p(0.42, 0.4), handL = p(0.5, 0.52),
                elbowR = p(0.42, 0.4), handR = p(0.5, 0.52),
            ),
            endPose = Pose(
                head = p(0.5, 0.33), shoulder = p(0.5, 0.45), hip = p(0.5, 0.7),
                elbowL = p(0.42, 0.58), handL = p(0.5, 0.7),
                elbowR = p(0.42, 0.58), handR = p(0.5, 0.7),
                kneeL = p(0.7, 0.7), footL = p(0.7, 0.9),
                kneeR = p(0.42, 0.88), footR = p(0.24, 0.9),
            ),
        ),
        Exercise(
            id = "plank",
            name = "플랭크",
            category = Category.CORE,
            measure = MeasureType.SECONDS,
            summary = "버티기만으로 배와 허리 전체를 단단하게 만드는 운동",
            steps = listOf(
                "팔꿈치를 어깨 바로 아래에 두고 팔뚝을 바닥에 댑니다.",
                "발끝으로 몸을 들어 머리부터 발끝까지 일직선을 만듭니다.",
                "엉덩이가 처지거나 솟지 않게 배에 힘을 주고 버팁니다.",
                "숨을 참지 말고 천천히 쉽니다.",
            ),
            videoQuery = "플랭크 올바른 자세",
            startPose = sidePose(
                head = p(0.88, 0.64), shoulder = p(0.78, 0.69), hip = p(0.5, 0.76),
                elbow = p(0.78, 0.9), hand = p(0.92, 0.9),
                knee = p(0.3, 0.83), foot = p(0.1, 0.9),
            ),
        ),
        Exercise(
            id = "side_plank",
            name = "사이드 플랭크",
            category = Category.CORE,
            measure = MeasureType.SECONDS,
            summary = "옆구리와 어깨 안정성을 기르는 버티기 운동 (양쪽 각각)",
            steps = listOf(
                "옆으로 누워 아래쪽 팔꿈치를 어깨 바로 아래에 댑니다.",
                "엉덩이를 들어 머리부터 발까지 일직선을 만듭니다.",
                "위쪽 팔은 허리에 두거나 위로 뻗습니다.",
                "정해진 시간을 버틴 뒤 반대쪽도 합니다.",
            ),
            videoQuery = "사이드 플랭크 올바른 자세",
            startPose = Pose(
                head = p(0.84, 0.6), shoulder = p(0.75, 0.68), hip = p(0.46, 0.79),
                elbowL = p(0.75, 0.9), handL = p(0.88, 0.9),
                elbowR = p(0.75, 0.55), handR = p(0.75, 0.42),
                kneeL = p(0.28, 0.85), footL = p(0.1, 0.9),
                kneeR = p(0.28, 0.85), footR = p(0.1, 0.9),
            ),
        ),
        Exercise(
            id = "leg_raise",
            name = "레그 레이즈",
            category = Category.CORE,
            measure = MeasureType.REPS,
            summary = "아랫배를 집중해서 쓰는 복근 운동",
            steps = listOf(
                "바닥에 바로 누워 손을 엉덩이 옆 바닥에 둡니다.",
                "다리를 붙여 곧게 편 채로 천장을 향해 들어 올립니다.",
                "허리가 바닥에서 뜨지 않게 배에 힘을 주고 천천히 내립니다.",
                "발이 바닥에 닿기 직전에 다시 올립니다.",
            ),
            videoQuery = "레그 레이즈 올바른 자세",
            startPose = sidePose(
                head = p(0.9, 0.86), shoulder = p(0.78, 0.88), hip = p(0.5, 0.88),
                elbow = p(0.65, 0.9), hand = p(0.53, 0.9),
                knee = p(0.32, 0.87), foot = p(0.14, 0.86),
            ),
            endPose = sidePose(
                head = p(0.9, 0.86), shoulder = p(0.78, 0.88), hip = p(0.5, 0.88),
                elbow = p(0.65, 0.9), hand = p(0.53, 0.9),
                knee = p(0.47, 0.69), foot = p(0.44, 0.5),
            ),
        ),
        Exercise(
            id = "glute_bridge",
            name = "글루트 브릿지",
            category = Category.LOWER,
            measure = MeasureType.REPS,
            summary = "엉덩이와 허벅지 뒤쪽을 쓰는, 허리에 부담이 적은 운동",
            steps = listOf(
                "누워서 무릎을 세우고 발을 엉덩이 가까이 둡니다.",
                "발뒤꿈치로 바닥을 밀며 엉덩이를 들어 어깨부터 무릎까지 일직선을 만듭니다.",
                "맨 위에서 엉덩이에 힘을 꽉 주고 1초 멈춥니다.",
                "천천히 내려옵니다.",
            ),
            videoQuery = "글루트 브릿지 올바른 자세",
            startPose = sidePose(
                head = p(0.9, 0.86), shoulder = p(0.78, 0.88), hip = p(0.5, 0.88),
                elbow = p(0.65, 0.9), hand = p(0.53, 0.9),
                knee = p(0.33, 0.7), foot = p(0.26, 0.9),
            ),
            endPose = sidePose(
                head = p(0.9, 0.86), shoulder = p(0.78, 0.88), hip = p(0.52, 0.68),
                elbow = p(0.65, 0.9), hand = p(0.53, 0.9),
                knee = p(0.3, 0.62), foot = p(0.26, 0.9),
            ),
        ),
        Exercise(
            id = "mountain_climber",
            name = "마운틴 클라이머",
            category = Category.FULL_BODY,
            measure = MeasureType.SECONDS,
            summary = "엎드린 자세로 뛰듯이 무릎을 당기는 유산소 겸 코어 운동",
            steps = listOf(
                "팔을 편 푸시업 시작 자세를 만듭니다.",
                "한쪽 무릎을 가슴 쪽으로 빠르게 당겼다가 돌려놓습니다.",
                "다리를 번갈아 가며 달리듯 반복합니다.",
                "엉덩이가 너무 솟지 않게 몸을 낮게 유지합니다.",
            ),
            videoQuery = "마운틴 클라이머 올바른 자세",
            startPose = Pose(
                head = p(0.86, 0.53), shoulder = p(0.75, 0.6), hip = p(0.45, 0.7),
                elbowL = p(0.75, 0.75), handL = p(0.75, 0.9),
                elbowR = p(0.75, 0.75), handR = p(0.75, 0.9),
                kneeL = p(0.28, 0.8), footL = p(0.1, 0.9),
                kneeR = p(0.28, 0.8), footR = p(0.1, 0.9),
            ),
            endPose = Pose(
                head = p(0.86, 0.53), shoulder = p(0.75, 0.6), hip = p(0.45, 0.68),
                elbowL = p(0.75, 0.75), handL = p(0.75, 0.9),
                elbowR = p(0.75, 0.75), handR = p(0.75, 0.9),
                kneeL = p(0.28, 0.8), footL = p(0.1, 0.9),
                kneeR = p(0.62, 0.76), footR = p(0.5, 0.88),
            ),
        ),
        Exercise(
            id = "chair_dip",
            name = "의자 딥스",
            category = Category.UPPER,
            measure = MeasureType.REPS,
            summary = "의자나 소파를 짚고 팔 뒤쪽(삼두)을 쓰는 운동",
            steps = listOf(
                "튼튼한 의자 끝에 앉아 손으로 의자 앞쪽 모서리를 잡습니다.",
                "엉덩이를 의자에서 앞으로 빼고, 다리를 앞으로 뻗거나 무릎을 굽힙니다.",
                "팔꿈치를 뒤로 굽히며 몸을 내립니다. 팔꿈치가 90도쯤 될 때까지만 내려갑니다.",
                "손바닥으로 밀어 올라옵니다.",
            ),
            videoQuery = "의자 딥스 운동 자세",
            startPose = sidePose(
                head = p(0.46, 0.24), shoulder = p(0.43, 0.35), hip = p(0.46, 0.62),
                elbow = p(0.39, 0.48), hand = p(0.38, 0.6),
                knee = p(0.7, 0.62), foot = p(0.72, 0.9),
            ),
            endPose = sidePose(
                head = p(0.48, 0.39), shoulder = p(0.45, 0.5), hip = p(0.47, 0.77),
                elbow = p(0.3, 0.5), hand = p(0.38, 0.6),
                knee = p(0.7, 0.7), foot = p(0.72, 0.9),
            ),
            props = listOf(
                Segment(p(0.15, 0.6), p(0.4, 0.6)),
                Segment(p(0.17, 0.6), p(0.17, 0.92)),
                Segment(p(0.38, 0.6), p(0.38, 0.92)),
            ),
        ),
        Exercise(
            id = "calf_raise",
            name = "카프 레이즈",
            category = Category.LOWER,
            measure = MeasureType.REPS,
            summary = "발뒤꿈치를 들어 종아리를 단련하는 운동",
            steps = listOf(
                "발을 골반 너비로 벌리고 바로 섭니다. 벽을 가볍게 짚어도 됩니다.",
                "발뒤꿈치를 최대한 높이 들어 까치발로 섭니다.",
                "맨 위에서 1초 멈췄다가 천천히 내립니다.",
            ),
            videoQuery = "카프 레이즈 종아리 운동 자세",
            startPose = standing,
            endPose = sidePose(
                head = p(0.5, 0.1), shoulder = p(0.5, 0.22), hip = p(0.5, 0.47),
                elbow = p(0.5, 0.35), hand = p(0.5, 0.47),
                knee = p(0.5, 0.66), foot = p(0.5, 0.85),
            ),
        ),
        Exercise(
            id = "superman",
            name = "슈퍼맨",
            category = Category.CORE,
            measure = MeasureType.REPS,
            summary = "엎드려 팔다리를 들어 등과 허리 뒤쪽을 단련하는 운동",
            steps = listOf(
                "엎드려서 팔을 머리 위로 곧게 뻗습니다.",
                "팔, 가슴, 다리를 동시에 바닥에서 살짝 들어 올립니다.",
                "2초 멈췄다가 천천히 내립니다.",
                "목은 꺾지 말고 시선은 바닥을 봅니다.",
            ),
            videoQuery = "슈퍼맨 운동 허리 자세",
            startPose = sidePose(
                head = p(0.82, 0.85), shoulder = p(0.72, 0.88), hip = p(0.48, 0.88),
                elbow = p(0.84, 0.88), hand = p(0.95, 0.88),
                knee = p(0.3, 0.88), foot = p(0.12, 0.88),
            ),
            endPose = sidePose(
                head = p(0.8, 0.75), shoulder = p(0.7, 0.82), hip = p(0.48, 0.88),
                elbow = p(0.82, 0.74), hand = p(0.93, 0.68),
                knee = p(0.3, 0.83), foot = p(0.13, 0.76),
            ),
        ),
        Exercise(
            id = "high_knees",
            name = "제자리 무릎 들기",
            category = Category.FULL_BODY,
            measure = MeasureType.SECONDS,
            summary = "제자리에서 무릎을 높이 들며 뛰는 유산소 운동",
            steps = listOf(
                "바로 서서 팔꿈치를 90도로 굽힙니다.",
                "한쪽 무릎을 허리 높이까지 들어 올립니다.",
                "다리를 번갈아 가며 제자리에서 빠르게 반복합니다.",
                "발 앞쪽으로 가볍게 착지합니다.",
            ),
            videoQuery = "하이니즈 제자리 무릎 들기",
            startPose = Pose(
                head = p(0.5, 0.15), shoulder = p(0.5, 0.27), hip = p(0.5, 0.52),
                elbowL = p(0.44, 0.4), handL = p(0.56, 0.36),
                elbowR = p(0.52, 0.4), handR = p(0.64, 0.4),
                kneeL = p(0.5, 0.71), footL = p(0.5, 0.9),
                kneeR = p(0.5, 0.71), footR = p(0.5, 0.9),
            ),
            endPose = Pose(
                head = p(0.5, 0.15), shoulder = p(0.5, 0.27), hip = p(0.5, 0.52),
                elbowL = p(0.56, 0.4), handL = p(0.66, 0.32),
                elbowR = p(0.42, 0.4), handR = p(0.5, 0.46),
                kneeL = p(0.5, 0.71), footL = p(0.5, 0.9),
                kneeR = p(0.68, 0.52), footR = p(0.64, 0.7),
            ),
        ),
        Exercise(
            id = "dead_hang",
            name = "매달리기",
            category = Category.UPPER,
            measure = MeasureType.SECONDS,
            summary = "철봉에 매달려 버티며 악력과 어깨, 등을 단련하는 운동 (철봉 필요)",
            steps = listOf(
                "철봉을 어깨너비로, 손바닥이 앞을 보게 잡습니다.",
                "발을 바닥에서 떼고 팔을 편 채로 매달립니다.",
                "어깨를 살짝 아래로 내려 귀에서 멀어지게 하고, 몸이 흔들리지 않게 버팁니다.",
                "손이 미끄러지기 전에 내려옵니다. 처음에는 10~20초부터 시작합니다.",
            ),
            videoQuery = "철봉 매달리기 데드행 자세",
            startPose = Pose(
                head = p(0.5, 0.25), shoulder = p(0.5, 0.36), hip = p(0.5, 0.62),
                elbowL = p(0.4, 0.23), handL = p(0.38, 0.1),
                elbowR = p(0.6, 0.23), handR = p(0.62, 0.1),
                kneeL = p(0.47, 0.75), footL = p(0.47, 0.86),
                kneeR = p(0.53, 0.75), footR = p(0.53, 0.86),
            ),
            props = listOf(Segment(p(0.2, 0.1), p(0.8, 0.1))),
        ),
    )

    private val byId = all.associateBy { it.id }

    fun find(id: String): Exercise? = byId[id]
}

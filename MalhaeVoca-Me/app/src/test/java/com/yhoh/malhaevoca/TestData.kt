package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.learn.Curriculum
import java.io.File

/** 단위 테스트는 app 폴더에서 돌므로 앱에 들어가는 실제 학습 자료를 그대로 읽는다 */
object TestData {
    val level1: Curriculum by lazy {
        Curriculum.parse(File("src/main/assets/curriculum/level1.json").readText())
    }
}

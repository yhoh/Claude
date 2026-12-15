# CLAUDE.md

이 저장소에서 작업할 때 따르는 규칙입니다.

## 저장소 구성
- 프로젝트마다 최상위 폴더 하나에 둔다. 저장소 최상위에는 공통 파일(README, CLAUDE.md, .github 등)만 둔다.
  - `LogViewer/`: 로그 뷰어 (Python, tkinter)
  - `BOM-Cost-Checker/`: 자재일보 단가 DB로 BOM 원가를 계산하는 윈도우 프로그램 (Python)
  - `Workout-Plan&Tracker/`: 맨몸 운동 계획·기록 안드로이드 앱 (Kotlin)
  - `GoodNight-Helper/`: 코골이·잠꼬대 녹음과 수면 점수 안드로이드 앱 (Kotlin). 명세는 `GoodNight-Helper/docs/SPEC.md`. 2026-12-10 종료, 정리는 `GoodNight-Helper/docs/PROJECT_SUMMARY.md`
  - `MalhaeVoca-Me/`: 완전 기초부터 배우는 개인용 영어 공부 안드로이드 앱 (Kotlin). 명세는 `MalhaeVoca-Me/docs/SPEC.md`. 단계가 끝날 때마다 D:\Claude-Code\Pjt_006_말해보카Me 에 백업 복사
- 폴더 이름에 `&`가 있으므로 셸에서는 따옴표로 감싼다: `cd "Workout-Plan&Tracker"`

## 언어
- 대화와 코드 주석은 한국어로 작성한다.
- 변수명, 함수명, 클래스명 등 식별자는 영어로 작성한다.

## Python 환경 (`LogViewer/`, `BOM-Cost-Checker/`)
- 명령은 각 프로젝트 폴더 안에서 실행한다.
- Python 3.11 이상을 사용한다.
- 표준 라이브러리를 우선 사용한다.
- 외부 패키지를 쓰면 반드시 `requirements.txt`에 기록한다.
- 가상환경은 `venv/`에 만들고 커밋하지 않는다.
  - 생성: `python3 -m venv venv`
  - 활성화: `source venv/bin/activate` (Windows: `venv\Scripts\activate`)
  - 설치: `pip install -r requirements.txt`

## 안드로이드 앱 (`Workout-Plan&Tracker/`)
- 맨몸 운동 계획·기록 앱. Kotlin + Jetpack Compose로 작성한다.
- 위의 Python 규칙은 이 폴더에 적용하지 않는다.
- 라이브러리 버전은 `Workout-Plan&Tracker/gradle/libs.versions.toml`에서만 관리한다.
- 데이터는 휴대폰 안에만 저장한다 (서버, 로그인 없음).
- 테스트: `cd "Workout-Plan&Tracker" && ./gradlew testDebugUnitTest`
- GitHub Actions(`.github/workflows/android.yml`)가 테스트를 돌리고 설치용 APK를 만든다.

## BOM-Cost-Checker
- 저장소가 공개되어 있으므로 회사 자료(자재일보, BOM 엑셀)와 단가 DB는 커밋하지 않는다. 테스트는 가짜 파일을 만들어 쓴다.

## 작업 흐름
- 기능 하나가 끝나면 테스트를 실행하고, 통과하면 git 커밋한다.
  - LogViewer: `cd LogViewer && pytest`
  - BOM-Cost-Checker: `cd BOM-Cost-Checker && pytest`
  - 운동 앱: `./gradlew testDebugUnitTest` (로컬에 Android SDK가 없으면 GitHub Actions 결과로 확인)
  - 말해보카Me: `cd MalhaeVoca-Me && ./gradlew testDebugUnitTest` (`.github/workflows/malhaevoca.yml`이 테스트와 APK 빌드)

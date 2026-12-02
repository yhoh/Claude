# CLAUDE.md

이 저장소에서 작업할 때 따르는 규칙입니다.

## 언어
- 대화와 코드 주석은 한국어로 작성한다.
- 변수명, 함수명, 클래스명 등 식별자는 영어로 작성한다.

## Python 환경
- Python 3.11 이상을 사용한다.
- 표준 라이브러리를 우선 사용한다.
- 외부 패키지를 쓰면 반드시 `requirements.txt`에 기록한다.
- 가상환경은 `venv/`에 만들고 커밋하지 않는다.
  - 생성: `python3 -m venv venv`
  - 활성화: `source venv/bin/activate` (Windows: `venv\Scripts\activate`)
  - 설치: `pip install -r requirements.txt`

## 안드로이드 앱 (`workout-app/`)
- 맨몸 운동 계획·기록 앱. Kotlin + Jetpack Compose로 작성한다.
- 위의 Python 규칙은 이 폴더에 적용하지 않는다.
- 라이브러리 버전은 `workout-app/gradle/libs.versions.toml`에서만 관리한다.
- 데이터는 휴대폰 안에만 저장한다 (서버, 로그인 없음).
- 테스트: `cd workout-app && ./gradlew testDebugUnitTest`
- GitHub Actions(`.github/workflows/android.yml`)가 테스트를 돌리고 설치용 APK를 만든다.

## 작업 흐름
- 기능 하나가 끝나면 테스트를 실행하고, 통과하면 git 커밋한다.
  - Python 코드: `pytest`
  - 안드로이드 앱: `./gradlew testDebugUnitTest` (로컬에 Android SDK가 없으면 GitHub Actions 결과로 확인)

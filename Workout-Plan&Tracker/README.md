# 맨몸 운동 앱 (안드로이드)

맨몸 운동 루틴을 짜고 매일 기록하는 개인용 안드로이드 앱입니다.
Kotlin과 Jetpack Compose(구글 공식 안드로이드 화면 방식)로 만들고, 데이터는 휴대폰 안에만 저장합니다.

## 진행 계획
1. 개발 환경과 빈 앱 ✓
2. 운동 목록(그림·설명·동영상 링크)과 세트·횟수·시간 기록 ✓
3. 주간 루틴과 운동 알림 ✓
4. **달력으로 지난 기록 보기와 진척 그래프** ← 지금 단계

---

## 휴대폰에 설치하는 방법

두 가지 길이 있습니다. **방법 A를 추천합니다.** PC 없이 휴대폰만 있으면 됩니다.

### 방법 A. 휴대폰에서 링크로 바로 설치하기 (설치 없음, 추천)

APK는 안드로이드 앱 설치 파일입니다. 코드가 main에 들어갈 때마다 GitHub가 자동으로 최신 APK를 만들어 아래 링크에 올려 둡니다.

1. 휴대폰 브라우저(크롬 등)에서 아래 링크를 엽니다. 로그인은 필요 없습니다.
   - **<https://github.com/yhoh/Claude/releases/download/workout-latest/workout-app.apk>**
   - 북마크하거나 홈 화면에 추가해 두면 편합니다.
   - 버전 정보가 궁금하면 [최신판 페이지](https://github.com/yhoh/Claude/releases/tag/workout-latest)를 봅니다.
2. 다운로드가 끝나면 알림이나 "다운로드" 폴더에서 `workout-app.apk`를 누릅니다.
   - "출처를 알 수 없는 앱" 경고가 나오면 **설정** → 브라우저(크롬 등)에 **이 출처 허용**을 켭니다. 처음 한 번만 하면 됩니다.
   - Play 프로텍트 경고가 나오면 **무시하고 설치**(또는 "세부정보 → 설치")를 누릅니다. 직접 만든 앱이라 Play 스토어 심사 기록이 없어서 나오는 경고입니다.
3. 앱 목록에 **맨몸 운동**이 생기면 성공입니다.

새 버전이 나오면 같은 링크로 다시 받아 설치하면 됩니다. 기존 앱 위에 덮어써지고 기록은 그대로 남습니다.

> 링크가 안 열리면: GitHub 앱이나 브라우저에서 저장소의 **Actions** 탭 → **Android APK** → 가장 최근 성공(✓) 실행의 **Artifacts**에서 `workout-app-debug-apk`(zip)를 받아 압축을 풀어도 됩니다. 이 방법은 GitHub 로그인이 필요합니다.

### 방법 B. Android Studio로 직접 실행하기 (나중에, 원할 때)

코드를 직접 고쳐 보거나 바로바로 실행해 보고 싶을 때 씁니다. 설치 용량이 크니(10GB 안팎) 천천히 하셔도 됩니다.

1. **Android Studio 설치**
   - <https://developer.android.com/studio> 에서 받아 설치합니다. 설치 마법사에서 기본값(Standard)으로 진행하면 Android SDK도 함께 설치됩니다.
2. **저장소 받기**
   - GitHub Desktop 또는 `git clone https://github.com/yhoh/Claude.git` 으로 저장소를 PC에 받습니다.
3. **프로젝트 열기**
   - Android Studio → **Open** → 저장소 안의 `Workout-Plan&Tracker` 폴더를 고릅니다. (저장소 최상위 폴더가 아닙니다)
   - 처음 열면 필요한 파일을 내려받느라 몇 분 걸립니다. 아래쪽 진행 표시가 끝날 때까지 기다립니다.
4. **휴대폰 준비 (USB 디버깅)**
   - 휴대폰 **설정 → 휴대전화 정보 → 소프트웨어 정보 → 빌드번호**를 7번 누르면 "개발자 모드"가 켜집니다.
   - **설정 → 개발자 옵션 → USB 디버깅**을 켭니다.
   - USB로 PC에 연결하고, 휴대폰에 뜨는 "USB 디버깅 허용"에 **허용**을 누릅니다.
5. **실행**
   - Android Studio 위쪽 기기 목록에서 내 휴대폰을 고르고 초록색 ▶(Run) 버튼을 누릅니다.
   - 휴대폰이 없으면 **Device Manager**에서 가상 기기(에뮬레이터)를 만들어 PC 화면에서 실행할 수도 있습니다.

## 폴더 구성

```
Workout-Plan&Tracker/
├── app/
│   ├── build.gradle.kts              앱 설정 (SDK 버전, 라이브러리)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   앱 이름, 시작 화면 등록
│       │   ├── java/com/yhoh/workout/
│       │   │   ├── MainActivity.kt   시작 화면
│       │   │   ├── Greeting.kt       인사말 만들기
│       │   │   └── ui/theme/         색상 테마
│       │   └── res/values/strings.xml  화면 문구
│       └── test/                     단위 테스트
├── gradle/libs.versions.toml         라이브러리 버전 모음
└── gradlew, gradlew.bat              빌드 도구 실행 파일
```

## 명령줄에서 테스트·빌드 (선택)

Android SDK가 설치된 PC에서:

```bash
cd "Workout-Plan&Tracker"
./gradlew testDebugUnitTest   # 단위 테스트
./gradlew assembleDebug       # APK 만들기 → app/build/outputs/apk/debug/app-debug.apk
```

윈도우에서는 `./gradlew` 대신 `gradlew.bat`을 씁니다.

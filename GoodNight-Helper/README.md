# 꿀잠 도우미 (GoodNight-Helper)

밤새 코골이와 잠꼬대를 녹음·분석하고, 아침에 수면 점수와 리포트를 보여주는 개인용 안드로이드 앱입니다.

- 기능 명세와 화면 설계: [docs/SPEC.md](docs/SPEC.md)
- **프로젝트 종료 (2026-12-10)**: 2단계(밤새 녹음)까지 완료. 경과와 종료 이유는 [docs/PROJECT_SUMMARY.md](docs/PROJECT_SUMMARY.md)

## 휴대폰에 설치하기
main에 합쳐질 때마다 GitHub Actions가 APK를 만들어 아래 고정 링크에 올립니다.

https://github.com/yhoh/Claude/releases/download/goodnight-latest/goodnight-app.apk

휴대폰에서 링크를 열어 받은 뒤 설치하세요 ("출처를 알 수 없는 앱" 허용 필요).

## 사용법
1. 잠들기 전 폰을 충전기에 꽂아 머리맡에 두고 **잠자기 시작**을 누릅니다.
2. 처음 한 번 마이크와 알림 권한을 허용합니다.
3. 아침에 **일어났어요** 버튼을 길게 누르면 결과 화면이 열립니다.

## 개발
- Kotlin + Jetpack Compose + Room. 라이브러리 버전은 `gradle/libs.versions.toml`에서만 관리합니다.
- 테스트: `./gradlew testDebugUnitTest`

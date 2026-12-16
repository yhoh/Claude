# 말해보카Me

영환 혼자 쓰는 영어 공부 안드로이드 앱입니다 (Kotlin + Jetpack Compose). 완전 기초부터
단어·문법·듣기·말하기를 하루 코스 하나로 골고루 익히고, 틀린 것은 간격 반복으로 다시 복습합니다.

- 기능 명세와 화면 설계: [docs/SPEC.md](docs/SPEC.md)

## 설치

main에 들어간 최신 빌드는 휴대폰에서 아래 링크로 받아 설치합니다.
https://github.com/yhoh/Claude/releases/download/malhaevoca-latest/malhaevoca-app.apk

## 진행 상황

| 단계 | 내용 | 상태 |
|---|---|---|
| 1 | 기능 명세와 화면 설계 | 완료 |
| 2 | 앱 뼈대, 레벨 1 유닛 1~10, 하루 코스(복습·단어·문법·듣기), 간격 반복, 단어장, 기록, 설정 | 완료 |
| 2-1 | 단어 퀴즈를 객관식 대신 빈칸 말하기(음성 인식)로 | 완료 |
| 2-2 | 말하는 동안 인식 결과 실시간 표시, 맞힌 단어 색 강조 | 진행 중 |
| 3 | 음성 인식 말하기 문제, 대화문 역할 연습, 레벨 1 유닛 11~30 | 예정 |
| 4 | Claude API AI 회화 롤플레이 | 예정 |

2단계에서 아직 넣지 않은 것: 매일 학습 알림, 학습 기록 백업 내보내기·가져오기, 코스 도중 앱을 완전히 닫았을 때 이어 하기
(답한 문제의 복습 기록은 바로 저장되므로 다시 시작하면 됩니다).

## 구조

- `app/src/main/assets/curriculum/level1.json`: 학습 자료 (단어, 예문, 문법, 대화문)
- `learn/`: 안드로이드와 무관한 학습 로직 (코스 만들기, 간격 반복, 채점). 단위 테스트 대상
- `data/`: Room 저장소와 설정, `speech/`: TTS, `ui/`: 화면

## 테스트

```
cd MalhaeVoca-Me && ./gradlew testDebugUnitTest
```
로컬에 Android SDK가 없으면 GitHub Actions(`.github/workflows/malhaevoca.yml`) 결과로 확인합니다.

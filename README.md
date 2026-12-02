# Claude

로그 파일의 내용을 필터링·강조하는 윈도우 프로그램입니다.

`.log`, `.txt` 파일을 열어서 원하는 줄만 골라 보고, 지정한 문자열을 색으로 강조하고, 레벨별 통계를 볼 수 있습니다. 표준 라이브러리(tkinter)만 사용합니다. 같은 기능을 명령줄(CLI)로도 쓸 수 있습니다.

## 요구 사항
- Python 3.11 이상 (윈도우용 python.org 설치본에는 tkinter가 포함되어 있습니다)

## 실행 (윈도우 프로그램)
- `LogViewer.pyw`를 더블클릭하거나
- `python -m logviewer.gui [로그파일]`

### 화면 구성
- **창 A (위)**: 원본 로그 전체. 검색에 걸린 줄은 연한 노란색 배경으로 표시
- **창 B (아래)**: 검색 결과만 표시. 줄을 클릭(또는 Enter)하면 창 A가 그 줄 위치로 이동하고 파란색으로 표시
- 두 창 사이 경계를 끌어서 크기를 조절할 수 있습니다.

### 화면 기능
| 기능 | 설명 |
|---|---|
| 열기 (Ctrl+O) | 파일 열기 대화상자로 `.log`/`.txt` 파일 선택. 인코딩(UTF-8, cp949) 자동 감지 |
| 색깔 강조 | 왼쪽 칸에 문자열과 색을 넣고 [추가]. 여러 개 가능, 선택 후 [삭제] |
| 레벨 색상 | ERROR 빨강, WARN 주황, INFO 초록, DEBUG 회색 |
| 검색(포함) / 제외 | 입력한 문자열이 있는(없는) 줄을 창 B에 표시. 정규식, 대소문자 무시, 반대로 지원 |
| 레벨 필터 | TRACE ~ CRITICAL, 레벨 없음 체크박스 |
| 시간 범위 | 시작·끝 시각 (예: `2024-01-01 10:00`) |
| 앞뒤 줄 | 창 B에서 매치된 줄의 앞뒤 N줄을 회색으로 함께 표시 |
| 통계 (Ctrl+I) | 검색 결과(검색 조건이 없으면 전체)의 레벨별 개수, 시간 범위, 자주 나온 메시지, 시간대별 분포 |
| 필터 결과 저장 (Ctrl+S) | 창 B의 검색 결과를 텍스트 파일로 저장 |
| 실시간 따라가기 | 파일이 바뀌면 1초마다 자동으로 다시 읽고 끝으로 이동 |
| 다시 읽기 (F5), 글자 크기 (Ctrl+ +/-), 자동 줄 바꿈 | 보기 메뉴 |

입력란에서 Enter를 누르면 필터가 적용됩니다. 레벨은 그 줄에만 적용됩니다. 들여쓰기로 시작하는 줄과 스택 트레이스 줄만 바로 위 줄의 레벨을 이어받고, 시간이 없는 줄은 위 줄의 시간을 이어받습니다.

### exe 파일로 만들기
```bat
python -m venv venv
venv\Scripts\activate
pip install -r requirements.txt
build_exe.bat
```
`dist\LogViewer.exe`가 만들어집니다. Python이 없는 PC에서도 실행할 수 있습니다.

## 개발 환경 설정
```bash
python -m venv venv
venv\Scripts\activate          # macOS/Linux: source venv/bin/activate
pip install -r requirements.txt
pytest
```

## 명령줄(CLI) 사용법
```bash
python -m logviewer FILE [FILE ...] [옵션]
# 또는 pip install -e . 후
logviewer FILE [옵션]
```

### 강조
| 옵션 | 설명 |
|---|---|
| `-H PATTERN[=COLOR]` | 문자열을 색으로 강조 (여러 번 가능). 색을 생략하면 자동 배정 |
| `--color auto/always/never` | 색 사용 여부 (기본 auto, `NO_COLOR` 환경 변수 존중) |
| `--no-level-color` | ERROR는 빨강, WARN은 노랑 같은 레벨별 줄 색 끄기 |

색 이름: `red`, `green`, `yellow`, `blue`, `magenta`, `cyan`, `white`, `gray`, `black`, `bright_red` 등 `bright_*`

### 필터
| 옵션 | 설명 |
|---|---|
| `-e PATTERN` | 이 문자열이 있는 줄만 (여러 번 쓰면 OR) |
| `-x PATTERN` | 이 문자열이 있는 줄 제외 |
| `-E` | 패턴을 정규식으로 해석 |
| `-i` | 대소문자 무시 |
| `-v` | `-e` 조건 뒤집기 |
| `-l error,warn` | 지정한 레벨만 |
| `--min-level warn` | 지정한 레벨 이상만 |
| `--since TIME` / `--until TIME` | 시간 범위 (예: `2024-01-01 10:00`) |
| `-A N` / `-B N` / `-C N` | 매치 뒤/앞/앞뒤 N줄 함께 표시 |
| `-m N` | 매치 N개까지만 |

레벨은 그 줄에만 적용됩니다. 들여쓰기로 시작하는 줄과 스택 트레이스 줄만 바로 위 줄의 레벨을 이어받고, 시간이 없는 줄은 위 줄의 시간을 이어받습니다.

### 표시·분석
| 옵션 | 설명 |
|---|---|
| `-n` | 줄 번호 표시 |
| `-t N` | 마지막 N줄만 |
| `-f` | 새로 추가되는 줄을 계속 표시 (로그 로테이션 대응, Ctrl+C로 종료) |
| `-c` | 조건에 맞는 줄 수만 출력 |
| `-s`, `--stats` | 레벨별 개수, 시간 범위, 자주 나온 메시지, 시간대별 분포 |
| `--encoding` | 파일 인코딩 지정 (기본: utf-8, 실패하면 cp949 자동 감지) |

### 예시
```bash
# ERROR는 빨강, timeout은 자동 색으로 강조
python -m logviewer app.log -H ERROR=red -H timeout

# WARN 이상만 줄 번호와 앞뒤 2줄 문맥과 함께
python -m logviewer app.log --min-level warn -C 2 -n

# 정규식으로 db01, db02 등을 찾되 10시 이후만
python -m logviewer app.log -E -e 'db\d+' --since '2024-01-01 10:00'

# 통계 보기
python -m logviewer app.log --stats

# 실시간으로 ERROR만 따라가기
python -m logviewer app.log -f -l error -H ERROR=red
```

## 맨몸 운동 앱
이 저장소에는 맨몸 운동 계획·기록 안드로이드 앱도 들어 있습니다. 설치 방법은 [workout-app/README.md](workout-app/README.md)를 보세요.

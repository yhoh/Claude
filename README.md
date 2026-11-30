# Claude

로그 파일의 내용을 필터링·강조하는 CLI 도구입니다.

`.log`, `.txt` 파일을 읽어서 원하는 줄만 골라 보고, 지정한 문자열을 색으로 강조하고, 레벨별 통계를 볼 수 있습니다. 표준 라이브러리만 사용합니다.

## 요구 사항
- Python 3.11 이상

## 개발 환경 설정
```bash
python3 -m venv venv
source venv/bin/activate   # Windows: venv\Scripts\activate
pip install -r requirements.txt   # 테스트용 pytest
pytest
```

## 사용법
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

레벨이나 시간이 없는 줄(스택 트레이스 등)은 바로 위 줄의 레벨과 시간을 이어받습니다.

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

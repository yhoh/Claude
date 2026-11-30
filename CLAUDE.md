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

## 작업 흐름
- 기능 하나가 끝나면 `pytest`를 실행하고, 통과하면 git 커밋한다.

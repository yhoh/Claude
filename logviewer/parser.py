"""로그 한 줄에서 레벨과 시간 정보를 뽑아낸다."""

from __future__ import annotations

import re
from dataclasses import dataclass
from datetime import datetime

# 표준 레벨 이름과 별칭
LEVEL_ALIASES = {
    "TRACE": "TRACE",
    "DEBUG": "DEBUG",
    "DBG": "DEBUG",
    "INFO": "INFO",
    "INF": "INFO",
    "NOTICE": "INFO",
    "WARN": "WARNING",
    "WARNING": "WARNING",
    "WRN": "WARNING",
    "ERROR": "ERROR",
    "ERR": "ERROR",
    "CRITICAL": "CRITICAL",
    "CRIT": "CRITICAL",
    "FATAL": "CRITICAL",
}

# 심각도 순서 (숫자가 클수록 심각)
LEVEL_ORDER = {
    "TRACE": 0,
    "DEBUG": 10,
    "INFO": 20,
    "WARNING": 30,
    "ERROR": 40,
    "CRITICAL": 50,
}

LEVEL_PATTERN = re.compile(
    r"(?<![A-Za-z])(" + "|".join(sorted(LEVEL_ALIASES, key=len, reverse=True)) + r")(?![A-Za-z])",
    re.IGNORECASE,
)

# 흔한 타임스탬프 형식: 2024-01-02 03:04:05(.123), 2024-01-02T03:04:05Z, 2024/01/02 03:04:05
TIMESTAMP_PATTERN = re.compile(
    r"(\d{4})[-/](\d{2})[-/](\d{2})[ T](\d{2}):(\d{2}):(\d{2})(?:[.,](\d{1,6}))?"
)


@dataclass(frozen=True)
class LogLine:
    """파싱된 로그 한 줄."""

    number: int  # 1부터 시작하는 줄 번호
    text: str
    level: str | None = None
    timestamp: datetime | None = None


def normalize_level(name: str) -> str | None:
    """레벨 이름(별칭 포함)을 표준 이름으로 바꾼다. 모르면 None."""
    return LEVEL_ALIASES.get(name.upper())


def parse_level(text: str) -> str | None:
    """줄에서 처음 나오는 레벨 키워드를 찾는다.

    앞부분(대략 헤더 영역)에서 대문자로 쓰인 레벨을 우선한다.
    """
    for match in LEVEL_PATTERN.finditer(text):
        word = match.group(1)
        # "error" 같은 소문자 일반 단어 오탐을 줄이기 위해 대문자만 인정
        if word.isupper():
            return LEVEL_ALIASES[word]
    return None


def parse_timestamp(text: str) -> datetime | None:
    """줄에서 처음 나오는 타임스탬프를 datetime으로 돌려준다."""
    match = TIMESTAMP_PATTERN.search(text)
    if not match:
        return None
    year, month, day, hour, minute, second, fraction = match.groups()
    microsecond = int((fraction or "0").ljust(6, "0")[:6])
    try:
        return datetime(
            int(year), int(month), int(day), int(hour), int(minute), int(second), microsecond
        )
    except ValueError:
        return None


def parse_timestamp_arg(value: str) -> datetime:
    """CLI 인자로 받은 시간 문자열을 datetime으로 바꾼다.

    '2024-01-02', '2024-01-02 03:04', '2024-01-02T03:04:05' 등을 허용한다.
    """
    cleaned = value.strip().replace("/", "-")
    try:
        return datetime.fromisoformat(cleaned)
    except ValueError as error:
        raise ValueError(f"시간 형식을 알 수 없습니다: {value}") from error


def parse_line(number: int, text: str) -> LogLine:
    """한 줄을 LogLine으로 만든다."""
    return LogLine(
        number=number,
        text=text,
        level=parse_level(text),
        timestamp=parse_timestamp(text),
    )


# 앞 줄에 이어지는 줄(스택 트레이스 등)로 보는 패턴
CONTINUATION_PATTERN = re.compile(
    r"^(?:\s+\S|Traceback \(most recent call last\)|Caused by:|\.\.\. \d+ more)"
)


def is_continuation(text: str) -> bool:
    """앞 줄 메시지에 이어지는 줄인지 판단한다.

    들여쓰기로 시작하는 줄과 흔한 스택 트레이스 머리말만 이어지는 줄로 본다.
    '[C] ...'처럼 줄 첫머리부터 시작하는 줄은 새 메시지로 본다.
    """
    return bool(CONTINUATION_PATTERN.match(text))


def parse_lines(lines) -> list[LogLine]:
    """여러 줄을 파싱한다.

    시간이 없는 줄은 바로 위 줄의 시간을 이어받는다 (시간 범위 필터용).
    레벨은 스택 트레이스처럼 앞 줄에 이어지는 줄(is_continuation)만 이어받고,
    그 밖의 줄은 그 줄에 쓰인 레벨만 가진다.
    """
    result: list[LogLine] = []
    last_level: str | None = None
    last_timestamp: datetime | None = None
    for index, text in enumerate(lines, start=1):
        level = parse_level(text)
        timestamp = parse_timestamp(text)
        if timestamp is not None:
            last_timestamp = timestamp
        if level is None and is_continuation(text):
            level = last_level
        else:
            last_level = level  # 새 메시지: 레벨 상속을 여기서 끊는다
        result.append(
            LogLine(
                number=index,
                text=text,
                level=level,
                timestamp=timestamp if timestamp is not None else last_timestamp,
            )
        )
    return result

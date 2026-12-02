"""로그 통계: 레벨별 개수, 시간 범위, 자주 나오는 메시지, 시간대별 분포."""

from __future__ import annotations

import re
from collections import Counter
from dataclasses import dataclass, field
from datetime import datetime
from typing import Iterable

from .parser import LEVEL_ORDER, TIMESTAMP_PATTERN, LEVEL_PATTERN, LogLine

# 메시지를 묶을 때 바뀌는 값(숫자, 16진수, IP 등)을 가리는 패턴
_VARIABLE_PATTERNS = [
    (re.compile(r"\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b"), "<IP>"),
    (re.compile(r"\b0x[0-9a-fA-F]+\b"), "<HEX>"),
    (re.compile(r"\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b"), "<UUID>"),
    (re.compile(r"\d+"), "<N>"),
]


def normalize_message(text: str) -> str:
    """시간·레벨을 떼고 변하는 값을 가려서 비슷한 메시지를 하나로 묶는다."""
    message = TIMESTAMP_PATTERN.sub("", text, count=1)
    message = LEVEL_PATTERN.sub("", message, count=1)
    for pattern, placeholder in _VARIABLE_PATTERNS:
        message = pattern.sub(placeholder, message)
    # 남은 괄호·구분자와 공백 정리
    message = re.sub(r"^[\s\[\]\(\)\-:|,]+", "", message)
    return re.sub(r"\s+", " ", message).strip()


@dataclass
class LogStats:
    """통계 결과."""

    total_lines: int = 0
    level_counts: Counter = field(default_factory=Counter)
    first_time: datetime | None = None
    last_time: datetime | None = None
    top_messages: list[tuple[str, int]] = field(default_factory=list)
    per_hour: Counter = field(default_factory=Counter)  # 'YYYY-MM-DD HH' -> 개수


def compute_stats(lines: Iterable[LogLine], *, top: int = 10) -> LogStats:
    """줄 목록으로 통계를 계산한다.

    자주 나오는 메시지는 WARNING 이상 레벨에서 센다 (없으면 전체).
    """
    stats = LogStats()
    message_counter: Counter = Counter()
    fallback_counter: Counter = Counter()
    for line in lines:
        stats.total_lines += 1
        # 스택 트레이스처럼 레벨을 이어받은 줄도 그 레벨로 센다
        stats.level_counts[line.level or "UNKNOWN"] += 1
        if line.timestamp is not None:
            if stats.first_time is None or line.timestamp < stats.first_time:
                stats.first_time = line.timestamp
            if stats.last_time is None or line.timestamp > stats.last_time:
                stats.last_time = line.timestamp
            stats.per_hour[line.timestamp.strftime("%Y-%m-%d %H")] += 1
        message = normalize_message(line.text)
        if message:
            fallback_counter[message] += 1
            if line.level is not None and LEVEL_ORDER[line.level] >= LEVEL_ORDER["WARNING"]:
                message_counter[message] += 1
    counter = message_counter or fallback_counter
    stats.top_messages = counter.most_common(top)
    return stats


def format_stats(stats: LogStats) -> str:
    """통계를 사람이 읽기 좋은 문자열로 만든다."""
    lines = [f"전체 줄 수: {stats.total_lines}"]
    if stats.first_time and stats.last_time:
        lines.append(f"시간 범위: {stats.first_time} ~ {stats.last_time} ({stats.last_time - stats.first_time})")
    lines.append("")
    lines.append("레벨별 개수:")
    order = list(LEVEL_ORDER) + ["UNKNOWN"]
    for level in order:
        count = stats.level_counts.get(level, 0)
        if count:
            ratio = count / stats.total_lines * 100 if stats.total_lines else 0
            lines.append(f"  {level:<9} {count:>8}  ({ratio:5.1f}%)")
    if stats.top_messages:
        lines.append("")
        lines.append("자주 나온 메시지:")
        for message, count in stats.top_messages:
            lines.append(f"  {count:>6}  {message}")
    if len(stats.per_hour) > 1:
        lines.append("")
        lines.append("시간대별 줄 수:")
        peak = max(stats.per_hour.values())
        for hour in sorted(stats.per_hour):
            count = stats.per_hour[hour]
            bar = "#" * max(1, round(count / peak * 30))
            lines.append(f"  {hour}시 {count:>7} {bar}")
    return "\n".join(lines)

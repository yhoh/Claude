"""로그 줄 필터링: 포함/제외 패턴, 레벨, 시간 범위, 앞뒤 문맥."""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from datetime import datetime
from typing import Iterable, Iterator

from .parser import LEVEL_ORDER, LogLine, normalize_level


def compile_pattern(pattern: str, *, regex: bool, ignore_case: bool) -> re.Pattern[str]:
    """패턴 문자열을 정규식으로 컴파일한다. regex=False면 일반 문자열로 취급."""
    flags = re.IGNORECASE if ignore_case else 0
    source = pattern if regex else re.escape(pattern)
    try:
        return re.compile(source, flags)
    except re.error as error:
        raise ValueError(f"잘못된 정규식입니다: {pattern} ({error})") from error


@dataclass
class FilterOptions:
    """필터 조건 모음. 비어 있는 조건은 적용하지 않는다."""

    include: list[re.Pattern[str]] = field(default_factory=list)  # 하나라도 맞으면 통과
    exclude: list[re.Pattern[str]] = field(default_factory=list)  # 하나라도 맞으면 제외
    levels: set[str] | None = None  # 정확히 이 레벨들만
    min_level: str | None = None  # 이 레벨 이상만
    since: datetime | None = None
    until: datetime | None = None
    invert: bool = False  # include 조건 결과를 뒤집는다 (grep -v). include가 없으면 무시


def parse_levels(value: str) -> set[str]:
    """'error,warn' 같은 문자열을 표준 레벨 집합으로 바꾼다."""
    result = set()
    for name in value.split(","):
        name = name.strip()
        if not name:
            continue
        level = normalize_level(name)
        if level is None:
            raise ValueError(f"알 수 없는 레벨입니다: {name}")
        result.add(level)
    return result


def matches(line: LogLine, options: FilterOptions) -> bool:
    """한 줄이 모든 조건을 만족하는지 검사한다."""
    if options.include:
        hit = any(pattern.search(line.text) for pattern in options.include)
        if hit == options.invert:
            return False

    if any(pattern.search(line.text) for pattern in options.exclude):
        return False

    if options.levels is not None and line.level not in options.levels:
        return False

    if options.min_level is not None:
        if line.level is None or LEVEL_ORDER[line.level] < LEVEL_ORDER[options.min_level]:
            return False

    if options.since is not None or options.until is not None:
        if line.timestamp is None:
            return False
        if options.since is not None and line.timestamp < options.since:
            return False
        if options.until is not None and line.timestamp > options.until:
            return False

    return True


@dataclass(frozen=True)
class OutputLine:
    """출력할 줄. is_match=False면 문맥(앞뒤) 줄이다."""

    line: LogLine
    is_match: bool


SEPARATOR = None  # 문맥 묶음 사이 구분선을 나타내는 표식


def filter_lines(
    lines: Iterable[LogLine],
    options: FilterOptions,
    *,
    before: int = 0,
    after: int = 0,
    max_count: int | None = None,
) -> Iterator[OutputLine | None]:
    """조건에 맞는 줄과 앞뒤 문맥 줄을 돌려준다.

    서로 떨어진 묶음 사이에는 SEPARATOR(None)를 넣는다 (grep의 '--'와 같음).
    """
    all_lines = list(lines)
    selected: dict[int, bool] = {}  # 인덱스 -> 매치 여부
    match_count = 0
    for index, line in enumerate(all_lines):
        if not matches(line, options):
            continue
        match_count += 1
        start = max(0, index - before)
        end = min(len(all_lines), index + after + 1)
        for context_index in range(start, end):
            selected.setdefault(context_index, False)
        selected[index] = True
        if max_count is not None and match_count >= max_count:
            break

    previous_index: int | None = None
    use_separator = before > 0 or after > 0
    for index in sorted(selected):
        if use_separator and previous_index is not None and index != previous_index + 1:
            yield SEPARATOR
        yield OutputLine(all_lines[index], selected[index])
        previous_index = index

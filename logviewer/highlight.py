"""ANSI 색상으로 문자열을 강조한다."""

from __future__ import annotations

import os
import re
import sys
from dataclasses import dataclass

RESET = "\033[0m"

# 사용할 수 있는 색 이름 -> ANSI 코드
COLORS = {
    "black": "30",
    "red": "31",
    "green": "32",
    "yellow": "33",
    "blue": "34",
    "magenta": "35",
    "cyan": "36",
    "white": "37",
    "gray": "90",
    "bright_red": "91",
    "bright_green": "92",
    "bright_yellow": "93",
    "bright_blue": "94",
    "bright_magenta": "95",
    "bright_cyan": "96",
}

# 색을 지정하지 않은 강조 패턴에 차례로 배정할 색 (반전 배경으로 눈에 잘 띄게)
DEFAULT_CYCLE = ("yellow", "cyan", "magenta", "green", "blue", "red")

# 레벨별 기본 색
LEVEL_COLORS = {
    "TRACE": "gray",
    "DEBUG": "gray",
    "INFO": "green",
    "WARNING": "yellow",
    "ERROR": "red",
    "CRITICAL": "bright_red",
}


def style(text: str, color: str, *, bold: bool = False, background: bool = False) -> str:
    """텍스트에 ANSI 색을 입힌다."""
    code = COLORS[color]
    if background:
        # 전경색 코드(3x/9x)를 배경색 코드(4x/10x)로 바꾸고 글자는 검정
        code = str(int(code) + 10) + ";30"
    if bold:
        code = "1;" + code
    return f"\033[{code}m{text}{RESET}"


@dataclass(frozen=True)
class HighlightRule:
    """강조 규칙: 패턴과 색."""

    pattern: re.Pattern[str]
    color: str


def parse_highlight_arg(value: str) -> tuple[str, str | None]:
    """'패턴=색' 형식을 (패턴, 색)으로 나눈다. 색이 없으면 None.

    마지막 '='의 오른쪽이 알려진 색 이름일 때만 색으로 인정한다.
    """
    if "=" in value:
        pattern, _, color = value.rpartition("=")
        if color.lower() in COLORS and pattern:
            return pattern, color.lower()
    return value, None


def build_rules(
    specs: list[str], *, regex: bool, ignore_case: bool
) -> list[HighlightRule]:
    """CLI 인자 목록으로 강조 규칙을 만든다."""
    rules = []
    flags = re.IGNORECASE if ignore_case else 0
    for index, spec in enumerate(specs):
        pattern_text, color = parse_highlight_arg(spec)
        source = pattern_text if regex else re.escape(pattern_text)
        try:
            pattern = re.compile(source, flags)
        except re.error as error:
            raise ValueError(f"잘못된 정규식입니다: {pattern_text} ({error})") from error
        rules.append(HighlightRule(pattern, color or DEFAULT_CYCLE[index % len(DEFAULT_CYCLE)]))
    return rules


def find_spans(text: str, rules: list[HighlightRule]) -> list[tuple[int, int, str]]:
    """규칙에 맞는 구간을 (시작, 끝, 색) 목록으로 돌려준다. 구간끼리 겹치지 않는다.

    여러 규칙이 겹치면 먼저 시작하는 것, 같으면 앞 규칙이 이긴다.
    """
    spans: list[tuple[int, int, str]] = []
    for rule in rules:
        for match in rule.pattern.finditer(text):
            if match.start() != match.end():  # 빈 매치는 무시
                spans.append((match.start(), match.end(), rule.color))
    # 시작 위치 순서로 정렬하되, 같은 위치면 규칙 순서(안정 정렬) 유지
    spans.sort(key=lambda span: span[0])
    result = []
    cursor = 0
    for start, end, color in spans:
        if start < cursor:
            continue  # 이미 칠한 부분과 겹치면 건너뜀
        result.append((start, end, color))
        cursor = end
    return result


def highlight(text: str, rules: list[HighlightRule]) -> str:
    """규칙에 맞는 부분에 ANSI 색을 입힌다."""
    spans = find_spans(text, rules) if rules else []
    if not spans:
        return text
    pieces = []
    cursor = 0
    for start, end, color in spans:
        pieces.append(text[cursor:start])
        pieces.append(style(text[start:end], color, bold=True, background=True))
        cursor = end
    pieces.append(text[cursor:])
    return "".join(pieces)


def color_level(text: str, level: str | None) -> str:
    """줄 전체를 레벨 색으로 칠한다 (이미 강조된 부분 뒤에서 색을 되살린다)."""
    if level is None or level not in LEVEL_COLORS:
        return text
    code = COLORS[LEVEL_COLORS[level]]
    prefix = f"\033[{code}m"
    # 강조 구간이 끝나며 RESET되면 다시 레벨 색으로 돌아가게 한다
    return prefix + text.replace(RESET, RESET + prefix) + RESET


def should_use_color(mode: str, stream=None) -> bool:
    """--color 옵션(auto/always/never)과 환경에 따라 색 사용 여부를 정한다."""
    if mode == "always":
        return True
    if mode == "never":
        return False
    if os.environ.get("NO_COLOR"):
        return False
    stream = stream or sys.stdout
    return hasattr(stream, "isatty") and stream.isatty()


def strip_ansi(text: str) -> str:
    """ANSI 코드를 제거한다 (테스트·비교용)."""
    return re.sub(r"\033\[[0-9;]*m", "", text)

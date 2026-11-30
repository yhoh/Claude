"""GUI 화면에 보여 줄 내용을 계산한다 (tkinter 없이 테스트할 수 있도록 분리)."""

from __future__ import annotations

from dataclasses import dataclass, field

from .filters import SEPARATOR, FilterOptions, compile_pattern, filter_lines
from .highlight import COLORS, HighlightRule, build_rules, find_spans
from .parser import LEVEL_ORDER, LogLine, parse_timestamp_arg

# 레벨 체크박스에 쓰는 '레벨 없음' 표식
NO_LEVEL = "NONE"
ALL_LEVEL_CHOICES = tuple(LEVEL_ORDER) + (NO_LEVEL,)


@dataclass
class ViewSettings:
    """화면 위쪽 입력란의 값."""

    include: str = ""
    exclude: str = ""
    regex: bool = False
    ignore_case: bool = True
    invert: bool = False
    levels: set[str] = field(default_factory=lambda: set(ALL_LEVEL_CHOICES))
    since: str = ""
    until: str = ""
    context: int = 0
    highlights: list[tuple[str, str]] = field(default_factory=list)  # (패턴, 색 이름)


@dataclass(frozen=True)
class RenderedLine:
    """화면에 그릴 한 줄."""

    number: int
    text: str
    level: str | None
    is_match: bool
    spans: list[tuple[int, int, str]]  # 강조 구간 (시작, 끝, 색 이름)


@dataclass
class ViewResult:
    """필터 결과. rows의 None은 문맥 묶음 사이 구분선이다."""

    rows: list[RenderedLine | None]
    match_count: int
    total_count: int
    matched_lines: list[LogLine]


def build_filter_options(settings: ViewSettings) -> FilterOptions:
    """입력값으로 필터 조건을 만든다. 잘못된 값이면 ValueError."""
    compile_args = {"regex": settings.regex, "ignore_case": settings.ignore_case}
    options = FilterOptions(invert=settings.invert)
    if settings.include.strip():
        options.include = [compile_pattern(settings.include.strip(), **compile_args)]
    if settings.exclude.strip():
        options.exclude = [compile_pattern(settings.exclude.strip(), **compile_args)]
    chosen = set(settings.levels)
    if not chosen:
        raise ValueError("레벨을 하나 이상 선택하세요")
    if chosen != set(ALL_LEVEL_CHOICES):
        # 모든 레벨을 고르면 필터하지 않는다
        options.levels = {None if level == NO_LEVEL else level for level in chosen}
    if settings.since.strip():
        options.since = parse_timestamp_arg(settings.since)
    if settings.until.strip():
        options.until = parse_timestamp_arg(settings.until)
    return options


def build_highlight_rules(settings: ViewSettings) -> list[HighlightRule]:
    """강조 목록으로 규칙을 만든다."""
    specs = []
    for pattern, color in settings.highlights:
        if color not in COLORS:
            raise ValueError(f"알 수 없는 색입니다: {color}")
        specs.append(f"{pattern}={color}")
    return build_rules(specs, regex=settings.regex, ignore_case=settings.ignore_case)


def build_view(lines: list[LogLine], settings: ViewSettings) -> ViewResult:
    """줄 목록에 필터와 강조를 적용한 결과를 만든다."""
    options = build_filter_options(settings)
    rules = build_highlight_rules(settings)
    context = max(0, settings.context)
    rows: list[RenderedLine | None] = []
    matched: list[LogLine] = []
    for item in filter_lines(lines, options, before=context, after=context):
        if item is SEPARATOR:
            rows.append(None)
            continue
        line = item.line
        if item.is_match:
            matched.append(line)
        rows.append(
            RenderedLine(
                number=line.number,
                text=line.text,
                level=line.level,
                is_match=item.is_match,
                spans=find_spans(line.text, rules) if rules else [],
            )
        )
    return ViewResult(rows=rows, match_count=len(matched), total_count=len(lines), matched_lines=matched)


def has_search_criteria(settings: ViewSettings) -> bool:
    """검색(필터) 조건이 하나라도 있는지 본다. 강조와 앞뒤 줄 수는 조건이 아니다."""
    return bool(
        settings.include.strip()
        or settings.exclude.strip()
        or settings.since.strip()
        or settings.until.strip()
        or set(settings.levels) != set(ALL_LEVEL_CHOICES)
    )


def build_full_view(lines: list[LogLine], settings: ViewSettings) -> ViewResult:
    """필터 없이 전체 줄에 강조만 적용한 결과 (창 A용)."""
    full_settings = ViewSettings(
        regex=settings.regex,
        ignore_case=settings.ignore_case,
        highlights=list(settings.highlights),
    )
    return build_view(lines, full_settings)


def export_text(result: ViewResult) -> str:
    """필터 결과를 파일로 저장할 문자열로 만든다."""
    parts = []
    for row in result.rows:
        parts.append("--" if row is None else row.text)
    return "\n".join(parts) + ("\n" if parts else "")

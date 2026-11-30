"""view (GUI 화면 로직) 테스트."""

import pytest

from logviewer.parser import parse_lines
from logviewer.view import NO_LEVEL, ViewSettings, build_view, export_text

SAMPLE = parse_lines([
    "2024-01-01 10:00:00 INFO server started",
    "2024-01-01 10:00:05 DEBUG config loaded",
    "2024-01-01 10:01:00 WARN disk usage 85%",
    "2024-01-01 10:02:00 ERROR connection refused db01",
    "  at Connection.open",
    "2024-01-01 10:03:00 INFO request /api/users",
    "plain line",
])


def numbers(result):
    return [row.number if row is not None else "--" for row in result.rows]


def test_default_shows_everything():
    result = build_view(SAMPLE, ViewSettings())
    assert numbers(result) == [1, 2, 3, 4, 5, 6, 7]
    assert result.match_count == 7 and result.total_count == 7


def test_include_is_case_insensitive_by_default():
    result = build_view(SAMPLE, ViewSettings(include="DB01"))
    assert numbers(result) == [4]


def test_exclude_and_invert():
    assert numbers(build_view(SAMPLE, ViewSettings(exclude="info"))) == [2, 3, 4, 5, 7]
    assert numbers(build_view(SAMPLE, ViewSettings(include="info", invert=True))) == [2, 3, 4, 5, 7]


def test_levels():
    settings = ViewSettings(levels={"ERROR", "WARNING"})
    assert numbers(build_view(SAMPLE, settings)) == [3, 4, 5]
    # '레벨 없음'을 고르면 레벨을 이어받지 못한 줄도 나온다
    first_line_none = parse_lines(["no level", "2024-01-01 10:00:00 INFO x"])
    assert numbers(build_view(first_line_none, ViewSettings(levels={NO_LEVEL}))) == [1]
    with pytest.raises(ValueError):
        build_view(SAMPLE, ViewSettings(levels=set()))


def test_time_range_and_context():
    settings = ViewSettings(since="2024-01-01 10:02", until="2024-01-01 10:02:59", context=1)
    result = build_view(SAMPLE, settings)
    assert numbers(result) == [3, 4, 5, 6]
    assert [row.is_match for row in result.rows] == [False, True, True, False]


def test_highlight_spans():
    settings = ViewSettings(highlights=[("refused", "red"), ("DB0", "yellow")])
    row = build_view(SAMPLE, settings).rows[3]
    text = row.text
    assert [(text[s:e], color) for s, e, color in row.spans] == [("refused", "red"), ("db0", "yellow")]


def test_bad_input():
    with pytest.raises(ValueError):
        build_view(SAMPLE, ViewSettings(include="(", regex=True))
    with pytest.raises(ValueError):
        build_view(SAMPLE, ViewSettings(since="어제"))
    with pytest.raises(ValueError):
        build_view(SAMPLE, ViewSettings(highlights=[("x", "pink")]))


def test_export_text():
    result = build_view(SAMPLE, ViewSettings(include="DEBUG|users", regex=True, context=0))
    assert export_text(result) == (
        "2024-01-01 10:00:05 DEBUG config loaded\n2024-01-01 10:03:00 INFO request /api/users\n"
    )
    result = build_view(SAMPLE, ViewSettings(include="DEBUG|users", regex=True, context=1))
    assert "--" in export_text(result).splitlines()


def test_has_search_criteria():
    from logviewer.view import has_search_criteria

    assert not has_search_criteria(ViewSettings())
    assert not has_search_criteria(ViewSettings(context=3, highlights=[("x", "red")]))
    assert has_search_criteria(ViewSettings(include="db"))
    assert has_search_criteria(ViewSettings(levels={"ERROR"}))
    assert has_search_criteria(ViewSettings(since="2024-01-01"))


def test_build_full_view_ignores_filter_but_keeps_highlight():
    from logviewer.view import build_full_view

    settings = ViewSettings(include="db01", levels={"ERROR"}, highlights=[("INFO", "green")])
    result = build_full_view(SAMPLE, settings)
    assert numbers(result) == [1, 2, 3, 4, 5, 6, 7]
    assert result.rows[0].spans == [(20, 24, "green")]

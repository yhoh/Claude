"""filters 테스트."""

from datetime import datetime

import pytest

from logviewer.filters import (
    SEPARATOR,
    FilterOptions,
    compile_pattern,
    filter_lines,
    parse_levels,
)
from logviewer.parser import parse_lines

SAMPLE = [
    "2024-01-01 10:00:00 INFO server started",
    "2024-01-01 10:00:05 DEBUG config loaded",
    "2024-01-01 10:01:00 WARN disk usage 85%",
    "2024-01-01 10:02:00 ERROR connection refused db01",
    "  at Connection.open",
    "2024-01-01 10:03:00 INFO request /api/users",
    "2024-01-01 10:04:00 ERROR timeout db02",
]


def numbers(results):
    return [item.line.number if item is not SEPARATOR else "--" for item in results]


def run(options, **kwargs):
    return numbers(filter_lines(parse_lines(SAMPLE), options, **kwargs))


def test_no_filter_returns_all():
    assert run(FilterOptions()) == [1, 2, 3, 4, 5, 6, 7]


def test_include_plain_text_case():
    pattern = compile_pattern("DB0", regex=False, ignore_case=True)
    assert run(FilterOptions(include=[pattern])) == [4, 7]
    pattern = compile_pattern("DB0", regex=False, ignore_case=False)
    assert run(FilterOptions(include=[pattern])) == []


def test_include_regex_and_exclude():
    include = compile_pattern(r"db0\d", regex=True, ignore_case=False)
    exclude = compile_pattern("timeout", regex=False, ignore_case=False)
    assert run(FilterOptions(include=[include], exclude=[exclude])) == [4]


def test_plain_text_escapes_special_chars():
    pattern = compile_pattern("85%", regex=False, ignore_case=False)
    assert run(FilterOptions(include=[pattern])) == [3]
    assert compile_pattern("a.b", regex=False, ignore_case=False).search("axb") is None


def test_invalid_regex():
    with pytest.raises(ValueError):
        compile_pattern("(", regex=True, ignore_case=False)


def test_invert():
    pattern = compile_pattern("INFO", regex=False, ignore_case=False)
    assert run(FilterOptions(include=[pattern], invert=True)) == [2, 3, 4, 5, 7]


def test_levels_and_min_level():
    assert run(FilterOptions(levels=parse_levels("error"))) == [4, 5, 7]
    assert run(FilterOptions(min_level="WARNING")) == [3, 4, 5, 7]
    with pytest.raises(ValueError):
        parse_levels("loud")


def test_time_range():
    options = FilterOptions(
        since=datetime(2024, 1, 1, 10, 1), until=datetime(2024, 1, 1, 10, 3)
    )
    assert run(options) == [3, 4, 5, 6]


def test_context_and_separator():
    pattern = compile_pattern("DEBUG|timeout", regex=True, ignore_case=False)
    results = list(filter_lines(parse_lines(SAMPLE), FilterOptions(include=[pattern]), before=1, after=1))
    assert numbers(results) == [1, 2, 3, "--", 6, 7]
    assert [item.is_match for item in results if item is not SEPARATOR] == [
        False, True, False, False, True,
    ]


def test_max_count():
    assert run(FilterOptions(levels={"ERROR"}), max_count=1) == [4]

"""highlight 테스트."""

import pytest

from logviewer.highlight import (
    RESET,
    build_rules,
    color_level,
    highlight,
    parse_highlight_arg,
    should_use_color,
    strip_ansi,
    style,
)


def test_parse_highlight_arg():
    assert parse_highlight_arg("timeout=red") == ("timeout", "red")
    assert parse_highlight_arg("timeout") == ("timeout", None)
    # 색 이름이 아니면 '='도 패턴의 일부
    assert parse_highlight_arg("user=admin") == ("user=admin", None)
    assert parse_highlight_arg("a=b=Green") == ("a=b", "green")


def test_highlight_wraps_matches():
    rules = build_rules(["db0", "timeout=red"], regex=False, ignore_case=False)
    result = highlight("timeout on db01", rules)
    assert strip_ansi(result) == "timeout on db01"
    assert style("timeout", "red", bold=True, background=True) in result
    assert style("db0", "yellow", bold=True, background=True) in result


def test_default_color_cycle():
    rules = build_rules(["a", "b", "c"], regex=False, ignore_case=False)
    assert [rule.color for rule in rules] == ["yellow", "cyan", "magenta"]


def test_ignore_case_and_regex():
    rules = build_rules([r"err\w*"], regex=True, ignore_case=True)
    result = highlight("ERROR and error", rules)
    assert result.count(RESET) == 2


def test_overlap_first_wins():
    rules = build_rules(["connection", "connect=red"], regex=False, ignore_case=False)
    result = highlight("connection", rules)
    assert result == style("connection", "yellow", bold=True, background=True)


def test_no_rules_or_no_match():
    assert highlight("plain", []) == "plain"
    rules = build_rules(["zzz"], regex=False, ignore_case=False)
    assert highlight("plain", rules) == "plain"


def test_invalid_regex():
    with pytest.raises(ValueError):
        build_rules(["("], regex=True, ignore_case=False)


def test_color_level():
    assert color_level("x", None) == "x"
    colored = color_level("boom", "ERROR")
    assert colored.startswith("\033[31m") and strip_ansi(colored) == "boom"


def test_should_use_color(monkeypatch):
    assert should_use_color("always") is True
    assert should_use_color("never") is False
    monkeypatch.setenv("NO_COLOR", "1")
    assert should_use_color("auto") is False

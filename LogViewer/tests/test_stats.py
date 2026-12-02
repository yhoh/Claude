"""stats 테스트."""

from datetime import datetime

from logviewer.parser import parse_lines
from logviewer.stats import compute_stats, format_stats, normalize_message

SAMPLE = [
    "2024-01-01 10:00:00 INFO server started",
    "2024-01-01 10:01:00 ERROR connection refused 10.0.0.1:5432",
    "2024-01-01 10:30:00 ERROR connection refused 10.0.0.2:5432",
    "2024-01-01 11:00:00 WARN retry 3 of 5",
    "plain line without anything",
]


def test_normalize_message():
    assert normalize_message("2024-01-01 10:01:00 ERROR connection refused 10.0.0.1:5432") == (
        "connection refused <IP>"
    )
    assert normalize_message("[WARN] retry 3 of 5") == "retry <N> of <N>"


def test_compute_stats():
    stats = compute_stats(parse_lines(SAMPLE))
    assert stats.total_lines == 5
    # 들여쓰기 없는 마지막 줄은 위 줄의 레벨을 이어받지 않는다
    assert stats.level_counts == {"INFO": 1, "ERROR": 2, "WARNING": 1, "UNKNOWN": 1}
    assert stats.first_time == datetime(2024, 1, 1, 10, 0)
    assert stats.last_time == datetime(2024, 1, 1, 11, 0)
    assert stats.top_messages[0] == ("connection refused <IP>", 2)
    assert stats.per_hour == {"2024-01-01 10": 3, "2024-01-01 11": 2}  # 시간은 이어받는다


def test_unknown_level_and_fallback_messages():
    stats = compute_stats(parse_lines(["hello 1", "hello 2"]))
    assert stats.level_counts == {"UNKNOWN": 2}
    assert stats.top_messages == [("hello <N>", 2)]


def test_format_stats():
    text = format_stats(compute_stats(parse_lines(SAMPLE)))
    assert "전체 줄 수: 5" in text
    assert "ERROR" in text and "connection refused <IP>" in text
    assert "시간대별 줄 수" in text


def test_empty():
    assert "전체 줄 수: 0" in format_stats(compute_stats([]))

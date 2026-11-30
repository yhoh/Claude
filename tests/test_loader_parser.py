"""loader / parser 테스트."""

from datetime import datetime

import pytest

from logviewer.loader import UnsupportedFileError, read_lines, validate_path
from logviewer.parser import parse_level, parse_lines, parse_timestamp, parse_timestamp_arg


def test_read_log_and_txt(tmp_path):
    for suffix in (".log", ".txt", ".LOG"):
        file_path = tmp_path / f"sample{suffix}"
        file_path.write_text("첫 줄\r\n둘째 줄\n", encoding="utf-8")
        assert list(read_lines(file_path)) == ["첫 줄", "둘째 줄"]


def test_reject_other_extension(tmp_path):
    file_path = tmp_path / "data.csv"
    file_path.write_text("a,b\n")
    with pytest.raises(UnsupportedFileError):
        validate_path(file_path)


def test_missing_file(tmp_path):
    with pytest.raises(FileNotFoundError):
        validate_path(tmp_path / "none.log")


def test_cp949_fallback(tmp_path):
    file_path = tmp_path / "korean.log"
    file_path.write_bytes("오류 발생\n".encode("cp949"))
    assert list(read_lines(file_path)) == ["오류 발생"]


@pytest.mark.parametrize(
    "text, expected",
    [
        ("2024-01-01 10:00:00 INFO started", "INFO"),
        ("[WARN] disk low", "WARNING"),
        ("E/ERR something", "ERROR"),
        ("FATAL crash", "CRITICAL"),
        ("no level here, just an error word", None),
        ("INFORMATION is not a level", None),
    ],
)
def test_parse_level(text, expected):
    assert parse_level(text) == expected


def test_parse_timestamp_formats():
    assert parse_timestamp("2024-01-02 03:04:05 x") == datetime(2024, 1, 2, 3, 4, 5)
    assert parse_timestamp("2024/01/02T03:04:05,123") == datetime(2024, 1, 2, 3, 4, 5, 123000)
    assert parse_timestamp("no time") is None


def test_parse_timestamp_arg():
    assert parse_timestamp_arg("2024-01-02") == datetime(2024, 1, 2)
    assert parse_timestamp_arg("2024/01/02 03:04") == datetime(2024, 1, 2, 3, 4)
    with pytest.raises(ValueError):
        parse_timestamp_arg("어제")


def test_multiline_inherits_level_and_time():
    lines = [
        "2024-01-01 10:00:00 ERROR boom",
        "Traceback (most recent call last):",
        "2024-01-01 10:00:01 INFO ok",
    ]
    parsed = parse_lines(lines)
    assert parsed[1].level == "ERROR"
    assert parsed[1].timestamp == datetime(2024, 1, 1, 10, 0, 0)
    assert parsed[2].level == "INFO"
    assert [line.number for line in parsed] == [1, 2, 3]


def test_level_applies_only_to_its_own_line():
    # 실제 장비 로그 형식: [C-ERR] 다음 줄들은 에러가 아니다
    lines = [
        "[C] 485Wk>oru(1)Loc(10)",
        "[C-ERR] process_rs485_wk.c (1820) Err!oruDevId(1)Loc:10",
        "[C] ReqIRspBdCst",
        "485 TX: A5 AA AA 01 00 0C",
        "(0)485 RX: A5 AA AA 10 00 08",
        "  ORU dev_id = 0x01",
    ]
    assert [line.level for line in parse_lines(lines)] == [None, "ERROR", None, None, None, None]


def test_continuation_lines_inherit_level():
    lines = [
        "2024-01-01 10:00:00 ERROR boom",
        "Traceback (most recent call last):",
        '  File "app.py", line 1, in <module>',
        "\tat com.example.Main.run(Main.java:10)",
        "Caused by: java.io.IOException",
        "... 3 more",
        "next message without level",
    ]
    levels = [line.level for line in parse_lines(lines)]
    assert levels == ["ERROR"] * 6 + [None]

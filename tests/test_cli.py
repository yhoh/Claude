"""cli 테스트."""

import io

import pytest

from logviewer.cli import build_parser, build_filter_options, follow_file, main, Formatter
from logviewer.highlight import strip_ansi

SAMPLE = "\n".join([
    "2024-01-01 10:00:00 INFO server started",
    "2024-01-01 10:00:05 DEBUG config loaded",
    "2024-01-01 10:01:00 WARN disk usage 85%",
    "2024-01-01 10:02:00 ERROR connection refused db01",
    "  at Connection.open",
    "2024-01-01 10:03:00 INFO request /api/users",
    "2024-01-01 10:04:00 ERROR timeout db02",
]) + "\n"


@pytest.fixture
def log_file(tmp_path):
    path = tmp_path / "app.log"
    path.write_text(SAMPLE, encoding="utf-8")
    return path


def run(*argv):
    out = io.StringIO()
    code = main(list(argv), out=out)
    return code, out.getvalue()


def test_show_all_without_color(log_file):
    code, output = run(str(log_file), "--color", "never")
    assert code == 0
    assert output == SAMPLE


def test_grep_line_number(log_file):
    _, output = run(str(log_file), "-e", "db0", "-n", "--color", "never")
    assert output.splitlines() == [
        "4:2024-01-01 10:02:00 ERROR connection refused db01",
        "7:2024-01-01 10:04:00 ERROR timeout db02",
    ]


def test_highlight_with_color(log_file):
    _, output = run(str(log_file), "-H", "timeout=red", "--color", "always")
    assert "\033[1;41;30mtimeout" in output
    assert strip_ansi(output) == SAMPLE


def test_level_and_context(log_file):
    _, output = run(str(log_file), "--min-level", "warn", "-x", "disk", "-B", "1", "-n", "--color", "never")
    lines = output.splitlines()
    assert lines[0].startswith("3-")  # 문맥 줄
    assert lines[1].startswith("4:")
    assert lines[2].startswith("5:")  # 스택 트레이스는 ERROR를 이어받는다
    assert lines[-1].startswith("7:")


def test_time_range_and_tail(log_file):
    _, output = run(str(log_file), "--since", "2024-01-01 10:01", "-t", "2", "--color", "never")
    assert output.splitlines() == [
        "2024-01-01 10:03:00 INFO request /api/users",
        "2024-01-01 10:04:00 ERROR timeout db02",
    ]


def test_count_and_multiple_files(log_file, tmp_path):
    other = tmp_path / "other.txt"
    other.write_text("ERROR one\nINFO two\n", encoding="utf-8")
    _, output = run(str(log_file), str(other), "-l", "error", "-c")
    assert output.splitlines() == [f"{log_file}:3", f"{other}:1"]


def test_stats(log_file):
    _, output = run(str(log_file), "--stats")
    assert "전체 줄 수: 7" in output
    assert "ERROR" in output


def test_errors(tmp_path, log_file, capsys):
    bad = tmp_path / "data.csv"
    bad.write_text("x")
    assert run(str(bad))[0] == 2
    assert run(str(log_file), "-l", "loud")[0] == 2
    assert run(str(log_file), "-e", "(", "-E")[0] == 2
    assert run(str(log_file), "--since", "어제")[0] == 2
    assert "logviewer:" in capsys.readouterr().err


def test_follow_reads_new_lines(log_file):
    args = build_parser().parse_args([str(log_file), "-l", "error", "--color", "never"])
    options = build_filter_options(args)
    formatter = Formatter(args, use_color=False, show_filename=False)
    out = io.StringIO()
    calls = {"count": 0}

    def fake_sleep(_seconds):
        # 첫 대기 때 새 줄을 추가하고, 그다음 대기에서 멈춘다
        calls["count"] += 1
        if calls["count"] == 1:
            with log_file.open("a", encoding="utf-8") as handle:
                handle.write("2024-01-01 10:05:00 INFO fine\n")
                handle.write("2024-01-01 10:06:00 ERROR new failure\n")
                handle.write("  stack frame\n")

    follow_file(
        log_file, args, options, formatter, out,
        should_stop=lambda: calls["count"] >= 2,
        sleep=fake_sleep,
    )
    assert out.getvalue().splitlines() == [
        "2024-01-01 10:06:00 ERROR new failure",
        "  stack frame",
    ]


def test_follow_handles_truncation(log_file):
    args = build_parser().parse_args([str(log_file), "-n", "--color", "never"])
    options = build_filter_options(args)
    formatter = Formatter(args, use_color=False, show_filename=False)
    out = io.StringIO()
    calls = {"count": 0}

    def fake_sleep(_seconds):
        calls["count"] += 1
        if calls["count"] == 1:
            log_file.write_text("short\n", encoding="utf-8")  # 로테이션처럼 파일이 줄어듦

    follow_file(
        log_file, args, options, formatter, out,
        should_stop=lambda: calls["count"] >= 2,
        sleep=fake_sleep,
    )
    assert out.getvalue().splitlines() == ["1:short"]

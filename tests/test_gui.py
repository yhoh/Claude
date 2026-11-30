"""GUI 테스트. tkinter나 화면(디스플레이)이 없으면 건너뛴다."""

import os
import sys

import pytest

tk = pytest.importorskip("tkinter")


@pytest.fixture
def root():
    if sys.platform.startswith("linux") and not os.environ.get("DISPLAY"):
        pytest.skip("디스플레이가 없습니다")
    try:
        window = tk.Tk()
    except tk.TclError as error:
        pytest.skip(f"Tk를 띄울 수 없습니다: {error}")
    window.withdraw()
    yield window
    window.destroy()


@pytest.fixture
def log_file(tmp_path):
    path = tmp_path / "app.log"
    path.write_text(
        "2024-01-01 10:00:00 INFO server started\n"
        "2024-01-01 10:01:00 WARN disk usage 85%\n"
        "2024-01-01 10:02:00 ERROR connection refused db01\n"
        "  at Connection.open\n",
        encoding="utf-8",
    )
    return path


def body_lines(app):
    from logviewer.gui import LINE_NUMBER_WIDTH

    content = app.text.get("1.0", "end-1c")
    return [line[LINE_NUMBER_WIDTH:] for line in content.splitlines()]


def test_open_and_filter(root, log_file):
    from logviewer.gui import LogViewerApp

    app = LogViewerApp(root, initial_file=str(log_file))
    assert len(body_lines(app)) == 4
    assert "app.log" in root.title()
    assert "표시 4 / 전체 4줄" in app.status_var.get()

    app.include_var.set("DB01")
    app.apply_filter()
    assert body_lines(app) == ["2024-01-01 10:02:00 ERROR connection refused db01"]

    app.reset_filter()
    app.level_vars["INFO"].set(False)
    app.apply_filter()
    assert len(body_lines(app)) == 3


def test_highlight_tags(root, log_file):
    from logviewer.gui import LINE_NUMBER_WIDTH, LogViewerApp

    app = LogViewerApp(root, initial_file=str(log_file))
    app.highlight_text_var.set("refused")
    app.highlight_color_var.set("red")
    app.add_highlight()
    ranges = app.text.tag_ranges("hl_red")
    assert len(ranges) == 2
    assert app.text.get(ranges[0], ranges[1]) == "refused"
    assert str(ranges[0]).startswith("3.")
    assert app.text.tag_ranges("level_ERROR")
    app.highlight_list.selection_set(0)
    app.remove_highlight()
    assert not app.text.tag_ranges("hl_red")
    assert LINE_NUMBER_WIDTH > 0


def test_reject_other_extension(root, tmp_path, monkeypatch):
    from logviewer import gui

    errors = []
    monkeypatch.setattr(gui.messagebox, "showerror", lambda *args, **kwargs: errors.append(args))
    bad = tmp_path / "data.csv"
    bad.write_text("x")
    app = gui.LogViewerApp(root)
    assert app.open_file(str(bad)) is False
    assert errors


def test_bad_regex_warns(root, log_file, monkeypatch):
    from logviewer import gui

    warnings = []
    monkeypatch.setattr(gui.messagebox, "showwarning", lambda *args, **kwargs: warnings.append(args))
    app = gui.LogViewerApp(root, initial_file=str(log_file))
    app.regex_var.set(True)
    app.include_var.set("(")
    app.apply_filter()
    assert warnings
    assert len(body_lines(app)) == 4  # 이전 결과 유지


def test_follow_reloads_on_change(root, log_file):
    from logviewer.gui import LogViewerApp

    app = LogViewerApp(root, initial_file=str(log_file))
    app.follow_var.set(True)
    with log_file.open("a", encoding="utf-8") as handle:
        handle.write("2024-01-01 10:03:00 ERROR new failure\n")
    app._follow_tick()
    assert body_lines(app)[-1] == "2024-01-01 10:03:00 ERROR new failure"
    app.follow_var.set(False)
    app._toggle_follow()


def test_save_result(root, log_file, tmp_path, monkeypatch):
    from logviewer import gui

    target = tmp_path / "out.txt"
    monkeypatch.setattr(gui.filedialog, "asksaveasfilename", lambda **kwargs: str(target))
    app = gui.LogViewerApp(root, initial_file=str(log_file))
    app.include_var.set("WARN")
    app.apply_filter()
    app.save_result()
    assert target.read_text(encoding="utf-8") == "2024-01-01 10:01:00 WARN disk usage 85%\n"


def test_stats_window(root, log_file):
    from logviewer.gui import LogViewerApp

    app = LogViewerApp(root, initial_file=str(log_file))
    app.show_stats()
    windows = [child for child in root.winfo_children() if isinstance(child, tk.Toplevel)]
    assert windows

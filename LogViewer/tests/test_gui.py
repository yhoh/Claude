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


def body_lines(app, pane="b"):
    from logviewer.gui import LINE_NUMBER_WIDTH

    text = app.text_b if pane == "b" else app.text_a
    content = text.get("1.0", "end-1c")
    return [line[LINE_NUMBER_WIDTH:] for line in content.splitlines()]


def test_open_and_filter(root, log_file):
    from logviewer.gui import LogViewerApp

    app = LogViewerApp(root, initial_file=str(log_file))
    assert len(body_lines(app, "a")) == 4
    assert "app.log" in root.title()
    assert "전체 4줄" in app.status_var.get()
    assert "검색 조건 없음" in app.status_var.get()
    assert app.result_rows == []  # 검색 전에는 창 B에 안내 문구만

    app.include_var.set("DB01")
    app.apply_filter()
    assert body_lines(app) == ["2024-01-01 10:02:00 ERROR connection refused db01"]
    assert len(body_lines(app, "a")) == 4  # 창 A는 항상 전체
    assert "검색 결과 1줄" in app.status_var.get()
    assert app.text_a.tag_ranges("matched")

    app.reset_filter()
    assert not app.text_a.tag_ranges("matched")
    app.level_vars["INFO"].set(False)
    app.apply_filter()
    assert len(body_lines(app)) == 3


def test_highlight_tags(root, log_file):
    from logviewer.gui import LINE_NUMBER_WIDTH, LogViewerApp

    app = LogViewerApp(root, initial_file=str(log_file))
    app.highlight_text_var.set("refused")
    app.highlight_color_var.set("red")
    app.add_highlight()
    ranges = app.text_a.tag_ranges("hl_red")
    assert len(ranges) == 2
    assert app.text_a.get(ranges[0], ranges[1]) == "refused"
    assert str(ranges[0]).startswith("3.")
    assert app.text_a.tag_ranges("level_ERROR")
    app.include_var.set("refused")
    app.apply_filter()
    assert len(app.text_b.tag_ranges("hl_red")) == 2
    app.highlight_list.selection_set(0)
    app.remove_highlight()
    assert not app.text_a.tag_ranges("hl_red")
    assert not app.text_b.tag_ranges("hl_red")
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
    app.include_var.set("WARN")
    app.apply_filter()
    app.regex_var.set(True)
    app.include_var.set("(")
    app.apply_filter()
    assert warnings
    assert len(body_lines(app)) == 1  # 이전 결과 유지


def test_follow_reloads_on_change(root, log_file):
    from logviewer.gui import LogViewerApp

    app = LogViewerApp(root, initial_file=str(log_file))
    app.follow_var.set(True)
    with log_file.open("a", encoding="utf-8") as handle:
        handle.write("2024-01-01 10:03:00 ERROR new failure\n")
    app._follow_tick()
    assert body_lines(app, "a")[-1] == "2024-01-01 10:03:00 ERROR new failure"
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


def test_click_result_shows_line_in_full_view(root, tmp_path):
    from logviewer.gui import LogViewerApp

    path = tmp_path / "big.log"
    lines = [f"[C] normal line {index}" for index in range(1, 501)]
    lines[399] = "[C-ERR] process_rs485_wk.c (1820) Err!oruDevId(1)Loc:10"
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    root.deiconify()
    root.geometry("1000x700")
    app = LogViewerApp(root, initial_file=str(path))
    app.include_var.set("C-ERR")
    app.context_var.set(1)
    app.apply_filter()
    root.update()

    assert [row.number if row else None for row in app.result_rows] == [399, 400, 401]
    assert app.select_result_row(2) == 400
    root.update()
    current = app.text_a.tag_ranges("current")
    assert str(current[0]) == "400.0"
    assert "C-ERR" in app.text_a.get(current[0], current[1])
    # 창 A가 400번 줄 근처로 스크롤되었는지
    first_visible = int(app.text_a.index("@0,0").split(".")[0])
    assert first_visible < 400 < first_visible + 60
    assert app.text_a.bbox("400.0") is not None
    # 창 B에서도 고른 줄이 표시된다
    assert str(app.text_b.tag_ranges("current")[0]) == "2.0"
    # 범위 밖이나 구분선은 무시
    assert app.select_result_row(99) is None


def test_click_event(root, log_file):
    from logviewer.gui import LogViewerApp

    root.deiconify()
    app = LogViewerApp(root, initial_file=str(log_file))
    app.include_var.set("ERROR")
    app.apply_filter()
    root.update()
    x, y, _width, height = app.text_b.bbox("1.10")
    app.text_b.event_generate("<ButtonRelease-1>", x=x, y=y + height // 2)
    root.update()
    assert str(app.text_a.tag_ranges("current")[0]) == "3.0"

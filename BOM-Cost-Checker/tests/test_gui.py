"""화면 테스트. tkinter나 화면(디스플레이)이 없으면 건너뛴다."""

import os
import sys
import time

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
def app(root, tmp_path):
    from bomcost.gui import PriceDbApp

    return PriceDbApp(root, settings_file=tmp_path / "settings.json")


def wait_update(app, timeout=10):
    deadline = time.time() + timeout
    while app.busy and time.time() < deadline:
        app.root.update()
        time.sleep(0.02)
    assert not app.busy


def test_update_and_lookup(app, report_folder, tmp_path):
    db_path = tmp_path / "prices.db"
    app.folder_var.set(str(report_folder))
    app.db_var.set(str(db_path))
    assert "단가 DB 없음" in app.status_var.get()

    assert app.start_update()
    wait_update(app)
    assert app.last_error is None
    assert app.last_summary.added_files == 3
    assert "입고 기록 6줄" in app.status_var.get()
    assert "새 파일 3개" in app.log.get("1.0", "end")

    app.part_var.set("cl10b104kb8nnnc")
    app.lookup()
    assert len(app.table.get_children()) == 3
    assert "적용 단가(최근): 3.1원" in app.price_var.get()
    # 단가가 없는 2025년 기록은 빨간색(확인 필요)으로 표시된다
    first = app.table.get_children()[0]
    assert app.table.item(first, "tags") == ("issue",)

    # 일부만 맞는 검색
    app.part_var.set("555")
    app.lookup()
    assert len(app.result_rows) == 2
    assert "부품 1종" in app.price_var.get()

    app.part_var.set("없는부품")
    app.lookup()
    assert "입고 기록이 없습니다" in app.price_var.get()


def test_settings_are_remembered(root, report_folder, tmp_path):
    from bomcost.gui import PriceDbApp

    settings = tmp_path / "settings.json"
    app = PriceDbApp(root, settings_file=settings)
    app.folder_var.set(str(report_folder))
    app.db_var.set(str(tmp_path / "prices.db"))
    assert app.start_update()
    wait_update(app)

    again = PriceDbApp(tk.Toplevel(root), settings_file=settings)
    assert again.folder_var.get() == str(report_folder)
    assert again.db_var.get() == str(tmp_path / "prices.db")


def test_update_needs_folder(app):
    assert not app.start_update()
    assert "자재일보 폴더" in app.log.get("1.0", "end")


def test_lookup_without_db(app, tmp_path):
    app.db_var.set(str(tmp_path / "none.db"))
    app.part_var.set("X")
    app.lookup()
    assert "DB 갱신" in app.price_var.get()


def test_format_price():
    from bomcost.gui import format_price

    assert format_price(4490) == "4,490"
    assert format_price(0.55) == "0.55"
    assert format_price(1795.2) == "1,795.2"
    assert format_price(None) == ""
    assert format_price(3.8764044943820224) == "3.88"


def test_format_number():
    from bomcost.gui import format_number

    assert format_number(30360.000000000004) == "30,360"
    assert format_number(296340) == "296,340"
    assert format_number(None) == ""


def table_column(app, index):
    return [app.table.item(item, "values")[index] for item in app.table.get_children()]


def test_sort_by_column(app, report_folder, tmp_path):
    app.folder_var.set(str(report_folder))
    app.db_var.set(str(tmp_path / "prices.db"))
    assert app.start_update()
    wait_update(app)

    app.part_var.set("CL10B104KB8NNNC")
    app.lookup()
    # 처음에는 최근 입고일부터
    assert table_column(app, 0) == ["2025-01-09", "2023-01-04", "2021-01-04"]

    app.sort_by("qty")  # 수량 오름차순 (숫자 크기로)
    assert table_column(app, 2) == ["100", "4,000", "8,000"]
    assert app.table.heading("qty", "text") == "수량 ▲"

    app.sort_by("qty")  # 다시 누르면 내림차순
    assert table_column(app, 2) == ["8,000", "4,000", "100"]
    assert app.table.heading("qty", "text") == "수량 ▼"

    app.sort_by("price")  # 단가가 없는 행은 맨 아래
    assert table_column(app, 3) == ["2.8", "3.1", ""]
    assert app.table.heading("qty", "text") == "수량"
    app.sort_by("price")
    assert table_column(app, 3) == ["3.1", "2.8", ""]

    # 새로 조회해도 고른 정렬이 유지된다
    app.part_var.set("C")
    app.lookup()
    prices = [v for v in table_column(app, 3) if v]
    assert prices == sorted(prices, key=lambda v: float(v.replace(",", "")), reverse=True)


def test_sort_purchases_text_ignores_case():
    from datetime import date

    from bomcost.gui import sort_purchases
    from bomcost.price_db import Purchase

    def make(vendor):
        return Purchase(date(2024, 1, 1), "P", 1, 1, 1.1, vendor, None, None, None, None, "f", 1, [])

    rows = [make("b사"), make(None), make("A사"), make("a2")]
    assert [p.vendor for p in sort_purchases(rows, "vendor", False)] == ["a2", "A사", "b사", None]
    assert [p.vendor for p in sort_purchases(rows, "vendor", True)] == ["b사", "A사", "a2", None]

"""화면 테스트. tkinter나 화면(디스플레이)이 없으면 건너뛴다."""

import gc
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
    gc.collect()  # tkinter 객체는 메인 스레드에서 정리되어야 한다 (다음 테스트의 작업 스레드에서 정리되면 멈춤)


@pytest.fixture
def app(root, tmp_path, fake_rates):
    from bomcost.gui import PriceDbApp

    opened = []
    app = PriceDbApp(root, settings_file=tmp_path / "settings.json", rate_fetcher=fake_rates,
                     series_fetcher=fake_rates.series, file_opener=opened.append,
                     default_db=tmp_path / "local" / "BOMCostChecker" / "단가DB.db")
    app.opened = opened  # 테스트: 실제로 엑셀을 띄우지 않고 연 파일만 기록
    return app


def wait_update(app, timeout=10):
    deadline = time.time() + timeout
    while app.busy and time.time() < deadline:
        app.root.update()
        time.sleep(0.02)
    assert not app.busy


@pytest.fixture
def ready_app(app, report_folder, request_folder, order_folder, tmp_path):
    app.folder_var.set(str(report_folder))
    app.request_folder_var.set(str(request_folder))
    app.order_folder_var.set(str(order_folder))
    app.db_var.set(str(tmp_path / "prices.db"))
    assert app.start_update()
    wait_update(app)
    return app


def test_update_all_folders(ready_app):
    app = ready_app
    assert app.last_error is None
    assert app.last_summaries["자재일보"].added_files == 3
    assert app.last_summaries["물품구매품의서"].added_files == 3
    assert app.last_summaries["발주서"].added_files == 2
    log = app.log.get("1.0", "end")
    assert "[자재일보] 새 파일 3개" in log and "[물품구매품의서] 새 파일 3개" in log
    assert "[발주서] 새 파일 2개" in log
    assert "외화 단가 원화로 바꿈 1개" in log and "외화 단가 원화로 바꿈 2개" in log
    assert "[환율]" in log and "까지 저장됨" in log
    assert "환율" in app.status_var.get() and "까지" in app.status_var.get()
    status = app.status_var.get()
    assert "자재일보: 파일 3개, 6줄" in status and "물품구매품의서: 파일 3개, 4줄" in status
    assert "발주서: 파일 2개, 4줄" in status
    # 상태 줄도 화면 순서(품의서, 자재일보, 발주서)대로
    assert status.index("물품구매품의서") < status.index("자재일보") < status.index("발주서")


def test_result_panes_order(ready_app):
    """결과창: 왼쪽 물품구매품의서, 가운데 자재일보, 오른쪽 발주서."""
    app = ready_app
    titles = [table.frame.cget("text") for table in app.result_tables]
    assert titles == ["물품구매품의서 (구매 품의)", "자재일보 (입고 기록)", "발주서 (발주 품목)"]
    panes = app.request_table.frame.master
    assert [str(p) for p in panes.panes()] == [str(t.frame) for t in app.result_tables]
    # 폴더 줄도 같은 순서: 물품구매품의서, 자재일보, 발주서, 단가 DB 파일
    setup = app.update_button.master.master
    labels = [w.cget("text") for w in sorted(setup.grid_slaves(column=0), key=lambda w: int(w.grid_info()["row"]))
              if w.winfo_class() == "TLabel"]
    assert labels == ["물품구매품의서 폴더", "자재일보 폴더", "발주서 폴더", "단가 DB 파일"]


def test_lookup_fills_order_pane(ready_app):
    app = ready_app
    app.part_var.set("STM32F207VGT6")
    app.lookup()
    # 발주서의 '5.1$'는 발주일(2026-10-15, 목) 환율 1,000.15로 원화로 바꿈
    assert app.order_table.column_values("date") == ["2026-10-15"]
    assert app.order_table.column_values("price") == ["5,100.76"]
    assert app.order_table.column_values("foreign") == ["5.1 USD × 1,000.15 (2026-10-15)"]
    assert app.order_table.column_values("vendor") == ["가짜유통"]
    assert app.order_table.column_values("order_no") == ["PO-20261015"]
    assert "최근 단가: 5,100.76원" in app.order_table.summary_var.get()
    assert "발주 기록 1건" in app.order_table.summary_var.get()

    app.part_var.set("CL10B104KB8NNNC")  # 세 창 모두에 나온다
    app.lookup()
    assert app.request_table.column_values("date") == ["2026-11-16", "2013-05-21"]
    assert app.order_table.column_values("date") == ["2026-10-15"]
    assert app.daily_table.column_values("date") == ["2025-01-09", "2023-01-04", "2021-01-04"]

    app.part_var.set("TLC555CDR")
    app.lookup()
    assert app.order_table.column_values("price") == ["300"]
    assert app.order_table.column_values("vendor") == ["가짜부품"]


def test_open_source_from_order_pane(ready_app, order_folder):
    app = ready_app
    app.part_var.set("TLC555CDR")
    app.lookup()
    app.order_table.open_item("0")
    assert app.opened == [order_folder / "DCDC발주서-가짜회사.xlsx"]
    app.order_folder_var.set("")  # 화면 폴더가 비면 DB 갱신 때 읽은 폴더에서 찾는다
    app.order_table.table.selection_set("0")
    app.order_table.open_selected()
    assert app.opened[-1] == order_folder / "DCDC발주서-가짜회사.xlsx"


def test_lookup_fills_daily_and_request(ready_app):
    app = ready_app
    app.part_var.set("cl10b104kb8nnnc")
    app.lookup()
    # 가운데: 자재일보
    assert app.daily_table.column_values("date") == ["2025-01-09", "2023-01-04", "2021-01-04"]
    assert "최근 단가: 3.1원" in app.daily_table.summary_var.get()
    first = app.daily_table.table.get_children()[0]
    assert app.daily_table.table.item(first, "tags") == ("issue",)  # 단가 없음은 빨간색
    # 왼쪽: 물품구매품의서
    assert app.request_table.column_values("date") == ["2026-11-16", "2013-05-21"]
    assert app.request_table.column_values("distributor") == ["셀파세미컴", "엘텍"]
    assert app.request_table.column_values("project") == ["Cosmos", "준비오지"]
    assert app.request_table.column_values("price") == ["3.5", "3"]
    assert "최근 단가: 3.5원" in app.request_table.summary_var.get()
    assert "셀파세미컴" in app.request_table.summary_var.get()


def test_lookup_only_in_one_side(ready_app):
    app = ready_app
    app.part_var.set("STM32F207VGT6")
    app.lookup()
    assert "입고 기록이 없습니다" in app.daily_table.summary_var.get()
    # 달러 단가는 품의 날짜 환율(테스트: 1,000원)로 원화로 바꿔 보여준다
    # 테스트 환율: 1,000 + 일/100 → 2013-05-21(화)은 1,000.21
    assert app.request_table.column_values("price") == ["4,500.94"]
    assert app.request_table.column_values("foreign") == ["4.5 USD × 1,000.21 (2013-05-21)"]
    assert "쓸 수 있는 단가 없음" in app.request_table.summary_var.get()  # 수량이 없어서

    app.part_var.set("555")  # 일부만 맞는 검색은 양쪽 모두
    app.lookup()
    assert "부품 1종" in app.daily_table.summary_var.get()
    assert app.request_table.column_values("project") == ["RSD100-MAIN / SG100-SUB"]


def test_sort_each_side_separately(ready_app):
    app = ready_app
    app.part_var.set("CL10B104KB8NNNC")
    app.lookup()

    app.daily_table.sort_by("qty")
    assert app.daily_table.column_values("qty") == ["100", "4,000", "8,000"]
    assert app.daily_table.table.heading("qty", "text") == "수량 ▲"
    app.daily_table.sort_by("qty")
    assert app.daily_table.column_values("qty") == ["8,000", "4,000", "100"]

    app.daily_table.sort_by("price")  # 단가가 없는 행은 맨 아래
    assert app.daily_table.column_values("price") == ["2.8", "3.1", ""]

    # 품의서 창 정렬은 자재일보 창과 따로
    app.request_table.sort_by("price")
    assert app.request_table.column_values("price") == ["3", "3.5"]
    assert app.request_table.table.heading("price", "text") == "Unit Price(원) ▲"
    assert app.daily_table.table.heading("price", "text") == "단가(원) ▲"

    # 새로 조회해도 고른 정렬이 유지된다
    app.part_var.set("C")
    app.lookup()
    assert app.request_table.table.heading("price", "text") == "Unit Price(원) ▲"


def test_offline_rate_message(root, request_folder, tmp_path):
    from bomcost.gui import PriceDbApp
    from tests.conftest import FakeRates

    offline = FakeRates(offline=True)
    app = PriceDbApp(root, settings_file=tmp_path / "s.json", rate_fetcher=offline, series_fetcher=offline.series)
    app.request_folder_var.set(str(request_folder))
    app.db_var.set(str(tmp_path / "prices.db"))
    assert app.start_update()
    wait_update(app)
    log = app.log.get("1.0", "end")
    assert "환율을 못 받아와 남은 1개" in log and "환율 오류" in log
    assert "[환율] 받아오지 못함" in log
    app.part_var.set("STM32F207VGT6")
    app.lookup()
    assert app.request_table.column_values("price") == ["4.5$"]
    assert app.request_table.column_values("foreign") == ["4.5 USD (환율 없음)"]


def test_settings_are_remembered(root, report_folder, request_folder, order_folder, tmp_path, fake_rates):
    from bomcost.gui import PriceDbApp

    settings = tmp_path / "settings.json"
    app = PriceDbApp(root, settings_file=settings, rate_fetcher=fake_rates, series_fetcher=fake_rates.series)
    app.folder_var.set(str(report_folder))
    app.request_folder_var.set(str(request_folder))
    app.order_folder_var.set(str(order_folder))
    app.db_var.set(str(tmp_path / "prices.db"))
    assert app.start_update()
    wait_update(app)

    again = PriceDbApp(tk.Toplevel(root), settings_file=settings)
    assert again.folder_var.get() == str(report_folder)
    assert again.request_folder_var.get() == str(request_folder)
    assert again.order_folder_var.get() == str(order_folder)
    assert again.db_var.get() == str(tmp_path / "prices.db")


def test_update_with_only_request_folder(app, request_folder, tmp_path):
    app.request_folder_var.set(str(request_folder))
    app.db_var.set(str(tmp_path / "prices.db"))
    assert app.start_update()
    wait_update(app)
    assert list(app.last_summaries) == ["물품구매품의서"]


def test_update_with_only_order_folder(app, order_folder, tmp_path):
    app.order_folder_var.set(str(order_folder))
    app.db_var.set(str(tmp_path / "prices.db"))
    assert app.start_update()
    wait_update(app)
    assert list(app.last_summaries) == ["발주서"]


def test_update_needs_folder(app):
    assert not app.start_update()
    assert "먼저 골라주세요" in app.log.get("1.0", "end")


def test_lookup_without_db(app, tmp_path):
    app.db_var.set(str(tmp_path / "none.db"))
    app.part_var.set("X")
    app.lookup()
    assert "DB 갱신" in app.daily_table.summary_var.get()
    assert "DB 갱신" in app.request_table.summary_var.get()
    assert "DB 갱신" in app.order_table.summary_var.get()


def test_format_price():
    from bomcost.gui import format_number, format_price

    assert format_price(4490) == "4,490"
    assert format_price(0.55) == "0.55"
    assert format_price(1795.2) == "1,795.2"
    assert format_price(None) == ""
    assert format_price(3.8764044943820224) == "3.88"
    assert format_number(30360.000000000004) == "30,360"


def test_sort_records_text_ignores_case():
    from datetime import date

    from bomcost.gui import DAILY_COLUMNS, sort_records
    from bomcost.price_db import Purchase

    def make(vendor):
        return Purchase(date(2024, 1, 1), "P", 1, 1, 1.1, vendor, None, None, None, None, "f", 1, [])

    vendor_col = next(c for c in DAILY_COLUMNS if c.id == "vendor")
    rows = [make("b사"), make(None), make("A사"), make("a2")]
    assert [p.vendor for p in sort_records(rows, vendor_col, False)] == ["a2", "A사", "b사", None]
    assert [p.vendor for p in sort_records(rows, vendor_col, True)] == ["b사", "A사", "a2", None]


def test_open_source_file_from_each_side(ready_app, report_folder, request_folder):
    app = ready_app
    app.part_var.set("CL10B104KB8NNNC")
    app.lookup()
    app.daily_table.open_item("0")  # 맨 위 줄 = 2025-01-09
    assert app.opened == [report_folder / "2025" / "자재일보 - 250109.xlsx"]

    # 정렬한 뒤에도 보이는 줄의 원본을 연다 (수량 오름차순: 100, 4000, 8000 → 둘째 줄은 2023)
    app.daily_table.sort_by("qty")
    app.daily_table.table.selection_set("1")
    app.daily_table.open_selected()  # Enter 키
    assert app.opened[-1] == report_folder / "2023" / "자재일보 - 230104.xlsx"

    app.request_table.open_item("1")  # 품의서 창 둘째 줄 = 2013 품의서
    assert app.opened[-1] == request_folder / "물품구매품의서_130520_준비오지_100SET.xlsx"
    assert app.opened[-1].is_file()


def test_open_source_uses_db_folder_when_screen_folder_empty(ready_app, request_folder):
    app = ready_app
    app.request_folder_var.set("")  # 공유 DB만 고른 사용자: DB 갱신 때 읽은 폴더를 쓴다
    app.part_var.set("TLC555CDR")
    app.lookup()
    app.request_table.open_item("0")
    assert app.opened == [request_folder / "물품구매품의서-20180509동국일렉콘스.xlsx"]


def test_open_source_missing_file_warns(ready_app, report_folder):
    app = ready_app
    app.part_var.set("WR04X6801FTL")
    app.lookup()
    (report_folder / "2021" / "자재일보 - 210104.xlsx").unlink()
    assert app.daily_table.open_item("0") is None
    assert app.opened == []
    assert "원본 파일을 찾을 수 없습니다" in app.log.get("1.0", "end")


def test_default_db_in_my_pc(app, report_folder, tmp_path):
    """DB 파일을 고르지 않아도 내 PC의 기본 위치에 DB를 만든다 (사용자마다 각자의 DB)."""
    default = tmp_path / "local" / "BOMCostChecker" / "단가DB.db"
    assert app.db_var.get() == str(default)
    app.folder_var.set(str(report_folder))
    assert app.start_update()
    wait_update(app)
    assert app.last_error is None
    assert default.is_file()  # 폴더가 없어도 만든다


def test_default_db_path_uses_localappdata(monkeypatch, tmp_path):
    from bomcost.gui import default_db_path

    monkeypatch.setenv("LOCALAPPDATA", str(tmp_path))
    assert default_db_path() == tmp_path / "BOMCostChecker" / "단가DB.db"

"""단가 DB 테스트."""

import io
import os
from datetime import date

import pytest

from bomcost.cli import main
from bomcost.price_db import PriceDb
from tests.conftest import FakeRates, make_daily_report, make_purchase_request


@pytest.fixture
def db(tmp_path, fake_rates):
    with PriceDb(tmp_path / "prices.db", rate_fetcher=fake_rates) as price_db:
        yield price_db


def test_keeps_every_purchase_of_same_part(db, report_folder):
    summary = db.update_from_folder(report_folder)
    assert (summary.added_files, summary.added_records, summary.failed) == (3, 6, [])

    purchases = db.find_purchases("CL10B104KB8NNNC")
    # 같은 부품을 세 번 산 기록이 모두 최근 순으로 남는다
    assert [p.report_date for p in purchases] == [date(2025, 1, 9), date(2023, 1, 4), date(2021, 1, 4)]
    assert purchases[1].source_path == "2023/자재일보 - 230104.xlsx"


def test_latest_price_skips_records_with_issues(db, report_folder):
    db.update_from_folder(report_folder)
    # 2025년 기록은 단가가 없으므로 2023년 단가를 쓴다
    assert db.latest_price("CL10B104KB8NNNC").unit_price == 3.1
    # 2025년 기록은 끝수 이상이므로 2023년 단가를 쓴다
    assert db.latest_price("tlc555cdr").unit_price == 280
    assert db.latest_price("NOT-EXIST") is None


def test_wildcard_search(db, report_folder):
    db.update_from_folder(report_folder)
    assert len(db.find_purchases("CL10#104#B#####")) == 3
    assert db.find_purchases("CL10#104#B####") == []  # 글자 수가 다르면 안 맞는다
    # '_'와 '%'는 와일드카드가 아니라 글자 그대로다
    assert db.find_purchases("CL10_104%") == []


def test_incremental_update(db, report_folder):
    db.update_from_folder(report_folder)
    again = db.update_from_folder(report_folder)
    assert (again.added_files, again.unchanged_files, again.added_records) == (0, 3, 0)

    # 새 파일 추가
    make_daily_report(report_folder / "2026" / "자재일보 - 261127.xlsx", "2026-11-27",
                      [("TLC555CDR", 100, 300, "A")])
    # 기존 파일 수정 (행 하나 추가)
    changed = report_folder / "2021" / "자재일보 - 210104.xlsx"
    make_daily_report(changed, "2021-01-04", [
        ("CL10B104KB8NNNC", 8000, 2.8, "엘텍㈜"),
        ("WR04X6801FTL", 20000, 0.6, "엘텍㈜"),
        ("WR04X4991FTL", 20000, 0.6, "엘텍㈜"),
    ])
    stat = changed.stat()
    os.utime(changed, (stat.st_atime, stat.st_mtime + 10))

    summary = db.update_from_folder(report_folder)
    assert (summary.added_files, summary.updated_files, summary.unchanged_files) == (1, 1, 2)
    assert db.stats().record_count == 6 + 1 + 1
    assert len(db.find_purchases("CL10B104KB8NNNC")) == 3  # 수정한 파일의 기록이 두 번 들어가지 않는다
    assert db.latest_price("TLC555CDR").unit_price == 300


def test_failed_files_are_reported(db, report_folder):
    (report_folder / "2024").mkdir()
    (report_folder / "2024" / "broken.xlsx").write_bytes(b"broken")
    (report_folder / "2024" / "~$자재일보 - 240104.xlsx").write_bytes(b"lock")  # 엑셀 임시 파일은 무시
    summary = db.update_from_folder(report_folder)
    assert summary.failed and summary.failed[0][0] == "2024/broken.xlsx"
    assert summary.added_files == 3


def test_removed_files_keep_records(db, report_folder):
    db.update_from_folder(report_folder)
    (report_folder / "2021" / "자재일보 - 210104.xlsx").unlink()
    db.update_from_folder(report_folder)
    assert db.stats().record_count == 6


def test_stats(db, report_folder):
    db.update_from_folder(report_folder)
    s = db.stats()
    assert (s.file_count, s.record_count, s.part_count, s.issue_count) == (3, 6, 3, 2)
    assert (s.first_date, s.last_date) == (date(2021, 1, 4), date(2025, 1, 9))


def test_missing_folder(db, tmp_path):
    with pytest.raises(FileNotFoundError):
        db.update_from_folder(tmp_path / "없음")


def run(*argv):
    out = io.StringIO()
    code = main(list(argv), out=out)
    return code, out.getvalue()


def test_cli(tmp_path, report_folder):
    db_path = str(tmp_path / "cli.db")
    code, text = run("build-db", str(report_folder), "--db", db_path)
    assert code == 0 and "새 파일 3개" in text and "입고 기록 6줄" in text

    code, text = run("lookup", "cl10b104kb8nnnc", "--db", db_path)
    assert code == 0 and "입고 기록 3건" in text and "적용 단가(최근): 3.1원" in text

    code, text = run("lookup", "NOPE", "--db", db_path)
    assert code == 1 and "입고 기록 없음" in text

    code, text = run("stats", "--db", db_path)
    assert code == 0 and "부품 3종" in text


def test_contains_search(db, report_folder):
    db.update_from_folder(report_folder)
    assert {p.part_number for p in db.find_purchases("555", contains=True)} == {"TLC555CDR"}
    assert db.find_purchases("555") == []
    assert db.find_purchases("   ") == []


def test_purchase_requests(db, report_folder, request_folder):
    db.update_from_folder(report_folder)
    summary = db.update_requests_from_folder(request_folder)
    assert (summary.added_files, summary.added_records, summary.failed) == (3, 4, [])

    records = db.find_requests("cl10b104kb8nnnc")
    assert [(r.request_date, r.distributor, r.unit_price) for r in records] == [
        (date(2026, 11, 16), "셀파세미컴", 3.5), (date(2013, 5, 21), "엘텍", 3)]
    assert records[0].project == "Cosmos" and records[0].manufacturer == "SAMSUNG"
    assert db.latest_request_price("CL10B104KB8NNNC").unit_price == 3.5
    # 외화 단가는 품의 날짜 환율로 원화로 바꾼다 (수량이 없어 최근 단가로는 쓰지 않음)
    usd = db.find_requests("STM32F207VGT6")[0]
    assert (usd.price_text, usd.currency, usd.foreign_price) == ("4.5$", "USD", 4.5)
    assert (usd.exchange_rate, usd.unit_price, usd.rate_date) == (1000.0, 4500.0, date(2013, 5, 21))
    assert usd.issues == ["수량 없음"]
    assert {r.part_number for r in db.find_requests("555", contains=True)} == {"TLC555CDR"}

    # 두 자료는 서로 섞이지 않는다
    assert db.stats().record_count == 6
    stats = db.request_stats()
    assert (stats.file_count, stats.record_count, stats.part_count) == (3, 4, 3)
    assert (stats.first_date, stats.last_date) == (date(2013, 5, 21), date(2026, 11, 16))

    again = db.update_requests_from_folder(request_folder)
    assert (again.unchanged_files, again.added_records) == (3, 0)


def test_daily_report_in_request_folder_is_reported(db, report_folder, tmp_path):
    summary = db.update_requests_from_folder(report_folder)
    assert len(summary.failed) == 3 and "PART Code" in summary.failed[0][1]


def make_usd_folder(tmp_path):
    folder = tmp_path / "usd"
    make_purchase_request(folder / "a.xlsx", "14년1월14일", [
        ("STM32F207VGT6", "STM", "그린칩스", "F2 IC", "STM_F2", "4.5$", 300),
        ("LM317", "TI", "셀파", "LDO", "STM_F2", "$0.5", 100),
        ("KRW-PART", "TI", "셀파", "", "STM_F2", 1000, 10),
    ])
    make_purchase_request(folder / "b.xlsx", "14년1월14일", [("STM32F207VGT6", "STM", "그린칩스", "", "P", "5$", 10)])
    return folder


def test_foreign_price_converted_with_rate_of_request_date(tmp_path):
    rates = FakeRates({"USD": 1060.42})
    with PriceDb(tmp_path / "p.db", rate_fetcher=rates) as db:
        summary = db.update_requests_from_folder(make_usd_folder(tmp_path))
        assert (summary.converted_prices, summary.pending_prices, summary.rate_error) == (3, 0, None)
        # 같은 날짜·통화 환율은 한 번만 받아온다
        assert rates.calls == [("USD", date(2014, 1, 14))]
        latest = db.latest_request_price("STM32F207VGT6")
        assert latest.unit_price == pytest.approx(5 * 1060.42, abs=0.01)  # 같은 날이면 나중 파일(b.xlsx)
        assert [r.unit_price for r in db.find_requests("STM32F207VGT6")] == [
            pytest.approx(5 * 1060.42, abs=0.01), pytest.approx(4.5 * 1060.42, abs=0.01)]
        assert latest.issues == [] and latest.usable
        assert db.find_requests("KRW-PART")[0].exchange_rate is None  # 원화 단가는 그대로


def test_offline_keeps_foreign_issue_and_retries_later(tmp_path):
    folder = make_usd_folder(tmp_path)
    offline = FakeRates(offline=True)
    with PriceDb(tmp_path / "p.db", rate_fetcher=offline) as db:
        summary = db.update_requests_from_folder(folder)
        assert (summary.converted_prices, summary.pending_prices) == (0, 3)
        assert "인터넷" in summary.rate_error
        assert len(offline.calls) == 1  # 한 번 실패하면 이번 갱신에서는 더 묻지 않는다
        record = db.find_requests("LM317")[0]
        assert record.unit_price is None and "외화 단가" in record.issues
        assert db.latest_request_price("LM317") is None

    # 다음 갱신 때 인터넷이 되면 파일이 그대로여도 원화로 바꾼다
    with PriceDb(tmp_path / "p.db", rate_fetcher=FakeRates({"USD": 1200.0})) as db:
        summary = db.update_requests_from_folder(folder)
        assert (summary.unchanged_files, summary.converted_prices) == (2, 3)
        assert db.latest_request_price("LM317").unit_price == 600.0


def test_unknown_currency_stays_pending(tmp_path):
    folder = tmp_path / "eur"
    make_purchase_request(folder / "a.xlsx", "14년1월14일", [("X", "M", "D", "", "P", "EUR 2", 10)])
    with PriceDb(tmp_path / "p.db", rate_fetcher=FakeRates({"USD": 1000.0})) as db:
        summary = db.update_requests_from_folder(folder)
        assert summary.pending_prices == 1


def test_old_db_file_gets_new_columns(tmp_path):
    import sqlite3

    path = tmp_path / "old.db"
    conn = sqlite3.connect(path)
    conn.executescript("""
        CREATE TABLE request_files (id INTEGER PRIMARY KEY, path TEXT NOT NULL UNIQUE, size INTEGER NOT NULL,
            mtime REAL NOT NULL, report_date TEXT NOT NULL, imported_at TEXT NOT NULL, record_count INTEGER NOT NULL);
        CREATE TABLE request_items (id INTEGER PRIMARY KEY, file_id INTEGER NOT NULL, request_date TEXT NOT NULL,
            row_no INTEGER, part_number TEXT NOT NULL, part_key TEXT NOT NULL, manufacturer TEXT, marking TEXT,
            distributor TEXT, description TEXT, project TEXT, unit_price REAL, price_text TEXT, quantity REAL,
            total REAL, total_with_vat REAL, remark TEXT, issues TEXT NOT NULL DEFAULT '');
    """)
    conn.close()
    with PriceDb(path, rate_fetcher=FakeRates()) as db:
        columns = {row["name"] for row in db.conn.execute("PRAGMA table_info(request_items)")}
        assert {"currency", "foreign_price", "exchange_rate", "rate_date"} <= columns


def test_sync_rates_until_yesterday_and_only_missing_days(tmp_path):
    from bomcost.price_db import RATE_CURRENCIES

    rates = FakeRates({"USD": 1000.0, "EUR": 1400.0, "JPY": 9.0, "CNY": 180.0})
    with PriceDb(tmp_path / "p.db", series_fetcher=rates.series, rate_fetcher=rates) as db:
        summary = db.sync_rates(end=date(2014, 6, 30), start=date(2013, 1, 1))
        assert summary.error is None and summary.synced_until == date(2014, 6, 30)
        # 통화 4개 × (2013년, 2014년 상반기) = 8번, 1년 단위로 나눠 받는다
        assert len(rates.calls) == 2 * len(RATE_CURRENCIES)
        assert ("USD", date(2013, 1, 1), date(2013, 12, 31)) in rates.calls
        count, first, last = db.rate_stats()
        assert (first, last) == (date(2013, 1, 1), date(2014, 6, 30))
        assert summary.added_days == count

        # 다시 하면 새로 받는 것 없음
        rates.calls.clear()
        again = db.sync_rates(end=date(2014, 6, 30), start=date(2013, 1, 1))
        assert (again.added_days, rates.calls) == (0, [])

        # 다음 날에는 빠진 날짜만 받는다
        later = db.sync_rates(end=date(2014, 7, 2), start=date(2013, 1, 1))
        assert rates.calls[0] == ("USD", date(2014, 7, 1), date(2014, 7, 2))
        assert later.added_days == 2 * len(RATE_CURRENCIES)


def test_rate_for_uses_previous_business_day(tmp_path):
    rates = FakeRates({"USD": 1000.0})
    with PriceDb(tmp_path / "p.db", series_fetcher=rates.series, rate_fetcher=rates) as db:
        db.sync_rates(end=date(2014, 1, 31), start=date(2014, 1, 1), currencies=("USD",))
        # 2014-01-11은 토요일 → 금요일(10일) 환율
        rate = db.rate_for("USD", date(2014, 1, 11))
        assert (rate.rate_date, rate.rate) == (date(2014, 1, 10), 1000.10)
        assert db.rate_for("USD", date(2015, 1, 1)) is None  # 14일 넘게 떨어지면 없음


def test_conversion_uses_stored_rates_without_internet(tmp_path):
    online = FakeRates({"USD": 1000.0})
    with PriceDb(tmp_path / "p.db", series_fetcher=online.series, rate_fetcher=online) as db:
        db.sync_rates(end=date(2014, 2, 28), start=date(2014, 1, 1), currencies=("USD",))

    offline = FakeRates(offline=True)
    with PriceDb(tmp_path / "p.db", series_fetcher=offline.series, rate_fetcher=offline) as db:
        summary = db.update_requests_from_folder(make_usd_folder(tmp_path))
        assert (summary.converted_prices, summary.pending_prices) == (3, 0)
        assert offline.calls == []  # 저장된 환율만 썼다
        record = db.find_requests("LM317")[0]
        assert (record.exchange_rate, record.rate_date) == (1000.14, date(2014, 1, 14))
        assert record.unit_price == 500.07


def test_sync_rates_offline(tmp_path):
    offline = FakeRates(offline=True)
    with PriceDb(tmp_path / "p.db", series_fetcher=offline.series, rate_fetcher=offline) as db:
        summary = db.sync_rates(end=date(2014, 1, 31), start=date(2013, 1, 1))
        assert "인터넷" in summary.error and summary.synced_until is None
        assert len(offline.calls) == 1  # 첫 실패에서 멈춘다


def test_split_by_year():
    from bomcost.price_db import _split_by_year

    assert _split_by_year(date(2013, 6, 1), date(2015, 2, 1)) == [
        (date(2013, 6, 1), date(2013, 12, 31)),
        (date(2014, 1, 1), date(2014, 12, 31)),
        (date(2015, 1, 1), date(2015, 2, 1)),
    ]


def test_sync_rates_weekend_only_range_is_skipped(tmp_path):
    rates = FakeRates({"USD": 1000.0})
    with PriceDb(tmp_path / "p.db", series_fetcher=rates.series, rate_fetcher=rates) as db:
        db.sync_rates(end=date(2014, 1, 10), start=date(2014, 1, 1), currencies=("USD",))  # 금요일까지
        rates.calls.clear()
        summary = db.sync_rates(end=date(2014, 1, 12), start=date(2014, 1, 1), currencies=("USD",))  # 일요일
        assert rates.calls == [] and summary.synced_until == date(2014, 1, 12)


def test_source_folder_is_remembered(tmp_path, report_folder, request_folder, fake_rates):
    from bomcost.price_db import PriceDb

    with PriceDb(tmp_path / "p.db", rate_fetcher=fake_rates, series_fetcher=fake_rates.series) as db:
        assert db.source_folder("daily") is None
        db.update_from_folder(report_folder)
        db.update_requests_from_folder(request_folder)
        assert db.source_folder("daily") == str(report_folder.resolve())
        assert db.source_folder("request") == str(request_folder.resolve())


def test_purchase_orders(tmp_path, report_folder, request_folder, order_folder):
    rates = FakeRates({"USD": 1400.0})
    with PriceDb(tmp_path / "p.db", rate_fetcher=rates) as db:
        db.update_from_folder(report_folder)
        db.update_requests_from_folder(request_folder)
        summary = db.update_orders_from_folder(order_folder)
        assert (summary.added_files, summary.added_records, summary.failed) == (2, 4, [])
        # 달러 단가 2개는 발주 날짜(2026-10-15) 환율로 원화로 바꾼다
        assert (summary.converted_prices, summary.pending_prices) == (2, 0)
        assert rates.calls[-1] == ("USD", date(2026, 10, 15))

        usd = db.find_orders("STM32F207VGT6")[0]
        assert (usd.price_text, usd.currency, usd.foreign_price) == ("5.1$", "USD", 5.1)
        assert (usd.unit_price, usd.exchange_rate, usd.rate_date) == (7140.0, 1400.0, date(2026, 10, 15))
        assert usd.issues == [] and usd.usable
        assert (usd.vendor, usd.order_no, usd.source_path) == ("가짜유통", "PO-20261015", "3종 발주서_20261016.xlsx")

        krw = db.latest_order_price("TLC555CDR")
        assert (krw.order_date, krw.unit_price, krw.vendor, krw.currency) == (
            date(2011, 11, 11), 300, "가짜부품", None)
        assert db.latest_order_price("cl10b104kb8nnnc").unit_price == pytest.approx(4.9)

        # 세 자료는 서로 섞이지 않는다
        stats = db.order_stats()
        assert (stats.file_count, stats.record_count, stats.part_count) == (2, 4, 4)
        assert (stats.first_date, stats.last_date) == (date(2011, 11, 11), date(2026, 10, 15))
        assert db.stats().record_count == 6 and db.request_stats().record_count == 4
        assert db.source_folder("order") == str(order_folder.resolve())

        again = db.update_orders_from_folder(order_folder)
        assert (again.unchanged_files, again.added_records) == (2, 0)


def test_order_search_contains_looks_in_item_name(tmp_path):
    from tests.conftest import make_purchase_order

    folder = tmp_path / "orders"
    make_purchase_order(folder / "a.xlsx", "2013.10.22", [("아답타 24V/5A (AD-2405)", 15000, 500)])
    with PriceDb(tmp_path / "p.db", rate_fetcher=FakeRates()) as db:
        db.update_orders_from_folder(folder)
        assert db.find_orders("아답타24v/5a")[0].description == "AD-2405"
        assert db.find_orders("AD-2405") == []
        assert [r.part_number for r in db.find_orders("ad-2405", contains=True)] == ["아답타 24V/5A"]


def test_order_foreign_price_offline_then_converted(tmp_path, order_folder):
    with PriceDb(tmp_path / "p.db", rate_fetcher=FakeRates(offline=True)) as db:
        summary = db.update_orders_from_folder(order_folder)
        assert summary.pending_prices == 2 and "인터넷" in summary.rate_error
        assert db.latest_order_price("STM32F207VGT6") is None
    with PriceDb(tmp_path / "p.db", rate_fetcher=FakeRates({"USD": 1000.0})) as db:
        summary = db.update_orders_from_folder(order_folder)
        assert (summary.unchanged_files, summary.converted_prices) == (2, 2)
        assert db.latest_order_price("STM32F207VGT6").unit_price == 5100.0


def test_request_file_in_order_folder_is_reported(db, request_folder):
    summary = db.update_orders_from_folder(request_folder)
    assert len(summary.failed) == 3 and "품명" in summary.failed[0][1]


def test_old_db_without_order_tables(tmp_path, order_folder):
    """발주서 기능 전에 만든 DB 파일에도 발주서 테이블이 생긴다."""
    import sqlite3

    path = tmp_path / "old.db"
    with PriceDb(path, rate_fetcher=FakeRates()) as db:
        db.conn.executescript("DROP TABLE order_items; DROP TABLE order_files;")
    with PriceDb(path, rate_fetcher=FakeRates()) as db:
        assert db.update_orders_from_folder(order_folder).added_files == 2
    assert sqlite3.connect(path).execute("SELECT value FROM meta WHERE key='schema_version'").fetchone() == ("4",)

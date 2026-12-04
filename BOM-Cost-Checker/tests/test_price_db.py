"""단가 DB 테스트."""

import io
import os
from datetime import date

import pytest

from bomcost.cli import main
from bomcost.price_db import PriceDb
from tests.conftest import make_daily_report


@pytest.fixture
def db(tmp_path):
    with PriceDb(tmp_path / "prices.db") as price_db:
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
    # 외화 단가는 최근 단가로 쓰지 않는다
    assert db.find_requests("STM32F207VGT6")[0].price_text == "4.5$"
    assert db.latest_request_price("STM32F207VGT6") is None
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

"""자재일보 읽기 테스트."""

from datetime import date

import pytest

from bomcost.daily_report import (
    ISSUE_NO_PRICE,
    ISSUE_ODD_PRICE,
    ISSUE_TOTAL_MISMATCH,
    DailyReportError,
    normalize_part_number,
    read_daily_report,
)
from tests.conftest import make_daily_report


def test_reads_date_and_rows(tmp_path):
    path = make_daily_report(tmp_path / "a.xlsx", "2026-11-27", [
        ("2-2013022-1", 60, 4490, "㈜셀파세미컴"),
        ("SI5326C-C-GMR ", 30, 29650, "㈜셀파세미컴"),
    ])
    report = read_daily_report(path)
    assert report.report_date == date(2026, 11, 27)
    assert [r.part_number for r in report.records] == ["2-2013022-1", "SI5326C-C-GMR"]
    first = report.records[0]
    assert (first.quantity, first.unit_price, first.vendor) == (60, 4490, "㈜셀파세미컴")
    assert first.total_with_vat == pytest.approx(296340)
    assert first.row_no == 1
    assert first.purpose == "공용"
    assert first.issues == []


def test_date_from_filename_when_cell_missing(tmp_path):
    path = make_daily_report(tmp_path / "자재일보 - 220105.xlsx", None, [("USB-112", 1000, 95, "A")])
    assert read_daily_report(path).report_date == date(2022, 1, 5)


def test_finds_header_in_other_sheet_name(tmp_path):
    path = make_daily_report(tmp_path / "b.xlsx", "2024-01-04", [("X1", 1, 10, "A")], sheet="Sheet2")
    assert len(read_daily_report(path).records) == 1


def test_skips_rows_without_part_number(tmp_path):
    path = make_daily_report(tmp_path / "c.xlsx", "2024-01-04", [("X1", 1, 10, "A"), ("", 5, 5, "B")])
    assert [r.part_number for r in read_daily_report(path).records] == ["X1"]


def test_issues(tmp_path):
    path = make_daily_report(tmp_path / "d.xlsx", "2025-01-09", [
        ("NOPRICE", 100, None, "DIGI-KEY"),
        ("ODD", 7120, 3.8764044943820224, "A"),
        ("MISMATCH", 10, 100, "A", 5000),
        ("SMALL", 100000, 0.55, "A"),
        ("ONE_DECIMAL", 1672, 1795.2, "A"),
    ])
    issues = {r.part_number: r.issues for r in read_daily_report(path).records}
    assert ISSUE_NO_PRICE in issues["NOPRICE"]
    assert ISSUE_ODD_PRICE in issues["ODD"]
    assert issues["MISMATCH"] == [ISSUE_TOTAL_MISMATCH]
    assert issues["SMALL"] == []
    assert issues["ONE_DECIMAL"] == []


def test_not_a_daily_report(tmp_path):
    from openpyxl import Workbook

    path = tmp_path / "bom.xlsx"
    wb = Workbook()
    wb.active.append(["No", "Item", "Part Number"])
    wb.save(path)
    with pytest.raises(DailyReportError):
        read_daily_report(path)


def test_broken_file(tmp_path):
    path = tmp_path / "broken.xlsx"
    path.write_bytes(b"not an excel file")
    with pytest.raises(DailyReportError):
        read_daily_report(path)


def test_normalize_part_number():
    assert normalize_part_number(" sn74lv126apw ") == "SN74LV126APW"
    assert normalize_part_number("1005F  4.7K") == "1005F4.7K"

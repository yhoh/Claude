"""물품구매품의서 읽기 테스트."""

from datetime import date, datetime

import pytest

from bomcost.daily_report import ISSUE_NO_PRICE, ISSUE_NO_QUANTITY, ISSUE_TOTAL_MISMATCH
from bomcost.purchase_request import (
    ISSUE_FOREIGN_PRICE,
    PurchaseRequestError,
    parse_price,
    read_purchase_request,
)
from tests.conftest import make_purchase_request


def test_reads_items(tmp_path):
    path = make_purchase_request(tmp_path / "a.xlsx", "13년5월21일", [
        ("TAN_CAP, 10uF/16V ", "AVX", "셀파세미컴", "탄탈", "준비오지", 180, 100),
        ("KSD06H", "ANY-VENDOR", "신화테크", "DIP 스위치", "준비오지", 318, 102),
    ])
    request = read_purchase_request(path)
    assert request.request_date == date(2013, 5, 21)
    assert [i.part_number for i in request.items] == ["TAN_CAP, 10uF/16V", "KSD06H"]
    first = request.items[0]
    assert (first.manufacturer, first.distributor, first.description, first.project) == (
        "AVX", "셀파세미컴", "탄탈", "준비오지")
    assert (first.unit_price, first.quantity, first.total) == (180, 100, 18000)
    assert first.total_with_vat == pytest.approx(19800)
    assert first.remark == "익월말"
    assert first.row_no == 1
    assert first.issues == []


def test_marking_column_shifts_positions(tmp_path):
    path = make_purchase_request(tmp_path / "b.xlsx", "18년5월8일", [
        ("TXS0108EPWR", "TI", "에드윈세미", "LEVEL TRANS", "RSD100-MAIN", 570, 270),
    ], with_marking=True)
    item = read_purchase_request(path).items[0]
    assert (item.marking, item.distributor, item.unit_price, item.quantity) == ("MK", "에드윈세미", 570, 270)


@pytest.mark.parametrize("value, expected", [
    ("20년 11월17일", date(2020, 11, 17)),
    ("26년11월16일", date(2026, 11, 16)),
    (datetime(2016, 7, 8), date(2016, 7, 8)),
    ("2019.01.29", date(2019, 1, 29)),
])
def test_date_formats(tmp_path, value, expected):
    path = make_purchase_request(tmp_path / "c.xlsx", value, [("X", "M", "D", "", "P", 1, 1)])
    assert read_purchase_request(path).request_date == expected


@pytest.mark.parametrize("name, expected", [
    ("물품구매품의서_130520_준비오지_100SET.xlsx", date(2013, 5, 20)),
    ("물품구매품의서-20170323FFC케이블-10cm1000EA.xlsx", date(2017, 3, 23)),
    ("물품구매품의서-20190712-1(FAN53540UCX,3000EA).xlsx", date(2019, 7, 12)),
])
def test_date_from_filename(tmp_path, name, expected):
    path = make_purchase_request(tmp_path / name, None, [("X", "M", "D", "", "P", 1, 1)])
    assert read_purchase_request(path).request_date == expected


def test_stops_at_total_and_skips_memo_rows(tmp_path):
    path = make_purchase_request(tmp_path / "d.xlsx", "15년1월8일", [
        ("CP2104-F03-GM", "SILABS", "CNS", "USB SERIAL", "누비콤", 1150, 17),
    ], notes=("PCB 제작 수량 300EA", "1. 2번 품목은 내부 재고 사용"))
    assert [i.part_number for i in read_purchase_request(path).items] == ["CP2104-F03-GM"]


def test_issues(tmp_path):
    path = make_purchase_request(tmp_path / "e.xlsx", "14년1월14일", [
        ("USD", "STM", "그린칩스", "", "P", "4.5$", None),
        ("NOPRICE", "NDK", "디지키", "", "P", None, 0),
        ("MISMATCH", "A", "B", "", "P", 100, 10, 5000),
        ("OK", "A", "B", "", "P", 80.5, 300),
    ])
    items = {i.part_number: i for i in read_purchase_request(path).items}
    assert items["USD"].issues == [ISSUE_FOREIGN_PRICE, ISSUE_NO_QUANTITY]
    assert items["USD"].price_text == "4.5$" and items["USD"].unit_price == 4.5
    assert items["USD"].currency == "USD" and items["OK"].currency is None
    assert items["NOPRICE"].issues == [ISSUE_NO_PRICE, ISSUE_NO_QUANTITY]
    assert items["MISMATCH"].issues == [ISSUE_TOTAL_MISMATCH]
    assert items["OK"].issues == []


def test_finds_request_sheet_after_comparison_sheet(tmp_path):
    path = make_purchase_request(tmp_path / "f.xlsx", "19년1월29일", [("A1", "M", "D", "", "P", 1, 1)],
                                 sheet="물품구매", extra_sheet_first=True)
    assert len(read_purchase_request(path).items) == 1


def test_not_a_purchase_request(tmp_path):
    from tests.conftest import make_daily_report

    path = make_daily_report(tmp_path / "daily.xlsx", "2021-01-04", [("X", 1, 1, "A")])
    with pytest.raises(PurchaseRequestError):
        read_purchase_request(path)


def test_parse_price():
    assert parse_price(7500) == (7500.0, None, None)
    assert parse_price("1,200") == (1200.0, "1,200", None)
    assert parse_price("4.5$") == (4.5, "4.5$", "USD")
    assert parse_price("$ 12.30") == (12.3, "$ 12.30", "USD")
    assert parse_price("EUR 3") == (3.0, "EUR 3", "EUR")
    assert parse_price("100엔") == (100.0, "100엔", "JPY")
    assert parse_price(None) == (None, None, None)

"""발주서 읽기 테스트."""

from datetime import date, datetime

import pytest

from bomcost.daily_report import ISSUE_NO_PRICE, ISSUE_NO_QUANTITY
from bomcost.purchase_order import (
    PurchaseOrderError,
    format_currency,
    read_purchase_order,
    split_item_name,
)
from bomcost.purchase_request import ISSUE_FOREIGN_PRICE
from tests.conftest import USD_FORMAT, make_purchase_order, make_purchase_request


def test_reads_new_form(tmp_path):
    path = make_purchase_order(tmp_path / "3종 발주서_20261016.xlsx", datetime(2026, 10, 15), [
        ("IPD90P04P405ATMA2", 0.55, 2500, USD_FORMAT),
        ("ECMS1V0704-700-R", 410, 1500),
        ("PA4342.152ANLT", 0.37, 3500, USD_FORMAT),
    ], order_no="PO-20261015")
    order = read_purchase_order(path)
    assert (order.order_date, order.vendor, order.order_no) == (date(2026, 10, 15), "가짜유통", "PO-20261015")
    items = order.items
    assert [i.part_number for i in items] == ["IPD90P04P405ATMA2", "ECMS1V0704-700-R", "PA4342.152ANLT"]
    # 한 발주서 안에 달러와 원화가 섞여 있어도 단가 셀 서식으로 구분한다
    assert [(i.unit_price, i.currency) for i in items] == [(0.55, "USD"), (410, None), (0.37, "USD")]
    assert items[0].issues == [ISSUE_FOREIGN_PRICE] and items[1].issues == []
    assert (items[1].quantity, items[1].amount, items[1].row_no) == (1500, 615000, 2)
    assert items[1].vendor == "가짜유통" and items[1].order_no == "PO-20261015"


def test_reads_old_form(tmp_path):
    path = make_purchase_order(tmp_path / "DCDC발주서-가짜회사.xlsx", "2011.11.11", [
        ("ACT8310NHADJ-T", 330, 3000),
        ("ACT6390MH-T", 440, 4000),
    ], vendor="가짜부품", first_row=20)
    order = read_purchase_order(path)
    assert (order.order_date, order.vendor, order.order_no) == (date(2011, 11, 11), "가짜부품", None)
    # 금액 헤더는 '($)'이지만 단가 서식이 원화라서 원화로 본다
    assert [(i.part_number, i.unit_price, i.currency) for i in order.items] == [
        ("ACT8310NHADJ-T", 330, None), ("ACT6390MH-T", 440, None)]


def test_price_text_with_currency(tmp_path):
    path = make_purchase_order(tmp_path / "구매발주서-가짜회사1106.xlsx", "2014.11.06", [
        ("DTC34LM85AMT", "0.9$", 2000),
    ], vendor="가짜상사", first_row=20)
    item = read_purchase_order(path).items[0]
    assert (item.unit_price, item.price_text, item.currency) == (0.9, "0.9$", "USD")


def test_plain_number_uses_amount_header_only_for_small_prices(tmp_path):
    path = make_purchase_order(tmp_path / "a.xlsx", "2012.11.29", [
        ("SMALL", 1.9, 100, "General"),
        ("BIG", 1371, 100, "#,##0"),
    ])
    items = read_purchase_order(path).items
    assert [(i.unit_price, i.currency) for i in items] == [(1.9, "USD"), (1371, None)]
    won = make_purchase_order(tmp_path / "b.xlsx", "2013.03.15", [("LCD", 28, 600, "#,##0")],
                              amount_header="금    액(￦)")
    assert read_purchase_order(won).items[0].currency is None


@pytest.mark.parametrize("value, expected", [
    (datetime(2019, 8, 21), date(2019, 8, 21)),
    ("2017.4.13", date(2017, 4, 13)),
    ("2012,02.06", date(2012, 2, 6)),
    ("26년10월15일", date(2026, 10, 15)),
])
def test_date_formats(tmp_path, value, expected):
    path = make_purchase_order(tmp_path / "a.xlsx", value, [("X", 1, 1)])
    assert read_purchase_order(path).order_date == expected


@pytest.mark.parametrize("name, expected", [
    ("AM3358BZCZA100 발주서_20260727.xlsx", date(2026, 7, 27)),
    ("CAM발주서-가짜회사_160113.xlsx", date(2016, 1, 13)),
])
def test_date_from_filename(tmp_path, name, expected):
    path = make_purchase_order(tmp_path / name, None, [("X", 1, 1)])
    assert read_purchase_order(path).order_date == expected


def test_no_date_fails(tmp_path):
    path = make_purchase_order(tmp_path / "구매발주서-가짜회사1106.xlsx", None, [("X", 1, 1)])
    with pytest.raises(PurchaseOrderError, match="일자"):
        read_purchase_order(path)


def test_item_name_cleanup_and_issues(tmp_path):
    path = make_purchase_order(tmp_path / "a.xlsx", "2013.06.26", [
        ("G2825BB2C (GPS 모듈)", None, 100),
        (" AM3352BZCZ30", 5.5, None, USD_FORMAT),
        ("24G-61YGD​2NL", 1050, 1000),
        (750311591, 980, 16),
    ])
    items = read_purchase_order(path).items
    assert [(i.part_number, i.description) for i in items] == [
        ("G2825BB2C", "GPS 모듈"), ("AM3352BZCZ30", None), ("24G-61YGD2NL", None), ("750311591", None)]
    assert items[0].item_name == "G2825BB2C (GPS 모듈)"
    assert items[0].issues == [ISSUE_NO_PRICE]
    assert items[1].issues == [ISSUE_FOREIGN_PRICE, ISSUE_NO_QUANTITY]


def test_stops_at_total_row(tmp_path):
    path = make_purchase_order(tmp_path / "a.xlsx", "2014.01.29", [("P-53 TRAY", 280, 400)])
    assert len(read_purchase_order(path).items) == 1  # '합계', '기타정보'의 '납기일'은 품목이 아니다


def test_recipient_when_vendor_empty(tmp_path):
    path = make_purchase_order(tmp_path / "a.xlsx", "2014.01.29", [("X", 1, 1)], vendor=None,
                               recipient="가짜포장")
    assert read_purchase_order(path).vendor == "가짜포장"


def test_not_a_purchase_order(tmp_path):
    path = make_purchase_request(tmp_path / "req.xlsx", "13년5월21일", [("X", "M", "D", "", "P", 1, 1)])
    with pytest.raises(PurchaseOrderError, match="헤더"):
        read_purchase_order(path)


@pytest.mark.parametrize("fmt, expected", [
    ('_-[$$-409]* #,##0.00_ ;_-[$$-409]* \\-#,##0.00\\ ', "USD"),
    ('_-\\$* #,##0.00_ ;_-\\$* \\-#,##0.00\\ ', "USD"),
    ('"₩"#,##0', "KRW"),
    ('_-[$₩-412]* #,##0_-;\\-[$₩-412]* #,##0_-', "KRW"),
    ('[$€-2] #,##0.00', "EUR"),
    ('[$¥-411]#,##0', "JPY"),
    ('[$¥-804]#,##0.00', "CNY"),
    ("#,##0", None),
    ("General", None),
    (None, None),
])
def test_format_currency(fmt, expected):
    assert format_currency(fmt) == expected


def test_split_item_name():
    assert split_item_name("XTAL-12M-TEST (12M X-TAL)") == ("XTAL-12M-TEST", "12M X-TAL")
    assert split_item_name("HEATSINK (40x60) 압출") == ("HEATSINK (40x60) 압출", None)
    assert split_item_name("ABC") == ("ABC", None)


def test_two_digit_year_and_price_outside_price_column(tmp_path):
    """'12.07.06' 일자, 단가가 단가 병합 칸이 아닌 왼쪽 칸에 '1,234'처럼 적힌 옛 발주서."""
    path = make_purchase_order(tmp_path / "MCU 발주서-가짜회사.xlsx", "12.07.06", [
        ("STM32F103RBT6", None, 960),
        ("LT1SF38M", 5000, 100, "#,##0"),
        ("XTAL-12M-TEST (12M X-TAL)", None, 2000),
    ], vendor="가짜유통", first_row=20)
    from openpyxl import load_workbook

    wb = load_workbook(path)
    ws = wb.active
    ws["H20"] = "1,234"  # 품명과 단가 칸 사이의 다른 칸
    ws["H22"] = "12M"  # 규격 글자는 단가가 아니다
    wb.save(path)

    order = read_purchase_order(path)
    assert order.order_date == date(2012, 7, 6)
    items = order.items
    assert [(i.part_number, i.unit_price, i.currency, i.quantity) for i in items] == [
        ("STM32F103RBT6", 1234, None, 960), ("LT1SF38M", 5000, None, 100), ("XTAL-12M-TEST", None, None, 2000)]
    assert items[0].issues == [] and items[2].issues == [ISSUE_NO_PRICE]

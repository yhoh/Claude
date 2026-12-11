"""테스트용 가짜 자재일보 파일 만들기.

실제 자재일보와 같은 형식(병합된 2단 헤더, 위쪽 날짜 셀)으로 만든다.
저장소가 공개되어 있으므로 회사 자료는 테스트에 넣지 않는다.
"""

from __future__ import annotations

from pathlib import Path

import pytest
from openpyxl import Workbook

from bomcost.exchange import ExchangeRate, ExchangeRateError


class FakeRates:
    """테스트용 환율: 인터넷 없이 정해진 값을 돌려주고 몇 번 물었는지 센다."""

    def __init__(self, rates=None, offline=False):
        self.rates = rates or {"USD": 1000.0}
        self.offline = offline
        self.calls = []

    def __call__(self, currency, day):
        self.calls.append((currency, day))
        if self.offline:
            raise ExchangeRateError("인터넷 연결 없음")
        if currency not in self.rates:
            raise ExchangeRateError(f"{currency} 없음")
        return ExchangeRate(currency, self.rates[currency], day, "테스트")

    def series(self, currency, start, end):
        """기간 환율: 평일만 돌려준다. 환율 = 기본값 + (그 달의 일)/100 으로 날짜마다 다르게."""
        from datetime import timedelta

        self.calls.append((currency, start, end))
        if self.offline:
            raise ExchangeRateError("인터넷 연결 없음")
        if currency not in self.rates:
            return []
        rows, day = [], start
        while day <= end:
            if day.weekday() < 5:
                rows.append((day, self.rates[currency] + day.day / 100))
            day += timedelta(days=1)
        return rows


@pytest.fixture
def fake_rates():
    return FakeRates()


def make_daily_report(path: Path, date_text: str | None, rows: list[tuple], *, sheet="자재일보") -> Path:
    """rows: (부품번호, 수량, 단가, 입고처[, 합계]) 튜플 목록."""
    wb = Workbook()
    ws = wb.active
    ws.title = sheet
    # 1행: 날짜 셀, 2행: 빈 줄, 3~4행: 2단 헤더
    ws["B1"] = f"자재일보\n{date_text}" if date_text is not None else "자재일보"
    top = ["연번", "PART Number", "Manufacturer", "Description", "입고", None, None, "입고처", "용도", "비고"]
    sub = [None, None, None, None, "수량", "단가", "합계(부가세포함)", None, None, None]
    for col, (top_text, sub_text) in enumerate(zip(top, sub), start=1):
        ws.cell(row=3, column=col, value=top_text)
        ws.cell(row=4, column=col, value=sub_text)
    for col in "ABCDHIJ":
        ws.merge_cells(f"{col}3:{col}4")
    ws.merge_cells("E3:G3")
    for no, row in enumerate(rows, start=1):
        part, qty, price, vendor, *rest = row
        if rest:
            total = rest[0]
        else:
            total = qty * price * 1.1 if qty and price else 0
        ws.append([no, part, None, None, qty, price, total, vendor, "공용", "물품구매품의서"])
    wb.create_sheet("Sheet1")
    path.parent.mkdir(parents=True, exist_ok=True)
    wb.save(path)
    return path


@pytest.fixture
def report_folder(tmp_path) -> Path:
    """연도별 하위 폴더가 있는 자재일보 폴더."""
    root = tmp_path / "자재일보"
    make_daily_report(root / "2021" / "자재일보 - 210104.xlsx", "2021-01-04", [
        ("CL10B104KB8NNNC", 8000, 2.8, "엘텍㈜"),
        ("WR04X6801FTL", 20000, 0.6, "엘텍㈜"),
    ])
    make_daily_report(root / "2023" / "자재일보 - 230104.xlsx", "2023-01-04", [
        ("CL10B104KB8NNNC", 4000, 3.1, "엘텍㈜"),
        ("TLC555CDR ", 900, 280, "㈜셀파세미컴"),
    ])
    make_daily_report(root / "2025" / "자재일보 - 250109.xlsx", "2025-01-09", [
        ("CL10B104KB8NNNC", 100, None, "DIGI-KEY"),       # 단가 없음
        ("TLC555CDR", 7120, 3.8764044943820224, "㈜셀파세미컴"),  # 끝수 이상
    ])
    return root


def make_purchase_request(path: Path, date_value, items: list[tuple], *, with_marking=False,
                          remark_header="비고", notes=("이하 공백",), sheet="Sheet1",
                          extra_sheet_first=False) -> Path:
    """실제 물품구매품의서와 같은 형식의 가짜 파일.

    items: (부품번호, 제조사, 유통사, 설명, 프로젝트, 단가, 수량[, Total]) 튜플 목록.
    date_value: 결재란 아래 날짜 셀 값 ('13년5월21일' 같은 글자 또는 datetime, None이면 비움).
    """
    wb = Workbook()
    if extra_sheet_first:
        # 비교견적 시트가 앞에 있어도 품의서 시트를 찾아야 한다
        wb.active.title = "비교견적"
        wb.active.append(["품명", "VENDOR", "CNS", "셀파"])
        ws = wb.create_sheet(sheet)
    else:
        ws = wb.active
        ws.title = sheet
    ws["A1"] = "물품 구매 품의서"
    ws["N3"] = "결재"
    if date_value is not None:
        ws["N8"] = date_value
    ws["A9"] = "아래와 같이 물픔을 구매하고자 하니 재가 바랍니다."
    header = ["", "PART Code", "Manufacturer"] + (["MARK"] if with_marking else []) + [
        "Distributor", "Description", "Project", "Last Buy Status", None, None, "Current Stock",
        "Unit Price", "Qty", "Total", "Total(/w Tax)", "Bank Information", None, remark_header]
    for col, value in enumerate(header, start=1):
        ws.cell(row=11, column=col, value=value)
    last_buy = header.index("Last Buy Status") + 1
    for offset, name in enumerate(["Date", "Price", "Qty"]):
        ws.cell(row=12, column=last_buy + offset, value=name)
    row = 13
    for no, item in enumerate(items, start=1):
        part, maker, dist, desc, project, price, qty, *rest = item
        total = rest[0] if rest else (price * qty if isinstance(price, (int, float)) and qty else None)
        values = [no, part, maker] + (["MK"] if with_marking else []) + [
            dist, desc, project, "12년12월", 100, 50, None, price, qty, total,
            total * 1.1 if total else None, None, None, "익월말"]
        for col, value in enumerate(values, start=1):
            ws.cell(row=row, column=col, value=value)
        row += 1
    ws.cell(row=row, column=header.index("Unit Price"), value="Total")
    row += 2
    ws.cell(row=row, column=1, value="비고")
    for note in notes:
        row += 1
        ws.cell(row=row, column=2, value=note)
    path.parent.mkdir(parents=True, exist_ok=True)
    wb.save(path)
    return path


@pytest.fixture
def request_folder(tmp_path) -> Path:
    """물품구매품의서 폴더 (하위 폴더 없이 파일만 있다)."""
    root = tmp_path / "물품구매품의서"
    make_purchase_request(root / "물품구매품의서_130520_준비오지_100SET.xlsx", "13년5월21일", [
        ("CL10B104KB8NNNC", "SAMSUNG", "엘텍", "1608 100nF", "준비오지", 3, 4000),
        ("STM32F207VGT6", "STM", "그린칩스", "F2 IC", "STM_F2", "4.5$", None),
    ])
    make_purchase_request(root / "물품구매품의서-20180509동국일렉콘스.xlsx", "18년5월8일", [
        ("TLC555CDR", "TI", "에드윈세미", "TIMER", "RSD100-MAIN\nSG100-SUB", 270, 900),
    ], with_marking=True)
    make_purchase_request(root / "물품구매품의서-20261116COSMOS.xlsx", "26년11월16일", [
        ("CL10B104KB8NNNC", "SAMSUNG", "셀파세미컴", "1608 100nF", "Cosmos", 3.5, 8000),
    ], extra_sheet_first=True)
    return root

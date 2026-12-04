"""자재일보 엑셀 파일 읽기.

자재일보 형식 (2021~2026년 파일에서 확인):
- '자재일보' 시트의 위쪽 셀에 "자재일보\\n2026-11-27"처럼 날짜가 있다.
- 2단 헤더: 윗줄 `연번, PART Number, Manufacturer, Description, 입고, 입고처, 용도, 비고`,
  아랫줄 `수량, 단가, 합계(부가세포함)` ('입고' 아래 3칸).
- 단가는 부가세 제외 금액, 합계는 부가세 포함 금액이다.
"""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from datetime import date, datetime
from pathlib import Path

from openpyxl import load_workbook

SHEET_NAME = "자재일보"
VAT_RATE = 0.1

# 윗줄 헤더 이름 → 필드 이름
TOP_HEADERS = {
    "연번": "row_no",
    "PART Number": "part_number",
    "Manufacturer": "manufacturer",
    "Description": "description",
    "입고처": "vendor",
    "용도": "purpose",
    "비고": "remark",
}
# 아랫줄 헤더 이름(앞부분) → 필드 이름
SUB_HEADERS = {
    "수량": "quantity",
    "단가": "unit_price",
    "합계": "total_with_vat",
}

ISSUE_NO_PRICE = "단가 없음"
ISSUE_NO_QUANTITY = "수량 없음"
ISSUE_TOTAL_MISMATCH = "합계 불일치"
ISSUE_ODD_PRICE = "단가 끝수 이상"

_DATE_IN_TEXT = re.compile(r"(20\d{2})[-./](\d{1,2})[-./](\d{1,2})")
_DATE_IN_FILENAME = re.compile(r"(\d{2})(\d{2})(\d{2})(?!\d)")
_WHITESPACE = re.compile(r"\s+")


class DailyReportError(Exception):
    """자재일보 형식으로 읽을 수 없는 파일."""


@dataclass
class PurchaseRecord:
    """자재일보의 입고 한 줄."""

    report_date: date
    part_number: str
    row_no: int | None = None
    manufacturer: str | None = None
    description: str | None = None
    quantity: float | None = None
    unit_price: float | None = None
    total_with_vat: float | None = None
    vendor: str | None = None
    purpose: str | None = None
    remark: str | None = None
    issues: list[str] = field(default_factory=list)

    @property
    def part_key(self) -> str:
        return normalize_part_number(self.part_number)


@dataclass
class DailyReport:
    """자재일보 파일 하나의 내용."""

    path: Path
    report_date: date
    records: list[PurchaseRecord]


def normalize_part_number(text: str) -> str:
    """검색용 부품번호: 앞뒤·중간 공백을 없애고 대문자로 바꾼다."""
    return _WHITESPACE.sub("", str(text)).upper()


def read_daily_report(path: str | Path) -> DailyReport:
    """자재일보 엑셀 파일을 읽어 입고 기록 목록을 돌려준다."""
    path = Path(path)
    try:
        workbook = load_workbook(path, read_only=True, data_only=True)
    except Exception as exc:  # 손상된 파일, .xls 등
        raise DailyReportError(f"엑셀 파일을 열 수 없음: {exc}") from exc

    try:
        sheet_names = workbook.sheetnames
        ordered = [SHEET_NAME] if SHEET_NAME in sheet_names else []
        ordered += [name for name in sheet_names if name != SHEET_NAME]
        for name in ordered:
            rows = [tuple(row) for row in workbook[name].iter_rows(values_only=True)]
            header_index = _find_header_row(rows)
            if header_index is None:
                continue
            report_date = _find_report_date(rows[:header_index], path)
            records = _read_records(rows, header_index, report_date)
            return DailyReport(path=path, report_date=report_date, records=records)
    finally:
        workbook.close()
    raise DailyReportError("'PART Number' 헤더를 찾을 수 없음")


def _cell_text(value) -> str:
    return "" if value is None else str(value).strip()


def _find_header_row(rows: list[tuple]) -> int | None:
    for index, row in enumerate(rows[:20]):
        if any(_cell_text(cell) == "PART Number" for cell in row):
            return index
    return None


def _find_report_date(top_rows: list[tuple], path: Path) -> date:
    for row in top_rows:
        for cell in row:
            if isinstance(cell, datetime):
                return cell.date()
            if isinstance(cell, date):
                return cell
            match = _DATE_IN_TEXT.search(_cell_text(cell))
            if match:
                return _make_date(*match.groups())
    # 셀에 날짜가 없으면 파일 이름(예: "자재일보 - 261127.xlsx")에서 찾는다
    match = _DATE_IN_FILENAME.search(path.stem)
    if match:
        yy, mm, dd = match.groups()
        return _make_date("20" + yy, mm, dd)
    raise DailyReportError("날짜를 찾을 수 없음 (시트 위쪽 셀과 파일 이름 모두)")


def _make_date(year: str, month: str, day: str) -> date:
    try:
        return date(int(year), int(month), int(day))
    except ValueError as exc:
        raise DailyReportError(f"잘못된 날짜: {year}-{month}-{day}") from exc


def _column_map(rows: list[tuple], header_index: int) -> dict[str, int]:
    columns: dict[str, int] = {}
    for col, cell in enumerate(rows[header_index]):
        name = TOP_HEADERS.get(_cell_text(cell))
        if name and name not in columns:
            columns[name] = col
    if header_index + 1 < len(rows):
        for col, cell in enumerate(rows[header_index + 1]):
            text = _cell_text(cell)
            for prefix, name in SUB_HEADERS.items():
                if text.startswith(prefix) and name not in columns:
                    columns[name] = col
    missing = {"part_number", "quantity", "unit_price"} - columns.keys()
    if missing:
        raise DailyReportError(f"필요한 열이 없음: {', '.join(sorted(missing))}")
    return columns


def _to_number(value) -> float | None:
    if value is None or isinstance(value, bool):
        return None
    if isinstance(value, (int, float)):
        return float(value)
    text = _cell_text(value).replace(",", "")
    if not text:
        return None
    try:
        return float(text)
    except ValueError:
        return None


def _to_text(value) -> str | None:
    text = _cell_text(value)
    return text or None


def _read_records(rows: list[tuple], header_index: int, report_date: date) -> list[PurchaseRecord]:
    columns = _column_map(rows, header_index)

    def get(row: tuple, name: str):
        col = columns.get(name)
        return row[col] if col is not None and col < len(row) else None

    records = []
    for row in rows[header_index + 2:]:
        part_number = _cell_text(get(row, "part_number"))
        if not part_number:
            continue
        row_no = _to_number(get(row, "row_no"))
        record = PurchaseRecord(
            report_date=report_date,
            part_number=part_number,
            row_no=int(row_no) if row_no is not None else None,
            manufacturer=_to_text(get(row, "manufacturer")),
            description=_to_text(get(row, "description")),
            quantity=_to_number(get(row, "quantity")),
            unit_price=_to_number(get(row, "unit_price")),
            total_with_vat=_to_number(get(row, "total_with_vat")),
            vendor=_to_text(get(row, "vendor")),
            purpose=_to_text(get(row, "purpose")),
            remark=_to_text(get(row, "remark")),
        )
        record.issues = check_record(record)
        records.append(record)
    return records


def check_record(record: PurchaseRecord) -> list[str]:
    """단가 계산에 쓰기 어려운 기록이면 그 이유를 돌려준다."""
    issues = []
    if not record.unit_price:
        issues.append(ISSUE_NO_PRICE)
    if not record.quantity:
        issues.append(ISSUE_NO_QUANTITY)
    if record.unit_price and round(record.unit_price, 2) != record.unit_price:
        # 3.8764...원처럼 소수점 셋째 자리 이하가 있으면 합계÷수량으로 만든 단가일 가능성이 높다
        # (수량을 잘못 읽은 경우 등). 거래명세표의 단가는 보통 소수점 둘째 자리까지다.
        issues.append(ISSUE_ODD_PRICE)
    if record.unit_price and record.quantity and record.total_with_vat:
        expected = record.quantity * record.unit_price * (1 + VAT_RATE)
        # 반올림 차이는 허용한다 (1원 또는 1%)
        if abs(expected - record.total_with_vat) > max(1.0, 0.01 * record.total_with_vat):
            issues.append(ISSUE_TOTAL_MISMATCH)
    return issues

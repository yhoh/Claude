"""물품구매품의서 엑셀 파일 읽기.

물품구매품의서 형식 (2013~2026년 파일에서 확인):
- 위쪽(결재란 아래)에 "13년5월21일", "20년 11월17일" 같은 품의 날짜가 있다. 날짜 형식 셀인 경우도 있다.
- 헤더 줄: `(번호), PART Code, Manufacturer, [MARK|Marking], Distributor, Description, Project,
  Last Buy Status(Date, Price, Qty), Current Stock, Unit Price, Qty, Total, Total(/w Tax),
  Bank Information, 결재방식|비고`. 연도마다 MARK 열 유무로 위치가 달라서 헤더 이름으로 찾는다.
- 'Last Buy Status' 아래 줄에 Date, Price, Qty 세부 헤더가 있다 (이전 구매 기록이라 쓰지 않는다).
- 품목 아래에 'Total' 줄과 '비고' 메모가 있다.
- Unit Price는 부가세 제외 원화 금액이다. 가끔 '4.5$'처럼 외화 문자열이 있다.
"""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from datetime import date, datetime
from pathlib import Path

from openpyxl import load_workbook

from bomcost.daily_report import (
    ISSUE_NO_PRICE,
    ISSUE_NO_QUANTITY,
    ISSUE_ODD_PRICE,
    ISSUE_TOTAL_MISMATCH,
    normalize_part_number,
)

ISSUE_FOREIGN_PRICE = "외화 단가"

# 단가 글자에 들어 있는 표시 → 통화 코드 (앞에 있는 것부터 검사)
CURRENCY_MARKS = [
    ("USD", "USD"), ("US$", "USD"), ("$", "USD"),
    ("EUR", "EUR"), ("€", "EUR"),
    ("JPY", "JPY"), ("엔", "JPY"), ("¥", "JPY"),
    ("CNY", "CNY"), ("RMB", "CNY"), ("위안", "CNY"),
]

# 헤더 이름(대소문자·공백 무시) → 필드 이름
HEADERS = {
    "partcode": "part_number",
    "manufacturer": "manufacturer",
    "mark": "marking",
    "marking": "marking",
    "distributor": "distributor",
    "description": "description",
    "project": "project",
    "unitprice": "unit_price",
    "qty": "quantity",
    "total": "total",
    "bankinformation": "bank",
    "결재방식": "remark",
    "비고": "remark",
}
# 'Total(/w Tax)', 'Total(/\ Tax)' 등 부가세 포함 합계 열
TAX_TOTAL_PREFIX = "total("

STOP_WORDS = {"total", "합계", "비고"}

_KOREAN_DATE = re.compile(r"(\d{2,4})\s*년\s*(\d{1,2})\s*월\s*(\d{1,2})\s*일")
_DOTTED_DATE = re.compile(r"(20\d{2})[-./](\d{1,2})[-./](\d{1,2})")
_FILENAME_DATE8 = re.compile(r"(?<!\d)(20\d{2})(\d{2})(\d{2})(?!\d)")
_FILENAME_DATE6 = re.compile(r"(?<!\d)(\d{2})(\d{2})(\d{2})(?!\d)")
_NUMBER = re.compile(r"-?\d[\d,]*(?:\.\d+)?")


class PurchaseRequestError(Exception):
    """물품구매품의서 형식으로 읽을 수 없는 파일."""


@dataclass
class RequestItem:
    """물품구매품의서의 품목 한 줄."""

    request_date: date
    part_number: str
    row_no: int | None = None
    manufacturer: str | None = None
    marking: str | None = None
    distributor: str | None = None
    description: str | None = None
    project: str | None = None
    unit_price: float | None = None
    price_text: str | None = None  # 숫자가 아닌 단가 원문 (예: '4.5$')
    currency: str | None = None  # 외화 단가의 통화 코드 (예: 'USD'), 원화면 None
    quantity: float | None = None
    total: float | None = None
    total_with_vat: float | None = None
    remark: str | None = None
    issues: list[str] = field(default_factory=list)

    @property
    def part_key(self) -> str:
        return normalize_part_number(self.part_number)


@dataclass
class PurchaseRequest:
    path: Path
    request_date: date
    items: list[RequestItem]


def read_purchase_request(path: str | Path) -> PurchaseRequest:
    """물품구매품의서 엑셀 파일을 읽어 품목 목록을 돌려준다."""
    path = Path(path)
    try:
        workbook = load_workbook(path, read_only=True, data_only=True)
    except Exception as exc:
        raise PurchaseRequestError(f"엑셀 파일을 열 수 없음: {exc}") from exc

    try:
        # 'PART Code' 헤더가 있는 첫 시트가 품의서다 (비교견적 시트에는 없다)
        for sheet in workbook.worksheets:
            rows = [tuple(row) for row in sheet.iter_rows(max_row=500, values_only=True)]
            header_index = _find_header_row(rows)
            if header_index is None:
                continue
            request_date = _find_request_date(rows[:header_index], path)
            items = _read_items(rows, header_index, request_date)
            return PurchaseRequest(path=path, request_date=request_date, items=items)
    finally:
        workbook.close()
    raise PurchaseRequestError("'PART Code' 헤더를 찾을 수 없음")


def _text(value) -> str:
    return "" if value is None else str(value).strip()


def _header_key(value) -> str:
    return re.sub(r"\s+", "", _text(value)).lower()


def _find_header_row(rows: list[tuple]) -> int | None:
    for index, row in enumerate(rows[:40]):
        if any(_header_key(cell) == "partcode" for cell in row):
            return index
    return None


def _find_request_date(top_rows: list[tuple], path: Path) -> date:
    for row in top_rows:
        for cell in row:
            if isinstance(cell, datetime):
                return cell.date()
            if isinstance(cell, date):
                return cell
            text = _text(cell)
            match = _KOREAN_DATE.search(text) or _DOTTED_DATE.search(text)
            if match:
                year, month, day = (int(v) for v in match.groups())
                found = _safe_date(year + 2000 if year < 100 else year, month, day)
                if found:
                    return found
    # 셀에 날짜가 없으면 파일 이름에서 찾는다 (예: -20170323, _130520_)
    for pattern, add in ((_FILENAME_DATE8, 0), (_FILENAME_DATE6, 2000)):
        for match in pattern.finditer(path.stem):
            year, month, day = (int(v) for v in match.groups())
            found = _safe_date(year + add, month, day)
            if found:
                return found
    raise PurchaseRequestError("날짜를 찾을 수 없음 (시트 위쪽 셀과 파일 이름 모두)")


def _safe_date(year: int, month: int, day: int) -> date | None:
    try:
        return date(year, month, day)
    except ValueError:
        return None


def _column_map(header: tuple) -> dict[str, int]:
    columns: dict[str, int] = {}
    for col, cell in enumerate(header):
        key = _header_key(cell)
        name = HEADERS.get(key)
        if name is None and key.startswith(TAX_TOTAL_PREFIX):
            name = "total_with_vat"
        if name and name not in columns:
            columns[name] = col
    missing = {"part_number", "unit_price", "quantity"} - columns.keys()
    if missing:
        raise PurchaseRequestError(f"필요한 열이 없음: {', '.join(sorted(missing))}")
    return columns


def parse_price(value) -> tuple[float | None, str | None, str | None]:
    """단가 셀 → (숫자, 숫자가 아닐 때 원문, 외화면 통화 코드)."""
    if value is None or isinstance(value, bool):
        return None, None, None
    if isinstance(value, (int, float)):
        return float(value), None, None
    text = _text(value)
    if not text:
        return None, None, None
    upper = text.upper()
    currency = next((code for mark, code in CURRENCY_MARKS if mark in upper), None)
    match = _NUMBER.search(text)
    number = float(match.group().replace(",", "")) if match else None
    return number, text, currency


def _to_number(value) -> float | None:
    number, _text_value, currency = parse_price(value)
    return None if currency else number


def _to_text(value) -> str | None:
    if isinstance(value, float) and value == int(value):
        value = int(value)  # 1154.0 → '1154'
    text = _text(value)
    return text or None


def _read_items(rows: list[tuple], header_index: int, request_date: date) -> list[RequestItem]:
    columns = _column_map(rows[header_index])
    part_col = columns["part_number"]

    def get(row: tuple, name: str):
        col = columns.get(name)
        return row[col] if col is not None and col < len(row) else None

    items = []
    # 헤더 다음 줄은 Last Buy Status의 세부 헤더(Date, Price, Qty)
    for row in rows[header_index + 2:]:
        first_cells = {_header_key(cell) for cell in row[:part_col + 1]}
        if first_cells & STOP_WORDS:
            break  # 'Total' 줄이나 '비고' 메모부터는 품목이 아니다
        part = get(row, "part_number")
        part_text = _to_text(part)
        if not part_text or part_text == "0":
            continue
        unit_price, price_text, currency = parse_price(get(row, "unit_price"))
        quantity = _to_number(get(row, "quantity"))
        row_no = _to_number(row[0]) if row and part_col > 0 else None
        if row_no is None and price_text is None and unit_price is None and quantity is None:
            continue  # 번호·단가·수량이 모두 없는 줄은 메모다 (예: '이하 공백', 'PCB 제작 수량 300EA')
        item = RequestItem(
            request_date=request_date,
            part_number=part_text,
            row_no=int(row_no) if row_no is not None else None,
            manufacturer=_to_text(get(row, "manufacturer")),
            marking=_to_text(get(row, "marking")),
            distributor=_to_text(get(row, "distributor")),
            description=_to_text(get(row, "description")),
            project=_to_text(get(row, "project")),
            unit_price=unit_price,
            price_text=price_text,
            currency=currency,
            quantity=quantity,
            total=_to_number(get(row, "total")),
            total_with_vat=_to_number(get(row, "total_with_vat")),
            remark=_to_text(get(row, "remark")),
        )
        item.issues = check_item(item)
        items.append(item)
    return items


def check_item(item: RequestItem) -> list[str]:
    """단가 계산에 쓰기 어려운 품목이면 그 이유를 돌려준다."""
    issues = []
    foreign = item.currency is not None
    if foreign:
        # 외화 단가는 DB에 넣을 때 그 날짜 환율로 원화로 바꾼다 (price_db.py). 못 바꾸면 이 표시가 남는다.
        issues.append(ISSUE_FOREIGN_PRICE)
    elif not item.unit_price:
        issues.append(ISSUE_NO_PRICE)
    elif round(item.unit_price, 2) != item.unit_price:
        issues.append(ISSUE_ODD_PRICE)
    if not item.quantity:
        issues.append(ISSUE_NO_QUANTITY)
    if not foreign and item.unit_price and item.quantity and item.total:
        expected = item.unit_price * item.quantity
        if abs(expected - item.total) > max(1.0, 0.01 * item.total):
            issues.append(ISSUE_TOTAL_MISMATCH)
    return issues

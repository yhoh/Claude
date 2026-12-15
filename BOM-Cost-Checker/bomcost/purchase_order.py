"""발주서 엑셀 파일 읽기.

발주서 형식 (2011~2026년 '발주서양식' 시트에서 확인):
- 위쪽에 받는 곳('업체명 귀중'), '일자', '발주번호'(2019년부터), '고객사'(= 발주한 업체) 칸이 있다.
  일자는 날짜 셀이거나 '2011.11.11', '2017.4.13' 같은 글자다.
- 헤더 줄: `No, 품명, 단가, Q'ty, 금액($|￦)`. 품명 칸은 여러 열이 병합되어 있고,
  단가 값은 헤더보다 한 칸 왼쪽(병합된 셀의 첫 칸)에 들어 있다.
- 품목 아래에 '합계', 'Discount', 'V.A.T' 줄과 '기타정보'(납기일 등)가 있다.
- 단가 통화는 셀 서식으로 구분한다: `[$$-409]`·`\\$` 서식은 달러, `"₩"`·`[$₩-412]` 서식은 원화.
  '0.9$'처럼 글자로 적힌 경우도 있다. 한 발주서 안에 달러와 원화가 섞여 있기도 하다.
  (금액 헤더의 '($)'는 양식에 그대로 남아 있는 경우가 많아 서식·글자로 알 수 없을 때만 참고한다.)
"""

from __future__ import annotations

import re
import unicodedata
from dataclasses import dataclass, field
from datetime import date, datetime
from pathlib import Path

from openpyxl import load_workbook

from bomcost.daily_report import ISSUE_NO_PRICE, ISSUE_NO_QUANTITY, ISSUE_ODD_PRICE, normalize_part_number
from bomcost.purchase_request import (
    _FILENAME_DATE6,
    _FILENAME_DATE8,
    _KOREAN_DATE,
    ISSUE_FOREIGN_PRICE,
    _safe_date,
    parse_price,
)

# 헤더 이름(공백 제거, 소문자) → 필드 이름. 앞에서부터 '포함'하는지 검사한다.
HEADER_WORDS = [
    ("품명", "name"),
    ("단가", "unit_price"),
    ("q'ty", "quantity"),
    ("qty", "quantity"),
    ("수량", "quantity"),
    ("금액", "amount"),
]
STOP_WORDS = ("합계", "discount", "v.a.t", "vat", "기타정보", "total")

# 셀 서식의 통화 표시. `[$<기호>-<지역>]` 안의 기호를 먼저 보고, 없으면 서식 글자 전체를 본다.
_FORMAT_BRACKET = re.compile(r"\[\$([^\]\-]*)-?([0-9A-Fa-f]*)\]")
_BRACKET_CURRENCY = {"$": "USD", "US$": "USD", "€": "EUR", "₩": "KRW", "\\": "KRW", "円": "JPY", "元": "CNY"}
_YEN_LOCALES = {"411": "JPY", "804": "CNY", "404": "CNY"}
# '2011.11.11', '2017.4.13', '2012,02.06'(오타), '12.07.06'(연도 두 자리) 같은 일자 글자
_DOTTED_DATE = re.compile(r"(?<!\d)((?:20)?\d{2})\s*[-./,]\s*(\d{1,2})\s*[-./,]\s*(\d{1,2})(?!\d)")
# 단가 칸 밖에 적힌 단가로 인정하는 값: 숫자 셀이나 '2,784' 같은 숫자 글자 (규격 '12M' 같은 글자는 아님)
_PLAIN_NUMBER = re.compile(r"^\s*\d[\d,]*(?:\.\d+)?\s*$")
# 셀에 섞여 있는 폭 없는 공백 (예: '24G-61YGD\u200b2NL')
_ZERO_WIDTH = re.compile("[\u200b-\u200d\u2060\ufeff]")
# 품명 끝의 괄호 설명: 'G2825BB2C (GPS 모듈)' → 부품번호 'G2825BB2C', 설명 'GPS 모듈'
_TRAILING_NOTE = re.compile(r"^(.*?\S)\s*\(([^()]*)\)\s*$", re.S)
# 금액 헤더 '금액($)'처럼 서식·글자로 통화를 알 수 없을 때, 이 값보다 작은 단가만 헤더의 외화로 본다
HEADER_CURRENCY_MAX_PRICE = 100


class PurchaseOrderError(Exception):
    """발주서 형식으로 읽을 수 없는 파일."""


@dataclass
class OrderItem:
    """발주서의 품목 한 줄."""

    order_date: date
    part_number: str
    item_name: str  # 품명 칸 원문
    row_no: int | None = None
    description: str | None = None  # 품명 끝의 괄호 설명
    unit_price: float | None = None  # 원화면 원, 외화면 외화 금액
    price_text: str | None = None  # 숫자가 아닌 단가 원문 (예: '0.9$')
    currency: str | None = None  # 외화 통화 코드 (예: 'USD'), 원화면 None
    quantity: float | None = None
    amount: float | None = None  # 금액 칸 (단가와 같은 통화)
    vendor: str | None = None  # 고객사 (발주한 업체)
    order_no: str | None = None
    issues: list[str] = field(default_factory=list)

    @property
    def part_key(self) -> str:
        return normalize_part_number(self.part_number)


@dataclass
class PurchaseOrder:
    path: Path
    order_date: date
    vendor: str | None
    order_no: str | None
    items: list[OrderItem]


def read_purchase_order(path: str | Path) -> PurchaseOrder:
    """발주서 엑셀 파일을 읽어 품목 목록을 돌려준다."""
    path = Path(path)
    try:
        # 셀 서식(통화)을 봐야 하므로 values_only로 읽지 않는다
        workbook = load_workbook(path, read_only=True, data_only=True)
    except Exception as exc:
        raise PurchaseOrderError(f"엑셀 파일을 열 수 없음: {exc}") from exc

    try:
        # '품명'과 '단가' 헤더가 있는 첫 시트가 발주서다
        for sheet in workbook.worksheets:
            rows = [_row_cells(row) for row in sheet.iter_rows(max_row=200)]
            header_index = _find_header_row(rows)
            if header_index is None:
                continue
            top = [[value for value, _fmt in row] for row in rows[:header_index]]
            order_date = _find_order_date(top, path)
            vendor = _label_value(top, ("고객사",)) or _recipient(top)
            order_no = _label_value(top, ("발주번호",))
            items = _read_items(rows, header_index, order_date, vendor, order_no)
            return PurchaseOrder(path, order_date, vendor, order_no, items)
    finally:
        workbook.close()
    raise PurchaseOrderError("'품명'·'단가' 헤더를 찾을 수 없음")


def _row_cells(row) -> list[tuple]:
    """시트 한 줄 → [(값, 셀 서식), ...] (A열부터 빈칸도 자리를 지킨다)."""
    cells: list[tuple] = []
    for cell in row:
        col = getattr(cell, "column", None)
        if col is None:  # 빈 셀(EmptyCell)
            cells.append((None, None))
            continue
        while len(cells) < col - 1:
            cells.append((None, None))
        cells.append((cell.value, getattr(cell, "number_format", None)))
    return cells


def _text(value) -> str:
    if value is None:
        return ""
    if isinstance(value, float) and value == int(value):
        value = int(value)  # 750311591.0 → '750311591'
    return _ZERO_WIDTH.sub("", unicodedata.normalize("NFKC", str(value))).strip()


def _key(value) -> str:
    return re.sub(r"\s+", "", _text(value)).lower()


def _find_header_row(rows: list[list[tuple]]) -> int | None:
    for index, row in enumerate(rows[:60]):
        keys = [_key(value) for value, _fmt in row]
        if any("품명" in k for k in keys) and any("단가" in k for k in keys):
            return index
    return None


def _label_value(rows: list[list], labels: tuple[str, ...]):
    """'일자', '고객사' 같은 이름 칸 오른쪽의 첫 값."""
    for row in rows:
        for col, value in enumerate(row):
            if _key(value) in labels:
                for right in row[col + 1:col + 6]:
                    if right is not None and _text(right):
                        return right if isinstance(right, (datetime, date)) else _text(right)
    return None


def _recipient(rows: list[list]) -> str | None:
    """'업체명 귀중'의 받는 곳 (고객사 칸이 비었을 때)."""
    for row in rows:
        for col, value in enumerate(row):
            if _key(value) == "귀중":
                names = [_text(v) for v in row[:col] if _text(v)]
                if names:
                    return names[-1]
    return None


def _find_order_date(rows: list[list], path: Path) -> date:
    value = _label_value(rows, ("일자", "발주일자", "발주일"))
    found = _parse_date(value)
    if found:
        return found
    # 일자 칸이 비었거나 읽을 수 없으면 파일 이름에서 찾는다 (예: '3종 발주서_20261016', '_130626')
    for pattern, add in ((_FILENAME_DATE8, 0), (_FILENAME_DATE6, 2000)):
        for match in pattern.finditer(path.stem):
            year, month, day = (int(v) for v in match.groups())
            found = _safe_date(year + add, month, day)
            if found:
                return found
    raise PurchaseOrderError("발주 일자를 찾을 수 없음 ('일자' 칸과 파일 이름 모두)")


def _parse_date(value) -> date | None:
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    text = _text(value)
    match = _DOTTED_DATE.search(text) or _KOREAN_DATE.search(text)
    if not match:
        return None
    year, month, day = (int(v) for v in match.groups())
    return _safe_date(year + 2000 if year < 100 else year, month, day)


def _column_map(header: list[tuple]) -> dict[str, int]:
    columns: dict[str, int] = {}
    for col, (value, _fmt) in enumerate(header):
        key = _key(value)
        for word, name in HEADER_WORDS:
            if word in key and name not in columns:
                columns[name] = col
                break
        if key == "no" and "row_no" not in columns:
            columns["row_no"] = col
    missing = {"name", "unit_price", "quantity"} - columns.keys()
    if missing:
        raise PurchaseOrderError(f"필요한 열이 없음: {', '.join(sorted(missing))}")
    return columns


def header_currency(value) -> str | None:
    """금액 헤더 '금액($)' → 'USD', '금액(￦)' → 'KRW'."""
    text = _text(value)
    if "₩" in text or "원" in text.replace("금액", ""):
        return "KRW"
    _number, _text_value, currency = parse_price(text)
    return currency


def format_currency(number_format: str | None) -> str | None:
    """셀 서식의 통화: `_-[$$-409]* #,##0.00` → 'USD', `"₩"#,##0` → 'KRW', 통화 표시가 없으면 None."""
    if not number_format or number_format == "General":
        return None
    fmt = unicodedata.normalize("NFKC", number_format)
    for symbol, locale in _FORMAT_BRACKET.findall(fmt):
        if symbol in ("¥", "￥"):
            return _YEN_LOCALES.get(locale.upper().lstrip("0"), "JPY")
        if symbol in _BRACKET_CURRENCY:
            return _BRACKET_CURRENCY[symbol]
        if symbol.upper() in ("USD", "EUR", "JPY", "CNY", "KRW"):
            return symbol.upper()
    rest = _FORMAT_BRACKET.sub("", fmt)
    rest = re.sub(r'"([^"]*)"', r"\1", rest)  # "₩"#,##0 → ₩#,##0
    if "₩" in rest:
        return "KRW"
    if "$" in rest:
        return "USD"
    if "€" in rest:
        return "EUR"
    if "¥" in rest:
        return "JPY"
    return None


def read_price(value, number_format: str | None, fallback: str | None) -> tuple[float | None, str | None, str | None]:
    """단가 셀 → (숫자, 숫자가 아닐 때 원문, 외화면 통화 코드 / 원화면 None).

    통화는 글자('0.9$') → 셀 서식 → 금액 헤더(fallback, 작은 단가만) 순으로 정한다.
    """
    number, text, currency = parse_price(value)
    if number is None:
        return None, text, None
    if currency is None and text and ("₩" in text or "원" in text):
        currency = "KRW"
    if currency is None:
        currency = format_currency(number_format)
    if currency is None and fallback and fallback != "KRW" and number < HEADER_CURRENCY_MAX_PRICE:
        currency = fallback
    return number, text, None if currency in (None, "KRW") else currency


def split_item_name(name: str) -> tuple[str, str | None]:
    """품명 → (부품번호, 설명). 끝의 괄호 설명만 떼어 낸다."""
    match = _TRAILING_NOTE.match(name)
    if match and match.group(2).strip():
        return match.group(1).strip(), match.group(2).strip()
    return name, None


def _read_items(rows, header_index, order_date, vendor, order_no) -> list[OrderItem]:
    header = rows[header_index]
    columns = _column_map(header)
    name_col, price_col, qty_col = columns["name"], columns["unit_price"], columns["quantity"]
    amount_col = columns.get("amount")
    fallback = header_currency(header[amount_col][0]) if amount_col is not None else None
    # 단가 값은 헤더 칸이나 그 왼쪽 칸(병합 셀의 첫 칸)에 있다. 품명·수량 칸은 넘지 않는다.
    price_cols = [c for c in (price_col, price_col - 1, price_col + 1) if name_col < c < qty_col]
    # 단가가 병합 칸 밖(품명과 수량 사이의 다른 칸)에 적힌 발주서도 있다. 그런 칸은 숫자일 때만 단가로 본다.
    other_cols = [c for c in range(qty_col - 1, name_col, -1) if c not in price_cols]

    def cell(row, col):
        return row[col] if col is not None and col < len(row) else (None, None)

    items = []
    for row in rows[header_index + 1:]:
        keys = [_key(value) for value, _fmt in row[:name_col + 1]]
        if any(k.startswith(STOP_WORDS) for k in keys if k):
            break  # '합계' 줄부터는 품목이 아니다
        name = _text(cell(row, name_col)[0])
        if not name or name == "0":
            continue
        price_value, price_format = next(
            (cell(row, c) for c in price_cols if cell(row, c)[0] not in (None, "")), (None, None))
        if price_value is None:
            price_value, price_format = next(
                (cell(row, c) for c in other_cols if _is_number(cell(row, c)[0])), (None, None))
        unit_price, price_text, currency = read_price(price_value, price_format, fallback)
        quantity, _t, _c = parse_price(cell(row, qty_col)[0])
        amount, _t, _c = parse_price(cell(row, amount_col)[0]) if amount_col is not None else (None, None, None)
        row_no, _t, _c = parse_price(cell(row, columns.get("row_no"))[0])
        part_number, description = split_item_name(" ".join(name.split()))
        item = OrderItem(
            order_date=order_date,
            part_number=part_number,
            item_name=name,
            row_no=int(row_no) if row_no is not None else None,
            description=description,
            unit_price=unit_price,
            price_text=price_text,
            currency=currency,
            quantity=quantity,
            amount=amount,
            vendor=vendor,
            order_no=order_no,
        )
        item.issues = check_item(item)
        items.append(item)
    return items


def _is_number(value) -> bool:
    if isinstance(value, bool):
        return False
    if isinstance(value, (int, float)):
        return True
    return isinstance(value, str) and bool(_PLAIN_NUMBER.match(value))


def check_item(item: OrderItem) -> list[str]:
    """단가 계산에 쓰기 어려운 품목이면 그 이유를 돌려준다."""
    issues = []
    if item.currency is not None:
        # 외화 단가는 DB에 넣을 때 발주 날짜 환율로 원화로 바꾼다 (price_db.py). 못 바꾸면 이 표시가 남는다.
        issues.append(ISSUE_FOREIGN_PRICE)
    elif not item.unit_price:
        issues.append(ISSUE_NO_PRICE)
    elif round(item.unit_price, 2) != item.unit_price:
        issues.append(ISSUE_ODD_PRICE)
    if not item.quantity:
        issues.append(ISSUE_NO_QUANTITY)
    return issues

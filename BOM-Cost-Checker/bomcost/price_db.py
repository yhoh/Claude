"""부품 단가 DB (SQLite).

세 가지 자료를 각각 따로 저장한다.
- 자재일보 (입고 기록): source_files, purchases 테이블
- 물품구매품의서 (구매 품의 품목): request_files, request_items 테이블
- 발주서 (발주 품목): order_files, order_items 테이블

폴더의 파일을 모두 읽어, 같은 부품을 여러 번 산 기록까지 한 줄도 빠짐없이 저장한다.
다시 갱신할 때는 새 파일과 바뀐 파일만 읽는다.
"""

from __future__ import annotations

import sqlite3
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta
from pathlib import Path
from typing import Callable, Iterator

from bomcost.daily_report import (
    DailyReportError,
    PurchaseRecord,
    normalize_part_number,
    read_daily_report,
)
from bomcost.exchange import (
    SOURCE as RATE_SOURCE,
    ExchangeRate,
    ExchangeRateError,
    RateFetcher,
    SeriesFetcher,
    fetch_rate,
    fetch_series,
)
from bomcost.purchase_order import OrderItem, PurchaseOrderError, read_purchase_order
from bomcost.purchase_request import (
    ISSUE_FOREIGN_PRICE,
    PurchaseRequestError,
    RequestItem,
    read_purchase_request,
)

SCHEMA_VERSION = 4

SCHEMA = """
CREATE TABLE IF NOT EXISTS meta (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
-- 읽어 들인 자재일보 파일. path는 자재일보 폴더 기준 상대 경로다.
CREATE TABLE IF NOT EXISTS source_files (
    id           INTEGER PRIMARY KEY,
    path         TEXT NOT NULL UNIQUE,
    size         INTEGER NOT NULL,
    mtime        REAL NOT NULL,
    report_date  TEXT NOT NULL,
    imported_at  TEXT NOT NULL,
    record_count INTEGER NOT NULL
);
-- 입고 기록. 같은 부품의 여러 번 구매가 모두 남는다.
CREATE TABLE IF NOT EXISTS purchases (
    id             INTEGER PRIMARY KEY,
    file_id        INTEGER NOT NULL REFERENCES source_files(id) ON DELETE CASCADE,
    report_date    TEXT NOT NULL,
    row_no         INTEGER,
    part_number    TEXT NOT NULL,
    part_key       TEXT NOT NULL,
    manufacturer   TEXT,
    description    TEXT,
    quantity       REAL,
    unit_price     REAL,
    total_with_vat REAL,
    vendor         TEXT,
    purpose        TEXT,
    remark         TEXT,
    issues         TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS idx_purchases_part_key ON purchases(part_key);
CREATE INDEX IF NOT EXISTS idx_purchases_report_date ON purchases(report_date);
-- 읽어 들인 물품구매품의서 파일. path는 물품구매품의서 폴더 기준 상대 경로다.
CREATE TABLE IF NOT EXISTS request_files (
    id           INTEGER PRIMARY KEY,
    path         TEXT NOT NULL UNIQUE,
    size         INTEGER NOT NULL,
    mtime        REAL NOT NULL,
    report_date  TEXT NOT NULL,
    imported_at  TEXT NOT NULL,
    record_count INTEGER NOT NULL
);
-- 물품구매품의서 품목. Unit Price는 부가세 제외 금액이다.
CREATE TABLE IF NOT EXISTS request_items (
    id             INTEGER PRIMARY KEY,
    file_id        INTEGER NOT NULL REFERENCES request_files(id) ON DELETE CASCADE,
    request_date   TEXT NOT NULL,
    row_no         INTEGER,
    part_number    TEXT NOT NULL,
    part_key       TEXT NOT NULL,
    manufacturer   TEXT,
    marking        TEXT,
    distributor    TEXT,
    description    TEXT,
    project        TEXT,
    unit_price     REAL,
    price_text     TEXT,
    quantity       REAL,
    total          REAL,
    total_with_vat REAL,
    remark         TEXT,
    issues         TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS idx_request_items_part_key ON request_items(part_key);
CREATE INDEX IF NOT EXISTS idx_request_items_date ON request_items(request_date);
-- 읽어 들인 발주서 파일. path는 발주서 폴더 기준 상대 경로다.
CREATE TABLE IF NOT EXISTS order_files (
    id           INTEGER PRIMARY KEY,
    path         TEXT NOT NULL UNIQUE,
    size         INTEGER NOT NULL,
    mtime        REAL NOT NULL,
    report_date  TEXT NOT NULL,
    imported_at  TEXT NOT NULL,
    record_count INTEGER NOT NULL
);
-- 발주서 품목. unit_price는 원화 단가다 (외화는 발주 날짜 환율로 바꾼 값, 바꾸기 전에는 NULL).
CREATE TABLE IF NOT EXISTS order_items (
    id            INTEGER PRIMARY KEY,
    file_id       INTEGER NOT NULL REFERENCES order_files(id) ON DELETE CASCADE,
    order_date    TEXT NOT NULL,
    row_no        INTEGER,
    part_number   TEXT NOT NULL,
    part_key      TEXT NOT NULL,
    item_name     TEXT NOT NULL,  -- 품명 칸 원문
    name_key      TEXT NOT NULL,  -- 품명 검색용 (공백 없음, 대문자)
    description   TEXT,
    unit_price    REAL,
    price_text    TEXT,
    quantity      REAL,
    amount        REAL,           -- 금액 칸 (단가와 같은 통화)
    vendor        TEXT,
    order_no      TEXT,
    issues        TEXT NOT NULL DEFAULT '',
    currency      TEXT,
    foreign_price REAL,
    exchange_rate REAL,
    rate_date     TEXT
);
CREATE INDEX IF NOT EXISTS idx_order_items_part_key ON order_items(part_key);
CREATE INDEX IF NOT EXISTS idx_order_items_date ON order_items(order_date);
-- 영업일별 환율 (1 외화 = rate 원). DB 갱신 때 2013년부터 어제까지 미리 받아 둔다.
CREATE TABLE IF NOT EXISTS rate_history (
    currency   TEXT NOT NULL,
    rate_date  TEXT NOT NULL,
    rate       REAL NOT NULL,
    source     TEXT NOT NULL,
    fetched_at TEXT NOT NULL,
    PRIMARY KEY (currency, rate_date)
);
"""

# 미리 저장할 환율의 통화와 시작 날짜 (물품구매품의서가 2013년부터 있다)
RATE_CURRENCIES = ("USD", "EUR", "JPY", "CNY")
RATE_START = date(2013, 1, 1)
# 휴일이 길어도 이 기간 안의 직전 영업일 환율을 쓴다
RATE_LOOKBACK_DAYS = 14

# 스키마 2 → 3: 물품구매품의서 외화 단가를 원화로 바꾼 정보
REQUEST_ITEM_EXTRA_COLUMNS = {
    "currency": "TEXT",        # 외화 통화 코드 (예: USD). 원화면 NULL
    "foreign_price": "REAL",   # 외화 단가 원래 금액 (예: 4.5)
    "exchange_rate": "REAL",   # 적용한 환율 (1 외화 = ? 원). 아직 못 받아왔으면 NULL
    "rate_date": "TEXT",       # 적용한 환율의 날짜
}

ISSUE_SEPARATOR = "; "

# 외화 단가를 원화로 바꾸는 표: (품목 테이블, 날짜 열)
FOREIGN_PRICE_TABLES = (("request_items", "request_date"), ("order_items", "order_date"))
# 자료 종류 → 파일 테이블
FILE_TABLES = {"daily": "source_files", "request": "request_files", "order": "order_files"}


@dataclass
class Purchase:
    """DB에 저장된 입고 기록 한 줄."""

    report_date: date
    part_number: str
    quantity: float | None
    unit_price: float | None
    total_with_vat: float | None
    vendor: str | None
    purpose: str | None
    remark: str | None
    manufacturer: str | None
    description: str | None
    source_path: str
    row_no: int | None
    issues: list[str]

    @property
    def usable(self) -> bool:
        """원가 계산에 쓸 수 있는 단가인지 (문제 표시가 없는 기록)."""
        return not self.issues and bool(self.unit_price)


@dataclass
class RequestRecord:
    """DB에 저장된 물품구매품의서 품목 한 줄."""

    request_date: date
    part_number: str
    manufacturer: str | None
    marking: str | None
    distributor: str | None
    description: str | None
    project: str | None
    unit_price: float | None
    price_text: str | None
    quantity: float | None
    total: float | None
    total_with_vat: float | None
    remark: str | None
    source_path: str
    row_no: int | None
    issues: list[str]
    currency: str | None = None
    foreign_price: float | None = None
    exchange_rate: float | None = None
    rate_date: date | None = None

    @property
    def usable(self) -> bool:
        return not self.issues and bool(self.unit_price)


@dataclass
class OrderRecord:
    """DB에 저장된 발주서 품목 한 줄."""

    order_date: date
    part_number: str
    item_name: str
    description: str | None
    unit_price: float | None
    price_text: str | None
    quantity: float | None
    amount: float | None
    vendor: str | None
    order_no: str | None
    source_path: str
    row_no: int | None
    issues: list[str]
    currency: str | None = None
    foreign_price: float | None = None
    exchange_rate: float | None = None
    rate_date: date | None = None

    @property
    def usable(self) -> bool:
        return not self.issues and bool(self.unit_price)


@dataclass
class UpdateSummary:
    """DB 갱신 결과."""

    added_files: int = 0
    updated_files: int = 0
    unchanged_files: int = 0
    added_records: int = 0
    failed: list[tuple[str, str]] = field(default_factory=list)  # (경로, 이유)
    converted_prices: int = 0  # 이번에 원화로 바꾼 외화 단가 수
    pending_prices: int = 0  # 환율을 못 받아와 아직 외화로 남은 단가 수
    rate_error: str | None = None  # 환율을 못 받아온 이유


@dataclass
class RateSyncSummary:
    """환율 미리 저장 결과."""

    added_days: int = 0  # 새로 저장한 (통화, 날짜) 수
    synced_until: date | None = None  # 이 날짜까지 받아 둠
    error: str | None = None  # 받아오지 못한 이유


@dataclass
class DbStats:
    file_count: int
    record_count: int
    part_count: int
    issue_count: int
    first_date: date | None
    last_date: date | None


ProgressCallback = Callable[[int, int, str], None]  # (현재 번호, 전체 개수, 파일 경로)


class PriceDb:
    """부품 단가 DB."""

    def __init__(self, db_path: str | Path, rate_fetcher: RateFetcher = fetch_rate,
                 series_fetcher: SeriesFetcher = fetch_series):
        self.db_path = Path(db_path)
        self.rate_fetcher = rate_fetcher
        self.series_fetcher = series_fetcher
        Path(self.db_path).parent.mkdir(parents=True, exist_ok=True)  # 처음 만들 때 폴더도 만든다
        self.conn = sqlite3.connect(self.db_path)
        self.conn.row_factory = sqlite3.Row
        self.conn.execute("PRAGMA foreign_keys = ON")
        self.conn.executescript(SCHEMA)
        existing = {row["name"] for row in self.conn.execute("PRAGMA table_info(request_items)")}
        for name, sql_type in REQUEST_ITEM_EXTRA_COLUMNS.items():
            if name not in existing:  # 예전 DB 파일이면 열을 추가한다
                self.conn.execute(f"ALTER TABLE request_items ADD COLUMN {name} {sql_type}")
        self.conn.execute(
            "INSERT OR REPLACE INTO meta(key, value) VALUES ('schema_version', ?)",
            (str(SCHEMA_VERSION),),
        )
        self.conn.commit()

    def close(self) -> None:
        self.conn.close()

    def __enter__(self) -> PriceDb:
        return self

    def __exit__(self, *exc) -> None:
        self.close()

    # ---- 갱신 ----

    def update_from_folder(
        self, folder: str | Path, progress: ProgressCallback | None = None
    ) -> UpdateSummary:
        """자재일보 폴더 전체(하위 폴더 포함)를 읽어 DB를 갱신한다.

        이미 읽은 파일 중 크기와 수정 시각이 같은 파일은 건너뛴다.
        바뀐 파일은 예전 기록을 지우고 다시 읽는다.
        폴더에서 사라진 파일의 기록은 지우지 않는다 (폴더를 잘못 골라도 DB가 비지 않도록).
        """

        def read(path: Path) -> tuple[date, list[PurchaseRecord]]:
            report = read_daily_report(path)
            return report.report_date, report.records

        return self._update(folder, "source_files", read, DailyReportError,
                            self._insert_records, progress)

    def update_requests_from_folder(
        self, folder: str | Path, progress: ProgressCallback | None = None
    ) -> UpdateSummary:
        """물품구매품의서 폴더 전체(하위 폴더 포함)를 읽어 DB를 갱신한다. 규칙은 자재일보와 같다."""

        def read(path: Path) -> tuple[date, list[RequestItem]]:
            request = read_purchase_request(path)
            return request.request_date, request.items

        summary = self._update(folder, "request_files", read, PurchaseRequestError,
                               self._insert_request_items, progress)
        self.convert_foreign_prices(summary, tables=(("request_items", "request_date"),))
        return summary

    def update_orders_from_folder(
        self, folder: str | Path, progress: ProgressCallback | None = None
    ) -> UpdateSummary:
        """발주서 폴더 전체(하위 폴더 포함)를 읽어 DB를 갱신한다. 규칙은 자재일보와 같다.
        달러 등 외화 단가는 발주 날짜의 환율로 원화로 바꾼다."""

        def read(path: Path) -> tuple[date, list[OrderItem]]:
            order = read_purchase_order(path)
            return order.order_date, order.items

        summary = self._update(folder, "order_files", read, PurchaseOrderError,
                               self._insert_order_items, progress)
        self.convert_foreign_prices(summary, tables=(("order_items", "order_date"),))
        return summary

    # ---- 외화 단가 → 원화 ----

    def convert_foreign_prices(self, summary: UpdateSummary | None = None,
                               tables=FOREIGN_PRICE_TABLES) -> UpdateSummary:
        """아직 원화로 바꾸지 못한 외화 단가를 품의·발주 날짜의 환율로 바꾼다.

        인터넷이 안 되면 그대로 두고 '외화 단가' 표시를 남긴다. 다음 DB 갱신 때 다시 시도한다.
        """
        summary = summary or UpdateSummary()
        network_failed = False
        for table, date_column in tables:
            network_failed = self._convert_table(table, date_column, summary, network_failed)
        return summary

    def _convert_table(self, table: str, date_column: str, summary: UpdateSummary,
                       network_failed: bool) -> bool:
        rows = self.conn.execute(
            f"SELECT id, {date_column} AS day, currency, foreign_price, issues FROM {table}"
            " WHERE currency IS NOT NULL AND exchange_rate IS NULL AND foreign_price IS NOT NULL"
        ).fetchall()
        for row in rows:
            day = date.fromisoformat(row["day"])
            rate = self.rate_for(row["currency"], day)
            if rate is None and not network_failed:
                try:
                    rate = self.rate_fetcher(row["currency"], day)
                except ExchangeRateError as exc:
                    # 한 번 실패하면 이번 갱신에서는 더 묻지 않는다 (파일마다 기다리지 않게)
                    network_failed, summary.rate_error = True, str(exc)
                else:
                    self._save_rates(rate.currency, [(rate.rate_date, rate.rate)])
            if rate is None:
                summary.pending_prices += 1
                continue
            issues = [i for i in row["issues"].split(ISSUE_SEPARATOR) if i and i != ISSUE_FOREIGN_PRICE]
            with self.conn:
                self.conn.execute(
                    f"UPDATE {table} SET unit_price = ?, exchange_rate = ?, rate_date = ?, issues = ?"
                    " WHERE id = ?",
                    (round(row["foreign_price"] * rate.rate, 2), rate.rate, rate.rate_date.isoformat(),
                     ISSUE_SEPARATOR.join(issues), row["id"]),
                )
            summary.converted_prices += 1
        return network_failed

    # ---- 환율 미리 저장 ----

    def sync_rates(self, end: date | None = None, currencies=RATE_CURRENCIES, start: date = RATE_START,
                   progress: ProgressCallback | None = None) -> RateSyncSummary:
        """start ~ end(기본: 어제)의 영업일별 환율을 통화마다 받아 DB에 저장한다.

        이미 받아 둔 기간은 다시 받지 않고, 빠진 앞·뒤 기간만 1년 단위로 받는다.
        인터넷이 안 되면 거기서 멈추고 이유를 돌려준다 (저장된 환율은 그대로 쓸 수 있다).
        """
        end = end or date.today() - timedelta(days=1)
        summary = RateSyncSummary()
        jobs = []  # (통화, 시작, 끝)
        for currency in currencies:
            first, synced = self._rate_range(currency)
            if first is None or synced is None:
                ranges = [(start, end)]
            else:
                ranges = []
                if first > start + timedelta(days=RATE_LOOKBACK_DAYS):
                    ranges.append((start, first - timedelta(days=1)))
                if synced < end:
                    ranges.append((synced + timedelta(days=1), end))
            for range_start, range_end in ranges:
                jobs += [(currency, s, e) for s, e in _split_by_year(range_start, range_end)]

        for index, (currency, range_start, range_end) in enumerate(jobs, start=1):
            if progress:
                progress(index, len(jobs), f"{currency} {range_start} ~ {range_end}")
            if not _has_weekday(range_start, range_end):
                # 주말만 남았으면 받을 환율이 없다
                self._set_meta(f"rates_synced_until:{currency}", end.isoformat())
                continue
            try:
                rows = self.series_fetcher(currency, range_start, range_end)
            except ExchangeRateError as exc:
                summary.error = str(exc)
                break
            summary.added_days += self._save_rates(currency, rows)
            if range_end >= end:
                self._set_meta(f"rates_synced_until:{currency}", end.isoformat())
        synced = [self._rate_range(c)[1] for c in currencies]
        summary.synced_until = min(synced) if all(synced) else None
        return summary

    def rate_for(self, currency: str, day: date) -> ExchangeRate | None:
        """저장된 환율 중 day 또는 그 직전 영업일(14일 이내)의 환율."""
        row = self.conn.execute(
            "SELECT rate, rate_date, source FROM rate_history"
            " WHERE currency = ? AND rate_date <= ? AND rate_date >= ?"
            " ORDER BY rate_date DESC LIMIT 1",
            (currency, day.isoformat(), (day - timedelta(days=RATE_LOOKBACK_DAYS)).isoformat()),
        ).fetchone()
        if row is None:
            return None
        return ExchangeRate(currency, row["rate"], date.fromisoformat(row["rate_date"]), row["source"])

    def rate_stats(self) -> tuple[int, date | None, date | None]:
        """(저장된 환율 수, 첫 날짜, 마지막 날짜)"""
        row = self.conn.execute(
            "SELECT COUNT(*) AS n, MIN(rate_date) AS first, MAX(rate_date) AS last FROM rate_history"
        ).fetchone()
        return (row["n"],
                date.fromisoformat(row["first"]) if row["first"] else None,
                date.fromisoformat(row["last"]) if row["last"] else None)

    def _rate_range(self, currency: str) -> tuple[date | None, date | None]:
        """(저장된 첫 환율 날짜, 받아 둔 마지막 날짜)"""
        row = self.conn.execute(
            "SELECT MIN(rate_date) AS first FROM rate_history WHERE currency = ?", (currency,)
        ).fetchone()
        synced = self.conn.execute(
            "SELECT value FROM meta WHERE key = ?", (f"rates_synced_until:{currency}",)
        ).fetchone()
        return (date.fromisoformat(row["first"]) if row["first"] else None,
                date.fromisoformat(synced["value"]) if synced else None)

    def _save_rates(self, currency: str, rows: list[tuple[date, float]]) -> int:
        now = datetime.now().isoformat(timespec="seconds")
        with self.conn:
            before = self.conn.total_changes
            self.conn.executemany(
                "INSERT OR IGNORE INTO rate_history(currency, rate_date, rate, source, fetched_at)"
                " VALUES (?, ?, ?, ?, ?)",
                [(currency, day.isoformat(), rate, RATE_SOURCE, now) for day, rate in rows],
            )
            return self.conn.total_changes - before

    def source_folder(self, kind: str) -> str | None:
        """마지막 DB 갱신 때 읽은 폴더. kind: 'daily'(자재일보), 'request'(물품구매품의서), 'order'(발주서)."""
        table = FILE_TABLES[kind]
        row = self.conn.execute("SELECT value FROM meta WHERE key = ?", (f"folder:{table}",)).fetchone()
        return row["value"] if row else None

    def _set_meta(self, key: str, value: str) -> None:
        with self.conn:
            self.conn.execute("INSERT OR REPLACE INTO meta(key, value) VALUES (?, ?)", (key, value))

    def _update(self, folder, file_table, read, error_type, insert, progress) -> UpdateSummary:
        folder = Path(folder)
        if not folder.is_dir():
            raise FileNotFoundError(f"폴더가 없음: {folder}")

        summary = UpdateSummary()
        # 원본 파일을 열 때 쓰도록 폴더 위치를 기억해 둔다 (DB에는 폴더 안의 상대 경로만 있다)
        self._set_meta(f"folder:{file_table}", str(folder.resolve()))
        files = list(find_report_files(folder))
        for index, path in enumerate(files, start=1):
            rel_path = path.relative_to(folder).as_posix()
            if progress:
                progress(index, len(files), rel_path)
            stat = path.stat()
            existing = self.conn.execute(
                f"SELECT id, size, mtime FROM {file_table} WHERE path = ?", (rel_path,)
            ).fetchone()
            if existing and existing["size"] == stat.st_size and existing["mtime"] == stat.st_mtime:
                summary.unchanged_files += 1
                continue
            try:
                file_date, records = read(path)
            except error_type as exc:
                summary.failed.append((rel_path, str(exc)))
                continue
            except Exception as exc:  # 예상 못 한 형식도 파일 하나만 건너뛰고 계속한다
                summary.failed.append((rel_path, f"읽기 오류: {exc}"))
                continue

            with self.conn:  # 파일 하나 단위로 커밋
                if existing:
                    self.conn.execute(f"DELETE FROM {file_table} WHERE id = ?", (existing["id"],))
                cursor = self.conn.execute(
                    f"INSERT INTO {file_table}(path, size, mtime, report_date, imported_at, record_count)"
                    " VALUES (?, ?, ?, ?, ?, ?)",
                    (
                        rel_path,
                        stat.st_size,
                        stat.st_mtime,
                        file_date.isoformat(),
                        datetime.now().isoformat(timespec="seconds"),
                        len(records),
                    ),
                )
                insert(cursor.lastrowid, records)

            summary.added_records += len(records)
            if existing:
                summary.updated_files += 1
            else:
                summary.added_files += 1
        return summary

    def _insert_request_items(self, file_id: int, items: list[RequestItem]) -> None:
        self.conn.executemany(
            "INSERT INTO request_items(file_id, request_date, row_no, part_number, part_key,"
            " manufacturer, marking, distributor, description, project, unit_price, price_text,"
            " quantity, total, total_with_vat, remark, issues, currency, foreign_price)"
            " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            [
                (
                    file_id, i.request_date.isoformat(), i.row_no, i.part_number, i.part_key,
                    i.manufacturer, i.marking, i.distributor, i.description, i.project,
                    # 외화 단가는 원화로 바꾸기 전까지 unit_price를 비워 둔다
                    None if i.currency else i.unit_price, i.price_text,
                    i.quantity, i.total, i.total_with_vat, i.remark,
                    ISSUE_SEPARATOR.join(i.issues),
                    i.currency, i.unit_price if i.currency else None,
                )
                for i in items
            ],
        )

    def _insert_order_items(self, file_id: int, items: list[OrderItem]) -> None:
        self.conn.executemany(
            "INSERT INTO order_items(file_id, order_date, row_no, part_number, part_key, item_name, name_key,"
            " description, unit_price, price_text, quantity, amount, vendor, order_no, issues,"
            " currency, foreign_price)"
            " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            [
                (
                    file_id, i.order_date.isoformat(), i.row_no, i.part_number, i.part_key,
                    i.item_name, normalize_part_number(i.item_name), i.description,
                    # 외화 단가는 원화로 바꾸기 전까지 unit_price를 비워 둔다
                    None if i.currency else i.unit_price, i.price_text,
                    i.quantity, i.amount, i.vendor, i.order_no,
                    ISSUE_SEPARATOR.join(i.issues),
                    i.currency, i.unit_price if i.currency else None,
                )
                for i in items
            ],
        )

    def _insert_records(self, file_id: int, records: list[PurchaseRecord]) -> None:
        self.conn.executemany(
            "INSERT INTO purchases(file_id, report_date, row_no, part_number, part_key,"
            " manufacturer, description, quantity, unit_price, total_with_vat,"
            " vendor, purpose, remark, issues)"
            " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            [
                (
                    file_id,
                    r.report_date.isoformat(),
                    r.row_no,
                    r.part_number,
                    r.part_key,
                    r.manufacturer,
                    r.description,
                    r.quantity,
                    r.unit_price,
                    r.total_with_vat,
                    r.vendor,
                    r.purpose,
                    r.remark,
                    ISSUE_SEPARATOR.join(r.issues),
                )
                for r in records
            ],
        )

    # ---- 조회 ----

    def find_purchases(self, part_number: str, contains: bool = False) -> list[Purchase]:
        """부품번호의 입고 기록을 최근 날짜부터 모두 돌려준다.

        대소문자와 공백은 구분하지 않는다. `#`는 아무 글자 하나와 맞는다
        (예: BOM의 `CL05#104#K#####` → `CL05A104KA5NNNC`).
        contains=True이면 부품번호 일부만 맞아도 찾는다.
        """
        condition = part_condition(part_number, contains)
        if condition is None:
            return []
        where, arg = condition
        rows = self.conn.execute(
            "SELECT p.*, f.path AS source_path FROM purchases p"
            " JOIN source_files f ON f.id = p.file_id"
            f" WHERE {where} ORDER BY p.report_date DESC, p.id DESC",
            (arg,),
        ).fetchall()
        return [_row_to_purchase(row) for row in rows]

    def find_requests(self, part_number: str, contains: bool = False) -> list[RequestRecord]:
        """부품번호의 물품구매품의서 품목을 최근 날짜부터 모두 돌려준다. 검색 규칙은 find_purchases와 같다."""
        condition = part_condition(part_number, contains)
        if condition is None:
            return []
        where, arg = condition
        rows = self.conn.execute(
            "SELECT p.*, f.path AS source_path FROM request_items p"
            " JOIN request_files f ON f.id = p.file_id"
            f" WHERE {where} ORDER BY p.request_date DESC, p.id DESC",
            (arg,),
        ).fetchall()
        return [_row_to_request(row) for row in rows]

    def find_orders(self, part_number: str, contains: bool = False) -> list[OrderRecord]:
        """부품번호의 발주서 품목을 최근 날짜부터 모두 돌려준다. 검색 규칙은 find_purchases와 같다.
        contains=True이면 품명 칸 전체에서 찾는다 (예: '아답타 24V/5A (WTS-2405W)'의 'WTS-2405W')."""
        condition = part_condition(part_number, contains)
        if condition is None:
            return []
        where, arg = condition
        if contains:
            where = where.replace("p.part_key", "p.name_key")
        rows = self.conn.execute(
            "SELECT p.*, f.path AS source_path FROM order_items p"
            " JOIN order_files f ON f.id = p.file_id"
            f" WHERE {where} ORDER BY p.order_date DESC, p.id DESC",
            (arg,),
        ).fetchall()
        return [_row_to_order(row) for row in rows]

    def latest_order_price(self, part_number: str) -> OrderRecord | None:
        """문제 표시가 없는 가장 최근 발주서 단가."""
        for record in self.find_orders(part_number):
            if record.usable:
                return record
        return None

    def order_stats(self) -> DbStats:
        return self._stats("order_files", "order_items", "order_date")

    def latest_request_price(self, part_number: str) -> RequestRecord | None:
        """문제 표시가 없는 가장 최근 물품구매품의서 단가."""
        for record in self.find_requests(part_number):
            if record.usable:
                return record
        return None

    def request_stats(self) -> DbStats:
        return self._stats("request_files", "request_items", "request_date")

    def latest_price(self, part_number: str) -> Purchase | None:
        """문제 표시가 없는 가장 최근 입고 기록."""
        for purchase in self.find_purchases(part_number):
            if purchase.usable:
                return purchase
        return None

    def stats(self) -> DbStats:
        """자재일보 DB 요약."""
        return self._stats("source_files", "purchases", "report_date")

    def _stats(self, file_table: str, record_table: str, date_column: str) -> DbStats:
        row = self.conn.execute(
            f"SELECT (SELECT COUNT(*) FROM {file_table}) AS file_count,"
            " COUNT(*) AS record_count,"
            " COUNT(DISTINCT part_key) AS part_count,"
            " SUM(CASE WHEN issues != '' THEN 1 ELSE 0 END) AS issue_count,"
            f" MIN({date_column}) AS first_date, MAX({date_column}) AS last_date"
            f" FROM {record_table}"
        ).fetchone()
        return DbStats(
            file_count=row["file_count"],
            record_count=row["record_count"],
            part_count=row["part_count"],
            issue_count=row["issue_count"] or 0,
            first_date=date.fromisoformat(row["first_date"]) if row["first_date"] else None,
            last_date=date.fromisoformat(row["last_date"]) if row["last_date"] else None,
        )


def find_report_files(folder: Path) -> Iterator[Path]:
    """폴더 아래의 엑셀 파일을 이름순으로 찾는다. 엑셀 임시 파일(~$...)은 뺀다."""
    for path in sorted(folder.rglob("*")):
        if (
            path.is_file()
            and path.suffix.lower() in (".xlsx", ".xlsm", ".xls")
            and not path.name.startswith("~$")
        ):
            yield path


def _has_weekday(start: date, end: date) -> bool:
    return any((start + timedelta(days=i)).weekday() < 5 for i in range(min((end - start).days + 1, 7)))


def _split_by_year(start: date, end: date) -> list[tuple[date, date]]:
    """긴 기간을 1년 단위로 나눈다 (한 번에 받는 양을 줄이려고)."""
    ranges = []
    while start <= end:
        year_end = min(date(start.year, 12, 31), end)
        ranges.append((start, year_end))
        start = year_end + timedelta(days=1)
    return ranges


def part_condition(part_number: str, contains: bool = False) -> tuple[str, str] | None:
    """부품번호 검색 조건 (SQL WHERE 절, 인자). 검색어가 비면 None.

    대소문자와 공백은 구분하지 않는다. `#`는 아무 글자 하나와 맞는다.
    contains=True이면 부품번호 일부만 맞아도 찾는다.
    """
    key = normalize_part_number(part_number)
    if not key:
        return None
    if "#" in key or contains:
        escaped = key.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        pattern = escaped.replace("#", "_")
        if contains:
            pattern = f"%{pattern}%"
        return "p.part_key LIKE ? ESCAPE '\\'", pattern
    return "p.part_key = ?", key


def _row_to_request(row: sqlite3.Row) -> RequestRecord:
    return RequestRecord(
        request_date=date.fromisoformat(row["request_date"]),
        part_number=row["part_number"],
        manufacturer=row["manufacturer"],
        marking=row["marking"],
        distributor=row["distributor"],
        description=row["description"],
        project=row["project"],
        unit_price=row["unit_price"],
        price_text=row["price_text"],
        currency=row["currency"],
        foreign_price=row["foreign_price"],
        exchange_rate=row["exchange_rate"],
        rate_date=date.fromisoformat(row["rate_date"]) if row["rate_date"] else None,
        quantity=row["quantity"],
        total=row["total"],
        total_with_vat=row["total_with_vat"],
        remark=row["remark"],
        source_path=row["source_path"],
        row_no=row["row_no"],
        issues=row["issues"].split(ISSUE_SEPARATOR) if row["issues"] else [],
    )


def _row_to_order(row: sqlite3.Row) -> OrderRecord:
    return OrderRecord(
        order_date=date.fromisoformat(row["order_date"]),
        part_number=row["part_number"],
        item_name=row["item_name"],
        description=row["description"],
        unit_price=row["unit_price"],
        price_text=row["price_text"],
        quantity=row["quantity"],
        amount=row["amount"],
        vendor=row["vendor"],
        order_no=row["order_no"],
        currency=row["currency"],
        foreign_price=row["foreign_price"],
        exchange_rate=row["exchange_rate"],
        rate_date=date.fromisoformat(row["rate_date"]) if row["rate_date"] else None,
        source_path=row["source_path"],
        row_no=row["row_no"],
        issues=row["issues"].split(ISSUE_SEPARATOR) if row["issues"] else [],
    )


def _row_to_purchase(row: sqlite3.Row) -> Purchase:
    return Purchase(
        report_date=date.fromisoformat(row["report_date"]),
        part_number=row["part_number"],
        quantity=row["quantity"],
        unit_price=row["unit_price"],
        total_with_vat=row["total_with_vat"],
        vendor=row["vendor"],
        purpose=row["purpose"],
        remark=row["remark"],
        manufacturer=row["manufacturer"],
        description=row["description"],
        source_path=row["source_path"],
        row_no=row["row_no"],
        issues=row["issues"].split(ISSUE_SEPARATOR) if row["issues"] else [],
    )

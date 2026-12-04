"""부품 단가 DB (SQLite).

두 가지 자료를 각각 따로 저장한다.
- 자재일보 (입고 기록): source_files, purchases 테이블
- 물품구매품의서 (구매 품의 품목): request_files, request_items 테이블

폴더의 파일을 모두 읽어, 같은 부품을 여러 번 산 기록까지 한 줄도 빠짐없이 저장한다.
다시 갱신할 때는 새 파일과 바뀐 파일만 읽는다.
"""

from __future__ import annotations

import sqlite3
from dataclasses import dataclass, field
from datetime import date, datetime
from pathlib import Path
from typing import Callable, Iterator

from bomcost.daily_report import (
    DailyReportError,
    PurchaseRecord,
    normalize_part_number,
    read_daily_report,
)
from bomcost.purchase_request import (
    PurchaseRequestError,
    RequestItem,
    read_purchase_request,
)

SCHEMA_VERSION = 2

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
"""

ISSUE_SEPARATOR = "; "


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

    def __init__(self, db_path: str | Path):
        self.db_path = Path(db_path)
        self.conn = sqlite3.connect(self.db_path)
        self.conn.row_factory = sqlite3.Row
        self.conn.execute("PRAGMA foreign_keys = ON")
        self.conn.executescript(SCHEMA)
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

        return self._update(folder, "request_files", read, PurchaseRequestError,
                            self._insert_request_items, progress)

    def _update(self, folder, file_table, read, error_type, insert, progress) -> UpdateSummary:
        folder = Path(folder)
        if not folder.is_dir():
            raise FileNotFoundError(f"폴더가 없음: {folder}")

        summary = UpdateSummary()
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
            " quantity, total, total_with_vat, remark, issues)"
            " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            [
                (
                    file_id, i.request_date.isoformat(), i.row_no, i.part_number, i.part_key,
                    i.manufacturer, i.marking, i.distributor, i.description, i.project,
                    i.unit_price, i.price_text, i.quantity, i.total, i.total_with_vat, i.remark,
                    ISSUE_SEPARATOR.join(i.issues),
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
        quantity=row["quantity"],
        total=row["total"],
        total_with_vat=row["total_with_vat"],
        remark=row["remark"],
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

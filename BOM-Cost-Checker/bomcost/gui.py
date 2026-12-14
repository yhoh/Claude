"""윈도우 화면 (tkinter).

- 자재일보 폴더, 물품구매품의서 폴더, 발주서 폴더, 단가 DB 파일을 고르고 [DB 갱신]을 누르면 DB를 만들거나 갱신한다.
- 부품번호를 입력하고 [조회]를 누르면 검색 결과가 나란히 세 창에 나온다.
  왼쪽부터 물품구매품의서(구매 품의 품목), 발주서(발주 품목), 자재일보(입고 기록)이다.
- 각 결과 표는 열 제목을 누르면 그 항목으로 정렬된다.
- 결과 표의 줄을 더블 클릭(또는 Enter)하면 그 기록이 들어 있는 원본 엑셀 파일을 연다.
- 고른 폴더와 DB 파일은 설정 파일에 저장해서 다음 실행 때 그대로 쓴다.
"""

from __future__ import annotations

import gc
import json
import os
import queue
import subprocess
import sys
import threading
import tkinter as tk
from dataclasses import dataclass
from pathlib import Path
from tkinter import filedialog, messagebox, ttk
from typing import Any, Callable

from bomcost import __version__
from bomcost.exchange import RateFetcher, SeriesFetcher, fetch_rate, fetch_series
from bomcost.price_db import (
    DbStats,
    OrderRecord,
    PriceDb,
    Purchase,
    RateSyncSummary,
    RequestRecord,
    UpdateSummary,
)

APP_TITLE = "BOM Cost Checker"
ISSUE_TAG = "issue"
SORT_ASC_MARK = " ▲"
SORT_DESC_MARK = " ▼"


def format_number(value: float | None) -> str:
    """수량·금액 표시: 30360.000000000004 같은 부동소수점 오차는 정수로 보이게 한다."""
    if value is None:
        return ""
    if abs(value - round(value)) < 1e-6:
        return f"{round(value):,}"
    return f"{value:,.2f}".rstrip("0").rstrip(".")


def format_price(value: float | None) -> str:
    return format_number(value) if value else ""


def _issues_text(record) -> str | None:
    return ", ".join(record.issues) or None


@dataclass
class Column:
    """결과 표의 열 하나."""

    id: str
    title: str
    width: int
    anchor: str
    text: Callable[[Any], str]  # 표에 보일 글자
    key: Callable[[Any], Any]  # 정렬 기준 값 (None이면 맨 아래)


# 오른쪽: 자재일보 입고 기록
DAILY_COLUMNS = [
    Column("date", "입고일", 90, "center", lambda p: p.report_date.isoformat(), lambda p: p.report_date),
    Column("part", "부품번호", 170, "w", lambda p: p.part_number, lambda p: p.part_number),
    Column("qty", "수량", 70, "e", lambda p: format_number(p.quantity), lambda p: p.quantity),
    Column("price", "단가(원)", 80, "e", lambda p: format_price(p.unit_price), lambda p: p.unit_price or None),
    Column("total", "합계(부가세포함)", 110, "e", lambda p: format_number(p.total_with_vat),
           lambda p: p.total_with_vat or None),
    Column("vendor", "입고처", 110, "w", lambda p: p.vendor or "", lambda p: p.vendor),
    Column("purpose", "용도", 90, "w", lambda p: p.purpose or "", lambda p: p.purpose),
    Column("remark", "비고", 120, "w", lambda p: p.remark or "", lambda p: p.remark),
    Column("issues", "확인 필요", 100, "w", lambda p: _issues_text(p) or "", _issues_text),
    Column("source", "원본 파일", 180, "w", lambda p: p.source_path, lambda p: p.source_path),
]

# 왼쪽: 물품구매품의서 품목
REQUEST_COLUMNS = [
    Column("date", "품의일", 90, "center", lambda r: r.request_date.isoformat(), lambda r: r.request_date),
    Column("part", "PART Code", 170, "w", lambda r: r.part_number, lambda r: r.part_number),
    Column("price", "Unit Price(원)", 95, "e",
           lambda r: format_price(r.unit_price) or (r.price_text or ""),
           lambda r: r.unit_price or None),
    Column("qty", "Qty", 70, "e", lambda r: format_number(r.quantity), lambda r: r.quantity),
    Column("total", "Total", 100, "e", lambda r: format_number(r.total), lambda r: r.total or None),
    Column("maker", "Manufacturer", 110, "w", lambda r: r.manufacturer or "", lambda r: r.manufacturer),
    Column("distributor", "Distributor", 100, "w", lambda r: r.distributor or "", lambda r: r.distributor),
    Column("project", "Project", 110, "w", lambda r: _one_line(r.project), lambda r: r.project),
    Column("description", "Description", 180, "w", lambda r: _one_line(r.description), lambda r: r.description),
    Column("issues", "확인 필요", 100, "w", lambda r: _issues_text(r) or "", _issues_text),
    Column("foreign", "외화 단가 (환율)", 190, "w", lambda r: foreign_text(r), lambda r: r.foreign_price),
    Column("source", "원본 파일", 220, "w", lambda r: r.source_path, lambda r: r.source_path),
]


# 가운데: 발주서 품목
ORDER_COLUMNS = [
    Column("date", "발주일", 90, "center", lambda r: r.order_date.isoformat(), lambda r: r.order_date),
    Column("part", "품명", 170, "w", lambda r: r.part_number, lambda r: r.part_number),
    Column("price", "단가(원)", 90, "e", lambda r: format_price(r.unit_price) or (r.price_text or ""),
           lambda r: r.unit_price or None),
    Column("qty", "Q'ty", 70, "e", lambda r: format_number(r.quantity), lambda r: r.quantity),
    Column("vendor", "고객사", 110, "w", lambda r: r.vendor or "", lambda r: r.vendor),
    Column("issues", "확인 필요", 100, "w", lambda r: _issues_text(r) or "", _issues_text),
    Column("foreign", "외화 단가 (환율)", 190, "w", lambda r: foreign_text(r), lambda r: r.foreign_price),
    Column("amount", "금액 (발주서 통화)", 110, "e", lambda r: format_number(r.amount), lambda r: r.amount or None),
    Column("order_no", "발주번호", 120, "w", lambda r: r.order_no or "", lambda r: r.order_no),
    Column("description", "품명 원문", 200, "w", lambda r: _one_line(r.item_name), lambda r: r.item_name),
    Column("source", "원본 파일", 220, "w", lambda r: r.source_path, lambda r: r.source_path),
]

# 자료 종류 → 화면 이름
KIND_NAMES = {"request": "물품구매품의서", "order": "발주서", "daily": "자재일보"}


def record_date(record):
    """기록의 날짜 (입고일, 품의일, 발주일)."""
    for name in ("report_date", "request_date", "order_date"):
        value = getattr(record, name, None)
        if value is not None:
            return value
    return None


def foreign_text(record: RequestRecord | OrderRecord) -> str:
    """외화 단가 표시: '4.5 USD × 1,060.42 (2014-01-14)', 환율을 못 받아왔으면 '4.5 USD (환율 없음)'."""
    if not record.currency:
        return ""
    amount = f"{format_number(record.foreign_price)} {record.currency}"
    if record.exchange_rate is None:
        return f"{amount} (환율 없음)"
    return f"{amount} × {format_number(record.exchange_rate)} ({record.rate_date})"


def _one_line(text: str | None) -> str:
    return " / ".join(part.strip() for part in text.splitlines() if part.strip()) if text else ""


def sort_records(rows: list, column: Column, descending: bool) -> list:
    """열 기준으로 정렬한다. 값이 빈 행은 오름차순·내림차순 모두 맨 아래에 둔다.
    글자는 대소문자를 구분하지 않고, 값이 같으면 최근 날짜가 위로 온다."""
    filled = [r for r in rows if column.key(r) is not None]
    empty = [r for r in rows if column.key(r) is None]

    def value(r):
        v = column.key(r)
        return v.casefold() if isinstance(v, str) else v

    filled.sort(key=record_date, reverse=True)
    filled.sort(key=value, reverse=descending)
    return filled + empty


def settings_path() -> Path:
    """설정 파일 위치: Windows는 %APPDATA%\\BOMCostChecker, 그 밖에는 ~/.config/bomcost."""
    base = os.environ.get("APPDATA")
    folder = Path(base) / "BOMCostChecker" if base else Path.home() / ".config" / "bomcost"
    return folder / "settings.json"


def default_db_path() -> Path:
    """DB 파일을 고르지 않았을 때 쓰는 내 PC의 단가 DB 위치.

    Windows: %LOCALAPPDATA%\\BOMCostChecker\\단가DB.db (사용자마다 따로, 로밍 프로필에 올라가지 않음)
    """
    base = os.environ.get("LOCALAPPDATA")
    folder = Path(base) / "BOMCostChecker" if base else Path.home() / ".local" / "share" / "bomcost"
    return folder / "단가DB.db"


# 프로그램 폴더에 두는 공통 설정 파일(선택). 배포 담당자가 자료 폴더나 DB 위치를 적어 두면
# 처음 실행하는 사람(개인 설정이 아직 없는 사람)에게 그 값이 채워진다.
DEFAULT_SETTINGS_FILE = Path(__file__).resolve().parent.parent / "default_settings.json"


def read_json(path: Path) -> dict:
    try:
        data = json.loads(path.read_text(encoding="utf-8-sig"))
        return data if isinstance(data, dict) else {}
    except (OSError, ValueError):
        return {}


def load_settings(path: Path, defaults_file: Path | None = None) -> dict:
    """개인 설정을 읽는다. 개인 설정에 없는 항목은 프로그램 폴더의 공통 설정 값으로 채운다."""
    settings = read_json(defaults_file or DEFAULT_SETTINGS_FILE)
    settings.update({k: v for k, v in read_json(path).items() if v})
    return settings


def save_settings(path: Path, settings: dict) -> None:
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(settings, ensure_ascii=False, indent=2), encoding="utf-8")
    except OSError:
        pass  # 설정 저장 실패는 프로그램 사용에 지장이 없다


def stats_text(s: DbStats) -> str:
    return (f"파일 {s.file_count:,}개, {s.record_count:,}줄, 부품 {s.part_count:,}종, "
            f"확인 필요 {s.issue_count}줄, {s.first_date or '-'} ~ {s.last_date or '-'}")


class ResultTable:
    """검색 결과 창 하나: 요약 글자 + 정렬되는 표."""

    def __init__(self, parent, title: str, columns: list[Column], on_open: Callable[[Any], None] | None = None):
        self.columns = columns
        self.rows: list = []
        self.shown: list = []  # 표에 보이는 순서대로의 기록 (줄 id = 순번)
        self.on_open = on_open
        self.sort_column: str | None = None  # None이면 DB 순서 (최근 날짜부터)
        self.sort_descending = False
        self.summary_var = tk.StringVar()

        self.frame = ttk.LabelFrame(parent, text=title)
        ttk.Label(self.frame, textvariable=self.summary_var, font=("", 10, "bold")).pack(
            anchor="w", padx=6, pady=(4, 0))

        table_frame = ttk.Frame(self.frame)
        table_frame.pack(fill="both", expand=True, padx=6, pady=4)
        self.table = ttk.Treeview(table_frame, columns=[c.id for c in columns], show="headings")
        for col in columns:
            self.table.heading(col.id, text=col.title, command=lambda c=col.id: self.sort_by(c))
            self.table.column(col.id, width=col.width, minwidth=40, anchor=col.anchor, stretch=False)
        self.table.tag_configure(ISSUE_TAG, foreground="#b00020")
        self.table.bind("<Double-1>", self._on_double_click)
        self.table.bind("<Return>", lambda _event: self.open_selected())
        yscroll = ttk.Scrollbar(table_frame, orient="vertical", command=self.table.yview)
        xscroll = ttk.Scrollbar(table_frame, orient="horizontal", command=self.table.xview)
        self.table.configure(yscrollcommand=yscroll.set, xscrollcommand=xscroll.set)
        self.table.grid(row=0, column=0, sticky="nsew")
        yscroll.grid(row=0, column=1, sticky="ns")
        xscroll.grid(row=1, column=0, sticky="ew")
        table_frame.rowconfigure(0, weight=1)
        table_frame.columnconfigure(0, weight=1)

    def set_rows(self, rows: list, summary: str) -> None:
        self.rows = rows
        self.summary_var.set(summary)
        self._fill()

    def sort_by(self, column_id: str) -> None:
        """열 제목을 누르면 그 열로 정렬한다. 같은 열을 다시 누르면 순서가 뒤집힌다."""
        if self.sort_column == column_id:
            self.sort_descending = not self.sort_descending
        else:
            self.sort_column = column_id
            self.sort_descending = False
        self._fill()

    def record_at(self, item_id: str):
        return self.shown[int(item_id)] if item_id else None

    def open_item(self, item_id: str) -> None:
        record = self.record_at(item_id)
        if record is not None and self.on_open:
            self.on_open(record)

    def open_selected(self) -> None:
        selection = self.table.selection()
        if selection:
            self.open_item(selection[0])

    def _on_double_click(self, event) -> None:
        # 열 제목을 더블 클릭한 경우(정렬)는 무시하고, 줄을 더블 클릭했을 때만 연다
        if self.table.identify_region(event.x, event.y) in ("cell", "tree"):
            self.open_item(self.table.identify_row(event.y))

    def column_values(self, column_id: str) -> list[str]:
        index = [c.id for c in self.columns].index(column_id)
        return [self.table.item(item, "values")[index] for item in self.table.get_children()]

    def _fill(self) -> None:
        rows = self.rows
        if self.sort_column:
            column = next(c for c in self.columns if c.id == self.sort_column)
            rows = sort_records(rows, column, self.sort_descending)
        self.table.delete(*self.table.get_children())
        self.shown = list(rows)
        for index, r in enumerate(self.shown):
            self.table.insert("", "end", iid=str(index), values=[c.text(r) for c in self.columns],
                              tags=(ISSUE_TAG,) if r.issues else ())
        # 정렬 중인 열 제목에 ▲(오름차순) / ▼(내림차순) 표시
        for col in self.columns:
            mark = ""
            if col.id == self.sort_column:
                mark = SORT_DESC_MARK if self.sort_descending else SORT_ASC_MARK
            self.table.heading(col.id, text=col.title + mark)


class PriceDbApp:
    """단가 DB 화면."""

    def __init__(self, root: tk.Tk, settings_file: Path | None = None,
                 rate_fetcher: RateFetcher = fetch_rate, series_fetcher: SeriesFetcher = fetch_series,
                 file_opener: Callable[[Path], None] | None = None, default_db: Path | None = None):
        self.root = root
        self.file_opener = file_opener or open_file
        self.rate_fetcher = rate_fetcher
        self.series_fetcher = series_fetcher
        self.last_rate_sync: RateSyncSummary | None = None
        self.settings_file = settings_file or settings_path()
        settings = load_settings(self.settings_file)

        self.folder_var = tk.StringVar(value=settings.get("report_folder", ""))
        self.request_folder_var = tk.StringVar(value=settings.get("request_folder", ""))
        self.order_folder_var = tk.StringVar(value=settings.get("order_folder", ""))
        # DB 파일을 따로 고르지 않으면 내 PC의 기본 위치에 만든다 (사용자마다 각자의 DB)
        self.db_var = tk.StringVar(value=settings.get("db_path") or str(default_db or default_db_path()))
        self.part_var = tk.StringVar()
        self.status_var = tk.StringVar()
        self.progress_var = tk.StringVar()

        self.busy = False
        self.events: queue.Queue = queue.Queue()
        self.last_summaries: dict[str, UpdateSummary] = {}
        self.last_error: str | None = None

        root.title(f"{APP_TITLE} {__version__} - 부품 단가 DB")
        root.geometry("1800x850")
        root.minsize(900, 550)
        self._build()
        self.refresh_status()

    # ---- 화면 구성 ----

    def _build(self) -> None:
        pad = {"padx": 6, "pady": 3}

        setup = ttk.LabelFrame(self.root, text="단가 DB 만들기·갱신")
        setup.pack(fill="x", padx=8, pady=(8, 4))
        setup.columnconfigure(1, weight=1)

        rows = [
            ("자재일보 폴더", self.folder_var, self.choose_folder),
            ("물품구매품의서 폴더", self.request_folder_var, self.choose_request_folder),
            ("발주서 폴더", self.order_folder_var, self.choose_order_folder),
            ("단가 DB 파일", self.db_var, self.choose_db),
        ]
        for index, (label, var, command) in enumerate(rows):
            ttk.Label(setup, text=label).grid(row=index, column=0, sticky="w", **pad)
            ttk.Entry(setup, textvariable=var).grid(row=index, column=1, sticky="ew", **pad)
            ttk.Button(setup, text="찾아보기…", command=command).grid(row=index, column=2, **pad)

        action = ttk.Frame(setup)
        action.grid(row=len(rows), column=0, columnspan=3, sticky="ew", **pad)
        action.columnconfigure(1, weight=1)
        self.update_button = ttk.Button(action, text="DB 갱신", command=self.start_update)
        self.update_button.grid(row=0, column=0, padx=(0, 8))
        self.progress = ttk.Progressbar(action, mode="determinate")
        self.progress.grid(row=0, column=1, sticky="ew")
        ttk.Label(action, textvariable=self.progress_var, width=70).grid(row=0, column=2, padx=(8, 0), sticky="w")

        self.log = tk.Text(setup, height=6, wrap="none", state="disabled")
        self.log.grid(row=len(rows) + 1, column=0, columnspan=3, sticky="ew", **pad)

        lookup = ttk.LabelFrame(self.root, text="부품 조회")
        lookup.pack(fill="both", expand=True, padx=8, pady=4)

        bar = ttk.Frame(lookup)
        bar.pack(fill="x", **pad)
        ttk.Label(bar, text="부품번호").pack(side="left")
        entry = ttk.Entry(bar, textvariable=self.part_var, width=36)
        entry.pack(side="left", padx=6)
        entry.bind("<Return>", lambda _event: self.lookup())
        ttk.Button(bar, text="조회", command=self.lookup).pack(side="left")
        ttk.Label(bar, text="  (# = 아무 글자 하나, 정확히 맞는 부품이 없으면 일부만 맞는 부품을 찾음, "
                            "열 제목을 누르면 정렬, 줄을 더블 클릭하면 원본 엑셀 열기)", foreground="gray").pack(side="left")

        # 나란히 세 검색 결과 창: 왼쪽 물품구매품의서, 가운데 발주서, 오른쪽 자재일보
        # (창 사이 경계선을 끌어서 폭을 바꿀 수 있다)
        panes = ttk.PanedWindow(lookup, orient="horizontal")
        panes.pack(fill="both", expand=True, **pad)
        self.request_table = ResultTable(panes, "물품구매품의서 (구매 품의)", REQUEST_COLUMNS,
                                         on_open=lambda r: self.open_source(r, "request"))
        self.order_table = ResultTable(panes, "발주서 (발주 품목)", ORDER_COLUMNS,
                                       on_open=lambda r: self.open_source(r, "order"))
        self.daily_table = ResultTable(panes, "자재일보 (입고 기록)", DAILY_COLUMNS,
                                       on_open=lambda r: self.open_source(r, "daily"))
        for table in self.result_tables:
            panes.add(table.frame, weight=1)
        self.panes = panes
        # 처음 화면에 나올 때 세 창을 같은 폭으로 나눈다 (표의 열 폭 합이 달라 저절로는 같지 않다)
        self._panes_split = False
        panes.bind("<Configure>", self._split_panes_evenly, add="+")

        ttk.Label(self.root, textvariable=self.status_var, relief="sunken", anchor="w").pack(
            fill="x", side="bottom")

    def _split_panes_evenly(self, event=None) -> None:
        width = self.panes.winfo_width()
        if self._panes_split or width < 300:
            return
        self._panes_split = True
        count = len(self.result_tables)
        for index in range(count - 1):
            self.panes.sashpos(index, width * (index + 1) // count)

    @property
    def result_tables(self) -> list[ResultTable]:
        """화면 왼쪽부터의 결과 창."""
        return [self.request_table, self.order_table, self.daily_table]

    # ---- 설정 ----

    def choose_folder(self) -> None:
        self._choose_folder(self.folder_var, "자재일보 폴더 선택")

    def choose_request_folder(self) -> None:
        self._choose_folder(self.request_folder_var, "물품구매품의서 폴더 선택")

    def choose_order_folder(self) -> None:
        self._choose_folder(self.order_folder_var, "발주서 폴더 선택")

    def _choose_folder(self, var: tk.StringVar, title: str) -> None:
        folder = filedialog.askdirectory(title=title, initialdir=var.get() or None)
        if folder:
            var.set(str(Path(folder)))
            self._save_settings()
            self.refresh_status()

    def choose_db(self) -> None:
        current = Path(self.db_var.get()) if self.db_var.get() else None
        path = filedialog.asksaveasfilename(
            title="단가 DB 파일 선택 (없으면 새로 만듭니다)",
            initialdir=str(current.parent) if current else None,
            initialfile=current.name if current else "prices.db",
            defaultextension=".db",
            filetypes=[("단가 DB", "*.db"), ("모든 파일", "*.*")],
            confirmoverwrite=False,
        )
        if path:
            self.db_var.set(str(Path(path)))
            self._save_settings()
            self.refresh_status()

    def _save_settings(self) -> None:
        save_settings(self.settings_file, {
            "report_folder": self.folder_var.get(),
            "request_folder": self.request_folder_var.get(),
            "order_folder": self.order_folder_var.get(),
            "db_path": self.db_var.get(),
        })

    # ---- DB 갱신 ----

    def start_update(self) -> bool:
        """DB 갱신을 백그라운드에서 시작한다. 시작하지 못하면 False.
        폴더를 고른 자료만 갱신한다 (셋 중 하나만 골라도 된다)."""
        if self.busy:
            return False
        jobs = []
        for name, var in (("자재일보", self.folder_var), ("물품구매품의서", self.request_folder_var),
                          ("발주서", self.order_folder_var)):
            folder = var.get().strip()
            if folder:
                if not Path(folder).is_dir():
                    self._warn(f"{name} 폴더가 없습니다: {folder}")
                    return False
                jobs.append((name, folder))
        if not jobs:
            self._warn("자재일보, 물품구매품의서, 발주서 폴더 중 하나 이상을 먼저 골라주세요.")
            return False
        db_path = self.db_var.get().strip()
        if not db_path:
            self._warn("단가 DB 파일 위치를 먼저 골라주세요.")
            return False
        self._save_settings()
        self.busy = True
        self.last_summaries, self.last_error, self.last_rate_sync = {}, None, None
        self.update_button.configure(state="disabled")
        self.progress.configure(value=0, maximum=1)
        self._set_log("DB 갱신을 시작합니다…")
        # 버려진 tkinter 객체가 작업 스레드에서 정리되면 멈출 수 있으므로(Python 3.15) 여기서 먼저 정리한다
        gc.collect()
        threading.Thread(target=self._update_worker, args=(jobs, db_path), daemon=True).start()
        self.root.after(100, self._poll_events)
        return True

    def _update_worker(self, jobs: list[tuple[str, str]], db_path: str) -> None:
        # SQLite 연결은 만든 스레드에서만 써야 하므로 작업 스레드에서 따로 연다
        try:
            with PriceDb(db_path, rate_fetcher=self.rate_fetcher, series_fetcher=self.series_fetcher) as db:
                # 1) 어제까지의 환율을 미리 받아 둔다 (이미 받은 날짜는 건너뜀)
                rate_sync = db.sync_rates(progress=lambda i, n, text:
                                          self.events.put(("progress", "환율", i, n, text)))
                self.events.put(("rates", rate_sync))
                # 2) 자재일보, 물품구매품의서, 발주서 (외화 단가는 저장된 환율로 원화로 바꿈)
                updates = {"자재일보": db.update_from_folder, "물품구매품의서": db.update_requests_from_folder,
                           "발주서": db.update_orders_from_folder}
                for name, folder in jobs:
                    update = updates[name]
                    summary = update(folder, progress=lambda i, n, path, name=name:
                                     self.events.put(("progress", name, i, n, path)))
                    self.events.put(("summary", name, summary))
            self.events.put(("done",))
        except Exception as exc:  # 화면에 알리고 끝낸다
            self.events.put(("error", str(exc)))

    def _poll_events(self) -> None:
        finished = False
        try:
            while True:
                event = self.events.get_nowait()
                if event[0] == "progress":
                    _, name, index, total, path = event
                    self.progress.configure(value=index, maximum=total)
                    self.progress_var.set(f"{name} {index}/{total}  {path}")
                elif event[0] == "rates":
                    self.last_rate_sync = event[1]
                elif event[0] == "summary":
                    self.last_summaries[event[1]] = event[2]
                elif event[0] == "done":
                    self._finish_update()
                    finished = True
                elif event[0] == "error":
                    self._finish_update(event[1])
                    finished = True
        except queue.Empty:
            pass
        if not finished:
            self.root.after(100, self._poll_events)

    def _finish_update(self, error: str | None = None) -> None:
        self.busy = False
        self.update_button.configure(state="normal")
        self.last_error = error
        lines = []
        if self.last_rate_sync:
            sync = self.last_rate_sync
            if sync.error:
                lines.append(f"[환율] 받아오지 못함 (저장된 환율만 사용): {sync.error}")
            else:
                lines.append(f"[환율] {sync.synced_until}까지 저장됨, 새로 받은 환율 {sync.added_days:,}개")
        for name, summary in self.last_summaries.items():
            lines.append(
                f"[{name}] 새 파일 {summary.added_files}개, 바뀐 파일 {summary.updated_files}개, "
                f"그대로 {summary.unchanged_files}개, 추가한 기록 {summary.added_records}줄"
                + (f", 읽지 못한 파일 {len(summary.failed)}개" if summary.failed else ""))
            if summary.converted_prices or summary.pending_prices:
                lines.append(
                    f"  외화 단가 원화로 바꿈 {summary.converted_prices}개"
                    + (f", 환율을 못 받아와 남은 {summary.pending_prices}개 (다음 DB 갱신 때 다시 시도)"
                       if summary.pending_prices else ""))
            if summary.rate_error:
                lines.append(f"  환율 오류: {summary.rate_error}")
        for name, summary in self.last_summaries.items():
            lines += [f"  {name} 읽지 못함 - {path}: {reason}" for path, reason in summary.failed]
        if error:
            self.progress_var.set("실패")
            lines.append(f"DB 갱신 실패: {error}")
            self._set_log("\n".join(lines))
            self._warn(f"DB 갱신에 실패했습니다.\n{error}")
            return
        self.progress_var.set("완료")
        self._set_log("\n".join(lines))
        self.refresh_status()

    # ---- 조회 ----

    def lookup(self) -> None:
        part = self.part_var.get().strip()
        if not part:
            for table in self.result_tables:
                table.set_rows([], "")
            return
        db_path = self.db_var.get().strip()
        if not db_path or not Path(db_path).exists():
            message = "단가 DB가 없습니다. 먼저 [DB 갱신]을 눌러주세요."
            for table in self.result_tables:
                table.set_rows([], message)
            return
        with PriceDb(db_path) as db:
            self.request_table.set_rows(
                *self._search(part, db.find_requests, db.latest_request_price, "품의"))
            self.order_table.set_rows(*self._search(part, db.find_orders, db.latest_order_price, "발주"))
            self.daily_table.set_rows(*self._search(part, db.find_purchases, db.latest_price, "입고"))

    @staticmethod
    def _search(part: str, find, latest, label: str) -> tuple[list, str]:
        rows = find(part)
        if rows:
            best = latest(part)
            if best:
                vendor = getattr(best, "vendor", None) or getattr(best, "distributor", None) or "업체 없음"
                return rows, (f"최근 단가: {format_price(best.unit_price)}원  "
                              f"({best_date(best)}, {vendor})  ·  {label} 기록 {len(rows)}건")
            return rows, f"{label} 기록 {len(rows)}건, 쓸 수 있는 단가 없음 (모두 확인 필요)"
        rows = find(part, contains=True)
        if rows:
            names = len({r.part_number for r in rows})
            return rows, f"'{part}'가 들어간 부품 {names}종, {label} 기록 {len(rows)}건"
        return [], f"'{part}' {label} 기록이 없습니다."

    # ---- 원본 파일 열기 ----

    def source_file(self, record, kind: str) -> Path | None:
        """기록의 원본 엑셀 파일 경로. 화면에 고른 폴더를 먼저 보고, 없으면 DB 갱신 때 읽은 폴더를 본다."""
        screen = {"daily": self.folder_var, "request": self.request_folder_var, "order": self.order_folder_var}
        folders = [screen[kind].get()]
        db_path = self.db_var.get().strip()
        if db_path and Path(db_path).exists():
            with PriceDb(db_path) as db:
                folders.append(db.source_folder(kind))
        for folder in folders:
            if folder and folder.strip():
                path = Path(folder.strip()) / record.source_path
                if path.is_file():
                    return path
        return None

    def open_source(self, record, kind: str) -> Path | None:
        path = self.source_file(record, kind)
        if path is None:
            name = KIND_NAMES[kind]
            self._warn(f"원본 파일을 찾을 수 없습니다: {record.source_path}\n"
                       f"{name} 폴더 위치가 맞는지 확인해 주세요.")
            return None
        try:
            self.file_opener(path)
        except OSError as error:
            self._warn(f"파일을 열지 못했습니다: {path}\n{error}")
            return None
        return path

    # ---- 공통 ----

    def refresh_status(self) -> None:
        db_path = self.db_var.get().strip()
        if not db_path or not Path(db_path).exists():
            self.status_var.set("단가 DB 없음. 폴더와 DB 파일을 고른 뒤 [DB 갱신]을 누르세요.")
            return
        with PriceDb(db_path) as db:
            daily, request, order = db.stats(), db.request_stats(), db.order_stats()
            rate_count, _first, rate_last = db.rate_stats()
        rates = f"환율 {rate_last}까지" if rate_count else "환율 없음"
        self.status_var.set(f"물품구매품의서: {stats_text(request)}  |  발주서: {stats_text(order)}"
                            f"  |  자재일보: {stats_text(daily)}  |  {rates}")

    def _set_log(self, text: str) -> None:
        self.log.configure(state="normal")
        self.log.delete("1.0", "end")
        self.log.insert("1.0", text)
        self.log.configure(state="disabled")

    def _warn(self, message: str) -> None:
        if self.root.winfo_viewable():
            messagebox.showwarning(APP_TITLE, message, parent=self.root)
        else:
            self._set_log(message)


def open_file(path: Path) -> None:
    """파일을 기본 프로그램(엑셀)으로 연다."""
    if sys.platform == "win32":
        os.startfile(path)  # noqa: S606 (윈도우 전용)
    elif sys.platform == "darwin":
        subprocess.Popen(["open", str(path)])
    else:
        subprocess.Popen(["xdg-open", str(path)])


def best_date(record: Purchase | RequestRecord | OrderRecord):
    return record_date(record)


def main() -> int:
    if sys.platform == "win32":
        try:  # 고해상도 모니터에서 글자가 흐리지 않게
            from ctypes import windll
            windll.shcore.SetProcessDpiAwareness(1)
        except Exception:
            pass
    root = tk.Tk()
    PriceDbApp(root)
    root.mainloop()
    return 0

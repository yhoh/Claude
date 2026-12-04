"""윈도우 화면 (tkinter).

- 자재일보 폴더와 단가 DB 파일을 고르고 [DB 갱신]을 누르면 DB를 만들거나 갱신한다.
- 부품번호를 입력하고 [조회]를 누르면 그 부품의 입고 기록을 모두 보여준다.
- 고른 폴더와 DB 파일은 설정 파일에 저장해서 다음 실행 때 그대로 쓴다.
"""

from __future__ import annotations

import json
import os
import queue
import sys
import threading
import tkinter as tk
from pathlib import Path
from tkinter import filedialog, messagebox, ttk

from bomcost import __version__
from bomcost.price_db import PriceDb, Purchase, UpdateSummary

APP_TITLE = "BOM Cost Checker"
ISSUE_TAG = "issue"
SORT_ASC_MARK = " ▲"
SORT_DESC_MARK = " ▼"

# 조회 결과 표의 열: (id, 제목, 너비, 정렬)
COLUMNS = [
    ("date", "입고일", 90, "center"),
    ("part", "부품번호", 190, "w"),
    ("qty", "수량", 80, "e"),
    ("price", "단가(원)", 90, "e"),
    ("total", "합계(부가세포함)", 120, "e"),
    ("vendor", "입고처", 120, "w"),
    ("purpose", "용도", 100, "w"),
    ("remark", "비고", 140, "w"),
    ("issues", "확인 필요", 110, "w"),
    ("source", "원본 파일", 200, "w"),
]


# 열별 정렬 기준. 숫자 열은 숫자 크기로, 글자 열은 대소문자 구분 없이 정렬한다.
SORT_KEYS = {
    "date": lambda p: p.report_date,
    "part": lambda p: p.part_number.upper(),
    "qty": lambda p: p.quantity,
    "price": lambda p: p.unit_price or None,
    "total": lambda p: p.total_with_vat or None,
    "vendor": lambda p: p.vendor,
    "purpose": lambda p: p.purpose,
    "remark": lambda p: p.remark,
    "issues": lambda p: ", ".join(p.issues) or None,
    "source": lambda p: p.source_path,
}


def sort_purchases(rows: list[Purchase], column: str, descending: bool) -> list[Purchase]:
    """열 기준으로 정렬한다. 값이 빈 행은 오름차순·내림차순 모두 맨 아래에 둔다."""
    key = SORT_KEYS[column]
    filled = [p for p in rows if key(p) is not None]
    empty = [p for p in rows if key(p) is None]

    def value(p: Purchase):
        v = key(p)
        return v.casefold() if isinstance(v, str) else v

    # 값이 같으면 최근 입고일이 위로 오게 한다
    filled.sort(key=lambda p: p.report_date, reverse=True)
    filled.sort(key=value, reverse=descending)
    return filled + empty


def settings_path() -> Path:
    """설정 파일 위치: Windows는 %APPDATA%\\BOMCostChecker, 그 밖에는 ~/.config/bomcost."""
    base = os.environ.get("APPDATA")
    folder = Path(base) / "BOMCostChecker" if base else Path.home() / ".config" / "bomcost"
    return folder / "settings.json"


def load_settings(path: Path) -> dict:
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}


def save_settings(path: Path, settings: dict) -> None:
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(settings, ensure_ascii=False, indent=2), encoding="utf-8")
    except OSError:
        pass  # 설정 저장 실패는 프로그램 사용에 지장이 없다


def format_number(value: float | None) -> str:
    """수량·금액 표시: 30360.000000000004 같은 부동소수점 오차는 정수로 보이게 한다."""
    if value is None:
        return ""
    if abs(value - round(value)) < 1e-6:
        return f"{round(value):,}"
    return f"{value:,.2f}".rstrip("0").rstrip(".")


def format_price(value: float | None) -> str:
    return format_number(value) if value else ""


class PriceDbApp:
    """단가 DB 화면."""

    def __init__(self, root: tk.Tk, settings_file: Path | None = None):
        self.root = root
        self.settings_file = settings_file or settings_path()
        settings = load_settings(self.settings_file)

        self.folder_var = tk.StringVar(value=settings.get("report_folder", ""))
        self.db_var = tk.StringVar(value=settings.get("db_path", ""))
        self.part_var = tk.StringVar()
        self.price_var = tk.StringVar()
        self.status_var = tk.StringVar()
        self.progress_var = tk.StringVar()

        self.busy = False
        self.events: queue.Queue = queue.Queue()
        self.last_summary: UpdateSummary | None = None
        self.last_error: str | None = None
        self.result_rows: list[Purchase] = []
        self.sort_column: str | None = None  # None이면 DB 순서 (최근 입고일부터)
        self.sort_descending = False

        root.title(f"{APP_TITLE} {__version__} - 부품 단가 DB")
        root.geometry("1200x700")
        root.minsize(800, 500)
        self._build()
        self.refresh_status()

    # ---- 화면 구성 ----

    def _build(self) -> None:
        pad = {"padx": 6, "pady": 4}

        setup = ttk.LabelFrame(self.root, text="단가 DB 만들기·갱신")
        setup.pack(fill="x", padx=8, pady=(8, 4))
        setup.columnconfigure(1, weight=1)

        ttk.Label(setup, text="자재일보 폴더").grid(row=0, column=0, sticky="w", **pad)
        ttk.Entry(setup, textvariable=self.folder_var).grid(row=0, column=1, sticky="ew", **pad)
        ttk.Button(setup, text="찾아보기…", command=self.choose_folder).grid(row=0, column=2, **pad)

        ttk.Label(setup, text="단가 DB 파일").grid(row=1, column=0, sticky="w", **pad)
        ttk.Entry(setup, textvariable=self.db_var).grid(row=1, column=1, sticky="ew", **pad)
        ttk.Button(setup, text="찾아보기…", command=self.choose_db).grid(row=1, column=2, **pad)

        action = ttk.Frame(setup)
        action.grid(row=2, column=0, columnspan=3, sticky="ew", **pad)
        action.columnconfigure(1, weight=1)
        self.update_button = ttk.Button(action, text="DB 갱신", command=self.start_update)
        self.update_button.grid(row=0, column=0, padx=(0, 8))
        self.progress = ttk.Progressbar(action, mode="determinate")
        self.progress.grid(row=0, column=1, sticky="ew")
        ttk.Label(action, textvariable=self.progress_var, width=60).grid(row=0, column=2, padx=(8, 0), sticky="w")

        self.log = tk.Text(setup, height=4, wrap="none", state="disabled")
        self.log.grid(row=3, column=0, columnspan=3, sticky="ew", **pad)

        lookup = ttk.LabelFrame(self.root, text="부품 조회")
        lookup.pack(fill="both", expand=True, padx=8, pady=4)

        bar = ttk.Frame(lookup)
        bar.pack(fill="x", **pad)
        ttk.Label(bar, text="부품번호").pack(side="left")
        entry = ttk.Entry(bar, textvariable=self.part_var, width=36)
        entry.pack(side="left", padx=6)
        entry.bind("<Return>", lambda _event: self.lookup())
        ttk.Button(bar, text="조회", command=self.lookup).pack(side="left")
        ttk.Label(bar, text="  (# = 아무 글자 하나, 정확히 맞는 부품이 없으면 일부만 맞는 부품을 찾음, 열 제목을 누르면 정렬)",
                  foreground="gray").pack(side="left")

        ttk.Label(lookup, textvariable=self.price_var, font=("", 11, "bold")).pack(anchor="w", padx=6)

        table_frame = ttk.Frame(lookup)
        table_frame.pack(fill="both", expand=True, **pad)
        self.table = ttk.Treeview(table_frame, columns=[c[0] for c in COLUMNS], show="headings")
        for col_id, title, width, anchor in COLUMNS:
            self.table.heading(col_id, text=title, command=lambda c=col_id: self.sort_by(c))
            self.table.column(col_id, width=width, anchor=anchor, stretch=col_id in ("remark", "source"))
        self.table.tag_configure(ISSUE_TAG, foreground="#b00020")
        yscroll = ttk.Scrollbar(table_frame, orient="vertical", command=self.table.yview)
        xscroll = ttk.Scrollbar(table_frame, orient="horizontal", command=self.table.xview)
        self.table.configure(yscrollcommand=yscroll.set, xscrollcommand=xscroll.set)
        self.table.grid(row=0, column=0, sticky="nsew")
        yscroll.grid(row=0, column=1, sticky="ns")
        xscroll.grid(row=1, column=0, sticky="ew")
        table_frame.rowconfigure(0, weight=1)
        table_frame.columnconfigure(0, weight=1)

        ttk.Label(self.root, textvariable=self.status_var, relief="sunken", anchor="w").pack(
            fill="x", side="bottom")

    # ---- 설정 ----

    def choose_folder(self) -> None:
        folder = filedialog.askdirectory(title="자재일보 폴더 선택", initialdir=self.folder_var.get() or None)
        if folder:
            self.folder_var.set(str(Path(folder)))
            if not self.db_var.get():
                # DB 파일을 아직 안 골랐으면 자재일보 폴더 옆에 둔다
                self.db_var.set(str(Path(folder).parent / "prices.db"))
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
            "db_path": self.db_var.get(),
        })

    # ---- DB 갱신 ----

    def start_update(self) -> bool:
        """DB 갱신을 백그라운드에서 시작한다. 시작하지 못하면 False."""
        if self.busy:
            return False
        folder, db_path = self.folder_var.get().strip(), self.db_var.get().strip()
        if not folder or not Path(folder).is_dir():
            self._warn("자재일보 폴더를 먼저 골라주세요.")
            return False
        if not db_path:
            self._warn("단가 DB 파일 위치를 먼저 골라주세요.")
            return False
        self._save_settings()
        self.busy = True
        self.last_summary, self.last_error = None, None
        self.update_button.configure(state="disabled")
        self.progress.configure(value=0, maximum=1)
        self._set_log("DB 갱신을 시작합니다…")
        threading.Thread(target=self._update_worker, args=(folder, db_path), daemon=True).start()
        self.root.after(100, self._poll_events)
        return True

    def _update_worker(self, folder: str, db_path: str) -> None:
        # SQLite 연결은 만든 스레드에서만 써야 하므로 작업 스레드에서 따로 연다
        try:
            with PriceDb(db_path) as db:
                summary = db.update_from_folder(
                    folder, progress=lambda i, n, path: self.events.put(("progress", i, n, path)))
            self.events.put(("done", summary))
        except Exception as exc:  # 화면에 알리고 끝낸다
            self.events.put(("error", str(exc)))

    def _poll_events(self) -> None:
        finished = False
        try:
            while True:
                event = self.events.get_nowait()
                if event[0] == "progress":
                    _, index, total, path = event
                    self.progress.configure(value=index, maximum=total)
                    self.progress_var.set(f"{index}/{total}  {path}")
                elif event[0] == "done":
                    self._finish_update(event[1])
                    finished = True
                elif event[0] == "error":
                    self._finish_update(None, event[1])
                    finished = True
        except queue.Empty:
            pass
        if not finished:
            self.root.after(100, self._poll_events)

    def _finish_update(self, summary: UpdateSummary | None, error: str | None = None) -> None:
        self.busy = False
        self.update_button.configure(state="normal")
        self.last_summary, self.last_error = summary, error
        if error:
            self.progress_var.set("실패")
            self._set_log(f"DB 갱신 실패: {error}")
            self._warn(f"DB 갱신에 실패했습니다.\n{error}")
            return
        self.progress_var.set("완료")
        lines = [
            f"새 파일 {summary.added_files}개, 바뀐 파일 {summary.updated_files}개, "
            f"그대로 {summary.unchanged_files}개, 추가한 입고 기록 {summary.added_records}줄"
        ]
        if summary.failed:
            lines.append(f"읽지 못한 파일 {len(summary.failed)}개:")
            lines += [f"  {path}: {reason}" for path, reason in summary.failed]
        self._set_log("\n".join(lines))
        self.refresh_status()

    # ---- 조회 ----

    def lookup(self) -> None:
        part = self.part_var.get().strip()
        self.table.delete(*self.table.get_children())
        self.result_rows = []
        self.price_var.set("")
        if not part:
            return
        db_path = self.db_var.get().strip()
        if not db_path or not Path(db_path).exists():
            self.price_var.set("단가 DB가 없습니다. 먼저 [DB 갱신]을 눌러주세요.")
            return
        with PriceDb(db_path) as db:
            rows = db.find_purchases(part)
            partial = False
            if not rows:
                rows, partial = db.find_purchases(part, contains=True), True
            latest = db.latest_price(part) if not partial else None

        self.result_rows = rows
        self._fill_table()

        if not rows:
            self.price_var.set(f"'{part}' 입고 기록이 없습니다.")
        elif partial:
            names = len({p.part_number for p in rows})
            self.price_var.set(f"'{part}'가 들어간 부품 {names}종, 입고 기록 {len(rows)}건")
        elif latest:
            self.price_var.set(
                f"적용 단가(최근): {format_price(latest.unit_price)}원  "
                f"({latest.report_date}, {latest.vendor or '입고처 없음'})  ·  입고 기록 {len(rows)}건")
        else:
            self.price_var.set(f"입고 기록 {len(rows)}건, 쓸 수 있는 단가 없음 (모두 확인 필요)")

    def sort_by(self, column: str) -> None:
        """열 제목을 누르면 그 열로 정렬한다. 같은 열을 다시 누르면 순서가 뒤집힌다."""
        if self.sort_column == column:
            self.sort_descending = not self.sort_descending
        else:
            self.sort_column = column
            self.sort_descending = False
        self._fill_table()

    def _fill_table(self) -> None:
        rows = self.result_rows
        if self.sort_column:
            rows = sort_purchases(rows, self.sort_column, self.sort_descending)
        self.table.delete(*self.table.get_children())
        for p in rows:
            self.table.insert("", "end", values=(
                p.report_date.isoformat(), p.part_number, format_number(p.quantity),
                format_price(p.unit_price), format_number(p.total_with_vat), p.vendor or "",
                p.purpose or "", p.remark or "", ", ".join(p.issues), p.source_path,
            ), tags=(ISSUE_TAG,) if p.issues else ())
        # 정렬 중인 열 제목에 ▲(오름차순) / ▼(내림차순) 표시
        for col_id, title, _width, _anchor in COLUMNS:
            mark = ""
            if col_id == self.sort_column:
                mark = SORT_DESC_MARK if self.sort_descending else SORT_ASC_MARK
            self.table.heading(col_id, text=title + mark)

    # ---- 공통 ----

    def refresh_status(self) -> None:
        db_path = self.db_var.get().strip()
        if not db_path or not Path(db_path).exists():
            self.status_var.set("단가 DB 없음. 자재일보 폴더와 DB 파일을 고른 뒤 [DB 갱신]을 누르세요.")
            return
        with PriceDb(db_path) as db:
            s = db.stats()
        self.status_var.set(
            f"단가 DB: 파일 {s.file_count}개, 입고 기록 {s.record_count:,}줄, 부품 {s.part_count:,}종, "
            f"확인 필요 {s.issue_count}줄, 기간 {s.first_date or '-'} ~ {s.last_date or '-'}")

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


def main() -> int:
    root = tk.Tk()
    if sys.platform == "win32":
        try:  # 고해상도 모니터에서 글자가 흐리지 않게
            from ctypes import windll
            windll.shcore.SetProcessDpiAwareness(1)
        except Exception:
            pass
    PriceDbApp(root)
    root.mainloop()
    return 0

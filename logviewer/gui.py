"""Windows용 GUI 로그 뷰어 (tkinter).

실행: python -m logviewer.gui [로그파일]  또는  LogViewer.pyw 더블클릭
"""

from __future__ import annotations

import sys
import tkinter as tk
from pathlib import Path
from tkinter import filedialog, font as tkfont, messagebox, ttk

from . import __version__
from .loader import detect_encoding, read_lines, validate_path
from .parser import LogLine, parse_lines
from .stats import compute_stats, format_stats
from .view import (
    ALL_LEVEL_CHOICES,
    NO_LEVEL,
    RenderedLine,
    ViewResult,
    ViewSettings,
    build_full_view,
    build_view,
    export_text,
    has_search_criteria,
)

APP_TITLE = "Log Viewer"

FILE_TYPES = [("로그 파일", "*.log *.txt"), ("LOG 파일", "*.log"), ("텍스트 파일", "*.txt")]

# 강조 색 이름 -> (배경색, 글자색)
HIGHLIGHT_PALETTE = {
    "yellow": ("#ffe066", "#000000"),
    "red": ("#ff6b6b", "#000000"),
    "green": ("#8ce99a", "#000000"),
    "cyan": ("#66d9e8", "#000000"),
    "blue": ("#74c0fc", "#000000"),
    "magenta": ("#e599f7", "#000000"),
    "white": ("#f1f3f5", "#000000"),
    "gray": ("#adb5bd", "#000000"),
    "black": ("#343a40", "#ffffff"),
    "bright_red": ("#fa5252", "#ffffff"),
    "bright_green": ("#40c057", "#ffffff"),
    "bright_yellow": ("#fcc419", "#000000"),
    "bright_blue": ("#339af0", "#ffffff"),
    "bright_magenta": ("#cc5de8", "#ffffff"),
    "bright_cyan": ("#22b8cf", "#000000"),
}
HIGHLIGHT_CYCLE = ("yellow", "cyan", "magenta", "green", "blue", "red")

# 레벨별 글자색
LEVEL_FOREGROUND = {
    "TRACE": "#868e96",
    "DEBUG": "#868e96",
    "INFO": "#2b8a3e",
    "WARNING": "#e67700",
    "ERROR": "#c92a2a",
    "CRITICAL": "#ffffff",
}
LEVEL_LABELS = {
    "TRACE": "TRACE",
    "DEBUG": "DEBUG",
    "INFO": "INFO",
    "WARNING": "WARN",
    "ERROR": "ERROR",
    "CRITICAL": "CRITICAL",
    NO_LEVEL: "레벨 없음",
}

FOLLOW_INTERVAL_MS = 1000
LINE_NUMBER_WIDTH = 7  # 줄 번호 칸 너비 (공백 포함)


def enable_windows_dpi_awareness() -> None:
    """고해상도 모니터에서 글자가 흐리지 않게 한다 (윈도우 전용)."""
    if sys.platform != "win32":
        return
    try:
        import ctypes

        ctypes.windll.shcore.SetProcessDpiAwareness(1)
    except Exception:  # noqa: BLE001 - 구형 윈도우에서는 그냥 넘어간다
        pass


def pick_monospace_font() -> str:
    """설치된 고정폭 글꼴 중 하나를 고른다."""
    available = set(tkfont.families())
    for name in ("D2Coding", "Consolas", "Cascadia Mono", "Courier New", "DejaVu Sans Mono"):
        if name in available:
            return name
    return "TkFixedFont"


class LogViewerApp:
    """메인 창."""

    def __init__(self, root: tk.Tk, initial_file: str | None = None):
        self.root = root
        self.path: Path | None = None
        self.encoding: str | None = None
        self.lines: list[LogLine] = []
        self.result: ViewResult | None = None  # 검색(필터) 결과
        self.result_rows: list[RenderedLine | None] = []  # 창 B에 그려진 줄 (Text 줄 번호 - 1)
        self.searching = False  # 검색 조건이 있는지
        self.file_signature: tuple[int, float] | None = None  # (크기, 수정 시각)
        self.follow_job: str | None = None
        self.highlights: list[tuple[str, str]] = []

        root.title(APP_TITLE)
        root.geometry("1200x760")
        root.minsize(800, 480)

        self.font_family = pick_monospace_font()
        self.font_size = 10
        self.text_font = tkfont.Font(family=self.font_family, size=self.font_size)

        self._build_variables()
        self._build_menu()
        self._build_toolbar()
        self._build_body()
        self._build_statusbar()
        self._bind_keys()
        self._configure_tags()

        if initial_file:
            self.open_file(initial_file)
        else:
            self.set_status("파일 > 열기(Ctrl+O)로 로그 파일을 여세요.")

    # ------------------------------------------------------------------ 화면 구성
    def _build_variables(self) -> None:
        self.include_var = tk.StringVar()
        self.exclude_var = tk.StringVar()
        self.regex_var = tk.BooleanVar(value=False)
        self.ignore_case_var = tk.BooleanVar(value=True)
        self.invert_var = tk.BooleanVar(value=False)
        self.since_var = tk.StringVar()
        self.until_var = tk.StringVar()
        self.context_var = tk.IntVar(value=0)
        self.follow_var = tk.BooleanVar(value=False)
        self.wrap_var = tk.BooleanVar(value=False)
        self.level_vars = {level: tk.BooleanVar(value=True) for level in ALL_LEVEL_CHOICES}
        self.highlight_text_var = tk.StringVar()
        self.highlight_color_var = tk.StringVar(value=HIGHLIGHT_CYCLE[0])

    def _build_menu(self) -> None:
        menubar = tk.Menu(self.root)

        file_menu = tk.Menu(menubar, tearoff=False)
        file_menu.add_command(label="열기...", accelerator="Ctrl+O", command=self.ask_open_file)
        file_menu.add_command(label="다시 읽기", accelerator="F5", command=self.reload)
        file_menu.add_separator()
        file_menu.add_command(label="필터 결과 저장...", accelerator="Ctrl+S", command=self.save_result)
        file_menu.add_separator()
        file_menu.add_command(label="종료", command=self.root.destroy)
        menubar.add_cascade(label="파일", menu=file_menu)

        view_menu = tk.Menu(menubar, tearoff=False)
        view_menu.add_command(label="통계 보기", accelerator="Ctrl+I", command=self.show_stats)
        view_menu.add_checkbutton(label="자동 줄 바꿈", variable=self.wrap_var, command=self._apply_wrap)
        view_menu.add_checkbutton(label="실시간 따라가기", variable=self.follow_var, command=self._toggle_follow)
        view_menu.add_separator()
        view_menu.add_command(label="글자 크게", accelerator="Ctrl++", command=lambda: self.change_font_size(1))
        view_menu.add_command(label="글자 작게", accelerator="Ctrl+-", command=lambda: self.change_font_size(-1))
        menubar.add_cascade(label="보기", menu=view_menu)

        help_menu = tk.Menu(menubar, tearoff=False)
        help_menu.add_command(label="정보", command=self.show_about)
        menubar.add_cascade(label="도움말", menu=help_menu)

        self.root.config(menu=menubar)

    def _build_toolbar(self) -> None:
        toolbar = ttk.Frame(self.root, padding=(6, 6, 6, 0))
        toolbar.pack(side=tk.TOP, fill=tk.X)

        # 첫째 줄: 열기, 검색어(포함/제외), 옵션, 적용
        row1 = ttk.Frame(toolbar)
        row1.pack(fill=tk.X)
        ttk.Button(row1, text="열기", width=6, command=self.ask_open_file).pack(side=tk.LEFT, padx=(0, 8))
        ttk.Label(row1, text="검색(포함)").pack(side=tk.LEFT)
        self.include_entry = ttk.Entry(row1, textvariable=self.include_var, width=26)
        self.include_entry.pack(side=tk.LEFT, padx=(4, 8))
        ttk.Label(row1, text="제외").pack(side=tk.LEFT)
        ttk.Entry(row1, textvariable=self.exclude_var, width=16).pack(side=tk.LEFT, padx=(4, 8))
        ttk.Checkbutton(row1, text="정규식", variable=self.regex_var).pack(side=tk.LEFT)
        ttk.Checkbutton(row1, text="대소문자 무시", variable=self.ignore_case_var).pack(side=tk.LEFT, padx=4)
        ttk.Checkbutton(row1, text="반대로", variable=self.invert_var).pack(side=tk.LEFT)
        ttk.Button(row1, text="적용", width=6, command=self.apply_filter).pack(side=tk.LEFT, padx=(10, 2))
        ttk.Button(row1, text="초기화", width=6, command=self.reset_filter).pack(side=tk.LEFT)

        # 둘째 줄: 레벨, 시간 범위, 앞뒤 줄, 실시간 따라가기
        row2 = ttk.Frame(toolbar)
        row2.pack(fill=tk.X, pady=(6, 0))
        ttk.Label(row2, text="레벨").pack(side=tk.LEFT, padx=(0, 4))
        for level in ALL_LEVEL_CHOICES:
            ttk.Checkbutton(
                row2, text=LEVEL_LABELS[level], variable=self.level_vars[level], command=self.apply_filter
            ).pack(side=tk.LEFT)
        ttk.Label(row2, text="시각").pack(side=tk.LEFT, padx=(12, 4))
        ttk.Entry(row2, textvariable=self.since_var, width=17).pack(side=tk.LEFT)
        ttk.Label(row2, text="~").pack(side=tk.LEFT, padx=2)
        ttk.Entry(row2, textvariable=self.until_var, width=17).pack(side=tk.LEFT)
        ttk.Label(row2, text="앞뒤 줄").pack(side=tk.LEFT, padx=(12, 2))
        ttk.Spinbox(row2, from_=0, to=50, width=3, textvariable=self.context_var).pack(side=tk.LEFT)
        ttk.Checkbutton(
            row2, text="실시간 따라가기", variable=self.follow_var, command=self._toggle_follow
        ).pack(side=tk.LEFT, padx=(12, 0))

    def _build_body(self) -> None:
        paned = ttk.PanedWindow(self.root, orient=tk.HORIZONTAL)
        paned.pack(fill=tk.BOTH, expand=True, padx=6, pady=6)

        # 왼쪽: 강조 문자열 목록
        side = ttk.LabelFrame(paned, text="색깔 강조", padding=6)
        entry = ttk.Entry(side, textvariable=self.highlight_text_var, width=22)
        entry.pack(fill=tk.X)
        entry.bind("<Return>", lambda _event: self.add_highlight())
        color_row = ttk.Frame(side)
        color_row.pack(fill=tk.X, pady=4)
        ttk.Combobox(
            color_row,
            textvariable=self.highlight_color_var,
            values=list(HIGHLIGHT_PALETTE),
            state="readonly",
            width=14,
        ).pack(side=tk.LEFT, fill=tk.X, expand=True)
        ttk.Button(color_row, text="추가", width=6, command=self.add_highlight).pack(side=tk.LEFT, padx=(4, 0))
        self.highlight_list = tk.Listbox(side, height=12, activestyle="none", exportselection=False)
        self.highlight_list.pack(fill=tk.BOTH, expand=True)
        self.highlight_list.bind("<Delete>", lambda _event: self.remove_highlight())
        button_row = ttk.Frame(side)
        button_row.pack(fill=tk.X, pady=(4, 0))
        ttk.Button(button_row, text="삭제", command=self.remove_highlight).pack(side=tk.LEFT)
        ttk.Button(button_row, text="모두 삭제", command=self.clear_highlights).pack(side=tk.LEFT, padx=4)
        ttk.Label(
            side,
            text="입력한 문자열이 로그에서\n지정한 색으로 표시됩니다.\n'정규식', '대소문자 무시'\n설정을 함께 따릅니다.",
            foreground="#868e96",
            justify=tk.LEFT,
        ).pack(anchor=tk.W, pady=(8, 0))
        paned.add(side, weight=0)

        # 오른쪽: 창 A(전체 로그)와 창 B(검색 결과)를 위아래로
        panes = ttk.PanedWindow(paned, orient=tk.VERTICAL)
        frame_a = ttk.LabelFrame(panes, text="A: 전체 로그", padding=2)
        self.text_a = self._make_text(frame_a)
        panes.add(frame_a, weight=3)
        frame_b = ttk.LabelFrame(
            panes, text="B: 검색 결과  (줄을 클릭하면 창 A에서 해당 위치를 보여 줍니다)", padding=2
        )
        self.text_b = self._make_text(frame_b)
        self.text_b.configure(cursor="hand2")
        self.text_b.bind("<ButtonRelease-1>", self._on_result_click)
        self.text_b.bind("<Return>", self._on_result_key)
        panes.add(frame_b, weight=2)
        paned.add(panes, weight=1)

    def _make_text(self, parent: ttk.Frame) -> tk.Text:
        """스크롤바가 달린 읽기 전용 Text를 만든다."""
        text = tk.Text(
            parent,
            wrap=tk.NONE,
            font=self.text_font,
            undo=False,
            background="#ffffff",
            foreground="#212529",
            insertwidth=0,
            height=10,
        )
        y_scroll = ttk.Scrollbar(parent, orient=tk.VERTICAL, command=text.yview)
        x_scroll = ttk.Scrollbar(parent, orient=tk.HORIZONTAL, command=text.xview)
        text.configure(yscrollcommand=y_scroll.set, xscrollcommand=x_scroll.set)
        text.grid(row=0, column=0, sticky="nsew")
        y_scroll.grid(row=0, column=1, sticky="ns")
        x_scroll.grid(row=1, column=0, sticky="ew")
        parent.rowconfigure(0, weight=1)
        parent.columnconfigure(0, weight=1)
        # 읽기 전용처럼 동작: 글자 입력은 막고 선택·복사는 허용
        text.bind("<Key>", self._block_typing)
        return text

    def _build_statusbar(self) -> None:
        self.status_var = tk.StringVar()
        bar = ttk.Label(self.root, textvariable=self.status_var, anchor=tk.W, padding=(8, 2), relief=tk.SUNKEN)
        bar.pack(side=tk.BOTTOM, fill=tk.X)

    def _bind_keys(self) -> None:
        self.root.bind("<Control-o>", lambda _event: self.ask_open_file())
        self.root.bind("<Control-s>", lambda _event: self.save_result())
        self.root.bind("<Control-i>", lambda _event: self.show_stats())
        self.root.bind("<F5>", lambda _event: self.reload())
        self.root.bind("<Control-plus>", lambda _event: self.change_font_size(1))
        self.root.bind("<Control-equal>", lambda _event: self.change_font_size(1))
        self.root.bind("<Control-minus>", lambda _event: self.change_font_size(-1))
        self.root.bind("<Control-f>", lambda _event: self.include_entry.focus_set())
        # 입력란에서 Enter를 누르면 필터 적용
        self.root.bind_class("TEntry", "<Return>", lambda _event: self.apply_filter(), add="+")

    def _configure_tags(self) -> None:
        for text in (self.text_a, self.text_b):
            text.tag_configure("lineno", foreground="#adb5bd")
            text.tag_configure("context", background="#f8f9fa", foreground="#868e96")
            text.tag_configure("separator", foreground="#ced4da")
            text.tag_configure("hint", foreground="#868e96")
            # 창 A에서 검색에 걸린 줄 표시
            text.tag_configure("matched", background="#fff9db")
            for level, color in LEVEL_FOREGROUND.items():
                text.tag_configure(f"level_{level}", foreground=color)
            text.tag_configure("level_CRITICAL", background="#c92a2a")
            for name, (background, foreground) in HIGHLIGHT_PALETTE.items():
                text.tag_configure(f"hl_{name}", background=background, foreground=foreground)
                text.tag_raise(f"hl_{name}")
            # 클릭으로 고른 줄: 레벨 색보다 위, 색깔 강조보다는 아래에 둔다
            text.tag_configure("current", background="#a5d8ff", borderwidth=1, relief=tk.SOLID)
            text.tag_raise("current")
            for name in HIGHLIGHT_PALETTE:
                text.tag_raise(f"hl_{name}")

    @staticmethod
    def _block_typing(event: tk.Event) -> str | None:
        # Ctrl+C, Ctrl+A, 방향키 등은 허용하고 글자 입력만 막는다
        if event.state & 0x4 or event.keysym in (
            "Up", "Down", "Left", "Right", "Prior", "Next", "Home", "End",
        ):
            return None
        return "break"

    # ------------------------------------------------------------------ 파일
    def ask_open_file(self) -> None:
        initial_dir = str(self.path.parent) if self.path else None
        filename = filedialog.askopenfilename(
            title="로그 파일 열기", filetypes=FILE_TYPES, initialdir=initial_dir
        )
        if filename:
            self.open_file(filename)

    def open_file(self, filename: str) -> bool:
        try:
            path = validate_path(filename)
            encoding = detect_encoding(path)
            lines = parse_lines(read_lines(path, encoding))
        except (OSError, ValueError) as error:
            messagebox.showerror(APP_TITLE, str(error), parent=self.root)
            return False
        self.path = path
        self.encoding = encoding
        self.lines = lines
        self.file_signature = self._signature()
        self.root.title(f"{path.name} - {APP_TITLE}")
        self.apply_filter(refresh_full=True)
        return True

    def reload(self, *, keep_position: bool = True) -> None:
        if self.path is None:
            return
        try:
            self.lines = parse_lines(read_lines(self.path, self.encoding))
        except OSError as error:
            self.set_status(f"다시 읽기 실패: {error}")
            return
        self.file_signature = self._signature()
        self.apply_filter(keep_position=keep_position, refresh_full=True)

    def _signature(self) -> tuple[int, float] | None:
        try:
            stat = self.path.stat() if self.path else None
        except OSError:
            return None
        return (stat.st_size, stat.st_mtime) if stat else None

    def save_result(self) -> None:
        if self.result is None:
            messagebox.showinfo(APP_TITLE, "먼저 로그 파일을 여세요.", parent=self.root)
            return
        default_name = f"{self.path.stem}_filtered.txt" if self.path else "filtered.txt"
        filename = filedialog.asksaveasfilename(
            title="필터 결과 저장",
            initialfile=default_name,
            defaultextension=".txt",
            filetypes=[("텍스트 파일", "*.txt"), ("LOG 파일", "*.log")],
        )
        if not filename:
            return
        try:
            content = (
                export_text(self.result)
                if self.searching
                else "".join(line.text + "\n" for line in self.lines)
            )
            Path(filename).write_text(content, encoding="utf-8")
        except OSError as error:
            messagebox.showerror(APP_TITLE, f"저장하지 못했습니다: {error}", parent=self.root)
            return
        self.set_status(f"저장했습니다: {filename}")

    # ------------------------------------------------------------------ 필터와 표시
    def current_settings(self) -> ViewSettings:
        try:
            context = int(self.context_var.get())
        except (tk.TclError, ValueError):
            context = 0
        return ViewSettings(
            include=self.include_var.get(),
            exclude=self.exclude_var.get(),
            regex=self.regex_var.get(),
            ignore_case=self.ignore_case_var.get(),
            invert=self.invert_var.get(),
            levels={level for level, var in self.level_vars.items() if var.get()},
            since=self.since_var.get(),
            until=self.until_var.get(),
            context=context,
            highlights=list(self.highlights),
        )

    def apply_filter(self, *, keep_position: bool = False, refresh_full: bool = False) -> None:
        """검색 조건을 적용해 창 B를 다시 그린다. refresh_full이면 창 A도 다시 그린다."""
        if self.path is None:
            return
        settings = self.current_settings()
        try:
            result = build_view(self.lines, settings)
            full = build_full_view(self.lines, settings) if refresh_full else None
        except ValueError as error:
            messagebox.showwarning(APP_TITLE, str(error), parent=self.root)
            return
        self.result = result
        self.searching = has_search_criteria(settings)
        if full is not None:
            self.render(self.text_a, full.rows, keep_position=keep_position)
        self._mark_matches()
        if self.searching:
            self.result_rows = list(result.rows)
            self.render(self.text_b, self.result_rows, keep_position=keep_position)
        else:
            self.result_rows = []
            self._show_hint()
        self.update_status()

    def render(self, text: tk.Text, rows: list[RenderedLine | None], *, keep_position: bool = False) -> None:
        """줄 목록을 Text에 그린다."""
        at_bottom = text.yview()[1] >= 0.999
        first_visible = text.yview()[0]
        text.delete("1.0", tk.END)

        prefix_width = LINE_NUMBER_WIDTH
        chunks: list[str] = []
        for row in rows:
            if row is None:
                chunks.append(" " * prefix_width + "────")
            else:
                chunks.append(f"{row.number:>{prefix_width - 1}} {row.text}")
        text.insert("1.0", "\n".join(chunks))

        # 태그 입히기 (줄 번호는 Text 기준 1부터)
        for index, row in enumerate(rows, start=1):
            if row is None:
                text.tag_add("separator", f"{index}.0", f"{index}.end")
                continue
            text.tag_add("lineno", f"{index}.0", f"{index}.{prefix_width}")
            body_start = f"{index}.{prefix_width}"
            if not row.is_match:
                text.tag_add("context", body_start, f"{index}.end")
            elif row.level in LEVEL_FOREGROUND:
                text.tag_add(f"level_{row.level}", body_start, f"{index}.end")
            for start, end, color in row.spans:
                text.tag_add(f"hl_{color}", f"{index}.{prefix_width + start}", f"{index}.{prefix_width + end}")

        if self.follow_var.get() and (at_bottom or not keep_position):
            text.see(tk.END)
        elif keep_position:
            text.yview_moveto(first_visible)

    def _show_hint(self) -> None:
        self.text_b.delete("1.0", tk.END)
        self.text_b.insert(
            "1.0",
            "검색어(포함·제외), 레벨, 시간 범위를 지정하고 Enter나 [적용]을 누르면\n"
            "검색된 줄이 여기에 나타납니다.",
            "hint",
        )

    def _mark_matches(self) -> None:
        """창 A에서 검색에 걸린 줄의 배경을 칠한다."""
        self.text_a.tag_remove("matched", "1.0", tk.END)
        if not self.searching or self.result is None:
            return
        for line in self.result.matched_lines:
            self.text_a.tag_add("matched", f"{line.number}.0", f"{line.number}.0 lineend")

    # ------------------------------------------------------------------ 창 B -> 창 A 이동
    def _on_result_click(self, event: tk.Event) -> None:
        # 글자를 드래그해서 고르는 중이면 이동하지 않는다
        if self.text_b.tag_ranges(tk.SEL):
            return
        index = int(self.text_b.index(f"@{event.x},{event.y}").split(".")[0])
        self.select_result_row(index)

    def _on_result_key(self, _event: tk.Event) -> str:
        index = int(self.text_b.index(tk.INSERT).split(".")[0])
        self.select_result_row(index)
        return "break"

    def select_result_row(self, text_line: int) -> int | None:
        """창 B의 text_line번째 줄을 골라 창 A에서 해당 줄을 보여 준다. 원본 줄 번호를 돌려준다."""
        if not 1 <= text_line <= len(self.result_rows):
            return None
        row = self.result_rows[text_line - 1]
        if row is None:  # 구분선
            return None
        self.text_b.tag_remove("current", "1.0", tk.END)
        self.text_b.tag_add("current", f"{text_line}.0", f"{text_line}.0 lineend")
        self.show_in_full(row.number)
        return row.number

    def show_in_full(self, line_number: int) -> None:
        """창 A에서 line_number 줄을 가운데쯤에 보이게 하고 표시한다."""
        text = self.text_a
        text.tag_remove("current", "1.0", tk.END)
        text.tag_add("current", f"{line_number}.0", f"{line_number}.0 lineend")
        text.mark_set(tk.INSERT, f"{line_number}.0")
        total = max(1, int(text.index("end-1c").split(".")[0]))
        line_height = max(1, self.text_font.metrics("linespace"))
        visible = max(1, text.winfo_height() // line_height)
        top = max(0, line_number - 1 - visible // 2)
        text.yview_moveto(top / total)
        text.see(f"{line_number}.0")
        text.xview_moveto(0)

    def reset_filter(self) -> None:
        self.include_var.set("")
        self.exclude_var.set("")
        self.invert_var.set(False)
        self.since_var.set("")
        self.until_var.set("")
        self.context_var.set(0)
        for var in self.level_vars.values():
            var.set(True)
        self.apply_filter()

    # ------------------------------------------------------------------ 강조
    def add_highlight(self) -> None:
        pattern = self.highlight_text_var.get().strip()
        if not pattern:
            return
        color = self.highlight_color_var.get() or HIGHLIGHT_CYCLE[0]
        self.highlights.append((pattern, color))
        self.highlight_list.insert(tk.END, f"{pattern}  [{color}]")
        background, foreground = HIGHLIGHT_PALETTE[color]
        self.highlight_list.itemconfigure(tk.END, background=background, foreground=foreground)
        self.highlight_text_var.set("")
        # 다음 강조에는 다른 색을 미리 골라 둔다
        next_color = HIGHLIGHT_CYCLE[len(self.highlights) % len(HIGHLIGHT_CYCLE)]
        self.highlight_color_var.set(next_color)
        self.apply_filter(keep_position=True, refresh_full=True)

    def remove_highlight(self) -> None:
        selection = self.highlight_list.curselection()
        if not selection:
            return
        index = selection[0]
        self.highlight_list.delete(index)
        del self.highlights[index]
        self.apply_filter(keep_position=True, refresh_full=True)

    def clear_highlights(self) -> None:
        self.highlight_list.delete(0, tk.END)
        self.highlights.clear()
        self.apply_filter(keep_position=True, refresh_full=True)

    # ------------------------------------------------------------------ 기타 기능
    def show_stats(self) -> None:
        if self.result is None:
            messagebox.showinfo(APP_TITLE, "먼저 로그 파일을 여세요.", parent=self.root)
            return
        window = tk.Toplevel(self.root)
        window.title(f"통계 - {self.path.name if self.path else ''}")
        window.geometry("720x520")
        body = tk.Text(window, wrap=tk.NONE, font=self.text_font)
        scroll = ttk.Scrollbar(window, orient=tk.VERTICAL, command=body.yview)
        body.configure(yscrollcommand=scroll.set)
        scroll.pack(side=tk.RIGHT, fill=tk.Y)
        body.pack(fill=tk.BOTH, expand=True)
        if self.searching:
            header = "검색 결과(창 B) 기준 통계\n\n"
            lines = self.result.matched_lines
        else:
            header = "전체 로그 기준 통계\n\n"
            lines = self.lines
        body.insert("1.0", header + format_stats(compute_stats(lines)))
        body.configure(state=tk.DISABLED)

    def show_about(self) -> None:
        messagebox.showinfo(
            APP_TITLE,
            f"{APP_TITLE} {__version__}\n\n로그 파일의 내용을 필터링·강조하는 도구입니다.",
            parent=self.root,
        )

    def change_font_size(self, delta: int) -> None:
        self.font_size = max(6, min(32, self.font_size + delta))
        self.text_font.configure(size=self.font_size)

    def _apply_wrap(self) -> None:
        for text in (self.text_a, self.text_b):
            text.configure(wrap=tk.CHAR if self.wrap_var.get() else tk.NONE)

    def _toggle_follow(self) -> None:
        if self.follow_var.get():
            self.text_a.see(tk.END)
            self.text_b.see(tk.END)
            self._schedule_follow()
        elif self.follow_job is not None:
            self.root.after_cancel(self.follow_job)
            self.follow_job = None
        self.update_status()

    def _schedule_follow(self) -> None:
        self.follow_job = self.root.after(FOLLOW_INTERVAL_MS, self._follow_tick)

    def _follow_tick(self) -> None:
        self.follow_job = None
        if not self.follow_var.get():
            return
        if self.path is not None and self._signature() != self.file_signature:
            self.reload(keep_position=True)
        self._schedule_follow()

    def set_status(self, message: str) -> None:
        self.status_var.set(message)

    def update_status(self) -> None:
        if self.path is None or self.result is None:
            return
        parts = [
            str(self.path),
            f"전체 {self.result.total_count:,}줄",
            f"검색 결과 {self.result.match_count:,}줄" if self.searching else "검색 조건 없음",
            f"인코딩 {self.encoding}",
        ]
        if self.follow_var.get():
            parts.append("실시간 따라가는 중")
        self.set_status("    |    ".join(parts))


def main(argv: list[str] | None = None) -> int:
    """GUI를 띄운다. 인자로 파일 경로를 주면 바로 연다."""
    args = sys.argv[1:] if argv is None else argv
    enable_windows_dpi_awareness()
    root = tk.Tk()
    try:
        ttk.Style(root).theme_use("vista" if sys.platform == "win32" else "clam")
    except tk.TclError:
        pass
    LogViewerApp(root, initial_file=args[0] if args else None)
    root.mainloop()
    return 0


if __name__ == "__main__":
    sys.exit(main())

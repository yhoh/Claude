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
from .view import ALL_LEVEL_CHOICES, NO_LEVEL, ViewResult, ViewSettings, build_view, export_text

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
        self.result: ViewResult | None = None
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

        # 첫째 줄: 열기, 포함/제외 문자열, 옵션
        row1 = ttk.Frame(toolbar)
        row1.pack(fill=tk.X)
        ttk.Button(row1, text="열기", command=self.ask_open_file).pack(side=tk.LEFT, padx=(0, 8))
        ttk.Label(row1, text="포함").pack(side=tk.LEFT)
        self.include_entry = ttk.Entry(row1, textvariable=self.include_var, width=28)
        self.include_entry.pack(side=tk.LEFT, padx=(4, 8))
        ttk.Label(row1, text="제외").pack(side=tk.LEFT)
        ttk.Entry(row1, textvariable=self.exclude_var, width=20).pack(side=tk.LEFT, padx=(4, 8))
        ttk.Checkbutton(row1, text="정규식", variable=self.regex_var).pack(side=tk.LEFT)
        ttk.Checkbutton(row1, text="대소문자 무시", variable=self.ignore_case_var).pack(side=tk.LEFT, padx=4)
        ttk.Checkbutton(row1, text="포함 조건 반대로", variable=self.invert_var).pack(side=tk.LEFT)
        ttk.Label(row1, text="앞뒤 줄").pack(side=tk.LEFT, padx=(8, 2))
        ttk.Spinbox(row1, from_=0, to=50, width=4, textvariable=self.context_var).pack(side=tk.LEFT)
        ttk.Button(row1, text="적용", command=self.apply_filter).pack(side=tk.LEFT, padx=(10, 2))
        ttk.Button(row1, text="초기화", command=self.reset_filter).pack(side=tk.LEFT)

        # 둘째 줄: 레벨, 시간 범위
        row2 = ttk.Frame(toolbar)
        row2.pack(fill=tk.X, pady=(6, 0))
        ttk.Label(row2, text="레벨").pack(side=tk.LEFT, padx=(0, 4))
        for level in ALL_LEVEL_CHOICES:
            ttk.Checkbutton(
                row2, text=LEVEL_LABELS[level], variable=self.level_vars[level], command=self.apply_filter
            ).pack(side=tk.LEFT)
        ttk.Label(row2, text="시작 시각").pack(side=tk.LEFT, padx=(16, 4))
        ttk.Entry(row2, textvariable=self.since_var, width=20).pack(side=tk.LEFT)
        ttk.Label(row2, text="끝 시각").pack(side=tk.LEFT, padx=(8, 4))
        ttk.Entry(row2, textvariable=self.until_var, width=20).pack(side=tk.LEFT)
        ttk.Label(row2, text="(예: 2024-01-01 10:00)", foreground="#868e96").pack(side=tk.LEFT, padx=4)
        ttk.Checkbutton(
            row2, text="실시간 따라가기", variable=self.follow_var, command=self._toggle_follow
        ).pack(side=tk.RIGHT)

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

        # 오른쪽: 로그 내용
        text_frame = ttk.Frame(paned)
        self.text = tk.Text(
            text_frame,
            wrap=tk.NONE,
            font=self.text_font,
            undo=False,
            background="#ffffff",
            foreground="#212529",
            insertwidth=0,
        )
        y_scroll = ttk.Scrollbar(text_frame, orient=tk.VERTICAL, command=self.text.yview)
        x_scroll = ttk.Scrollbar(text_frame, orient=tk.HORIZONTAL, command=self.text.xview)
        self.text.configure(yscrollcommand=y_scroll.set, xscrollcommand=x_scroll.set)
        self.text.grid(row=0, column=0, sticky="nsew")
        y_scroll.grid(row=0, column=1, sticky="ns")
        x_scroll.grid(row=1, column=0, sticky="ew")
        text_frame.rowconfigure(0, weight=1)
        text_frame.columnconfigure(0, weight=1)
        # 읽기 전용처럼 동작: 글자 입력은 막고 선택·복사는 허용
        self.text.bind("<Key>", self._block_typing)
        paned.add(text_frame, weight=1)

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
        self.text.tag_configure("lineno", foreground="#adb5bd")
        self.text.tag_configure("context", background="#f8f9fa", foreground="#868e96")
        self.text.tag_configure("separator", foreground="#ced4da")
        for level, color in LEVEL_FOREGROUND.items():
            self.text.tag_configure(f"level_{level}", foreground=color)
        self.text.tag_configure("level_CRITICAL", background="#c92a2a")
        for name, (background, foreground) in HIGHLIGHT_PALETTE.items():
            self.text.tag_configure(f"hl_{name}", background=background, foreground=foreground)
            self.text.tag_raise(f"hl_{name}")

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
        self.apply_filter()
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
        self.apply_filter(keep_position=keep_position)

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
            Path(filename).write_text(export_text(self.result), encoding="utf-8")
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

    def apply_filter(self, *, keep_position: bool = False) -> None:
        if self.path is None:
            return
        try:
            result = build_view(self.lines, self.current_settings())
        except ValueError as error:
            messagebox.showwarning(APP_TITLE, str(error), parent=self.root)
            return
        self.result = result
        self.render(result, keep_position=keep_position)

    def render(self, result: ViewResult, *, keep_position: bool = False) -> None:
        text = self.text
        at_bottom = text.yview()[1] >= 0.999
        first_visible = text.yview()[0]
        text.delete("1.0", tk.END)

        prefix_width = LINE_NUMBER_WIDTH
        chunks: list[str] = []
        for row in result.rows:
            if row is None:
                chunks.append(" " * prefix_width + "────")
            else:
                chunks.append(f"{row.number:>{prefix_width - 1}} {row.text}")
        text.insert("1.0", "\n".join(chunks))

        # 태그 입히기 (줄 번호는 Text 기준 1부터)
        for index, row in enumerate(result.rows, start=1):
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

        self.update_status()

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
        self.apply_filter(keep_position=True)

    def remove_highlight(self) -> None:
        selection = self.highlight_list.curselection()
        if not selection:
            return
        index = selection[0]
        self.highlight_list.delete(index)
        del self.highlights[index]
        self.apply_filter(keep_position=True)

    def clear_highlights(self) -> None:
        self.highlight_list.delete(0, tk.END)
        self.highlights.clear()
        self.apply_filter(keep_position=True)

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
        header = "현재 필터에 맞는 줄 기준 통계\n\n"
        body.insert("1.0", header + format_stats(compute_stats(self.result.matched_lines)))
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
        self.text.configure(wrap=tk.CHAR if self.wrap_var.get() else tk.NONE)

    def _toggle_follow(self) -> None:
        if self.follow_var.get():
            self.text.see(tk.END)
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
            f"표시 {self.result.match_count:,} / 전체 {self.result.total_count:,}줄",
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

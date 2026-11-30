"""명령줄 진입점."""

from __future__ import annotations

import argparse
import sys
import time
from pathlib import Path
from typing import Callable, TextIO

from . import __version__
from .filters import SEPARATOR, FilterOptions, compile_pattern, filter_lines, matches, parse_levels
from .highlight import build_rules, color_level, highlight, should_use_color, style
from .loader import UnsupportedFileError, detect_encoding, read_lines, validate_path
from .parser import LogLine, is_continuation, normalize_level, parse_lines, parse_timestamp_arg
from .stats import compute_stats, format_stats

EXIT_OK = 0
EXIT_ERROR = 2


def build_parser() -> argparse.ArgumentParser:
    """인자 파서를 만든다."""
    parser = argparse.ArgumentParser(
        prog="logviewer",
        description="로그 파일(.log, .txt)의 내용을 필터링·강조해서 보여 줍니다.",
        epilog=(
            "예시:\n"
            "  logviewer app.log -H error=red -H timeout\n"
            "  logviewer app.log --min-level warn -C 2 -n\n"
            "  logviewer app.log -e 'db\\d+' -E --since '2024-01-01 10:00'\n"
            "  logviewer app.log --stats\n"
            "  logviewer app.log -f -H ERROR=red"
        ),
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    parser.add_argument("files", nargs="+", metavar="FILE", help="읽을 로그 파일 (.log, .txt)")
    parser.add_argument("--version", action="version", version=f"%(prog)s {__version__}")

    group = parser.add_argument_group("필터")
    group.add_argument("-e", "--grep", action="append", default=[], metavar="PATTERN",
                       help="이 문자열이 있는 줄만 표시 (여러 번 쓰면 OR)")
    group.add_argument("-x", "--exclude", action="append", default=[], metavar="PATTERN",
                       help="이 문자열이 있는 줄은 제외 (여러 번 가능)")
    group.add_argument("-E", "--regex", action="store_true",
                       help="-e, -x, -H 패턴을 정규식으로 해석")
    group.add_argument("-i", "--ignore-case", action="store_true", help="대소문자 무시")
    group.add_argument("-v", "--invert", action="store_true", help="-e 조건을 뒤집기 (맞지 않는 줄 표시)")
    group.add_argument("-l", "--level", metavar="LEVELS",
                       help="이 레벨만 표시, 쉼표로 구분 (예: error,warn)")
    group.add_argument("--min-level", metavar="LEVEL", help="이 레벨 이상만 표시 (예: warn)")
    group.add_argument("--since", metavar="TIME", help="이 시각 이후 (예: '2024-01-01 10:00')")
    group.add_argument("--until", metavar="TIME", help="이 시각 이전")
    group.add_argument("-A", "--after", type=int, default=0, metavar="N", help="매치 뒤 N줄도 표시")
    group.add_argument("-B", "--before", type=int, default=0, metavar="N", help="매치 앞 N줄도 표시")
    group.add_argument("-C", "--context", type=int, metavar="N", help="매치 앞뒤 N줄 표시")
    group.add_argument("-m", "--max-count", type=int, metavar="N", help="매치 N개까지만 표시")

    group = parser.add_argument_group("표시")
    group.add_argument("-H", "--highlight", action="append", default=[], metavar="PATTERN[=COLOR]",
                       help="문자열을 색으로 강조 (예: -H timeout=red). 색: red, green, yellow, "
                            "blue, magenta, cyan, white, gray, bright_* 등")
    group.add_argument("--color", choices=("auto", "always", "never"), default="auto",
                       help="색 사용 여부 (기본: auto, NO_COLOR 환경 변수 존중)")
    group.add_argument("--no-level-color", action="store_true", help="레벨별 줄 색 끄기")
    group.add_argument("-n", "--line-number", action="store_true", help="줄 번호 표시")
    group.add_argument("-t", "--tail", type=int, metavar="N", help="마지막 N줄만 표시")
    group.add_argument("-f", "--follow", action="store_true",
                       help="파일에 새로 추가되는 줄을 계속 표시 (Ctrl+C로 종료)")
    group.add_argument("--encoding", help="파일 인코딩 (기본: 자동 감지 utf-8/cp949)")

    group = parser.add_argument_group("분석")
    group.add_argument("-c", "--count", action="store_true", help="조건에 맞는 줄 수만 출력")
    group.add_argument("-s", "--stats", action="store_true",
                       help="필터 결과의 통계 (레벨별 개수, 시간 범위, 자주 나온 메시지, 시간대별 분포)")
    group.add_argument("--top", type=int, default=10, metavar="N", help="--stats의 자주 나온 메시지 개수")
    return parser


def build_filter_options(args: argparse.Namespace) -> FilterOptions:
    """인자로 FilterOptions를 만든다."""
    compile_args = {"regex": args.regex, "ignore_case": args.ignore_case}
    options = FilterOptions(
        include=[compile_pattern(p, **compile_args) for p in args.grep],
        exclude=[compile_pattern(p, **compile_args) for p in args.exclude],
        invert=args.invert,
    )
    if args.level:
        options.levels = parse_levels(args.level)
    if args.min_level:
        level = normalize_level(args.min_level)
        if level is None:
            raise ValueError(f"알 수 없는 레벨입니다: {args.min_level}")
        options.min_level = level
    if args.since:
        options.since = parse_timestamp_arg(args.since)
    if args.until:
        options.until = parse_timestamp_arg(args.until)
    return options


class Formatter:
    """한 줄을 화면에 찍을 문자열로 만든다."""

    def __init__(self, args: argparse.Namespace, *, use_color: bool, show_filename: bool):
        self.rules = build_rules(args.highlight, regex=args.regex, ignore_case=args.ignore_case)
        self.use_color = use_color
        self.level_color = not args.no_level_color
        self.line_number = args.line_number
        self.show_filename = show_filename

    def format(self, line: LogLine, *, filename: str, is_match: bool = True) -> str:
        text = line.text
        if self.use_color:
            text = highlight(text, self.rules)
            if self.level_color:
                text = color_level(text, line.level)
        # grep처럼 매치 줄은 ':' 문맥 줄은 '-'로 구분
        mark = ":" if is_match else "-"
        prefix = ""
        if self.show_filename:
            prefix += self._dim(filename) + mark
        if self.line_number:
            prefix += self._dim(str(line.number)) + mark
        return prefix + text

    def separator(self) -> str:
        return self._dim("--")

    def _dim(self, text: str) -> str:
        return style(text, "gray") if self.use_color else text


def view_file(path: Path, args, options: FilterOptions, formatter: Formatter, out: TextIO) -> int:
    """한 파일을 필터링해서 출력하고, 매치된 줄 수를 돌려준다."""
    lines = parse_lines(read_lines(path, args.encoding))
    before = args.context if args.context is not None else args.before
    after = args.context if args.context is not None else args.after
    results = list(filter_lines(lines, options, before=before, after=after, max_count=args.max_count))
    match_count = sum(1 for item in results if item is not SEPARATOR and item.is_match)

    if args.count:
        prefix = f"{path}:" if formatter.show_filename else ""
        out.write(f"{prefix}{match_count}\n")
        return match_count

    if args.stats:
        matched = [item.line for item in results if item is not SEPARATOR and item.is_match]
        if formatter.show_filename:
            out.write(f"== {path} ==\n")
        out.write(format_stats(compute_stats(matched, top=args.top)) + "\n")
        return match_count

    if args.tail is not None:
        results = results[-args.tail:] if args.tail > 0 else []
        while results and results[0] is SEPARATOR:
            results.pop(0)

    for item in results:
        if item is SEPARATOR:
            out.write(formatter.separator() + "\n")
        else:
            out.write(formatter.format(item.line, filename=str(path), is_match=item.is_match) + "\n")
    return match_count


def follow_file(
    path: Path,
    args,
    options: FilterOptions,
    formatter: Formatter,
    out: TextIO,
    *,
    interval: float = 0.5,
    should_stop: Callable[[], bool] = lambda: False,
    sleep: Callable[[float], None] = time.sleep,
) -> None:
    """파일 끝에서부터 새로 추가되는 줄을 계속 출력한다 (tail -f).

    파일이 잘리거나 교체되면(로그 로테이션) 처음부터 다시 읽는다.
    """
    encoding = args.encoding or detect_encoding(path)
    number = sum(1 for _ in read_lines(path, encoding))
    handle = path.open("r", encoding=encoding, errors="replace", newline="")
    handle.seek(0, 2)
    position = handle.tell()
    inode = path.stat().st_ino
    pending = ""
    last_level = None
    try:
        while not should_stop():
            chunk = handle.readline()
            if chunk:
                pending += chunk
                if not pending.endswith("\n"):
                    continue  # 줄이 다 쓰일 때까지 기다림
                text = pending.rstrip("\r\n")
                pending = ""
                number += 1
                parsed = parse_lines([text])[0]
                # 스택 트레이스처럼 이어지는 줄만 바로 위 줄의 레벨을 이어받는다
                if parsed.level is None and is_continuation(text):
                    parsed = LogLine(parsed.number, parsed.text, last_level, None)
                else:
                    last_level = parsed.level
                line = LogLine(number, parsed.text, parsed.level, parsed.timestamp)
                if matches(line, options):
                    out.write(formatter.format(line, filename=str(path)) + "\n")
                    out.flush()
                position = handle.tell()
                continue
            # 로테이션 확인
            try:
                stat = path.stat()
            except FileNotFoundError:
                sleep(interval)
                continue
            if stat.st_ino != inode or stat.st_size < position:
                handle.close()
                handle = path.open("r", encoding=encoding, errors="replace", newline="")
                inode = stat.st_ino
                position = 0
                number = 0
                pending = ""
                continue
            sleep(interval)
    finally:
        handle.close()


def main(argv: list[str] | None = None, out: TextIO | None = None) -> int:
    """CLI 실행. 종료 코드를 돌려준다."""
    out = out or sys.stdout
    parser = build_parser()
    args = parser.parse_args(argv)

    try:
        options = build_filter_options(args)
        paths = [validate_path(file) for file in args.files]
        use_color = should_use_color(args.color, out)
        if use_color and sys.platform == "win32":
            # 윈도우 콘솔에서 ANSI 색 코드를 켜기 위한 관용적인 방법
            import os

            os.system("")
        formatter = Formatter(args, use_color=use_color, show_filename=len(paths) > 1)
        if args.follow:
            if len(paths) != 1:
                raise ValueError("--follow는 파일 하나에만 쓸 수 있습니다")
            if args.tail is None:
                args.tail = 10  # tail -f처럼 마지막 10줄부터 보여 준다
            view_file(paths[0], args, options, formatter, out)
            follow_file(paths[0], args, options, formatter, out)
            return EXIT_OK
        for path in paths:
            view_file(path, args, options, formatter, out)
    except (FileNotFoundError, UnsupportedFileError, ValueError) as error:
        print(f"logviewer: {error}", file=sys.stderr)
        return EXIT_ERROR
    except KeyboardInterrupt:
        return EXIT_OK
    except BrokenPipeError:
        # `| head` 등으로 출력이 끊긴 경우 조용히 종료
        sys.stderr.close()
        return EXIT_OK
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())

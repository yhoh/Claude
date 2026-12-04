"""명령줄 도구.

    python -m bomcost build-db 자재일보폴더 --db prices.db   # DB 만들기·갱신
    python -m bomcost lookup CL10B104KB8NNNC --db prices.db  # 부품 입고 기록 조회
    python -m bomcost stats --db prices.db                   # DB 요약
"""

from __future__ import annotations

import argparse
import sys
from typing import TextIO

from bomcost.price_db import PriceDb

DEFAULT_DB = "prices.db"


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="bomcost", description="BOM 원가 계산 프로그램")
    sub = parser.add_subparsers(dest="command", required=True)

    build = sub.add_parser("build-db", help="자재일보 폴더로 단가 DB를 만들거나 갱신한다")
    build.add_argument("folder", help="자재일보 폴더 (연도별 하위 폴더 포함)")
    build.add_argument("--db", default=DEFAULT_DB, help=f"DB 파일 (기본: {DEFAULT_DB})")

    lookup = sub.add_parser("lookup", help="부품의 입고 기록을 모두 보여준다")
    lookup.add_argument("part_number", help="부품번호 (#는 아무 글자 하나)")
    lookup.add_argument("--db", default=DEFAULT_DB)

    stats = sub.add_parser("stats", help="DB 요약을 보여준다")
    stats.add_argument("--db", default=DEFAULT_DB)
    return parser


def main(argv: list[str] | None = None, out: TextIO | None = None) -> int:
    out = out or sys.stdout
    args = build_parser().parse_args(argv)
    with PriceDb(args.db) as db:
        if args.command == "build-db":
            return _build_db(db, args.folder, out)
        if args.command == "lookup":
            return _lookup(db, args.part_number, out)
        return _stats(db, out)


def _build_db(db: PriceDb, folder: str, out: TextIO) -> int:
    def progress(index: int, total: int, path: str) -> None:
        print(f"\r[{index}/{total}] {path}", end="", file=sys.stderr, flush=True)

    try:
        summary = db.update_from_folder(folder, progress=progress)
    except FileNotFoundError as exc:
        print(exc, file=out)
        return 1
    print(file=sys.stderr)
    print(
        f"새 파일 {summary.added_files}개, 바뀐 파일 {summary.updated_files}개, "
        f"그대로 {summary.unchanged_files}개, 추가한 입고 기록 {summary.added_records}줄",
        file=out,
    )
    if summary.failed:
        print(f"읽지 못한 파일 {len(summary.failed)}개:", file=out)
        for path, reason in summary.failed:
            print(f"  {path}: {reason}", file=out)
    _stats(db, out)
    return 0


def _lookup(db: PriceDb, part_number: str, out: TextIO) -> int:
    purchases = db.find_purchases(part_number)
    if not purchases:
        print(f"입고 기록 없음: {part_number}", file=out)
        return 1
    latest = db.latest_price(part_number)
    print(f"{part_number}: 입고 기록 {len(purchases)}건", file=out)
    if latest:
        print(f"적용 단가(최근): {latest.unit_price:,g}원 ({latest.report_date}, {latest.part_number})", file=out)
    for p in purchases:
        issues = f"  ※ {', '.join(p.issues)}" if p.issues else ""
        price = f"{p.unit_price:,g}" if p.unit_price else "-"
        qty = f"{p.quantity:,g}" if p.quantity else "-"
        print(
            f"  {p.report_date}  {p.part_number:<24} 수량 {qty:>8}  단가 {price:>10}  "
            f"{p.vendor or ''}  [{p.source_path}]{issues}",
            file=out,
        )
    return 0


def _stats(db: PriceDb, out: TextIO) -> int:
    s = db.stats()
    print(
        f"DB: 파일 {s.file_count}개, 입고 기록 {s.record_count}줄, 부품 {s.part_count}종, "
        f"확인 필요 {s.issue_count}줄, 기간 {s.first_date or '-'} ~ {s.last_date or '-'}",
        file=out,
    )
    return 0

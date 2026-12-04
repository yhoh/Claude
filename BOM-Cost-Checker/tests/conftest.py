"""테스트용 가짜 자재일보 파일 만들기.

실제 자재일보와 같은 형식(병합된 2단 헤더, 위쪽 날짜 셀)으로 만든다.
저장소가 공개되어 있으므로 회사 자료는 테스트에 넣지 않는다.
"""

from __future__ import annotations

from pathlib import Path

import pytest
from openpyxl import Workbook


def make_daily_report(path: Path, date_text: str | None, rows: list[tuple], *, sheet="자재일보") -> Path:
    """rows: (부품번호, 수량, 단가, 입고처[, 합계]) 튜플 목록."""
    wb = Workbook()
    ws = wb.active
    ws.title = sheet
    # 1행: 날짜 셀, 2행: 빈 줄, 3~4행: 2단 헤더
    ws["B1"] = f"자재일보\n{date_text}" if date_text is not None else "자재일보"
    top = ["연번", "PART Number", "Manufacturer", "Description", "입고", None, None, "입고처", "용도", "비고"]
    sub = [None, None, None, None, "수량", "단가", "합계(부가세포함)", None, None, None]
    for col, (top_text, sub_text) in enumerate(zip(top, sub), start=1):
        ws.cell(row=3, column=col, value=top_text)
        ws.cell(row=4, column=col, value=sub_text)
    for col in "ABCDHIJ":
        ws.merge_cells(f"{col}3:{col}4")
    ws.merge_cells("E3:G3")
    for no, row in enumerate(rows, start=1):
        part, qty, price, vendor, *rest = row
        if rest:
            total = rest[0]
        else:
            total = qty * price * 1.1 if qty and price else 0
        ws.append([no, part, None, None, qty, price, total, vendor, "공용", "물품구매품의서"])
    wb.create_sheet("Sheet1")
    path.parent.mkdir(parents=True, exist_ok=True)
    wb.save(path)
    return path


@pytest.fixture
def report_folder(tmp_path) -> Path:
    """연도별 하위 폴더가 있는 자재일보 폴더."""
    root = tmp_path / "자재일보"
    make_daily_report(root / "2021" / "자재일보 - 210104.xlsx", "2021-01-04", [
        ("CL10B104KB8NNNC", 8000, 2.8, "엘텍㈜"),
        ("WR04X6801FTL", 20000, 0.6, "엘텍㈜"),
    ])
    make_daily_report(root / "2023" / "자재일보 - 230104.xlsx", "2023-01-04", [
        ("CL10B104KB8NNNC", 4000, 3.1, "엘텍㈜"),
        ("TLC555CDR ", 900, 280, "㈜셀파세미컴"),
    ])
    make_daily_report(root / "2025" / "자재일보 - 250109.xlsx", "2025-01-09", [
        ("CL10B104KB8NNNC", 100, None, "DIGI-KEY"),       # 단가 없음
        ("TLC555CDR", 7120, 3.8764044943820224, "㈜셀파세미컴"),  # 끝수 이상
    ])
    return root

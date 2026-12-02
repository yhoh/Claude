"""로그 파일 로딩.

.log / .txt 확장자 파일만 허용하고, 인코딩 문제가 있어도 최대한 읽어 낸다.
"""

from __future__ import annotations

from pathlib import Path
from typing import Iterator

ALLOWED_EXTENSIONS = {".log", ".txt"}

# 순서대로 시도할 인코딩 목록 (한글 윈도우 로그를 위해 cp949 포함)
FALLBACK_ENCODINGS = ("utf-8", "cp949")


class UnsupportedFileError(ValueError):
    """지원하지 않는 확장자이거나 파일이 아닐 때 발생한다."""


def validate_path(path: str | Path) -> Path:
    """경로가 존재하고 허용된 확장자인지 확인한 뒤 Path를 돌려준다."""
    file_path = Path(path)
    if not file_path.is_file():
        raise FileNotFoundError(f"파일을 찾을 수 없습니다: {file_path}")
    if file_path.suffix.lower() not in ALLOWED_EXTENSIONS:
        allowed = ", ".join(sorted(ALLOWED_EXTENSIONS))
        raise UnsupportedFileError(
            f"지원하지 않는 확장자입니다: {file_path.name} (허용: {allowed})"
        )
    return file_path


def detect_encoding(file_path: Path, sample_size: int = 64 * 1024) -> str:
    """파일 앞부분을 읽어 디코딩 가능한 첫 인코딩을 고른다."""
    sample = file_path.read_bytes()[:sample_size] if file_path.stat().st_size else b""
    for encoding in FALLBACK_ENCODINGS:
        try:
            sample.decode(encoding)
            return encoding
        except UnicodeDecodeError:
            continue
    return "utf-8"


def read_lines(path: str | Path, encoding: str | None = None) -> Iterator[str]:
    """파일을 한 줄씩 읽어 줄바꿈 문자를 뗀 문자열로 돌려준다."""
    file_path = validate_path(path)
    chosen = encoding or detect_encoding(file_path)
    # 일부 깨진 바이트가 있어도 중단하지 않도록 errors="replace" 사용
    with file_path.open("r", encoding=chosen, errors="replace", newline="") as handle:
        for raw_line in handle:
            yield raw_line.rstrip("\r\n")

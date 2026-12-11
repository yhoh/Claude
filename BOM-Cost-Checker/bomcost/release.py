"""배포용 zip 만들기 (make_release.bat이 실행한다).

사용자에게 나눠 줄 파일만 모아 dist\\BOM-Cost-Checker-<버전>.zip 을 만든다.
zip 안에는 BOM-Cost-Checker 폴더 하나가 있고, 사용자는 이것을 내 PC에 풀어 install.bat을 실행한다.
테스트, 개발용 파일, 회사 자료(엑셀), 단가 DB는 넣지 않는다.
"""

from __future__ import annotations

import sys
import zipfile
from pathlib import Path

APP_DIR = Path(__file__).resolve().parent.parent
TOP_FOLDER = "BOM-Cost-Checker"
# default_settings.json은 배포 담당자가 만들어 둔 경우에만 들어간다
FILES = ["BOMCostChecker.pyw", "install.bat", "requirements-run.txt", "README.txt", "default_settings.json"]
FOLDERS = {"bomcost": "*.py", "packages": "*.whl"}


def version(app_dir: Path = APP_DIR) -> str:
    for line in (app_dir / "bomcost" / "__init__.py").read_text(encoding="utf-8").splitlines():
        if line.startswith("__version__"):
            return line.split("=", 1)[1].strip().strip("\"'")
    raise ValueError("bomcost/__init__.py에 __version__이 없습니다")


def release_files(app_dir: Path = APP_DIR) -> list[Path]:
    """zip에 넣을 파일 (app_dir 기준 상대 경로)."""
    files = [Path(name) for name in FILES if (app_dir / name).is_file()]
    for folder, pattern in FOLDERS.items():
        files += sorted(p.relative_to(app_dir) for p in (app_dir / folder).glob(pattern) if p.is_file())
    return files


def make_release(app_dir: Path = APP_DIR, out_dir: Path | None = None) -> Path:
    missing = [name for name in ("BOMCostChecker.pyw", "install.bat", "requirements-run.txt")
               if not (app_dir / name).is_file()]
    if missing:
        raise FileNotFoundError(f"필요한 파일이 없습니다: {', '.join(missing)}")
    out_dir = out_dir or app_dir / "dist"
    out_dir.mkdir(parents=True, exist_ok=True)
    target = out_dir / f"{TOP_FOLDER}-{version(app_dir)}.zip"
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as archive:
        for rel in release_files(app_dir):
            archive.write(app_dir / rel, f"{TOP_FOLDER}/{rel.as_posix()}")
    return target


def main() -> int:
    if not any((APP_DIR / "packages").glob("*.whl")):
        print("참고: packages 폴더가 비어 있어 인터넷이 막힌 PC에서는 설치할 수 없습니다. "
              "make_offline_packages.bat을 먼저 실행하면 함께 넣습니다.")
    target = make_release()
    with zipfile.ZipFile(target) as archive:
        names = archive.namelist()
    print(f"완료: {target} (파일 {len(names)}개)")
    return 0


if __name__ == "__main__":
    sys.exit(main())

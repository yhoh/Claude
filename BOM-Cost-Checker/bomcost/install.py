"""사용자 PC 준비 (install.bat이 실행한다).

Python만 설치된 PC에서 BOM Cost Checker를 쓸 수 있게 한다.
1. Python 버전(3.11 이상)과 tkinter(화면)가 있는지 확인
2. 필요한 패키지(openpyxl)를 설치. 프로그램 폴더에 packages 폴더가 있으면 인터넷 없이 거기서 설치
3. 바탕화면에 "BOM Cost Checker" 바로가기를 만든다

이 파일은 bomcost 패키지의 다른 모듈을 쓰지 않는다 (패키지를 설치하기 전에 실행되므로).
"""

from __future__ import annotations

import argparse
import importlib.util
import subprocess
import sys
from pathlib import Path

APP_DIR = Path(__file__).resolve().parent.parent  # BOMCostChecker.pyw가 있는 폴더
LAUNCHER = "BOMCostChecker.pyw"
REQUIREMENTS = "requirements-run.txt"
PACKAGES_DIR = "packages"
SHORTCUT_NAME = "BOM Cost Checker"
MIN_VERSION = (3, 11)


class InstallError(Exception):
    """설치를 계속할 수 없음. 메시지에 사용자가 할 일을 적는다."""


def check_python(version=sys.version_info) -> None:
    if tuple(version[:2]) < MIN_VERSION:
        raise InstallError(
            f"Python {version[0]}.{version[1]}은 너무 오래되었습니다. "
            f"python.org에서 Python {MIN_VERSION[0]}.{MIN_VERSION[1]} 이상을 설치한 뒤 다시 실행하세요.")
    if sys.maxsize <= 2**32:
        print("참고: 32비트 Python입니다. 동작은 하지만 64비트 Python을 권장합니다.")


def check_tkinter() -> None:
    try:
        import tkinter  # noqa: F401
    except ImportError as exc:
        raise InstallError(
            "이 Python에는 화면 모듈(tkinter)이 없습니다. Python 설치 파일을 다시 실행해 [Modify]를 누르고 "
            "'tcl/tk and IDLE'을 체크한 뒤 설치하세요.") from exc


def in_virtualenv() -> bool:
    return sys.prefix != sys.base_prefix


def pip_command(app_dir: Path, offline: bool) -> list[str]:
    """openpyxl 등을 설치할 pip 명령."""
    command = [sys.executable, "-m", "pip", "install", "--disable-pip-version-check",
               "-r", str(app_dir / REQUIREMENTS)]
    if not in_virtualenv():
        command.append("--user")  # 관리자 권한 없이 이 사용자에게만 설치
    if offline:
        command += ["--no-index", "--find-links", str(app_dir / PACKAGES_DIR)]
    return command


def has_offline_packages(app_dir: Path) -> bool:
    folder = app_dir / PACKAGES_DIR
    return folder.is_dir() and any(folder.glob("*.whl"))


def ensure_pip() -> None:
    if importlib.util.find_spec("pip") is None:
        print("pip가 없어 설치합니다…")
        args = [sys.executable, "-m", "ensurepip", "--default-pip"]
        if not in_virtualenv():
            args.append("--user")
        subprocess.run(args, check=False)


def install_packages(app_dir: Path, run=subprocess.run) -> str:
    """필요한 패키지를 설치한다. 돌려주는 값: 'already', 'offline', 'online'."""
    if importlib.util.find_spec("openpyxl") is not None:
        return "already"
    ensure_pip()
    offline = has_offline_packages(app_dir)
    print("필요한 패키지(openpyxl)를 설치합니다" + (" (packages 폴더에서)…" if offline else " (인터넷에서)…"))
    result = run(pip_command(app_dir, offline))
    if result.returncode != 0:
        if offline:
            raise InstallError("packages 폴더에서 패키지를 설치하지 못했습니다. 배포 담당자에게 알려주세요.")
        raise InstallError(
            "인터넷에서 패키지를 내려받지 못했습니다. 회사 방화벽이 pypi.org를 막고 있을 수 있습니다. "
            "배포 담당자에게 packages 폴더가 든 프로그램 폴더를 받아 다시 실행하세요.")
    return "offline" if offline else "online"


def gui_python() -> Path:
    """콘솔 창 없이 실행하는 pythonw.exe (없으면 python.exe)."""
    exe = Path(sys.executable)
    windowed = exe.with_name("pythonw.exe")
    return windowed if windowed.exists() else exe


def shortcut_script(shortcut: Path, target: Path, launcher: Path, workdir: Path) -> str:
    """바로가기(.lnk)를 만드는 PowerShell 스크립트. 작은따옴표는 두 번 써서 이스케이프한다."""

    def quote(value) -> str:
        return "'" + str(value).replace("'", "''") + "'"

    return "; ".join([
        "$s = (New-Object -ComObject WScript.Shell).CreateShortcut(" + quote(shortcut) + ")",
        "$s.TargetPath = " + quote(target),
        "$s.Arguments = " + quote(f'"{launcher}"'),
        "$s.WorkingDirectory = " + quote(workdir),
        "$s.Description = " + quote("부품 단가 DB 조회"),
        "$s.Save()",
    ])


def desktop_folder() -> Path:
    """바탕화면 폴더 (OneDrive로 옮겨진 경우도 찾는다)."""
    result = subprocess.run(
        ["powershell", "-NoProfile", "-Command", "[Environment]::GetFolderPath('Desktop')"],
        capture_output=True, text=True, check=False)
    path = result.stdout.strip()
    return Path(path) if path else Path.home() / "Desktop"


def make_shortcut(app_dir: Path) -> Path | None:
    if sys.platform != "win32":
        print("윈도우가 아니어서 바로가기는 만들지 않습니다.")
        return None
    shortcut = desktop_folder() / f"{SHORTCUT_NAME}.lnk"
    script = shortcut_script(shortcut, gui_python(), app_dir / LAUNCHER, app_dir)
    result = subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", script],
                            check=False)
    if result.returncode != 0 or not shortcut.exists():
        print(f"바로가기를 만들지 못했습니다. {app_dir / LAUNCHER} 를 직접 더블클릭해서 실행하세요.")
        return None
    return shortcut


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="BOM Cost Checker 사용자 PC 준비")
    parser.add_argument("--no-shortcut", action="store_true", help="바탕화면 바로가기를 만들지 않음")
    args = parser.parse_args(argv)

    print(f"Python {sys.version.split()[0]} ({sys.executable})")
    print(f"프로그램 폴더: {APP_DIR}")
    try:
        check_python()
        check_tkinter()
        how = install_packages(APP_DIR)
        print("패키지: " + {"already": "이미 설치되어 있음", "offline": "packages 폴더에서 설치함",
                           "online": "인터넷에서 설치함"}[how])
    except InstallError as error:
        print()
        print("[설치 실패] " + str(error))
        return 1

    if not args.no_shortcut:
        shortcut = make_shortcut(APP_DIR)
        if shortcut:
            print(f"바탕화면에 바로가기를 만들었습니다: {shortcut}")
    print()
    print("준비가 끝났습니다. 바탕화면의 'BOM Cost Checker'를 더블클릭해서 실행하세요.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

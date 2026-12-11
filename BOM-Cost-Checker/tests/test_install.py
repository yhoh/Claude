"""사용자 PC 준비 스크립트(bomcost/install.py)와 공통 설정 테스트."""

import json
import subprocess
import sys
from types import SimpleNamespace

import pytest

from bomcost import install


def test_check_python_version():
    install.check_python((3, 11, 0))
    with pytest.raises(install.InstallError, match="3.11 이상"):
        install.check_python((3, 10, 9))


def test_pip_command_online_and_offline(tmp_path, monkeypatch):
    monkeypatch.setattr(install, "in_virtualenv", lambda: False)
    online = install.pip_command(tmp_path, offline=False)
    assert online[:4] == [sys.executable, "-m", "pip", "install"]
    assert str(tmp_path / "requirements-run.txt") in online
    assert "--user" in online and "--no-index" not in online
    offline = install.pip_command(tmp_path, offline=True)
    assert offline[-3:] == ["--no-index", "--find-links", str(tmp_path / "packages")]

    monkeypatch.setattr(install, "in_virtualenv", lambda: True)  # 가상환경에서는 --user를 쓰면 안 된다
    assert "--user" not in install.pip_command(tmp_path, offline=False)


def test_offline_packages_used_when_folder_has_wheels(tmp_path, monkeypatch):
    calls = []
    monkeypatch.setattr(install.importlib.util, "find_spec", lambda name: None if name == "openpyxl" else object())

    def run(command):
        calls.append(command)
        return SimpleNamespace(returncode=0)

    assert install.install_packages(tmp_path, run=run) == "online"
    (tmp_path / "packages").mkdir()
    (tmp_path / "packages" / "openpyxl-3.1.5-py2.py3-none-any.whl").write_bytes(b"")
    assert install.install_packages(tmp_path, run=run) == "offline"
    assert "--no-index" in calls[-1]


def test_install_failure_message(tmp_path, monkeypatch):
    monkeypatch.setattr(install.importlib.util, "find_spec", lambda name: None if name == "openpyxl" else object())
    with pytest.raises(install.InstallError, match="pypi.org"):
        install.install_packages(tmp_path, run=lambda command: SimpleNamespace(returncode=1))


def test_skip_install_when_openpyxl_present(tmp_path):
    def run(command):
        raise AssertionError("설치하면 안 됨")

    assert install.install_packages(tmp_path, run=run) == "already"


def test_shortcut_script_quotes_paths(tmp_path):
    script = install.shortcut_script(tmp_path / "BOM Cost Checker.lnk", r"C:\Python\pythonw.exe",
                                     r"\\서버\공유\O'Brien\BOMCostChecker.pyw", r"\\서버\공유\O'Brien")
    assert "CreateShortcut('" in script
    assert r"""$s.Arguments = '"\\서버\공유\O''Brien\BOMCostChecker.pyw"'""" in script  # ' 는 '' 로
    assert r"$s.WorkingDirectory = '\\서버\공유\O''Brien'" in script


def test_install_script_runs(tmp_path):
    """실제로 실행해 본다 (openpyxl이 이미 있으므로 설치는 건너뛰고, 리눅스라 바로가기도 없음)."""
    result = subprocess.run([sys.executable, str(install.APP_DIR / "bomcost" / "install.py")],
                            capture_output=True, text=True, timeout=60)
    if "tkinter" in result.stdout and result.returncode == 1:
        pytest.skip("이 Python에는 tkinter가 없습니다")
    assert result.returncode == 0, result.stdout + result.stderr
    assert "이미 설치되어 있음" in result.stdout


def test_default_settings_fill_missing_values(tmp_path):
    pytest.importorskip("tkinter")
    from bomcost.gui import load_settings

    defaults = tmp_path / "default_settings.json"
    defaults.write_text(json.dumps({"db_path": r"\\server\db.db", "report_folder": r"\\server\daily"}),
                        encoding="utf-8-sig")  # 메모장이 붙이는 BOM도 읽는다
    personal = tmp_path / "settings.json"
    assert load_settings(personal, defaults)["db_path"] == r"\\server\db.db"  # 처음 실행: 공통 설정

    personal.write_text(json.dumps({"db_path": r"D:\my.db", "report_folder": ""}), encoding="utf-8")
    settings = load_settings(personal, defaults)
    assert settings["db_path"] == r"D:\my.db"  # 개인 설정이 우선
    assert settings["report_folder"] == r"\\server\daily"  # 빈 값은 공통 설정으로


def test_make_release_zip(tmp_path):
    import zipfile

    from bomcost import release

    (tmp_path / "bomcost").mkdir()
    (tmp_path / "bomcost" / "__init__.py").write_text('__version__ = "9.8.7"\n', encoding="utf-8")
    (tmp_path / "bomcost" / "gui.py").write_text("", encoding="utf-8")
    (tmp_path / "bomcost" / "__pycache__").mkdir()
    (tmp_path / "bomcost" / "__pycache__" / "gui.cpython-312.pyc").write_bytes(b"")
    for name in ("BOMCostChecker.pyw", "install.bat", "requirements-run.txt", "README.txt"):
        (tmp_path / name).write_text("x", encoding="utf-8")
    (tmp_path / "packages").mkdir()
    (tmp_path / "packages" / "openpyxl-3.1.5-py2.py3-none-any.whl").write_bytes(b"")
    (tmp_path / "default_settings.json").write_text("{}", encoding="utf-8")
    (tmp_path / "단가DB.db").write_bytes(b"")  # 회사 자료와 DB는 넣지 않는다
    (tmp_path / "tests").mkdir()
    (tmp_path / "tests" / "test_x.py").write_text("", encoding="utf-8")

    target = release.make_release(tmp_path, tmp_path / "dist")
    assert target.name == "BOM-Cost-Checker-9.8.7.zip"
    with zipfile.ZipFile(target) as archive:
        names = sorted(archive.namelist())
    assert names == sorted([
        "BOM-Cost-Checker/BOMCostChecker.pyw", "BOM-Cost-Checker/install.bat",
        "BOM-Cost-Checker/requirements-run.txt", "BOM-Cost-Checker/README.txt",
        "BOM-Cost-Checker/default_settings.json",
        "BOM-Cost-Checker/bomcost/__init__.py", "BOM-Cost-Checker/bomcost/gui.py",
        "BOM-Cost-Checker/packages/openpyxl-3.1.5-py2.py3-none-any.whl",
    ])

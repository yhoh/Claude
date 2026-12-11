@echo off
chcp 65001 >nul
rem 인터넷이 막힌 PC용: 필요한 패키지를 packages 폴더에 내려받아 둔다 (배포 담당자가 인터넷 되는 PC에서 한 번 실행).
rem install.bat은 packages 폴더가 있으면 인터넷 없이 거기서 설치한다.
setlocal
set "PY=py"
py -c "import sys" >nul 2>nul || set "PY=python"
%PY% -m pip download --disable-pip-version-check --only-binary=:all: -r "%~dp0requirements-run.txt" -d "%~dp0packages"
if errorlevel 1 (
    echo 패키지를 내려받지 못했습니다.
    pause
    exit /b 1
)
echo.
echo 완료: %~dp0packages
pause

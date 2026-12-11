@echo off
chcp 65001 >nul
rem BOM Cost Checker 사용자 PC 준비: 필요한 패키지 설치 + 바탕화면 바로가기 만들기
rem 먼저 python.org 에서 Python(3.11 이상)을 설치한 뒤 이 파일을 더블클릭한다.
setlocal
set "PY="
py -c "import sys" >nul 2>nul && set "PY=py"
if not defined PY (
    python -c "import sys" >nul 2>nul && set "PY=python"
)
if not defined PY (
    echo.
    echo [설치 실패] Python을 찾을 수 없습니다.
    echo python.org 에서 Python을 설치하고 "Add python.exe to PATH"를 체크한 뒤 다시 실행하세요.
    echo 자세한 방법은 배포 가이드를 보세요.
    echo.
    pause
    exit /b 1
)
%PY% "%~dp0bomcost\install.py" %*
set "RESULT=%ERRORLEVEL%"
echo.
pause
exit /b %RESULT%

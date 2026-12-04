@echo off
chcp 65001 >nul
rem BOM Cost Checker를 단일 실행 파일(dist\BOMCostChecker.exe)로 만든다.
rem 사용법: 가상환경을 활성화한 뒤 이 파일을 실행
rem   python -m venv venv
rem   venv\Scripts\activate
rem   pip install -r requirements.txt
rem   build_exe.bat

pyinstaller --noconfirm --onefile --windowed --name BOMCostChecker BOMCostChecker.pyw
if errorlevel 1 (
    echo 빌드에 실패했습니다.
    exit /b 1
)
echo.
echo 완료: dist\BOMCostChecker.exe

@echo off
chcp 65001 >nul
rem 사용자에게 나눠 줄 zip 파일(dist\BOM-Cost-Checker-버전.zip)을 만든다.
setlocal
set "PY=py"
py -c "import sys" >nul 2>nul || set "PY=python"
%PY% "%~dp0bomcost\release.py"
pause

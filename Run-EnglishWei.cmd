@echo off
setlocal
cd /d "%~dp0"
python -X utf8 backend\run_device.py %*
if errorlevel 1 pause
endlocal

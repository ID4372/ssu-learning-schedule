@echo off
setlocal
chcp 65001 >nul
echo SSU LMS PoC - source-based local build
echo This script invokes the PowerShell source file in this folder.
powershell.exe -NoLogo -NoProfile -File "%~dp0setup-and-run.ps1"
set "EXIT_CODE=%ERRORLEVEL%"
if not "%EXIT_CODE%"=="0" echo Setup failed with exit code %EXIT_CODE%.
echo.
echo Press any key to close.
pause >nul
endlocal

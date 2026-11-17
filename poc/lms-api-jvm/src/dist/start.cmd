@echo off
setlocal

rem Set Windows console to UTF-8 for Kotlin messages.
chcp 65001 >nul

rem Reuse the JDK bundled with Android Studio when JAVA_HOME is not set.
if not defined JAVA_HOME (
  if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" (
    set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
  )
)

call "%~dp0bin\ssu-lms-account-poc.bat"
set "EXIT_CODE=%ERRORLEVEL%"
if not "%EXIT_CODE%"=="0" echo PoC process exit code: %EXIT_CODE%

endlocal

rem Keep the console open when launched by double-click, including after errors.
pause

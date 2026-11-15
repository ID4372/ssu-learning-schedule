@echo off
setlocal

rem Android Studio에 포함된 JDK 21을 사용할 수 있으면 별도 JDK 설치가 필요 없다.
if not defined JAVA_HOME (
  if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" (
    set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
  )
)

call "%~dp0bin\ssu-lms-account-poc.bat"
set "EXIT_CODE=%ERRORLEVEL%"
if not "%EXIT_CODE%"=="0" echo PoC process exit code: %EXIT_CODE%

endlocal

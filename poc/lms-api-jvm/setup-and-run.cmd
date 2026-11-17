@echo off
setlocal EnableExtensions DisableDelayedExpansion
chcp 65001 >nul

rem This is a standalone Windows CMD launcher. It does not run PowerShell scripts.
rem No execution-policy changes, administrator rights, or global Gradle install.
rem Review this source before execution. Credentials are entered only locally.
set "GRADLE_VERSION=9.5.0"
set "GRADLE_SHA256=553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746"
set "CACHE=%LOCALAPPDATA%\SSULmsPoc"
set "ZIP=%CACHE%\gradle-%GRADLE_VERSION%-bin.zip"
set "GRADLE=%CACHE%\gradle-%GRADLE_VERSION%\bin\gradle.bat"
set "PROJECT=%~dp0"

echo SSU LMS PoC - local source build without PowerShell scripts
echo Project: "%PROJECT%"
echo No system-wide installation or policy changes.
echo.

set "JDK_PATH="
rem An explicit JAVA_HOME must work; never silently test a different JDK in CI.
if defined JAVA_HOME (
  call :checkJdk "%JAVA_HOME%"
  if not defined JDK_PATH (
    echo ERROR: JAVA_HOME must point to a working JDK 21 or newer. Java 17/20 are not supported.
    goto :failed
  )
)
if not defined JDK_PATH call :checkJdk "%ProgramFiles%\Android\Android Studio\jbr"
if not defined JDK_PATH call :checkJdk "%LOCALAPPDATA%\Programs\Android Studio\jbr"
if not defined JDK_PATH (
  for /d %%J in ("%ProgramFiles%\Java\jdk-*") do call :checkJdk "%%~fJ"
)
if not defined JDK_PATH (
  for /d %%J in ("%ProgramFiles%\Eclipse Adoptium\jdk-*") do call :checkJdk "%%~fJ"
)
if not defined JDK_PATH (
  for /d %%J in ("%USERPROFILE%\.jdks\*") do call :checkJdk "%%~fJ"
)
if not defined JDK_PATH (
  for /f "delims=" %%J in ('where javac.exe 2^>nul') do (
    if not defined JDK_PATH call :checkJdk "%%~dpJ.."
  )
)
if not defined JDK_PATH (
  echo ERROR: JDK 21 or newer not found. Set JAVA_HOME to a supported JDK.
  goto :failed
)
set "JAVA_HOME=%JDK_PATH%"
set "PATH=%JAVA_HOME%\bin;%PATH%"
echo Using JDK 21 or newer: "%JAVA_HOME%"
echo Java runtime major: %JDK_RUNTIME_MAJOR%; compiler major: %JDK_COMPILER_MAJOR%

where curl.exe >nul 2>nul
if errorlevel 1 (
  echo ERROR: Windows curl.exe is not available.
  goto :failed
)
where certutil.exe >nul 2>nul
if errorlevel 1 (
  echo ERROR: Windows certutil.exe is not available.
  goto :failed
)
where tar.exe >nul 2>nul
if errorlevel 1 (
  echo ERROR: Windows tar.exe is not available.
  goto :failed
)

if not exist "%CACHE%" mkdir "%CACHE%"
if not exist "%CACHE%" (
  echo ERROR: Could not create the local cache directory.
  goto :failed
)

if not exist "%ZIP%" (
  echo Downloading official Gradle %GRADLE_VERSION% ZIP...
  curl.exe -fL --retry 2 --connect-timeout 20 --output "%ZIP%" "https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip"
  if errorlevel 1 (
    echo ERROR: Official Gradle download failed. Chrome safety settings were not changed.
    goto :failed
  )
)

rem Verify against the SHA-256 published independently on gradle.org.
echo Checking Gradle SHA-256 against official checksum...
certutil.exe -hashfile "%ZIP%" SHA256 | findstr /i /c:"%GRADLE_SHA256%" >nul
if errorlevel 1 (
  echo ERROR: Gradle checksum mismatch. Refusing to unpack or execute.
  del /q "%ZIP%" >nul 2>nul
  goto :failed
)
echo Official Gradle checksum verified.

if not exist "%GRADLE%" (
  echo Extracting Gradle in the local user profile...
  tar.exe -xf "%ZIP%" -C "%CACHE%"
  if errorlevel 1 (
    echo ERROR: Could not extract verified Gradle archive.
    goto :failed
  )
)
if not exist "%GRADLE%" (
  echo ERROR: Gradle executable is missing after extraction.
  goto :failed
)

echo.
echo Building and testing the local consumer...
pushd "%PROJECT%"
if errorlevel 1 goto :failed
call "%GRADLE%" test installDist --no-daemon
set "BUILD_RESULT=%ERRORLEVEL%"
popd
if not "%BUILD_RESULT%"=="0" (
  echo ERROR: Source build failed with exit code %BUILD_RESULT%.
  goto :failed
)

echo Local source build SUCCESS.
if /i "%~1"=="--build-only" goto :success
echo.
echo The next step uses your own university account on this PC.
echo Do not paste private data from the LOCAL REVIEW section into chat.
echo.
call "%PROJECT%build\install\ssu-lms-account-poc\bin\ssu-lms-account-poc.bat"
if errorlevel 1 (
  echo ERROR: Verification program exited with an error.
  goto :failed
)

:success
echo.
echo Completed. No execution policy changes were made.
if /i "%~1"=="--build-only" exit /b 0
echo Press any key to close.
pause >nul
exit /b 0

:failed
echo.
echo Setup did not complete. No execution policy changes were made.
if /i "%~1"=="--build-only" exit /b 1
echo Press any key to close.
pause >nul
exit /b 1

:checkJdk
if defined JDK_PATH exit /b 0
if not exist "%~1\bin\java.exe" exit /b 0
if not exist "%~1\bin\javac.exe" exit /b 0
"%~1\bin\java.exe" -version >nul 2>&1
if errorlevel 1 exit /b 0
"%~1\bin\javac.exe" -version >nul 2>&1
if errorlevel 1 exit /b 0
set "JDK_RUNTIME_MAJOR="
set "JDK_COMPILER_MAJOR="
for /f "tokens=3" %%V in ('call "%~1\bin\java.exe" -XshowSettings:properties -version 2^>^&1 ^| findstr /c:"java.specification.version ="') do set "JDK_RUNTIME_MAJOR=%%V"
for /f "tokens=2" %%V in ('call "%~1\bin\javac.exe" -version 2^>^&1') do (
  for /f "tokens=1 delims=." %%M in ("%%V") do set "JDK_COMPILER_MAJOR=%%M"
)
rem Accept only numeric feature versions >=21; reject missing/unparseable output.
if not defined JDK_RUNTIME_MAJOR exit /b 0
if not defined JDK_COMPILER_MAJOR exit /b 0
echo %JDK_RUNTIME_MAJOR%| findstr /r /x "[0-9][0-9]*" >nul
if errorlevel 1 exit /b 0
echo %JDK_COMPILER_MAJOR%| findstr /r /x "[0-9][0-9]*" >nul
if errorlevel 1 exit /b 0
if %JDK_RUNTIME_MAJOR% LSS 21 exit /b 0
if %JDK_COMPILER_MAJOR% LSS 21 exit /b 0
set "JDK_PATH=%~1"
exit /b 0

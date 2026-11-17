# Local-only bootstrap for the university LMS verification PoC.
# Review this script before running it. It does not collect or send credentials.
# It installs nothing system-wide and changes no persistent PATH or policy.
[CmdletBinding()]
param(
    [switch]$BuildOnly
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$version = "9.5.0"
$expectedSha256 = "553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746"
$officialGradleUrl = "https://services.gradle.org/distributions/gradle-$version-bin.zip"
$cacheRoot = Join-Path $env:LOCALAPPDATA "SSULmsPoc"
$zipPath = Join-Path $cacheRoot "gradle-$version-bin.zip"
$gradlePath = Join-Path $cacheRoot "gradle-$version\bin\gradle.bat"
$projectRoot = $PSScriptRoot

function Assert-SupportedJdk {
    $candidates = New-Object System.Collections.Generic.List[string]

    # Honor an explicit JAVA_HOME rather than silently selecting another JDK.
    if (-not [string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
        $candidates.Add($env:JAVA_HOME)
    } else {
        if (-not [string]::IsNullOrWhiteSpace($env:ProgramFiles)) {
            $candidates.Add((Join-Path $env:ProgramFiles "Android\Android Studio\jbr"))
        }
        $javac = Get-Command "javac.exe" -ErrorAction SilentlyContinue
        if ($null -ne $javac) {
            $candidates.Add((Split-Path (Split-Path $javac.Source -Parent) -Parent))
        }
    }

    foreach ($jdk in $candidates) {
        $java = Join-Path $jdk "bin\java.exe"
        $compiler = Join-Path $jdk "bin\javac.exe"
        if (-not ((Test-Path -LiteralPath $java) -and (Test-Path -LiteralPath $compiler))) {
            continue
        }

        # javac writes its version to stdout, avoiding stderr redirection errors.
        $compilerVersion = (& $compiler -version | Out-String).Trim()
        if ($LASTEXITCODE -ne 0) { continue }
        if ($compilerVersion -notmatch "^javac\s+(\d+)(?:\.|\s|$)" -or [int]$Matches[1] -lt 21) {
            continue
        }
        $runtimeVersion = (& $java --version | Out-String)
        if ($LASTEXITCODE -ne 0) { continue }
        if ($runtimeVersion -match '^(?:openjdk|java)\s+(\d+)(?:\.|\s|-)' -and [int]$Matches[1] -ge 21) {
            $env:JAVA_HOME = $jdk
            $env:PATH = (Join-Path $jdk "bin") + ";" + $env:PATH
            Write-Host "Using JDK 21 or newer: $jdk"
            return
        }
    }
    throw "A working JDK 21 or newer is required. Java 17/20 are not supported. Check JAVA_HOME. Nothing was installed."
}

function Install-VerifiedGradle {
    if (-not (Test-Path -LiteralPath $cacheRoot)) {
        New-Item -ItemType Directory -Path $cacheRoot -Force | Out-Null
    }

    if (-not (Test-Path -LiteralPath $zipPath)) {
        Write-Host "Downloading official Gradle $version distribution..."
        # Older Windows PowerShell installations need explicit TLS 1.2.
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        Invoke-WebRequest -Uri $officialGradleUrl -OutFile $zipPath -UseBasicParsing
    } else {
        Write-Host "Using cached Gradle ZIP (verifying SHA-256 first)..."
    }

    $actual = (Get-FileHash -LiteralPath $zipPath -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actual -ne $expectedSha256) {
        Remove-Item -LiteralPath $zipPath -Force -ErrorAction SilentlyContinue
        throw "Gradle ZIP checksum mismatch; deleted the ZIP and refused to run it."
    }
    Write-Host "Official Gradle SHA-256: VERIFIED"

    if (-not (Test-Path -LiteralPath $gradlePath)) {
        Write-Host "Extracting Gradle into your local app-data directory..."
        Expand-Archive -LiteralPath $zipPath -DestinationPath $cacheRoot -Force
    }

    if (-not (Test-Path -LiteralPath $gradlePath)) {
        throw "Gradle executable missing after extraction."
    }
}

Write-Host "SSU LMS PoC: source build and local-only verification"
Write-Host "Project: $projectRoot"
Write-Host "No administrator access or global Gradle installation is required."
Assert-SupportedJdk
Install-VerifiedGradle

Write-Host "Building the published LMS-API consumer from source..."
Push-Location $projectRoot
try {
    & $gradlePath test installDist --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed. See messages above (do not share secrets)." }
} finally {
    Pop-Location
}

Write-Host "Local PoC build: SUCCESS"
if ($BuildOnly) { return }

$launcher = Join-Path $projectRoot "build\install\ssu-lms-account-poc\bin\ssu-lms-account-poc.bat"
if (-not (Test-Path -LiteralPath $launcher)) {
    throw "The local runner was not found after a successful build."
}

Write-Host ""
Write-Host "The next step uses your own account, only on your own PC."
Write-Host "Never paste your credentials or the LOCAL REVIEW section into chat."
Write-Host ""
& $launcher
if ($LASTEXITCODE -ne 0) {
    throw "Local account verification exited with code $LASTEXITCODE."
}

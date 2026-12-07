# Builds the Waka app image with Maven, then the per-user installer with Inno Setup 7.
# Output: installer\Output\Waka-Setup-<version>.exe
#
#   .\installer\build-installer.ps1              # version 0.1.0
#   .\installer\build-installer.ps1 -Version 0.2.0

param(
    [string]$Version = '0.1.0'
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
Set-Location $repo

# The machine default JDK is 21; Waka builds with JDK 25.
$jdk25 = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
if (-not ($env:JAVA_HOME -and (Split-Path -Leaf $env:JAVA_HOME) -like 'jdk-25*') -and (Test-Path $jdk25)) {
    $env:JAVA_HOME = $jdk25
}

# jpackage marks Waka.exe read-only, which makes the next `clean` fail.
$oldExe = Join-Path $repo 'dist\target\app-image\Waka\Waka.exe'
if (Test-Path $oldExe) {
    (Get-Item $oldExe).IsReadOnly = $false
}

& .\mvnw.cmd -B -q -Ppackage clean package
if ($LASTEXITCODE -ne 0) { throw "Maven package failed (exit $LASTEXITCODE)" }

$iscc = (Get-Command iscc -ErrorAction SilentlyContinue).Source
if (-not $iscc) { throw 'iscc (Inno Setup 7) is not on PATH' }

& $iscc "/DAppVersion=$Version" (Join-Path $repo 'installer\waka.iss')
if ($LASTEXITCODE -ne 0) { throw "Inno Setup failed (exit $LASTEXITCODE)" }

$setup = Join-Path $repo "installer\Output\Waka-Setup-$Version.exe"
if (-not (Test-Path $setup) -or (Get-Item $setup).Length -eq 0) { throw "Missing $setup" }
Write-Host "Installer: $setup ($([math]::Round((Get-Item $setup).Length / 1MB, 1)) MB)"

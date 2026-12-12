# Compila Valefor y deja el APK firmado en dist\.
# Uso: powershell -ExecutionPolicy Bypass -File .\build-apk.ps1 [-Debug] [-SkipTests]
param([switch]$Debug, [switch]$SkipTests)
$ErrorActionPreference = 'Stop'

$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$gradle = "$env:LOCALAPPDATA\Gradle\gradle-8.11.1\bin\gradle.bat"
Set-Location $PSScriptRoot

$tasks = @()
if (-not $SkipTests) { $tasks += 'testDebugUnitTest' }
$tasks += $(if ($Debug) { 'assembleDebug' } else { 'assembleRelease' })

& $gradle --console=plain @tasks
if ($LASTEXITCODE -ne 0) { throw "Gradle falló ($LASTEXITCODE)" }

$variant = $(if ($Debug) { 'debug' } else { 'release' })
$apk = Get-ChildItem "app\build\outputs\apk\$variant\*.apk" | Select-Object -First 1
$version = (Select-String -Path app\build.gradle.kts -Pattern 'versionName = "(.+)"').Matches[0].Groups[1].Value
New-Item -ItemType Directory -Force dist | Out-Null
$out = "dist\Valefor-$version$(if ($Debug) { '-debug' }).apk"
Copy-Item $apk.FullName $out -Force
Write-Host "APK listo: $((Resolve-Path $out).Path) ($([math]::Round((Get-Item $out).Length / 1MB, 1)) MB)"

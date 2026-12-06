# 构建 H3 创作 Android
# 用法: pwsh -File .\build.ps1 [-Task assembleRelease | assembleDebug]
# 需要预先配置环境变量 JAVA_HOME (JDK 21) 和 ANDROID_HOME (Android SDK)

param(
    [ValidateSet('assembleRelease', 'assembleDebug')][string]$Task = 'assembleRelease'
)

$ErrorActionPreference = 'Continue'

$jdk     = $env:JAVA_HOME
$sdk     = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
$project = Join-Path $PSScriptRoot 'h3-studio-android'

if (-not $jdk -or -not (Test-Path $jdk)) {
    Write-Host "ERROR: 请先设置环境变量 JAVA_HOME 指向 JDK 21 目录" -ForegroundColor Red
    exit 1
}
if (-not $sdk -or -not (Test-Path $sdk)) {
    Write-Host "ERROR: 请先设置环境变量 ANDROID_HOME 指向 Android SDK 目录" -ForegroundColor Red
    exit 1
}

$env:JAVA_HOME        = $jdk
$env:ANDROID_HOME     = $sdk
$env:ANDROID_SDK_ROOT = $sdk
$env:Path             = "$jdk\bin;$sdk\platform-tools;$env:Path"

Write-Host "JAVA_HOME = $env:JAVA_HOME"
Write-Host "SDK       = $env:ANDROID_HOME"
Write-Host "Task      = $Task"
Write-Host ""

Push-Location $project
$sw = [System.Diagnostics.Stopwatch]::StartNew()
$variant = if ($Task -eq 'assembleRelease') { 'release' } else { 'debug' }
& ".\dev.ps1" build $variant
$code = $LASTEXITCODE
$sw.Stop()
Pop-Location

Write-Host ""
Write-Host ("exit={0}  elapsed={1}s" -f $code, [int]$sw.Elapsed.TotalSeconds)

$apkDir = Join-Path $project 'app\build\outputs\apk'
if (Test-Path $apkDir) {
    Get-ChildItem $apkDir -Recurse -Filter *.apk | ForEach-Object {
        Write-Host ("APK: {0}  {1} MB" -f $_.FullName, [math]::Round($_.Length / 1MB, 1))
    }
}
exit $code

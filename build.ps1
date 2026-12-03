# 构建 H3 创作 Android
# 用法: pwsh -File "E:\AI\ai projects\comfyui miuix\build.ps1"
# 可选参数: -Task assembleRelease | assembleDebug

param(
    [ValidateSet('assembleRelease', 'assembleDebug')][string]$Task = 'assembleRelease'
)

$ErrorActionPreference = 'Continue'

$jdk     = 'D:\ctrl\Android\jdk-21'
$sdk     = 'D:\ctrl\Android\Sdk'
$project = Join-Path $PSScriptRoot 'h3-studio-android'

if (-not (Test-Path $jdk)) { Write-Host "ERROR: JDK not found at $jdk" -ForegroundColor Red; exit 1 }
if (-not (Test-Path $sdk)) { Write-Host "ERROR: SDK not found at $sdk" -ForegroundColor Red; exit 1 }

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

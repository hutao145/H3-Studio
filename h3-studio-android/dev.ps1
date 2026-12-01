param([Parameter(Position = 0)][string]$Command = 'run', [Parameter(Position = 1)][string]$Arg = '')

$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = 'D:\ctrl\Android\jdk-17'
$env:ANDROID_HOME = 'D:\ctrl\Android\Sdk'
$adb = 'D:\ctrl\Android\Sdk\platform-tools\adb.exe'
$pkg = 'com.h3.studio'
$root = $PSScriptRoot
$out = Join-Path $root 'debug'
New-Item -ItemType Directory -Force $out | Out-Null

function Build {
    Push-Location $root
    & .\gradlew.bat assembleDebug --console=plain 2>&1 | Tee-Object -FilePath (Join-Path $out 'build.log') | Select-String '^e:|error:|FAILED|BUILD SUCCESSFUL|BUILD FAILED' | ForEach-Object { Write-Host $_.Line }
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { throw '编译失败' }
    $apk = Get-ChildItem "$root\app\build\outputs\apk\debug\*.apk" | Select-Object -First 1
    Copy-Item $apk.FullName 'D:\ctrl\下载\H3创作.apk' -Force
    $apk.FullName
}

function Device {
    $line = & $adb devices | Select-String '\tdevice$' | Select-Object -First 1
    if (-not $line) {
        $found = & $adb mdns services | Select-String '_adb-tls-connect' | ForEach-Object { ($_.Line -split '\s+')[-1] } | Select-Object -First 1
        if ($found) { & $adb connect $found | Out-Null; $line = & $adb devices | Select-String '\tdevice$' | Select-Object -First 1 }
    }
    if (-not $line) { throw '没有连上手机：先运行 .\dev.ps1 pair <IP:配对端口> <配对码>，再 .\dev.ps1 connect <IP:端口>' }
}

switch ($Command) {
    'pair'    { & $adb pair $Arg $args[0] }
    'connect' { & $adb connect $Arg; & $adb devices }
    'build'   { Build }
    'preview' {
        Push-Location (Join-Path $root 'app')
        $previewArgs = @('preview', 'render', '--output', (Join-Path $out 'preview'))
        foreach ($name in @('CreatePreview', 'ResultsPreview', 'SettingsPreview', 'MotionPreview', 'VideoPreview', 'DarkPreview', 'MaterialSourcePreview', 'LargeTextPreview', 'LandscapePreview')) {
            $previewArgs += @('--fqn', "com.h3.studio.PreviewsKt.$name")
        }
        try { & android @previewArgs } finally { Pop-Location }
        if ($LASTEXITCODE -ne 0) { throw '预览失败' }
    }
    'run' {
        $apk = Build
        Device
        & $adb install -r -d $apk | Select-Object -Last 1
        if ($LASTEXITCODE -ne 0) { throw '安装失败' }
        & $adb logcat -c
        & $adb shell am start -n "$pkg/.MainActivity" | Out-Null
        Write-Output '已安装并启动'
    }
    'crash' {
        Device
        & $adb logcat -d -b crash | Select-Object -Last 80
        & $adb logcat -d '*:E' | Select-String $pkg, 'AndroidRuntime', 'FATAL' | Select-Object -Last 40
    }
    'log' {
        Device
        $procId = (& $adb shell pidof $pkg).Trim()
        & $adb logcat -d --pid=$procId | Select-Object -Last ([int]($(if ($Arg) { $Arg } else { 120 })))
    }
    'shot' {
        Device
        $file = Join-Path $out ("shot-" + (Get-Date -Format 'HHmmss') + '.png')
        cmd /c "`"$adb`" exec-out screencap -p > `"$file`""
        $file
    }
    'tap'  { Device; & $adb shell input tap $Arg $args[0] }
    'swipe' { Device; & $adb shell input swipe $Arg $args[0] $args[1] $args[2] 300 }
    'back' { Device; & $adb shell input keyevent 4 }
    'mirror' { Device; Start-Process scrcpy -ArgumentList '--stay-awake', '--window-title', 'H3 手机'; }
    'net' {
        Device
        & $adb shell "ping -c 2 -W 2 $($Arg.Split(':')[0]); toybox nc -z -w 3 $($Arg.Split(':')[0]) $($Arg.Split(':')[1]) && echo PORT_OPEN || echo PORT_CLOSED"
    }
    default { throw "未知命令 $Command" }
}

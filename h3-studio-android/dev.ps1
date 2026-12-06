param(
    [Parameter(Position = 0)][string]$Command = 'build',
    [Parameter(Position = 1)][string]$Arg = '',
    [Parameter(Position = 2, ValueFromRemainingArguments = $true)][string[]]$ExtraArgs = @()
)

$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) { throw '请先设置环境变量 JAVA_HOME（需要 JDK 21）' }
$env:GRADLE_OPTS = "$env:GRADLE_OPTS `"-Dorg.gradle.java.home=$env:JAVA_HOME`""
if (-not $env:ANDROID_HOME -and $env:ANDROID_SDK_ROOT) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
if (-not $env:ANDROID_HOME) { throw '请先设置环境变量 ANDROID_HOME（指向 Android SDK）' }
$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
$pkg = 'com.h3.studio'
$root = $PSScriptRoot
$out = Join-Path $root 'debug'
New-Item -ItemType Directory -Force $out | Out-Null

function Build {
    param([ValidateSet('release', 'debug')][string]$Variant = 'release')
    $task = if ($Variant -eq 'release') { 'assembleRelease' } else { 'assembleDebug' }
    Push-Location $root
    & .\gradlew.bat $task --console=plain 2>&1 | Tee-Object -FilePath (Join-Path $out 'build.log') | Select-String '^e:|error:|FAILED|BUILD SUCCESSFUL|BUILD FAILED' | ForEach-Object { Write-Host $_.Line }
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { throw '编译失败' }
    $apk = Get-ChildItem "$root\app\build\outputs\apk\$Variant\*.apk" | Select-Object -First 1
    $aapt2 = Get-ChildItem (Join-Path $env:ANDROID_HOME 'build-tools') -Recurse -Filter 'aapt2.exe' -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($aapt2) {
        $badging = & $aapt2.FullName dump badging $apk.FullName
        if ($LASTEXITCODE -ne 0) { throw '无法读取 APK 构建信息' }
        if ($Variant -eq 'release' -and ($badging -match '^application-debuggable')) { throw 'Release APK 意外启用了调试' }
    }
    Write-Host ("构建类型：{0}，APK 大小：{1:N1} MB" -f $Variant, ($apk.Length / 1MB))
    if ($env:H3_APK_EXPORT_DIR -and (Test-Path $env:H3_APK_EXPORT_DIR)) {
        Copy-Item $apk.FullName (Join-Path $env:H3_APK_EXPORT_DIR 'H3创作.apk') -Force
        Copy-Item $apk.FullName (Join-Path $env:H3_APK_EXPORT_DIR "H3创作-$Variant.apk") -Force
    }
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
    'pair'    { & $adb pair $Arg $ExtraArgs[0] }
    'connect' { & $adb connect $Arg; & $adb devices }
    'build' {
        $variant = if ($Arg) { $Arg } else { 'release' }
        $apk = Build -Variant $variant
        Write-Output $apk
        $serial = & $adb -d get-serialno 2>&1
        if ($LASTEXITCODE -ne 0) {
            Write-Host "APK 已保存，跳过 USB 安装（$serial）"
            exit 0
        }
        & $adb -s $serial install -r $apk
        if ($LASTEXITCODE -ne 0) { throw 'APK 已保存，但 USB 覆盖安装失败' }
        Write-Host "已通过 USB 覆盖安装到 $serial"
    }
    'start'   { Device; & $adb shell am start -n "$pkg/.MainActivity" | Out-Null }
    'preview' {
        Push-Location (Join-Path $root 'app')
        $previewArgs = @('preview', 'render', '--output', (Join-Path $out 'preview'))
        $names = if ($Arg) { @($Arg) + $ExtraArgs } else {
            @('CreatePreview', 'ResultsPreview', 'SettingsPreview', 'MotionPreview', 'VideoPreview', 'DarkPreview', 'MaterialSourcePreview', 'LargeTextPreview', 'LandscapePreview', 'ConnectionPreview', 'PreferencesPreview', 'AppearancePreview', 'AdvancedPreview', 'DarkSettingsPreview', 'LicensesPreview', 'DarkLicensesPreview')
        }
        foreach ($name in $names) {
            $previewArgs += @('--fqn', "com.h3.studio.PreviewsKt.$name")
        }
        try { & android @previewArgs } finally { Pop-Location }
        if ($LASTEXITCODE -ne 0) { throw '预览失败' }
    }
    'run' {
        $variant = if ($Arg) { $Arg } else { 'release' }
        $apk = Build -Variant $variant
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
    'tap'  { Device; & $adb shell input tap $Arg $ExtraArgs[0] }
    'swipe' { Device; & $adb shell input swipe $Arg $ExtraArgs[0] $ExtraArgs[1] $ExtraArgs[2] 300 }
    'back' { Device; & $adb shell input keyevent 4 }
    'mirror' {
        Device
        $env:ADB = $adb
        $mirrorArgs = @('--stay-awake', '--window-title="H3 手机"')
        if ($Arg -eq 'usb') { $mirrorArgs += '--select-usb' }
        $process = Start-Process scrcpy -ArgumentList $mirrorArgs -WindowStyle Normal -PassThru `
            -RedirectStandardOutput (Join-Path $out 'mirror.log') `
            -RedirectStandardError (Join-Path $out 'mirror-error.log')
        Start-Sleep -Seconds 3
        if ($process.HasExited) {
            Get-Content (Join-Path $out 'mirror-error.log')
            throw '投屏启动失败，详情见 debug\mirror-error.log'
        }
        Write-Output "投屏进程：$($process.Id)"
    }
    'net' {
        Device
        & $adb shell "ping -c 2 -W 2 $($Arg.Split(':')[0]); toybox nc -z -w 3 $($Arg.Split(':')[0]) $($Arg.Split(':')[1]) && echo PORT_OPEN || echo PORT_CLOSED"
    }
    default { throw "未知命令 $Command" }
}

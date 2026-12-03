param(
    [Parameter(Mandatory = $true)][string]$SourcePath,
    [Parameter(Mandatory = $true)][string]$ComfyPath,
    [string]$Python = 'python',
    [string]$ServerUrl = 'http://127.0.0.1:8188',
    [string]$OutputPath = '',
    [switch]$CheckOnly
)
$ErrorActionPreference = 'Stop'
$source = (Resolve-Path -LiteralPath $SourcePath).Path
$comfy = (Resolve-Path -LiteralPath $ComfyPath).Path
$customNodes = Join-Path $comfy 'custom_nodes'
$toolbox = Join-Path $customNodes 'ComfyUI-ximiao-H3-Toolbox'
$phone = Join-Path $customNodes 'ComfyUI-H3-Phone-Files'
$bridgeSource = Join-Path $PSScriptRoot 'ComfyUI-H3-Phone-Files'
if (-not (Test-Path -LiteralPath (Join-Path $comfy 'main.py'))) { throw 'ComfyPath 必须是包含 main.py 的 ComfyUI 目录' }
if (-not (Test-Path -LiteralPath (Join-Path $source 'storage_migration.py'))) { throw 'SourcePath 必须是解压后的 Toolbox 根目录' }
if ($source -eq $toolbox) { throw '请提供下载的新包目录，不要把安装目录作为更新源' }
if (-not $OutputPath) { $OutputPath = Join-Path $comfy 'output' }
$output = [IO.Path]::GetFullPath($OutputPath)

function Assert-Within([string]$Path, [string]$Parent) {
    $resolved = [IO.Path]::GetFullPath($Path)
    $prefix = [IO.Path]::GetFullPath($Parent).TrimEnd('\', '/') + [IO.Path]::DirectorySeparatorChar
    if (-not $resolved.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) {
        throw "路径超出预定目录：$resolved"
    }
    return $resolved
}

function Assert-Idle {
    try { $queue = Invoke-RestMethod -Uri ($ServerUrl.TrimEnd('/') + '/queue') -TimeoutSec 5 }
    catch {
        if ($_.Exception.Response) { throw '无法读取 ComfyUI 队列，请确认 ServerUrl 或关闭 ComfyUI 后更新' }
        Write-Host 'ComfyUI 地址未响应；按离线更新处理。'
        return
    }
    if ($null -eq $queue.queue_running -or $null -eq $queue.queue_pending) { throw '此地址没有返回 ComfyUI 队列' }
    if (@($queue.queue_running).Count -gt 0 -or @($queue.queue_pending).Count -gt 0) {
        throw 'ComfyUI 还有运行或等待任务，请完成任务后再更新'
    }
}

function Copy-Package([string]$From, [string]$To) {
    New-Item -ItemType Directory -Path $To -Force | Out-Null
    Get-ChildItem -LiteralPath $From -Recurse -File -Force | ForEach-Object {
        $relative = [IO.Path]::GetRelativePath($From, $_.FullName)
        if (($relative -split '[\\/]') | Where-Object { $_ -in '.git', '__pycache__', '.pytest_cache' }) { return }
        $destination = Assert-Within (Join-Path $To $relative) $To
        New-Item -ItemType Directory -Path (Split-Path $destination -Parent) -Force | Out-Null
        Copy-Item -LiteralPath $_.FullName -Destination $destination -Force
    }
}

& $Python (Join-Path $PSScriptRoot 'check_toolbox.py') $source
if ($LASTEXITCODE -ne 0) { throw '新版接口预检未通过，安装目录未改动。请先适配报出的变化。' }
if ($CheckOnly) { return }
Assert-Idle
$backupRoot = Join-Path $comfy 'h3-phone-backups'
$backup = Assert-Within (Join-Path $backupRoot (Get-Date -Format 'yyyyMMdd-HHmmss-fff')) $backupRoot
New-Item -ItemType Directory -Path $backup | Out-Null
$stagedToolbox = Join-Path $backup 'staging-toolbox'
$stagedPhone = Join-Path $backup 'staging-phone'
Copy-Package $source $stagedToolbox
if (Test-Path -LiteralPath $phone) { Copy-Package $phone $stagedPhone }
Copy-Package $bridgeSource $stagedPhone
& $Python (Join-Path $PSScriptRoot 'check_toolbox.py') $stagedToolbox --report (Join-Path $backup 'source-report.json')
if ($LASTEXITCODE -ne 0) { throw '暂存的新包预检未通过，安装目录未改动。' }

# Preserve small indexes before the author's next-start migration rewrites reference paths.
if (Test-Path -LiteralPath $output) {
    Get-ChildItem -LiteralPath $output -Force | Where-Object { $_.Name -match '^(\.?amiaomiao|h3|minimax|MiniMaxH3)' } | ForEach-Object {
        $item = $_
        $files = if ($item.PSIsContainer) { Get-ChildItem -LiteralPath $item.FullName -Recurse -File -Force -Filter '*.json' }
                 elseif ($item.Extension -eq '.json') { @($item) } else { @() }
        foreach ($file in $files) {
            $relative = [IO.Path]::GetRelativePath($output, $file.FullName)
            $destination = Assert-Within (Join-Path (Join-Path $backup 'output-indexes') $relative) $backup
            New-Item -ItemType Directory -Path (Split-Path $destination -Parent) -Force | Out-Null
            Copy-Item -LiteralPath $file.FullName -Destination $destination
        }
    }
}
Assert-Idle
$targets = @(
    @{ Target = $toolbox; Staged = $stagedToolbox; Old = (Join-Path $backup 'ComfyUI-ximiao-H3-Toolbox') },
    @{ Target = $phone; Staged = $stagedPhone; Old = (Join-Path $backup 'ComfyUI-H3-Phone-Files') }
)
$completed = [Collections.Generic.List[object]]::new()
try {
    foreach ($entry in $targets) {
        $entry.Target = Assert-Within $entry.Target $customNodes
        $entry.Staged = Assert-Within $entry.Staged $backup
        $entry.Old = Assert-Within $entry.Old $backup
        $entry.HadOld = Test-Path -LiteralPath $entry.Target
        if ($entry.HadOld) { Move-Item -LiteralPath $entry.Target -Destination $entry.Old }
        $completed.Add($entry)
        Move-Item -LiteralPath $entry.Staged -Destination $entry.Target
    }
} catch {
    $failure = $_
    for ($i = $completed.Count - 1; $i -ge 0; $i--) {
        $entry = $completed[$i]
        if (Test-Path -LiteralPath $entry.Target) {
            $failed = Assert-Within ($entry.Old + '-failed') $backup
            Move-Item -LiteralPath $entry.Target -Destination $failed
        }
        if ($entry.HadOld) { Move-Item -LiteralPath $entry.Old -Destination $entry.Target }
    }
    throw $failure
}
@{ installed_at = (Get-Date -Format o); source = $source; comfy = $comfy; output = $output;
   bridge_protocol = 1; restart_required = $true; backup = $backup } |
    ConvertTo-Json | Set-Content -LiteralPath (Join-Path $backup 'install.json') -Encoding utf8
Write-Host "更新文件已部署。备份：$backup"
Write-Host '请重启 ComfyUI，随后在手机 设置 → 连接电脑 → 重新检测接口。'
Write-Host '备份包含旧插件代码和库索引；媒体原文件未搬动，备份不包含媒体副本。'

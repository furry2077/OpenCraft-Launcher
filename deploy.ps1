# 把刚编好的 OpenCraft.exe / jar 装到本机
# 只替换程序文件；桌面（含公共桌面）先删掉所有 OpenCraft 快捷方式，再建唯一一个
# 绝对不碰 <Dest>\Minecraft 里的游戏、模组、存档
#
# 用法：.\deploy.ps1            装到 D:\CCTV2007（默认）
#       .\deploy.ps1 -Dest 'E:\Games\OpenCraft'
param(
    [string]$Dest = 'D:\CCTV2007'
)
$ErrorActionPreference = 'SilentlyContinue'
$root = $PSScriptRoot
Set-Location $root

function Say($t) { Write-Host $t -ForegroundColor Cyan }
function Die($t) { Write-Host $t -ForegroundColor Red; exit 1 }

if (-not (Test-Path 'OpenCraft.exe')) { Die '[x] 没有 OpenCraft.exe，先跑 build.ps1（或 编译.bat）' }
if (-not (Test-Path $Dest)) { New-Item -ItemType Directory -Path $Dest -Force | Out-Null }

Say '[1/4] 结束正在跑的本体...'
Get-Process javaw -ErrorAction SilentlyContinue | Stop-Process -Force
Start-Sleep -Milliseconds 800

Say '[2/4] 复制程序文件...'
Copy-Item 'OpenCraft.exe' (Join-Path $Dest 'OpenCraft.exe') -Force
Copy-Item 'OpenCraftLauncher.jar' (Join-Path $Dest 'OpenCraftLauncher.jar') -Force
Copy-Item 'app.ico' (Join-Path $Dest 'app.ico') -Force
if (Test-Path 'icons') { Copy-Item 'icons' (Join-Path $Dest 'icons') -Recurse -Force }
if (Test-Path 'launcher-exe') { Copy-Item 'launcher-exe' (Join-Path $Dest 'launcher-exe') -Recurse -Force }

# 运行副本（exe 首次启动也会自己释放，这里先放好免得版本打架）
$runDir = Join-Path $env:LOCALAPPDATA 'CCTV2007'
New-Item -ItemType Directory -Path $runDir -Force | Out-Null
Copy-Item 'OpenCraftLauncher.jar' (Join-Path $runDir 'OpenCraftLauncher.jar') -Force

# 清掉上次更新残留，免得拿旧包重启
foreach ($d in @('update-pending', 'update-cache')) {
    $p = Join-Path $Dest $d
    if (Test-Path $p) { Remove-Item $p -Recurse -Force }
}

Say '[3/4] 清理旧快捷方式（桌面 + 公共桌面）...'
foreach ($d in @([Environment]::GetFolderPath('Desktop'), (Join-Path $env:PUBLIC 'Desktop'))) {
    if (Test-Path $d) {
        Get-ChildItem $d -Filter '*.lnk' -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -like 'OpenCraft*' } |
            ForEach-Object { Write-Host ('      删除 ' + $_.FullName); Remove-Item $_.FullName -Force }
    }
}

Say '[4/4] 建唯一快捷方式...'
$ws = New-Object -ComObject WScript.Shell
$lnk = $ws.CreateShortcut((Join-Path ([Environment]::GetFolderPath('Desktop')) 'OpenCraft 启动器.lnk'))
$lnk.TargetPath = (Join-Path $Dest 'OpenCraft.exe')
$lnk.WorkingDirectory = $Dest
$lnk.IconLocation = (Join-Path $Dest 'app.ico')
$lnk.Description = 'OpenCraft 启动器'
$lnk.Save()

Write-Host ''
Write-Host ('[ok] 装好了：' + (Join-Path $Dest 'OpenCraft.exe')) -ForegroundColor Green
Write-Host '      桌面只有一个「OpenCraft 启动器」快捷方式'

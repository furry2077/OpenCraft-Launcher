# OpenCraft Launcher 构建脚本（Windows）
# 只依赖源码：src + libs + app.ico + icons + launcher-exe/OpenCraftExe.cs
# 产物：OpenCraftLauncher.jar（自包含 jcodec + 图标）、OpenCraft.exe（内嵌 jar）
# 用法：.\build.ps1        或双击 build.bat
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
Set-Location $root

function Say($t) { Write-Host $t -ForegroundColor Cyan }
function Warn($t) { Write-Host $t -ForegroundColor Yellow }
function Die($t) { Write-Host $t -ForegroundColor Red; exit 1 }

# ---------- 1. 找 JDK ----------
$javacPath = $null
$cmd = Get-Command javac -ErrorAction SilentlyContinue
if ($cmd) {
    # Get-Command 可能返回 FileInfo（外部 exe）或 CommandInfo，取路径的方式不一样
    $javacPath = if ($cmd -is [System.IO.FileInfo]) { $cmd.FullName } else { $cmd.Source }
}
if (-not $javacPath) {
    $cands = @()
    if ($env:JAVA_HOME) { $cands += Get-ChildItem (Join-Path $env:JAVA_HOME 'bin\javac.exe') -ErrorAction SilentlyContinue }
    $cands += Get-ChildItem 'C:\Program Files\Java\jdk*\bin\javac.exe' -ErrorAction SilentlyContinue
    $cands += Get-ChildItem 'C:\Program Files\Eclipse Adoptium\jdk*\bin\javac.exe' -ErrorAction SilentlyContinue
    $cands += Get-ChildItem "$env:LOCALAPPDATA\Programs\Eclipse Adoptium\jdk*\bin\javac.exe" -ErrorAction SilentlyContinue
    $cands += Get-ChildItem "$env:LOCALAPPDATA\Programs\Java\jdk*\bin\javac.exe" -ErrorAction SilentlyContinue
    if (-not $cands) { Die '[x] 找不到 javac。装一个 JDK 11+（推荐 17/21），或设置 JAVA_HOME。' }
    $javacPath = ($cands | Select-Object -First 1).FullName
}
$jdkBin = Split-Path -Parent $javacPath
$env:Path = "$jdkBin;$env:Path"
Say ("[JDK] " + $jdkBin)

# ---------- 2. 编译 Java ----------
Say '[1/4] 编译 Java 源码 ...'
if (Test-Path build) { Remove-Item build -Recurse -Force }
New-Item -ItemType Directory -Path 'build\classes' -Force | Out-Null

$srcs = Get-ChildItem -Path 'src' -Recurse -Filter *.java | ForEach-Object { $_.FullName }
if (-not $srcs) { Die '[x] src 下没有 .java 文件，确认在工程根目录运行。' }
[IO.File]::WriteAllLines("$root\build\sources.txt", $srcs, (New-Object Text.UTF8Encoding $false))
& javac --release 11 -encoding UTF-8 -cp "libs\*" -d build\classes "@build\sources.txt"
if ($LASTEXITCODE -ne 0) { Die '[x] Java 编译失败，看上面的报错。' }
Say ("      源文件 " + $srcs.Count + " 个")

# ---------- 3. shade jcodec ----------
Say '[2/4] 把 jcodec 展开进同一份 class（jar 自包含，动态壁纸才不报 NoClassDefFoundError）...'
$jc = "$root\build\jc"
New-Item -ItemType Directory -Path $jc -Force | Out-Null
Copy-Item 'libs\jcodec-0.2.5.jar' "$jc\a.zip" -Force
Copy-Item 'libs\jcodec-javase-0.2.5.jar' "$jc\b.zip" -Force
Expand-Archive -LiteralPath "$jc\a.zip" -DestinationPath "$jc\x" -Force
Expand-Archive -LiteralPath "$jc\b.zip" -DestinationPath "$jc\x" -Force
Get-ChildItem "$jc\x" -Force | Where-Object { $_.Name -ne 'META-INF' } | Copy-Item -Destination 'build\classes' -Recurse -Force
# 把 icons 一并塞进 jar，否则 Icons.appIcon() 找不到 /icons/app256.png（不崩，但没图标）
if (Test-Path 'icons') {
    New-Item -ItemType Directory -Path 'build\classes\icons' -Force | Out-Null
    Copy-Item 'icons\*' 'build\classes\icons' -Recurse -Force
}

# ---------- 4. 打 jar ----------
Say '[3/4] 打包 OpenCraftLauncher.jar ...'
$mf = "Manifest-Version: 1.0`r`nMain-Class: org.opencraft.Main`r`n`r`n"
[IO.File]::WriteAllText("$root\build\manifest.txt", $mf, [Text.Encoding]::ASCII)
Remove-Item 'OpenCraftLauncher.jar' -Force -ErrorAction SilentlyContinue
& jar cfm OpenCraftLauncher.jar build\manifest.txt -C build\classes .
if ($LASTEXITCODE -ne 0) { Die '[x] 打包 jar 失败。' }

# ---------- 5. 编 exe ----------
Say '[4/4] 编译引导 exe（内嵌 jar）...'
$csc = 'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path $csc)) { $csc = 'C:\Windows\Microsoft.NET\Framework\v4.0.30319\csc.exe' }
if (-not (Test-Path $csc)) {
    Warn '[!] 找不到 csc.exe（系统缺 .NET Framework 4），跳过 exe，只出 jar。'
} else {
    Remove-Item 'OpenCraft.exe' -Force -ErrorAction SilentlyContinue
    # 注意：csc 必须在工程目录下用相对文件名，传绝对路径会 CS2001 / CS1508
    & $csc /nologo /target:winexe /platform:anycpu /win32icon:app.ico `
        /resource:OpenCraftLauncher.jar,OpenCraftLauncher.jar `
        /out:OpenCraft.exe launcher-exe\OpenCraftExe.cs
    if ($LASTEXITCODE -ne 0) { Die '[x] exe 编译失败。' }
}

Get-ChildItem 'OpenCraftLauncher.jar', 'OpenCraft.exe' -ErrorAction SilentlyContinue | ForEach-Object {
    Write-Host ("      " + $_.Name + "  " + $_.Length + " 字节")
}
Say '[ok] 完成。java -jar OpenCraftLauncher.jar 试跑，或 .\deploy.ps1 装到本机。'

#!/usr/bin/env bash
# OpenCraft Launcher 构建脚本（Linux / macOS / Git-Bash）
# 产物：OpenCraftLauncher.jar（自包含 jcodec + 图标）
# 引导 exe 只能在 Windows 上用 csc 编，见 build.ps1
set -e
cd "$(dirname "$0")"

command -v javac >/dev/null 2>&1 || { echo "[x] 需要 JDK 11+（推荐 17/21），把 javac 放进 PATH。"; exit 1; }

rm -rf build && mkdir -p build/classes

echo "[1/3] 编译 Java 源码 ..."
find src -name '*.java' > build/sources.txt
javac --release 11 -encoding UTF-8 -cp "libs/*" -d build/classes @build/sources.txt

echo "[2/3] 合并 jcodec ..."
mkdir -p build/jc
cp libs/jcodec-0.2.5.jar build/jc/a.zip
cp libs/jcodec-javase-0.2.5.jar build/jc/b.zip
(cd build/jc && unzip -q -o a.zip -x "META-INF/*" && unzip -q -o b.zip -x "META-INF/*")
cp -r build/jc/org build/classes/ 2>/dev/null || true
# 图标一并塞进 jar，否则界面没图标（不会崩）
if [ -d icons ]; then mkdir -p build/classes/icons && cp -r icons/. build/classes/icons/; fi

echo "[3/3] 打包 jar ..."
printf 'Manifest-Version: 1.0\nMain-Class: org.opencraft.Main\n\n' > build/manifest.txt
rm -f OpenCraftLauncher.jar
jar cfm OpenCraftLauncher.jar build/manifest.txt -C build/classes .

echo "[ok] $(ls -l OpenCraftLauncher.jar | awk '{print $5}') 字节 -> OpenCraftLauncher.jar"
echo "     exe 请到 Windows 上跑 build.ps1"

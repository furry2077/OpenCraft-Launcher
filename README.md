# OpenCraft Launcher

一个从零写起的 **Java 版 Minecraft 启动器**：PCL 风格的三栏界面、液态玻璃质感、动态壁纸、模组/光影/整合包下载、Loader 自动装配、多线程断点续传、托盘常驻与静默更新。

> 界面与交互参考了 PCL 的使用习惯，但**不含 PCL 的任何代码与美术素材**，全部 UI 都是手写 Swing 绘制。
> 本项目与 Mojang / Microsoft 无隶属关系，Minecraft 相关商标归其各自所有者。

![Java](https://img.shields.io/badge/Java-11%2B-blue)
![Platform](https://img.shields.io/badge/Platform-Windows%20%7C%20Linux%20%7C%20macOS-lightgrey)
![Version](https://img.shields.io/badge/version-1.18.2-5ad1c8)

---

## 特性

### 界面

- **三栏布局 + 大号启动按钮**，深色自绘标题栏，所有弹窗统一深色（没有系统白条）
- **液态玻璃**：整窗背景降采样模糊、圆角折射、斜向流光、悬停放大，统一 60fps 弹簧插值，动画连贯不顿帧；9 项参数可调，也能一键关掉
- 设置分「常规 / 显示」两页，分辨率、全屏、语言都在显示页
- **动态壁纸**：MP4 / MOV / M4V、PNG / JPG / GIF / WEBP，以及壁纸引擎的 `.pkg` / `.zip`（自动抽包内视频），可调压暗、模糊、帧率、速度、铺满方式

### 窗口与托盘

- 点右上角叉不再直接退出，而是问「彻底关闭 / 隐藏到托盘 / 取消」，可勾「始终这样，以后不再问」
- 设置页「窗口与后台」三档：每次问我 / 直接关闭 / 隐藏到托盘
- 托盘菜单：打开 OpenCraft / 检查更新 / 彻底退出
- **静默下载**：关掉游戏后自动比对云端版本，有新版就悄悄下完、校验、暂存，下次开启动器自动换新，只在托盘冒气泡

### 下载

- **断点续传**：下载块记录在 `update-cache\update.zip.state`，站点文件 ETag 与长度都没变就接着下，变了才整包重来
- **分块 / 多线程**二选一：分块模式块大小 1–64 MB（默认 20），多线程模式 1MB 一块、1–16 条线并行（默认 4）
- **自动体检**：启动时挑出真正在用的网卡（跳过 VMware / VirtualBox / Radmin / Teredo），量到推送站点的往返延迟，按核数与内存推荐参数并写回配置，面板上写明理由
- 底栏实时刷新：`下载中　12.3 MB/s · 45% · 3.2 GB / 7.1 GB · 剩 6:12`

### 游戏

- 版本清单（900+ 版本）、类型分类（正式版 / 预览版 / 远古版 / 愚人节版）、已装标记
- **Loader 自动装配**：Fabric / Quilt / NeoForge / Forge / 原版，Sinytra Connector + Forgified Fabric API 一键勾选
- 完整启动参数拼装（含 Forge 的 `library_directory`、模块路径、带 `rules` 的参数取舍）
- 原生库只解压与当前架构匹配的包，残缺 dll 自动重解
- 每个版本独立设置（内存、JVM 参数、Java、分辨率、全屏、语言、游戏目录、版本隔离）
- 性能档位：极速 / 兼容 / 核选项

### 模组与整合包

- **模组**：Modrinth + CurseForge 双源搜索，卡片式列表，图标异步加载 + webp 解码 + 磁盘缓存
- **光影 / 资源包 / 整合包**：同一套下载界面，自动落到对应目录；`.mrpack` 下载后直接走导入流程
- **整合包**：支持拖入窗口安装；CurseForge `.zip` 无 API key 时会装好 Loader 并解压 overrides，缺失清单写入 `missing-mods.txt`
- **前置依赖检测**：缺前置时询问「一起下载 / 只下当前」

### 服务端

- 原版 / Purpur / Fabric 服务端一键生成，附 `start.bat` / `start.sh` / `server.properties`
- `start.bat` 里写的是 **Java 绝对路径**，PATH 里没有 java 也能双击开
- EULA 改为勾选确认，不勾就写 `eula=false` 并在说明里提示，不代人同意
- 服务端独立内存、正版验证开关（`online-mode`）、流式下载（边下边写盘，每秒一行进度）

### Java

- 启动即扫描 `JAVA_HOME`、注册表 JavaSoft、`Program Files` 下各家 JDK、`.minecraft\runtime`
- 按游戏版本算最低版本要求，版本“高太多”时也会去下精确版本
- 找不到就从 Adoptium 拉 Temurin JRE 到 `~/.opencraft/java/<版本>`，无需管理员权限

### 账号

- 微软正版登录走 **设备码流程**（浏览器输 8 位码，密码只输在微软页面）
- 令牌链：微软 → Xbox Live → XSTS → Minecraft → 档案，全自动
- 只保存 client id 与 Minecraft 令牌，**不存微软密码、不存 secret**
- 离线账户同样可用

### 云端更新

- 站点只放三个文件：`version.txt`（版本号）、`update.zip`、`verify.txt`（大小 + SHA-256）
- 客户端本地也存一份版本号，**逐段比较**，云端不比本地新就什么都不做
- **每小时最多查 10 次**，超额等下个小时额度刷新
- 下载完先比**文件大小**、再比 **SHA-256**，两项都对才解压；任何一步不对就删半成品、清状态、中止
- 只替换清单里点名的程序文件，`versions / mods / saves / resourcepacks / libraries / assets` 等玩家数据一律不碰
- 运行中的 jar 先进 `update-pending`，由引导 exe 下次启动替换

---

## 快速开始

### 直接跑（需要 Java 11+）

```bash
java -jar OpenCraftLauncher.jar
```

Windows 上更推荐 `OpenCraft.exe`：jar 内嵌在 exe 里，首次启动释放到 `%LOCALAPPDATA%\CCTV2007\`，再用 `javaw` 无窗口拉起，不用自己配 Java。

### 从源码构建

```powershell
# Windows
.\build.ps1          # 或双击 build.bat
```

```bash
# Linux / macOS（只出 jar；exe 只能在 Windows 上编）
./build.sh
```

产物：

| 文件 | 说明 |
|---|---|
| `OpenCraftLauncher.jar` | 自包含 jar（jcodec 已展开进 class，图标已内置），`java -jar` 直接能跑 |
| `OpenCraft.exe` | 引导器（内嵌 jar + 图标），只在 Windows 上生成 |

构建只需要 **JDK 11+**（推荐 17/21）。`build.ps1` 会依次在 `PATH`、`JAVA_HOME`、`Program Files\Java`、`Program Files\Eclipse Adoptium`、`%LOCALAPPDATA%\Programs\...` 下找 `javac`。exe 用系统自带 `csc.exe`（.NET Framework 4）编译，找不到就跳过，不影响 jar。

> 踩坑提示：`csc` 必须在工程根目录用相对文件名调用（`/win32icon:app.ico`、`launcher-exe\OpenCraftExe.cs`），传绝对路径会报 CS2001 / CS1508。

### 装到本机

```powershell
.\deploy.ps1 -Dest 'D:\CCTV2007'   # 默认就是 D:\CCTV2007；双击 deploy.bat 也行
```

会结束正在跑的 `javaw`、替换程序文件、清掉 `update-pending` / `update-cache`、删掉桌面（含公共桌面）所有 `OpenCraft*.lnk` 再建唯一一个快捷方式。游戏数据目录不碰。

---

## 目录结构

```
src/org/opencraft/
├─ Main.java              入口 / 命令行子命令（launch、list、update）
├─ Config.java            配置读写（~/.opencraft/launcher.properties）
├─ Json.java              极简 JSON 解析与序列化
├─ Http.java              带重试、UA、超时的 HTTP 工具
├─ Downloader.java        分块 / 多线程下载器（断点续传、速度统计）
├─ NetProbe.java          网卡与延迟体检、下载参数推荐
├─ Tray.java              托盘图标与菜单
├─ VersionManager.java    版本清单、下载、安装
├─ LaunchBuilder.java     启动参数拼装
├─ JavaLocator.java       Java 探测 + Temurin 自动下载
├─ MsAuth.java            微软设备码登录
├─ FabricSupport.java     Fabric / Quilt 装配
├─ LoaderInstaller.java   Forge / NeoForge installer
├─ LoaderVersions.java    各家 Loader 版本清单
├─ Modrinth.java / CurseForge.java / ModSearch.java   模组源
├─ ModManager.java / ModpackImporter.java            模组列表、整合包导入
├─ ServerManager.java     服务端生成
├─ VersionSettings.java   单版本设置
├─ SpeedProfile.java      性能档位
├─ Wallpaper.java         动态壁纸（图片 / MP4 / 壁纸引擎包）
├─ Icons.java             模组图标异步加载 + webp 解码 + 磁盘缓存
├─ Updater.java           云端更新（版本号比较 / 限流 / 大小与 SHA-256 校验 / 暂存）
└─ ui/                    自绘界面
   ├─ MainWindow.java     主窗口（三栏）
   ├─ Chrome.java         自绘标题栏、窗口装饰
   ├─ Glass.java          液态玻璃绘制与参数
   ├─ Anim.java           60fps 弹簧动画
   ├─ ContentDialog.java  通用内容弹窗
   └─ VersionSettingsDialog.java

libs/                     TwelveMonkeys（webp/图片解码）+ jcodec（MP4 解码）
launcher-exe/             C# 引导器：内嵌 jar、找 Java、替换 update-pending
app.ico / icons/          exe 图标与运行时图标
docs/update-protocol.md   云端更新协议（站点该放什么文件）
```

## 数据目录

| 内容 | 位置 |
|---|---|
| 默认游戏根 | `D:\CCTV2007\Minecraft`（可在设置里改，程序目录 = 其上一级） |
| 配置 | `%USERPROFILE%\.opencraft\launcher.properties` |
| 自动下载的 JRE | `%USERPROFILE%\.opencraft\java\<版本>` |
| 图标缓存 | `%USERPROFILE%\.opencraft\cache\icons` |
| 运行副本 | `%LOCALAPPDATA%\CCTV2007\OpenCraftLauncher.jar` |
| 上次启动命令行 / 游戏日志 | `<游戏根>\cache\last-launch.txt`、`cache\last-game.log` |

常用配置键：`root`、`javaPath`、`memoryMb`、`extraJvm`、`msClientId`、`cfApiKey`、`updateUrl`、`autoUpdate`、`closeAction`、`silentDownload`、`downloadMode`、`chunkMb`、`parallelLines`、`autoTune`、`glass*`、`wallpaper*`。

## 云端更新协议

详见 [docs/update-protocol.md](docs/update-protocol.md)。最小实现：一个能放静态文件的 HTTP(S) 目录，里面三个文件。

```
/version.txt      版本号，如 1.18.2
/update.zip       更新包
/verify.txt       包大小 + SHA-256（新格式；老站点也可以用 /checksum.txt）
```

`update.zip` 内的 `更新说明.txt` 用逗号分隔列出要替换的相对路径。站点地址留空 = 关闭云端更新。

## 微软登录

需要自备 Azure 应用（免费）：

1. Entra 管理中心 → 应用注册 → 新注册 → 账户类型选「任何组织目录中的账户和个人 Microsoft 账户」
2. 复制「应用程序(客户端) ID」
3. 身份验证 → 高级设置 → **允许公共客户端流 = 是**（设备代码流必须）
4. 不需要客户端密码；**不要把密码或 refresh token 发给任何人**

填进设置页「微软 Client ID」或 `launcher.properties` 的 `msClientId`。

## 常见问题

| 现象 | 处理 |
|---|---|
| 点启动退出码 1 | 看 `cache\last-launch.txt` 的完整命令行与 `cache\last-game.log` |
| 自动下载报 SSL 证书错误 | 加速器/代理的中间人证书没进 Java 信任库：关代理重试，或手动指定本机 Java |
| CurseForge 搜不到东西 | 官方 API 需要 key，在 `console.curseforge.com` 免费申请后填设置页 |
| 部分 CurseForge 模组下不动 | 作者禁止第三方下载（`downloadUrl` 为空），只能去网页下 |
| 日志里中文变方框 | 用带中文字形的字体（默认 Microsoft YaHei UI，Linux 上装中文字体） |
| 更新后界面没变 | jar 被占用时会进 `update-pending`，重启 exe 才会替换 |
| 点叉后窗口消失但进程还在 | 那是「隐藏到托盘」，右键托盘图标可退出，或在设置里改成「直接彻底关闭」 |
| 一直提示“未配置推送地址” | 设置 → 云端推送更新，把站点地址填上；留空就是关闭云更新 |

## 第三方依赖

| 组件 | 用途 | 许可 |
|---|---|---|
| [jcodec](https://github.com/jcodec/jcodec) 0.2.5 | MP4 / MOV 解码（动态壁纸） | BSD-2-Clause |
| [TwelveMonkeys ImageIO](https://github.com/haraldk/TwelveMonkeys) 3.12.0（common-image / common-io / common-lang / imageio-core / imageio-metadata / imageio-webp） | webp 等格式解码（模组图标） | BSD-3-Clause |

jar 已放在 `libs/`，构建时不需要联网。详见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

## 许可

[MIT](LICENSE)。改动、分发、商用都可以，保留版权声明即可。

---

构建署名：`furry2077`

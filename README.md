# OpenCraft Launcher

一个从零写起的 **Java 版 Minecraft 启动器**：PCL 风格的三栏界面、液态玻璃质感、动态壁纸、模组/光影/整合包下载、Loader 自动装配、游戏内版本隔离、云端增量更新。

> 界面与交互参考了 PCL 的使用习惯，但**不含 PCL 的任何代码与美术素材**，全部 UI 都是手写 Swing 绘制。
> 本项目与 Mojang / Microsoft 无隶属关系，Minecraft 相关商标归其各自所有者。

![Java](https://img.shields.io/badge/Java-11%2B-blue)
![Platform](https://img.shields.io/badge/Platform-Windows%20%7C%20Linux%20%7C%20macOS-lightgrey)
![UI](https://img.shields.io/badge/UI-Swing%20%2B%20%E6%B6%B2%E6%80%81%E7%8E%BB%E7%92%83-5ad1c8)

---

## 特性

### 界面

- **三栏布局 + 大号启动按钮**，深色自绘标题栏，所有弹窗统一深色（没有系统白条）
- **液态玻璃**：整窗背景降采样模糊、圆角折射、斜向流光扫过、悬停放大，统一 60fps 弹簧插值，动画连贯不顿帧
- 玻璃参数全部可调（背景模糊、玻璃浓度、圆角、流光、液态起伏、流动速度、内部放大、悬停放大、动画灵动度），也可一键关掉玻璃效果
- 设置分「常规 / 显示」两页，分辨率、全屏、语言都在显示页
- **动态壁纸**：MP4 / MOV / M4V、PNG / JPG / GIF / WEBP，以及壁纸引擎的 `.pkg` / `.zip`（自动抽包内视频），可调压暗、模糊、帧率、速度、铺满方式

### 游戏

- 版本清单（900+ 版本）、类型分类（正式版 / 预览版 / 远古版 / 愚人节版）、已装标记
- **Loader 自动装配**：Fabric / Quilt / NeoForge / Forge / 原版，Sinytra Connector + Forgified Fabric API 一键勾选
- 完整启动参数拼装（含 Forge 的 `library_directory`、模块路径、带 `rules` 的参数取舍）
- 原生库只解压与当前架构匹配的包，残缺 dll 自动重解
- 每个版本独立设置（内存、JVM 参数、Java、分辨率、全屏、语言、游戏目录、版本隔离）
- 性能档位：极速 / 兼容 / 核选项

### 下载

- **模组**：Modrinth + CurseForge 双源搜索，卡片式列表，图标异步加载 + webp 解码 + 磁盘缓存
- **光影 / 资源包 / 整合包**：同一套下载界面，自动落到对应目录；`.mrpack` 下载后直接走导入流程
- **整合包**：支持拖入窗口安装；CurseForge `.zip` 无 API key 时会装好 Loader 并解压 overrides，缺失清单写入 `missing-mods.txt`
- **前置依赖检测**：缺前置时询问「一起下载 / 只下当前」
- **服务端**：原版 / Purpur / Fabric 服务端一键生成，附 `start.bat` / `start.sh` / `server.properties`（EULA 不代签）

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

- 只读 `build.txt` 里的代号码，一致就什么都不做；不一致才下载更新包
- **每小时最多查 10 次**，超额等下个小时额度刷新
- 下载后先比 `checksum.txt` 的 SHA-256，不一致中止并只警告一次
- 只替换清单里列出的程序文件，`versions / mods / saves / resourcepacks / libraries / assets` 等玩家数据一律不碰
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
| `OpenCraftLauncher.jar` | 自包含 jar（已把 jcodec 展开进 class），双击或 `java -jar` 都能跑 |
| `OpenCraft.exe` | 引导器（内嵌 jar + 图标），只在 Windows 上生成 |

构建只需要 **JDK 11+**（推荐 17/21）；`build.ps1` 会自动找 `PATH`、`JAVA_HOME`、`Program Files`、`%LOCALAPPDATA%\Programs\Eclipse Adoptium` 下的 JDK。exe 用系统自带 `csc.exe`（.NET Framework 4）编译，没有就跳过，不影响 jar。

> 踩坑提示：`csc` 必须在工程根目录用相对文件名调用（`/win32icon:app.ico`、`launcher-exe\OpenCraftExe.cs`），传绝对路径会报 CS2001 / CS1508。

### 装到本机

```powershell
.\deploy.ps1 -Dest 'D:\CCTV2007'   # 默认就是 D:\CCTV2007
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
├─ Updater.java           云端更新（代号码 / 限流 / SHA-256 / 暂存）
└─ ui/                    自绘界面
   ├─ MainWindow.java     主窗口（三栏）
   ├─ Chrome.java         自绘标题栏、窗口装饰
   ├─ Glass.java          液态玻璃绘制与参数
   ├─ Anim.java           60fps 弹簧动画
   ├─ ContentDialog.java  通用内容弹窗
   └─ VersionSettingsDialog.java

libs/                     TwelveMonkeys（webp/图片解码）+ jcodec（MP4 解码）
launcher-exe/             C# 引导器：内嵌 jar、找 Java、替换 update-pending
icon 资源                 app.ico（exe 图标）、icons/app256.png（运行时图标）
docs/update-protocol.md   云端更新包与服务端接口约定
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

配置项（`launcher.properties`）常用键：`dataRoot`、`javaPath`、`memoryMb`、`jvmArgs`、`msClientId`、`curseForgeKey`、`updateUrl`、`autoUpdate`、`glass*`（玻璃参数）。

## 云端更新协议

详见 [docs/update-protocol.md](docs/update-protocol.md)。最小实现：一个能放静态文件的 HTTP(S) 目录，里面三个文件。

```
/build.txt        一个整数，代号码
/update.zip       更新包
/checksum.txt     update.zip 的 SHA-256（小写十六进制）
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
| 点启动退出码 1 | 看 `cache\last-launch.txt` 里的完整命令行与 `cache\last-game.log` |
| 自动下载报 SSL 证书错误 | 加速器/代理的中间人证书没进 Java 信任库：关代理重试，或手动指定本机 Java |
| CurseForge 搜不到东西 | 官方 API 需要 key，在 `console.curseforge.com` 免费申请后填设置页 |
| 部分 CurseForge 模组下不动 | 作者禁止第三方下载（`downloadUrl` 为空），只能去网页下 |
| 日志里中文变方框 | 用带中文字形的字体（项目默认 Microsoft YaHei UI，Linux 上装个中文字体） |
| 更新后没生效 | jar 被占用时进 `update-pending`，重启 exe 才会替换 |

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

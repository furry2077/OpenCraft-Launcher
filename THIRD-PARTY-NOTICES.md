# 第三方组件声明

本项目源码以 MIT 许可发布（见 [LICENSE](LICENSE)）。
`libs/` 下随仓库分发的二进制 jar 属于各自的第三方项目，按各自许可使用与再分发，**不受 MIT 许可覆盖**。

| jar | 项目 | 版本 | 许可 | 用途 |
|---|---|---|---|---|
| `jcodec-0.2.5.jar` | [jcodec](https://github.com/jcodec/jcodec) | 0.2.5 | BSD-2-Clause | MP4 / MOV 解码 |
| `jcodec-javase-0.2.5.jar` | [jcodec](https://github.com/jcodec/jcodec) | 0.2.5 | BSD-2-Clause | jcodec 的 AWT / BufferedImage 桥接 |
| `common-image-3.12.0.jar` | [TwelveMonkeys](https://github.com/haraldk/TwelveMonkeys) | 3.12.0 | BSD-3-Clause | 图像基础工具 |
| `common-io-3.12.0.jar` | TwelveMonkeys | 3.12.0 | BSD-3-Clause | 图像 IO 工具 |
| `common-lang-3.12.0.jar` | TwelveMonkeys | 3.12.0 | BSD-3-Clause | 语言工具 |
| `imageio-core-3.12.0.jar` | TwelveMonkeys | 3.12.0 | BSD-3-Clause | ImageIO 插件框架 |
| `imageio-metadata-3.12.0.jar` | TwelveMonkeys | 3.12.0 | BSD-3-Clause | 元数据解析 |
| `imageio-webp-3.12.0.jar` | TwelveMonkeys | 3.12.0 | BSD-3-Clause | **webp 解码**（Modrinth 图标） |

## 为什么要把它们放进仓库

- Modrinth 的模组图标是 webp，Java 自带 ImageIO 读不出来 → 需要 TwelveMonkeys；
- 动态壁纸要播 MP4 → 需要 jcodec，并且因为这些 class 要跟着 jar 一起走，构建脚本会把 jcodec 展开进 `build/classes`（自包含 jar，避免 `NoClassDefFoundError`）。

构建过程不联网下载任何依赖。

## 名称与商标

- "Minecraft"、"Mojang"、"Microsoft" 等名称与商标归 Microsoft / Mojang 所有，本项目仅作第三方启动器使用。
- 本项目**不包含** PCL（Plain Craft Launcher）的任何代码或美术素材，界面只是沿用了同类启动器的操作习惯。
- 应用图标（`app.ico` / `icons/app256.png`）为本项目自制，随 MIT 许可一并提供。

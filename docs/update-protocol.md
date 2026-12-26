# 云端更新协议

OpenCraft 的更新不走任何中心服务器，只认一个**能放静态文件的 HTTP(S) 目录**。
你可以用 Nginx、对象存储、GitHub Pages、甚至自己写的小服务挂上去。

## 一、站点上的文件

| 文件 | 内容 | 必需 |
|---|---|---|
| `version.txt` | 版本号，如 `1.18.2` | ✅ 新版客户端读它 |
| `update.zip` | 更新包 | ✅ |
| `verify.txt` | 校验文档：包大小 + SHA-256 | ✅（推荐） |
| `checksum.txt` | 只写 SHA-256，老格式兼容 | 可选 |

`verify.txt` 是一个简单的键值文本，客户端会从中挑出 `size` 和 `sha256`：

```
version=1.18.2
file=update.zip
size=2183249
sha256=442f3052a1e3...f1d1
```

只给 `checksum.txt` 也能工作（老站点格式），但拿不到大小时就只能靠 SHA-256 一项校验。

## 二、版本号怎么比

客户端把云端版本号存在本地（`remote-build.txt`），跟自己的版本号**逐段按数字比较**：

- 云端 `1.18.2` vs 本地 `1.18.1` → 云端更新，提示更新
- 云端 `1.18.1` vs 本地 `1.18.1` → 相等，什么都不做，不下载任何东西
- 云端 `1.18.0` vs 本地 `1.18.1` → 云端更旧，同样什么都不做

想跨大版本可直接把 `version.txt` 改成 `1.19.0`。

## 三、`update.zip` 的结构

```
update.zip
├─ 更新说明.txt          ← 必须有，列出这次要替换哪些文件
├─ OpenCraftLauncher.jar ← 待替换文件，路径相对于「程序目录」
├─ icons/app256.png
└─ ...
```

`更新说明.txt`：

- 一行一条，或用 `,` `，` `;` `；` 分隔都行
- 行首 `#` 是注释
- 一律写**相对路径**（相对于程序目录，默认 `D:\CCTV2007`）；不许写盘符、不许 `../`
- 没在清单里出现的文件一律不动

## 四、客户端绝不写入的路径

清单里写了也会被丢掉：

```
minecraft/ versions/ mods/ saves/ resourcepacks/ shaderpacks/ shaders/
libraries/ assets/ natives/ downloads/ logs/ crash-reports/ screenshots/
config/ options.txt launcher.properties update-pending/ update-cache/ .opencraft/
```

已下载的游戏版本、模组、光影、资源包、存档、设置 100% 不会被更新覆盖。

## 五、客户端的硬规则

1. **限流**：每小时最多查 10 次版本号（计数在程序目录的 `update-check-rate.txt`，格式 `yyyyMMddHH|次数`），超额等下个小时额度刷新。
2. **校验**：下载完先比大小、再比 SHA-256，两项都对才解压；不对就删半成品、清断点状态、中止本次更新，一个文件都不替换。
3. **断点续传**：下载块状态写在 `update-cache\update.zip.state`；站点文件的 ETag 与总长度没变就续传，变了整包重下。

## 六、jar 为什么要“重启”

`OpenCraftLauncher.jar` 是正在运行的启动器本体，Windows 不允许覆盖正在使用的文件。
所以它先进 `update-pending\`，下次双击 `OpenCraft.exe` 时由引导器先替换再启动。
除 jar 以外的文件（图标、文档等）立即替换、立即生效。

## 七、发布一次的最简流程

1. 改代码 → 构建出新的 `OpenCraftLauncher.jar`
2. 写 `更新说明.txt`，把要换的文件和 jar 一起打成 `update.zip`
3. 算 SHA-256 与字节数，写进 `verify.txt`
   `sha256sum update.zip` / `Get-FileHash update.zip -Algorithm SHA256`
4. `version.txt` 改成新版本号
5. 三个文件丢到站点根目录（覆盖旧的），保持一直可访问
6. 客户端下次启动就会看到新版本号并询问是否更新

## 八、命令行自检

```bash
java -jar OpenCraftLauncher.jar update   # 走一遍检查 + 下载 + 校验
java -jar OpenCraftLauncher.jar list     # 列出已装版本
java -jar OpenCraftLauncher.jar launch 1.21.1
```

## 九、排错

| 现象 | 原因 |
|---|---|
| 一直不提示更新 | 版本号不比本地新；或本小时 10/10 用完额度；或设置里推送地址为空 |
| 提示校验失败 | 站点上的 zip 和 `verify.txt` 不是同一次发布的，重新发一遍 |
| 提示“云端推送未连接” | 地址写错、站点没开、http/https 不匹配、证书不被信任 |
| 下载卡住不前 | 站点不支持 Range / 206（分块与多线程都需要），换成支持分段的静态服务 |
| 更新后界面没变 | jar 进了 `update-pending`，需要重启 exe |

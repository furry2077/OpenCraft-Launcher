# 云端更新协议

OpenCraft 的更新不走任何中心服务器，只认一个**能放静态文件的 HTTP(S) 目录**。
你可以用 Nginx、对象存储、GitHub Pages、内网穿透、甚至一个自己写的小服务挂上去；协议只有三个文件。

## 一、站点上的三个文件

| 文件 | 内容 | 说明 |
|---|---|---|
| `build.txt` | 一个整数，如 `17` | **代号码**。每发布一次 +1。客户端只比这个数字，相等就什么都不做 |
| `update.zip` | 更新包 | 客户端只在代号码不一致时才下载它 |
| `checksum.txt` | `update.zip` 的 SHA-256，小写十六进制 | 下载完成先比这个值，不一致就中止，一个文件都不替换 |

任何一个文件缺失或读不到，更新流程就停在“云端推送未连接”，不会影响正常启动游戏。

## 二、`update.zip` 的结构

```
update.zip
├─ 更新说明.txt          ← 必须有，列出这次要替换哪些文件
├─ OpenCraftLauncher.jar ← 待替换文件，路径相对于「程序目录」
├─ icons/app256.png
└─ ...
```

`更新说明.txt`：

- 一行一条或逗号分隔都行（`,` `，` `;` `；` 和换行都当分隔符）
- 行首 `#` 是注释
- 一律写**相对路径**，相对于程序目录（默认 `D:\CCTV2007`）；不许写盘符、不许 `../`
- 没在清单里出现的文件一律不动

例：

```
# 只换启动器本体
OpenCraftLauncher.jar

# 换多个文件
OpenCraftLauncher.jar
icons/app256.png
README.md
```

## 三、客户端绝不写入的路径

清单里就算写了也会被丢掉：

```
minecraft/ versions/ mods/ saves/ resourcepacks/ shaderpacks/ shaders/
libraries/ assets/ natives/ downloads/ logs/ crash-reports/ screenshots/
config/ options.txt launcher.properties update-pending/ update-cache/ .opencraft/
```

已下载的游戏版本、模组、光影、资源包、存档、设置 100% 不会被更新覆盖。

## 四、客户端的两条硬规则

1. **限流**：每小时最多查 10 次代号码（计数落在程序目录的 `update-check-rate.txt`，格式 `yyyyMMddHH|次数`），超额就等整点后额度刷新，用来省流量。
2. **校验**：下载完 `update.zip` 立刻和 `checksum.txt` 比 SHA-256；不一致就中止、不替换任何文件，并且**只警告一次**（之后静默，直到校验恢复正常）。

## 五、jar 为什么要“重启”

`OpenCraftLauncher.jar` 是正在运行的启动器本体，Windows 不允许覆盖正在使用的文件。
所以它会被暂存到程序目录的 `update-pending\`，下次双击 `OpenCraft.exe` 时由引导器先替换再启动。
除 jar 以外的文件（图标、文档等）立即替换、立即生效。

## 六、发布一次的最简流程

1. 改代码 → 构建出新的 `OpenCraftLauncher.jar`
2. 写 `更新说明.txt`，把要换的文件和 jar 一起打进 `update.zip`
3. `checksum.txt` 写 `update.zip` 的 SHA-256：`sha256sum update.zip` / `Get-FileHash update.zip -Algorithm SHA256`
4. `build.txt` 里数字 +1
5. 三个文件丢到站点根目录（覆盖旧的），保持一直可访问
6. 客户端下次启动就会看到新代号码并询问是否更新

## 七、命令行自检

```bash
java -jar OpenCraftLauncher.jar update   # 走一遍检查 + 下载 + 校验
java -jar OpenCraftLauncher.jar list     # 列出已装版本
java -jar OpenCraftLauncher.jar launch 1.21.1
```

## 八、排错

| 现象 | 原因 |
|---|---|
| 一直不提示更新 | 代号码一致；或本小时已经 10/10 用完额度；或设置里的推送地址为空 |
| 提示“校验失败” | 站点上的 zip 和 `checksum.txt` 不是同一次发布的，重新发一遍 |
| 提示“云端推送未连接” | 地址写错、站点没开、http/https 不匹配、证书不被信任 |
| 更新后界面没变 | jar 进了 `update-pending`，需要重启 exe |

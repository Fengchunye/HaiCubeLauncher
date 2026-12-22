# 部署到 VPS

HCL 服务端负责**发布 Android / Windows 更新清单与安装包下载**，以及提供**海立方 Minecraft 服务器状态**。原来的网页版、聊天、Web Push 和 ProxyChat 桥接已移除。

```
Android 客户端 ──HTTPS──► Nginx/Caddy :443 ──► HCL Node :8787（仅本机）
```

## 当前 VPS 的实际部署

- 域名：`hcl.fengchunye.top`，DNS 指向 `103.97.178.176`。
- Nginx（宝塔）vhost：`/www/server/panel/vhost/nginx/hcl.fengchunye.top.conf`，配置已收录在 [nginx-hcl.fengchunye.top.conf](nginx-hcl.fengchunye.top.conf)。
- 证书：certbot webroot（`/www/wwwroot/acme`），证书位于 `/etc/letsencrypt/live/hcl.fengchunye.top/`，续期后 reload 宝塔 Nginx。
- Node 服务：systemd 单元 `hcm`，代码在 `/opt/hcm`，只监听 `127.0.0.1:8787`。
- 对外地址：`https://hcl.fengchunye.top`（根路径返回 API 信息 JSON，不是网页）。
- 防火墙：UFW 不开放 8787 和旧的 3214。

## 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/` | API 信息 JSON |
| `GET` | `/api/health` | 健康检查 |
| `GET` | `/api/app/android` | Android 更新清单 |
| `GET` | `/api/app/windows` | Windows 更新清单 |
| `GET` | `/api/status` | 海立方 Minecraft 服务器状态（`?refresh=1` 强制刷新） |
| `GET`/`HEAD` | `/downloads/<file>` | APK / EXE 下载，带 ETag 与 `Content-Length` |

`/api/meta`、`/api/chat/*`、`/api/push/*`、`/api/admin/*` 均返回 JSON 404。

## 从零部署

前提：Ubuntu/Debian、Node.js 22+、一个指向 VPS 的域名、80/443 已放行。不要公开 8787。

```bash
sudo useradd --system --create-home --home-dir /opt/hcm --shell /usr/sbin/nologin hcm
sudo mkdir -p /opt/hcm
sudo chown -R hcm:hcm /opt/hcm
# 把仓库中的 server.mjs、src/、data/、package.json、package-lock.json、public/、scripts/ 等部署文件上传到 /opt/hcm
cd /opt/hcm
sudo -u hcm npm ci --omit=dev
```

`.env` 只需要：

```dotenv
HOST=127.0.0.1
PORT=8787
# 可选：服务器状态缓存时间（毫秒），默认 25000
# HCL_STATUS_TTL_MS=25000
# 可选：状态页服务器列表的热更新文件，默认 data/status-servers.json
# HCL_STATUS_SERVERS=data/status-servers.json
```

systemd：

```bash
sudo cp deploy/hcm.service /etc/systemd/system/hcm.service
sudo systemctl daemon-reload
sudo systemctl enable --now hcm
```

反向代理可以使用仓库里的 [Caddyfile](Caddyfile) 或 [nginx-hcl.fengchunye.top.conf](nginx-hcl.fengchunye.top.conf)。使用 Caddy 时把域名替换为真实域名；使用现有 Nginx 时申请证书并 reload。

本机冒烟检查：

```bash
curl -fsS http://127.0.0.1:8787/api/health
curl -fsS http://127.0.0.1:8787/api/app/android
curl -fsS http://127.0.0.1:8787/api/status
```

## 发布 Android 更新

Android 更新由 `/opt/hcm/public/android-release.json` 和 `/opt/hcm/public/downloads/` 提供。**不要只替换 APK 而忘记更新清单。**

清单同时提供 `githubApkUrl`：客户端优先从 GitHub Releases 下载更新包，连接或读取超时后回退到 `apkUrl` 对应的服务器文件。`npm run publish:android` 默认按 `v<versionName>` 标签和 `HaiCubeLauncher.apk` 资源名生成该地址；Android 分发文件名同样不带版本号，必要时可用 `--github-apk-url` 覆盖。

在本地构建 APK 后：

```bash
npm run publish:android -- \
  --apk releases/HaiCubeLauncher-2.5.3-android.apk \
  --version-code 61 --version-name 2.5.3 \
  --notes "更新说明"
```

然后把以下文件同步到 VPS 的 `/opt/hcm/`：

- `public/android-release.json`
- `public/downloads/` 中对应的 APK（分发文件名为 `HaiCubeLauncher.apk`）
-（如果服务端代码也有改动）`server.mjs`、`src/`、`package.json`、`package-lock.json`

重启服务后验证：

```bash
curl -fsS https://hcl.fengchunye.top/api/app/android
curl -sI https://hcl.fengchunye.top/downloads/HaiCubeLauncher.apk
```

注意：

- 新 APK 必须使用与旧版相同的签名；当前本地 release 构建仍使用 debug keystore 签名，正式分发前应换成固定 release keystore。
- `versionCode` 必须大于当前版本，否则 Android 不会覆盖安装。
- `publish:android` 会计算 SHA-256，客户端下载后会再次校验。

## 发布 Windows 更新

Windows 更新由 `/opt/hcm/public/windows-release.json` 和 `/opt/hcm/public/downloads/` 提供。先在 Windows 开发机打包（打包路径建议使用纯 ASCII 路径）：

```powershell
cd desktop
.\gradlew.bat :app:createDistributable
Compress-Archive -Path .\app\build\compose\binaries\main\app\HaiCubeLauncher -DestinationPath .\app\build\compose\binaries\main\app\HaiCubeLauncher.zip -Force
..\scripts\build-windows-single-exe.ps1 `
  -AppImageDir .\app\build\compose\binaries\main\app\HaiCubeLauncher `
  -Version 2.5.3 `
  -OutputExe .\dist\HaiCubeLauncher.exe
```

然后在仓库根目录生成清单，并复制公开的单文件 EXE 与服务器内部更新用的便携 ZIP：

```bash
npm run publish:windows -- \
  --exe desktop/dist/HaiCubeLauncher.exe \
  --portable-zip desktop/app/build/compose/binaries/main/app/HaiCubeLauncher.zip \
  --github-portable-url https://github.com/Fengchunye/HaiCubeLauncher/releases/download/v2.5.3/HaiCubeLauncher.zip \
  --version-code 61 --version-name 2.5.3 \
  --notes "更新说明"
```

Windows 不再生成或发布安装程序。GitHub Release 上传 `HaiCubeLauncher.exe`、`HaiCubeLauncher.apk` 和作为更新器备用源的 `HaiCubeLauncher.zip`；`--github-portable-url` 指向该 Release 中的便携 ZIP，服务器下载中断时可回退。把 `public/windows-release.json`、`public/downloads/HaiCubeLauncher.exe` 和 `public/downloads/HaiCubeLauncher.zip` 同步到 VPS，并部署最新的 `server.mjs`、`src/` 与 `package*.json`，重启 `hcm` 后验证：

```bash
curl -fsS https://hcl.fengchunye.top/api/app/windows
curl -sI https://hcl.fengchunye.top/downloads/HaiCubeLauncher.exe
curl -sI https://hcl.fengchunye.top/downloads/HaiCubeLauncher.zip
```

客户端版本代码由 `desktop/.../LauncherController.kt` 的 `DesktopBuildInfo.VERSION_CODE` 决定；发布新版本时它必须大于线上清单中的版本代码，客户端才会提示更新。2.0.15 起客户端使用清单的 `portableUrl` 下载便携 ZIP（可选优先使用 `githubPortableUrl`），校验 `portableSha256` 后在当前引擎目录内暂存，重启时替换 `app/`、`runtime/` 和引擎启动器。单文件版的引擎位于 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>`，所以自动更新会更新该缓存，外层单文件本身可从下载页重新获取新版。清单中的 `exeUrl`/`githubExeUrl` 现在指向单文件 EXE，继续用于下载页和旧客户端入口。服务器会校验并转发这些清单字段。

## 状态页热更新

`/api/status` 的服务器列表来自 `/opt/hcm/data/status-servers.json`。该文件在每次状态请求时按内容检查；在宝塔面板或其他服务器面板中编辑保存后，下一次请求就会使用新列表，**不需要重启 `hcm`，也不需要更新 App**。App 端每 30 秒轮询一次状态。

- 首次部署时上传仓库里的 `data/status-servers.json`，并保证 `hcm` 用户可读（例如 `chmod 644`）。
- 字段与 `src/config.mjs` 中的 `SERVERS` 相同，示例和完整说明见仓库 README 的“状态页热更新”。
- 保存后可用 `curl -fsS https://hcl.fengchunye.top/api/status` 检查。JSON 或字段无效时，服务会记录 warning 并保留上一次有效列表。
- 文件路径可通过 `.env` 的 `HCL_STATUS_SERVERS` 覆盖（相对路径以 `/opt/hcm` 为基准）。

## 安全与排障

- 不要把 8787 暴露到公网；Nginx/Caddy 负责 HTTPS。
- 不保留聊天数据、Web Push 密钥和 ProxyChat 配置。
- 常用检查：

```bash
sudo systemctl status hcm --no-pager
sudo journalctl -u hcm -n 100 --no-pager
curl -fsS https://hcl.fengchunye.top/api/health
curl -fsS https://hcl.fengchunye.top/api/status
```

- 更新接口返回 404 时，先检查 `/opt/hcm/public/android-release.json` 是否存在且 JSON 合法。
- Nginx 改完后先 `nginx -t` 再 reload。

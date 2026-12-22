# HaiCubeLauncher

> 海立方 Minecraft 社的 Minecraft Java 版启动器。Android 版使用 Kotlin + Jetpack Compose + Material 3；Windows 桌面版基于同一内核，使用 Compose Desktop。

<img src="https://raw.githubusercontent.com/Fengchunye/HaiCubeLauncher/main/branding/emblem-white-circle.png?v=20261216" width="112" alt="HaiCubeLauncher 社徽（白底）">

- **GitHub 仓库**：[Fengchunye/HaiCubeLauncher](https://github.com/Fengchunye/HaiCubeLauncher)
- **GitHub Releases**：[Releases](https://github.com/Fengchunye/HaiCubeLauncher/releases)
- **APK（2.5.3 正式版）**：[releases/HaiCubeLauncher-2.5.3-android.apk](releases/HaiCubeLauncher-2.5.3-android.apk)
- **Windows 桌面版**：[desktop/](desktop/)（Compose Desktop + 共享 `android/engine/core`）
- **Windows 当前版本**：`2.5.3`（单文件 EXE，无需安装）
- **Android 桌面显示名**：`HaiCubeLauncher`
- **包名 / 版本**：`top.haicube.hcl`，Android `2.5.3`（versionCode `61`）；Windows `2.5.3`（versionCode `61`）
- **许可证**：[GPL-3.0](LICENSE)
- **系统要求**：Android 8.0+（minSdk 26），compileSdk / targetSdk 37

## 简介

**HaiCubeLauncher** 是海立方 Minecraft 社的 Minecraft Java 版启动器。Android 版基于 Millida Launcher 的开源启动内核，Windows 桌面版使用 Compose Desktop 并复用同一启动内核。

支持 Java 8/17/21/25 的 Vanilla、Fabric、Forge 与 NeoForge 实例（旧版本兼容性随版本而异），提供离线账号与 Microsoft 设备代码登录、官方皮肤（Windows 还支持披风切换）同步、实例内容管理、Mojang、Modrinth 与 CurseForge 资源下载，以及 `.mrpack`、CurseForge manifest、MultiMC/Prism 和通用 ZIP 整合包导入。两端支持按版本设置版本隔离（默认继承全局设置，未隔离版本共享游戏数据目录）；Windows 导入版本直接使用原 `versions/<版本>` 游戏目录，新建实例固定安装到 EXE 所在目录的 `.minecraft`。Windows 桌面版采用单文件 EXE 分发，自动识别 EXE 同目录 `.minecraft` 中的实例并保留手动导入；首页可将实例收藏并置顶，实例内容分类支持打开对应文件夹和粘贴剪贴板文件；重复启动时前置已有窗口，关闭窗口即彻底退出。还提供独立二级页的 3D 皮肤管理、Microsoft 手臂模型自动识别、本地皮肤上传到 Microsoft 账号、Minecraft 游戏窗口启动状态和 2.0.15 起的免安装应用内更新。旧版 1.x（HCM）的数据不会迁移。

开发与移植记录见 [docs/engine-port.md](docs/engine-port.md)，微软登录接入说明见 [docs/microsoft-login.md](docs/microsoft-login.md)。

## Windows 桌面版

Windows 版采用 Compose Desktop，与 Android 版共享 `android/engine/core`。以单个 EXE 分发：首次运行将内置运行环境解压到 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>`，之后直接启动；游戏目录固定为 EXE 所在目录的 `.minecraft`。界面使用白底圆形社徽、自绘标题栏与左侧竖排 dock，包含首页、账号、下载、状态与设置；支持离线账号与 Microsoft 设备代码登录（令牌由 Windows DPAPI 保护）、官方皮肤同步、实例管理，以及 Vanilla / Fabric / Forge / NeoForge 的 Minecraft 安装与启动。账号页提供二级皮肤管理页面，可直接拖动旋转模型、切换史蒂夫/艾利克斯手臂模型、导入 PNG 皮肤、恢复默认或同步官方皮肤；Microsoft 账号登录和同步时会自动读取官方手臂模型，导入的本地皮肤会同步到 Microsoft 账号（高清皮肤会等比缩小为 64×64/64×32 后上传），离线账号的本地皮肤仍只用于启动器头像与 3D 预览。Microsoft 账号的皮肤页还会显示已拥有的官方披风，可切换或卸下，并在 3D 预览中显示当前披风。首页将实例压缩为单行胶囊，并复刻 Android 版的右下角悬浮启动胶囊（只显示当前版本，点击即可启动；已移除版本箭头与下拉列表）；点击实例行只选中当前版本，点击右侧齿轮图标进入实例设置页，右键实例行也可进入设置且不改变当前选择。实例行右侧提供爱心收藏与垃圾桶快速删除按钮；收藏的实例以实心红心标记并置顶显示，收藏状态保存在实例记录中；垃圾桶的删除方式可在设置 → 管理 → 首页实例删除中调整为仅从列表移除或删除实例文件夹。首页会自动识别 EXE 同目录 `.minecraft/versions` 中的实例（每 10 秒扫描一次），也保留“导入实例”的文件夹选择器与勾选多个版本功能；导入版本默认继承全局版本隔离设置，开启隔离时直接使用原 `versions/<版本>` 文件夹作为游戏数据目录，关闭时共用 EXE 同目录 `.minecraft` 中的游戏数据目录。新建实例固定安装到 EXE 同目录的 `.minecraft`。版本设置中可以单独选择版本隔离（跟随全局/开启/关闭）和游戏窗口启动状态（跟随全局/保持游戏设置/窗口化/最大化/全屏）。实例设置的模组、资源包、光影包、存档分类提供“打开模组/资源包/光影/存档文件夹”和“粘贴剪贴板文件”按钮，也可按 Ctrl+V 粘贴；支持资源管理器复制的文件或文件夹，光影包和资源包可粘贴文件夹，存档可粘贴世界存档文件夹；同名文件会替换，同名文件夹会跳过。设置页按游戏、Java、管理、启动器、关于分类，Java 页提供运行时自动检测、手动导入 java.exe 与已检测版本列表，管理页提供数据目录信息与固定游戏目录显示；实例安装路径不再可配置。主窗口关闭即彻底退出进程；已移除系统托盘与隐藏到托盘功能。重复启动 HCL 时会恢复并前置已有窗口，不再产生第二个实例。标题栏和单文件 EXE 均使用 HaiCubeLauncher 全称；单文件启动器图标为白底圆形社徽；主窗口带 Windows 圆角、首次启动居中并记忆位置，启动器主窗口本身不提供最大化；Minecraft 游戏窗口的启动状态由全局/版本设置控制，F3 调试屏幕中的版本信息显示 HaiCubeLauncher。下载页提供 Mojang 版本、Fabric/Forge/NeoForge 加载器版本和 Modrinth 模组、材质、光影、整合包，可按关键词与条件筛选，项目图标去掉额外底色，详情页可选择实例安装或仅下载。程序会自动查找 Java 8/17/21/25，缺失时从 Adoptium 下载 Windows x64 Temurin JRE 并校验 SHA-256；下载源可选官方源或 BMCLAPI。游戏内存上限可在自动分配（本机物理内存约 1/4）或手动 1–16 GB 之间切换，设置页通过与 Android 相同的 HCL 更新服务检查 Windows 更新，并支持自动下载更新包与更新成功提示。

2.1.0 起，实例设置页改为侧栏分类与整页滚动，模组/光影/资源包/存档支持多选、批量操作和快捷按钮，高级管理区分“从列表中删除”与“删除实例文件夹”；状态页支持添加/删除自定义服务器（地址、显示名称、备注，并探测在线、延迟、版本和人数）；下载页新增通过 Millida 代理获取的 CurseForge 模组，整合包支持 Modrinth `.mrpack`、CurseForge manifest、MultiMC/Prism 和通用 ZIP，支持拖入以及实例名称对话框与同名实例警告；更新支持自动下载更新包和更新后成功提示。首页删除入口已移除。主窗口关闭按钮默认隐藏到系统托盘，也可在设置中选择直接退出。

2.1.1 起，Windows 设置页与实例设置的分类导航改为顶部标签；新增全局/实例“游戏 Java”选择（默认自动切换/跟随全局），实例模组、资源包、光影包和存档显示真实图标（存档读取游戏生成的 `icon.png`）；输入框改为与默认按钮同高的紧凑高度；新增关闭窗口行为与启动游戏后的启动器可见性设置；修复 3D 披风模型的厚度和默认倾角。账号皮肤管理仍位于账号二级页，披风列表只在该页面打开时请求。Android 同步补充存档真实图标与下载搜索输入行高度。

2.1.2 修复通过 FCL 等第三方启动器导入、版本描述缺少客户端下载信息的 Forge 1.7.2 实例无法启动的问题，本地已有合并客户端 jar 时直接使用；游戏正常退出（退出码 0）不再弹出“代码 0”提示，异常退出仍会提示；Windows 主页面、设置分类和实例分类切换新增淡入滑动动画，Android 顶部页面切换动画也可控制；两端设置中新增“界面切换动画”开关，默认开启。

2.2.0 起，Windows 改为 PCL 风格单文件 EXE 分发，不再提供安装程序。游戏目录固定为单文件 EXE 所在目录的 `.minecraft`，设置里移除了实例安装路径。已有实例记录保留原路径，新建实例和未隔离实例的共享目录使用 EXE 同目录 `.minecraft`。

2.3.0 起，Windows 保留首页的手动导入，并自动识别 EXE 同目录 `.minecraft/versions` 中的实例；已导入的版本不会重复添加，从列表移除的版本不会再被自动重新导入（可再次手动导入）。移除系统托盘和隐藏到托盘功能，关闭主窗口即退出启动器；游戏启动后的启动器可见性只保留保持不变、最小化和关闭启动器。新增重复运行检测：再次启动 HCL 会把已有窗口恢复并前置，不再重复运行。旧设置中的“隐藏到托盘”迁移为“最小化”。

2.4.0 起，Windows 首页实例行在设置按钮旁新增爱心收藏按钮；收藏的实例置顶显示，重启后保持收藏状态。实例设置的模组、资源包、光影包、存档分类新增对应“打开…文件夹”按钮、“粘贴剪贴板文件”按钮和 Ctrl+V 快捷键，可直接粘贴从资源管理器复制的文件或文件夹；同名文件会替换，同名文件夹会跳过。同时修复多实例并发启动时共用 natives 目录和游戏日志导致“创建库失败”的问题：每次启动使用独立的本地库临时目录，并按实例区分游戏日志。
2.5.0 起，Windows 首页在收藏实例后会自动滚动到首行，并在收藏与未收藏实例之间显示“未收藏”分割线。Windows 分发文件名不再带版本号和平台后缀：公开单文件统一为 `HaiCubeLauncher.exe`，内部更新包为 `HaiCubeLauncher.zip`，版本信息仍由更新清单与 Release 标签区分。皮肤管理新增“显示披风”开关、“2D 展开图 / 3D 预览”切换按钮和“保存皮肤到本地”按钮；3D 预览改用深度缓冲渲染，修复披风角度下的皮肤穿透，并合并拖动渲染帧、拖动时降低分辨率，修复加载皮肤后的旋转卡顿。Android 同步至 2.5.0（versionCode 58），分发 APK 统一为不带版本号的 `HaiCubeLauncher.apk`；左下十字方向键和右侧功能面板的四个方向键只发送移动/方向输入，按住或滑动不再带动视角，其他支持拖视角的控件保持不变。
2.5.1 起，Windows 首页在本次启动器会话中有 Minecraft 实例运行时，会在启动胶囊左侧显示圆形电源按钮；点击立即强制结束所有由启动器启动且仍在运行的 Minecraft 实例（包括子进程），并抑制被主动结束实例的异常退出提示。Android 同步版本号为 2.5.1（versionCode 59）。
2.5.2 起，Windows 首页每个实例右侧新增垃圾桶快速删除按钮：设置 → 管理 → 首页实例删除可选择“只从列表删除”（默认，保留游戏文件）或“删除实例文件夹”（永久删除实例的隔离游戏数据和版本核心文件夹，共享数据不删）。右键首页实例行直接进入实例设置且不改变当前选中的实例，左键单击与齿轮按钮仍按原方式选中实例。启动胶囊的箭头与版本下拉列表已移除，改为点击实例行选择版本。双端的全局通知统一显示在右上角，采用与启动进度卡片相同的圆角卡片样式；Android 同步实例收藏：实例行右侧爱心可收藏/取消，收藏持久化并置顶，收藏后自动滚回收藏组首行，收藏与未收藏之间显示“未收藏”分割线，实例行点击改为选中该版本，右侧齿轮进入实例设置。 Windows 配置文件（settings.json、instances.json、window.json）保存在启动器 EXE 所在目录的 .hcl 文件夹；账号列表、DPAPI 令牌、皮肤/披风缓存、Java、缓存和日志等账户与运行时数据仍保存在 Windows 用户目录 `%APPDATA%\HCL`；从旧版升级时首次启动自动迁移旧配置。
2.5.3 起，Windows 更新包下载支持断点续传和自动重试：下载中断或超时会保留 .part 并携带 HTTP Range 继续，校验大小与 SHA-256 后再替换更新包；更新清单可带 `githubPortableUrl`，服务器下载失败时会尝试 GitHub Release 的便携更新包备用源。Android 同步版本号为 2.5.3（versionCode 61）。

Windows 2.0.12 起安装程序由 MSI 改为 EXE，应用和安装程序使用 HaiCubeLauncher 全称，安装时可选择创建桌面和开始菜单快捷方式。由于安装包格式和更新清单字段发生变化，2.0.11 及更早版本的内置更新器不能自动切换到新渠道，需要手动运行一次 2.0.12 或更新版安装程序；之后的版本可继续使用内置更新。当时的数据目录为 `%APPDATA%\HCL`，已有账号和实例记录不会被改名清除（2.5.2 起配置移至 EXE 旁 `.hcl`，详见 2.5.2 说明）。Android 应用在桌面上的显示名称也已改为 HaiCubeLauncher。

从 2.0.15 起，Windows 更新改为免安装方式：下载便携更新包并校验后，在应用退出时直接替换程序文件并重启，不再启动 EXE 安装程序。2.0.14 及更早版本客户端第一次升级到 2.0.15 仍会使用原有安装器渠道，此后使用新的更新流程。更新过程不再标记 1/2/3 步骤，改用简洁进度展示；检查、下载、启动以及资源下载/整合包导入等任务都提供关闭或取消入口。

构建与运行：

```powershell
cd desktop
.\gradlew.bat :app:run
```

构建 Windows 单文件 EXE：

```powershell
.\gradlew.bat :app:createDistributable
..\scripts\build-windows-single-exe.ps1 `
  -AppImageDir .\app\build\compose\binaries\main\app\HaiCubeLauncher `
  -Version 2.5.3 `
  -OutputExe .\dist\HaiCubeLauncher.exe
```

单文件启动器由 .NET Framework 4.x 引导器和内置 app image 组成；引导器首次运行会把运行环境解压到 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>`，并将自己的所在目录通过 `HCL_DESKTOP_EXE_DIR` 传给 Java 程序。若仓库路径包含非 ASCII 字符，请先把相关源码复制到纯 ASCII 路径再打包；`jlink` / `jpackage` 在 Windows 上无法正确处理这种输出路径。

详细说明、功能范围与已知限制见 [desktop/README.md](desktop/README.md)。

## 功能

以下功能为 Android 版；Windows 桌面版见上一节。

- **页面**：首页、下载、状态、设置四页，可点击底栏或左右滑动切换；应用存活期间保留各页状态，直到彻底退出。
- **首页**：账号入口、单行实例列表与悬浮启动胶囊（只显示当前版本，已移除箭头与下拉列表）；点击实例行选中该版本并显示“当前”，点击右侧爱心收藏（收藏置顶、可取消收藏并持久化），点击右侧齿轮进入实例设置。实例设置中可启用/禁用、添加、删除模组、光影、资源包和存档，并显示文件图标；首页不再提供删除按钮。
- **版本隔离**：设置中可配置默认版本隔离；每个实例设置支持跟随全局、开启或关闭。开启时每个实例使用独立游戏数据目录，关闭时未隔离实例共享同一个游戏数据目录。
- **实例设置**：包含游戏设置、模组、光影、资源包、存档和管理分类，并显示启动次数；内容列表支持多选、批量启用/禁用/删除和快捷操作。管理分类提供“从列表中删除”（仅移除记录）和“删除实例文件夹”（删除实例目录与版本核心，点击前显示警告；共享数据目录不删除），首页不再提供删除入口。
- **账号**：账号管理页支持添加、切换、重命名、删除多个离线账号，以及通过 Microsoft 官方设备代码流程登录、切换和删除多个微软账号；游戏使用当前选中的账号启动。设备代码流程会自动复制一次性代码并打开 Microsoft 登录页。微软账号的 Minecraft 访问令牌和刷新令牌保存在 Android Keystore 加密存储中，启动时自动续期。登录后自动从 Minecraft 官方档案同步皮肤作为头像，已有账号缺少头像时也会在启动时补齐；手动选择皮肤或默认头像后不再自动覆盖，重新登录可恢复同步。账号头像为无圆角的方形皮肤头像，支持内层和外层（帽子）双层皮肤；外层头发仅向外延伸半格并按轮廓保留透明镂空，背景可见；无自定义皮肤的账号可选择史蒂夫或艾利克斯默认脸，并支持从皮肤文件截取头像和导出裁剪后的头像。
- **下载**：Mojang 版本清单、Fabric/Forge/NeoForge 加载器版本、Modrinth 模组/材质/光影/整合包，以及通过 Millida 代理获取的 CurseForge 模组。搜索支持按游戏版本、加载器、分类与排序筛选；点击项目进入详情，按 Minecraft 版本折叠展示；点击版本后选择兼容实例或仅下载，整合包版本会自动下载并导入。整合包支持 Modrinth `.mrpack`、CurseForge manifest、MultiMC/Prism 和通用 ZIP（无版本信息时可选择现有实例或新建实例），支持文件选择/分享；下载或导入前会弹出实例名称对话框，默认使用整合包名称，遇到同名实例会警告且不会自动改名。
- **下载源**：设置中可选“官方源”或“BMCLAPI 镜像”；镜像覆盖 Minecraft 版本清单、版本 JSON、客户端、依赖库、资源和 Fabric 元数据，失败时回退官方源。
- **启动与触控**：支持运行时准备、游戏核心下载和缺失文件补齐；游戏内使用 MBE 风格的十字方向键、右侧动作十字格、键盘按钮、左右功能面板、自由光标/绝对/相对鼠标与自定义布局。F3/Tab 在世界内常驻、背包/暂停菜单中隐藏；Shift/Ctrl 与左右鼠标键等大；自由光标使用 Windows 风格箭头指针；视角模式下顶部栏、动作十字键、物品栏键、Tab/F3 和功能面板的非方向键控件按住时都可以用同一根手指拖动视角；左下十字方向键和右侧功能面板的四个方向键只发送移动/方向输入，按住或滑动不会拖动视角。背包/合成等光标模式下，按住左/右键并拖动同一根手指可移动光标。屏幕短按放置/使用、长按破坏（对实体短按攻击）。游戏结束后直接返回 HCL 首页；F3 调试屏幕的版本信息显示 HaiCubeLauncher。
- **提示消息**：所有操作反馈与进度通知统一显示在窗口右上角，使用与启动进度卡片相同的圆角卡片样式。
- **更新**：自动检查更新频率可选每次打开、每天、每周或每月；安装包优先从 GitHub Releases 下载，连接或读取超时后自动回退到更新服务器；支持手动检查、自动下载更新包（含后台定期检查）、更新后首次启动成功提示、SHA-256 校验和安装器，“更新说明”仅在检测到新版本后显示。
- **状态**：服务器状态页展示在线状态、人数、延迟、版本和线路，支持单列/双列切换；列表由服务端热更新；支持添加/删除自定义服务器、配置显示名称和备注，并直接探测服务器状态。
- **诊断**：异常日志落盘在应用内部 `crash/`；游戏错误画面和设置页可导出日志压缩包。

## 当前限制

- Java 8 旧版本（一般为 1.16.5 及更早）使用旧窗口兼容层，部分早期的原版/Forge 版本仍可能无法启动；区分短按实体需要游戏写入准星目标数据，旧版本通常需要相应的目标模组。游戏运行时与启动路径仍需 arm64 真机验收。
- Android 游戏固定在全屏 Surface 中运行，没有桌面式窗口最大化/窗口化选项；游戏窗口启动状态设置仅 Windows 提供。
- Minecraft 26.3+ 的 SDL3 路径仍属实验功能；26.4 的 MobileGlues 渲染器选择仍需真机复测。
- 整合包导入支持 Modrinth `.mrpack`、CurseForge 清单（manifest）、MultiMC/Prism 与通用 ZIP（无版本/加载器信息时需选择目标实例或手动选择版本与加载器）；Quilt 尚未支持。官方披风切换目前仅 Windows 提供。
- 当前 APK 使用 debug 签名侧载测试，正式签名发布前需要固定 release keystore。

## 构建 Android

要求：JDK 25（含 jmods）、Android SDK platform `android-37.0`、build-tools `37.0.0`。构建引擎运行时模块还需要 NDK `27.0.12077973` 与 CMake `3.22.1`。

在 `android/local.properties` 中配置 SDK：

```properties
sdk.dir=C:/path/to/android-sdk
```

```bash
cd android
./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
./gradlew assembleRelease        # 当前使用 debug 签名
./gradlew :runtime:assembleDebug # 引擎原生运行时模块
```

产物位于 `android/app/build/outputs/apk/`。当前版本为 `2.5.3`（versionCode `61`）。

注意：Windows 下项目路径包含非 ASCII 字符会导致 NDK/CMake 编译失败，构建引擎模块时请使用纯 ASCII 路径。

默认更新服务地址为 `https://hcl.fengchunye.top`，可通过 `-PhclDefaultServerUrl=https://hcl.example.com` 覆盖。Windows 版使用同一个服务，开发时可设置 `HCL_DESKTOP_SERVER_URL` 临时覆盖。

## 服务端

要求 Node.js 22+，无第三方 npm 依赖。

```bash
npm install
npm start
npm test
```

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/` | API 信息 |
| `GET` | `/api/health` | 健康检查 |
| `GET` | `/api/app/android` | Android 更新清单 |
| `GET` | `/api/app/windows` | Windows 更新清单 |
| `GET` | `/api/status` | 服务器状态 |
| `GET`/`HEAD` | `/downloads/<file>` | APK / EXE / 便携 ZIP 下载 |

线上地址：`https://hcl.fengchunye.top`。部署说明见 [deploy/README.md](deploy/README.md)。

服务器状态列表由 `data/status-servers.json` 提供；每次 `GET /api/status` 都会按内容重新读取，保存后无需重启服务。线上文件位于 `/opt/hcm/data/status-servers.json`，格式为 `{ "servers": [...] }`，字段说明见 `src/config.mjs` 和 `deploy/README.md`。

发布 Android 更新：

```bash
npm run publish:android -- \
  --apk releases/HaiCubeLauncher-2.5.3-android.apk \
  --version-code 61 --version-name 2.5.3 \
  --notes "更新内容"
```

发布 Windows 更新：

```bash
npm run publish:windows -- \
  --exe desktop/dist/HaiCubeLauncher.exe \
  --portable-zip desktop/app/build/compose/binaries/main/app/HaiCubeLauncher.zip \
  --github-portable-url https://github.com/Fengchunye/HaiCubeLauncher/releases/download/v2.5.3/HaiCubeLauncher.zip \
  --version-code 61 --version-name 2.5.3 \
  --notes "更新内容"
```

Windows 更新清单写入 `public/windows-release.json`。`exeUrl` 和 `githubExeUrl` 现在指向单文件 EXE；`portableUrl`/`portableSha256`/`portableSize` 为内部更新包，供现有 2.0.15+ 客户端及单文件启动器内部引擎更新使用。GitHub Release 还需上传同一便携 ZIP 并用 `--github-portable-url` 写入清单；服务器下载中断或失败时更新器会回退到该 GitHub 备用源。

便携更新包来自 `:app:createDistributable` 生成的 `HaiCubeLauncher/` 目录，需将其压缩为 `HaiCubeLauncher.zip`（ZIP 顶层目录保持 `HaiCubeLauncher/`）；`:app:createDistributable` 本身只生成目录。

## 目录结构

```
android/       Android 客户端、启动内核（core/runtime）与原生模块
desktop/       Windows 桌面启动器（Compose Desktop，共享 android/engine/core）
src/           更新清单解析、服务器状态查询与热更新配置
data/          status-servers.json
public/        android-release.json、windows-release.json 与下载文件目录
deploy/        systemd、Nginx/Caddy 配置与部署文档
tests/         Node 测试
```

## 第三方组件与致谢

- 字体：Fusion Pixel（SIL OFL 1.1）。
- Windows 桌面界面：Compose Multiplatform（Apache-2.0）、JNA（Apache-2.0 / LGPL-2.1 双许可）。
- 数据来源：Mojang、Fabric、Forge、NeoForge、Modrinth API；CurseForge 模组数据通过 Millida 提供的代理接口获取。
- 图片加载：[Coil 3](https://coil-kt.github.io/coil/)（Apache-2.0）。
- 加载器图标：Fabric、Forge、NeoForge 官方素材，仅用于标识对应加载器；草方块与默认史蒂夫/艾利克斯皮肤纹理来自 [PCL](https://github.com/Meloong-Git/PCL)。
- 游戏内按键布局参照 FCL 的 MBE 键位（[FCL-Controllers](https://github.com/FCL-Team/FCL-Controllers) 控制器 `a90a5e03`，versionCode 24）。
- 启动内核：[Millida Launcher](https://github.com/millida/launcher-mobile) 的 `core`/`runtime`（GPL-3.0-only）；SDL3 胶水代码来自 SDL（zlib）。上游声明和组件来源见 [docs/upstream/millida/](docs/upstream/millida/) 与 [NOTICE](NOTICE)。

Minecraft 是其各自权利人的商标，本项目为非官方粉丝作品。

## 许可证

本项目代码采用 [GPL-3.0](LICENSE)，上游项目、字体和数据来源见 [NOTICE](NOTICE)。

# HaiCubeLauncher Windows 桌面版

HCL 的 Windows x64 桌面启动器，使用 Compose Desktop，界面包含自绘标题栏和左侧固定竖排 dock。Minecraft 安装、加载器安装、Java 运行时管理、账号逻辑和启动内核复用 [`android/engine/core`](../android/engine/core)，桌面层只负责 Windows 进程、原生 DLL、DPAPI 凭据存储和界面。

当前 Windows 版本：`2.5.3`（单文件 EXE，无需安装；Android 版当前为 `2.5.3`）。应用、标题栏和单文件启动器使用 HaiCubeLauncher 全称。

> 2.2.0 起 Windows 版改为单文件 EXE 分发，不再提供安装程序。首次运行会把内置运行环境解压到 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>`，之后直接启动。账户、令牌、皮肤缓存和运行时保存在 `%APPDATA%\HCL`；自 2.5.2 起 `settings.json`、`instances.json`、`window.json` 配置保存在 EXE 同目录的 `.hcl` 文件夹；游戏目录固定为单文件 EXE 所在目录的 `.minecraft`。
>
> 从 2.0.15 起的应用内更新继续使用便携更新包在后台替换引擎文件，不启动安装程序。2.0.14 及更早客户端第一次升级到 2.0.15 使用原有更新渠道，之后使用免安装流程。
>
> 2.3.0 起移除系统托盘和隐藏到托盘：关闭主窗口即彻底退出启动器。启动时会自动识别 EXE 同目录 `.minecraft/versions` 中的实例，同时保留手动导入。
>
> 2.4.0 起，首页实例可收藏置顶；实例设置的模组、资源包、光影包、存档分类支持打开对应文件夹，并可通过按钮或 Ctrl+V 粘贴剪贴板文件或文件夹。
>
> 2.4.0 同时修复多实例并行启动：每次启动使用独立的本地库临时目录，并按实例区分游戏日志，避免第二个实例覆盖第一个实例的 natives 而出现“创建库失败”。
>
> 2.5.0 起，Windows 分发统一为不带版本号的 `HaiCubeLauncher.exe`（内部更新包 `HaiCubeLauncher.zip`）。皮肤管理新增显示披风开关、2D 展开图 / 3D 预览切换和保存皮肤到本地；3D 渲染改为深度缓冲，修复披风穿透与拖动卡顿。
>
> 2.5.1 起，只要本次启动器会话中有 Minecraft 实例运行，首页启动胶囊左侧就会显示圆形电源按钮；点击立即结束全部运行中的游戏实例及其子进程，不会把主动停止报为异常退出。
>
> 2.5.2 起，首页实例行右侧新增垃圾桶快速删除按钮，设置 → 管理 → 首页实例删除可选择只从列表删除（默认）或删除实例文件夹；右键实例行直接进入实例设置且不改变当前选择。启动胶囊已移除箭头和版本下拉列表；全局通知统一显示在右上角，使用与启动进度卡片相同的圆角样式。
>
> 2.5.3 起，Windows 更新包下载支持断点续传、失败自动重试和大小/SHA-256 校验；服务器下载失败时还会尝试更新清单中的 `githubPortableUrl` GitHub Release 备用源。

## 功能

- **标题栏与窗口**：无系统标题栏的自绘标题栏，显示 HaiCubeLauncher 品牌和白底圆形社徽，支持拖动和最小化；关闭窗口即彻底退出启动器。启动器主窗口不提供最大化按钮或双击最大化；Minecraft 游戏窗口的启动状态在版本/全局设置中单独配置；还可以设置游戏启动后启动器保持当前状态、最小化或关闭启动器（关闭启动器不会结束游戏）。主窗口使用 Windows 11 DWM 圆角，首次启动时在工作区居中显示，之后记住上次所在位置并保存到 `desktop/window.json`。
- **单实例与自动识别**：再次启动 HCL 时会找到已运行实例的窗口，将其恢复并置于最前，第二个实例随即退出。首页自动识别 EXE 同目录 `.minecraft/versions` 中的版本（每 10 秒扫描一次），已存在的实例不会重复导入；从列表移除的版本不会被自动重新加回，但可以通过“导入实例”重新手动导入。
- **收藏置顶**：首页每个实例行在齿轮设置按钮旁有爱心收藏按钮；点击后变为实心红心并置顶显示，列表自动滚回首行；收藏与未收藏实例之间显示“未收藏”分割线。再次点击取消收藏并恢复原排序。收藏状态保存在实例记录的 `favorite` 字段中，重启后保留；首页启动胶囊已移除箭头与版本下拉列表，只显示当前选中的版本。
- **多实例并行**：支持同时运行多个实例。每次启动会创建独立的 `runtimes/natives-<uuid>` 本地库临时目录，并把版本参数中的 `natives_directory` 以及 JNA、LWJGL、Netty 的临时目录绑定到该目录；游戏退出后自动删除。HCL 游戏日志按实例写入 `logs/hcl-game-<实例ID>.log`，不再共用 `hcl-game.log`。
- **左侧 dock**：首页、账号、下载、状态、设置五页，底部显示当前账号。
- **界面动画与兼容性**：主页面、设置分类和实例分类切换使用淡入滑动动画，可在设置 → 启动器 → 外观中关闭“界面切换动画”。游戏正常退出（退出码 0）不再弹出退出码提示；从 FCL 等第三方启动器导入、版本描述缺少客户端下载信息的实例，会优先使用本地已有的合并客户端 jar。 
- **首页**：账号概览、压缩为单行的实例胶囊列表、新建实例、导入实例、右下角悬浮启动胶囊（复刻 Android 版）和实例设置入口；操作进度与全局通知统一显示在右上角，使用同一种圆角卡片样式。实例行在一行内显示名称、Minecraft 版本与加载器，带“当前”标记、爱心收藏按钮、齿轮设置按钮和垃圾桶快速删除按钮；点击实例行只选中当前版本，点击齿轮进入实例设置，点击爱心可在不改当前选择的情况下收藏或取消收藏，右键实例行也可进入设置且不改变当前选择；收藏的实例置顶。垃圾桶按设置 → 管理 → 首页实例删除中的方式执行：只从列表删除（默认，保留文件）或删除实例文件夹。启动胶囊只保留“启动”和当前版本名称，已移除右侧箭头与版本下拉列表；首次启动会自动安装游戏文件。本次启动器会话中有 Minecraft 实例运行时，启动胶囊左侧显示圆形电源按钮；点击立即强制结束所有运行中的实例及其子进程，并抑制主动结束实例的异常退出提示。首页自动识别 EXE 同目录 `.minecraft/versions` 中的实例，同时保留手动导入：导入会先打开文件夹选择器，读取所选 `.minecraft`、其上级目录或 `versions` 文件夹，解析 `versions/<版本>/<版本>.json` 并识别原版 / Fabric / Forge / NeoForge 和基础 Minecraft 版本；导入对话框支持逐项复选框、全选和清空，可一次导入多个版本。导入和自动识别的实例默认继承全局版本隔离设置：开启隔离时直接使用原有 `versions/<版本>` 文件夹（模组、配置、存档、options.txt 等）作为游戏目录，关闭时使用共享游戏目录；与其他实例统一显示和管理，不再展示“导入”标记。新建实例的版本文件、依赖库和资源安装到 EXE 同目录的 `.minecraft`，隔离数据目录位于该 `.minecraft` 下 `versions/` 中。
- **实例设置**：顶部分类包括概览、游戏设置、模组、资源包、光影包、存档和高级管理，内容区整页滚动。概览显示核心状态、启动次数、启动/安装按钮以及打开实例/存档文件夹快捷方式；游戏设置可覆盖版本隔离、游戏窗口、游戏 Java（跟随全局或指定运行时）以及版本设置；内容页显示模组、资源包、光影包和存档的真实图标，支持启用/禁用（`.disabled` 后缀）、添加、删除、多选与快捷操作。四个内容分类顶部提供“打开模组/资源包/光影/存档文件夹”与“粘贴剪贴板文件”按钮：模组可粘贴 `.jar`/`.zip` 文件，资源包和光影包还可粘贴文件夹，存档可粘贴世界存档文件夹；同名文件会替换，同名文件夹会跳过并提示。内容页获得焦点后可用 Ctrl+V 执行与粘贴按钮相同的操作。开启隔离时导入版本使用原 `versions/<版本>`，新建实例使用 `.minecraft` 下 `versions/<数据文件夹>`；关闭时未隔离实例共用 EXE 同目录 `.minecraft` 中的游戏数据目录。高级管理提供“从列表中删除”（仅移除记录、保留文件）与“删除实例文件夹”（删除隔离数据目录与版本核心文件夹，点击前显示警告；共享数据目录不删除）。
- **账号与皮肤**：添加、切换、删除离线账号；Microsoft 官方设备代码登录（自动复制一次性代码并打开 `https://www.microsoft.com/link`）；登录后自动从 Minecraft 官方档案同步皮肤和手臂模型类型（纤细/经典）。账号头像为无圆角的方形皮肤头像。皮肤管理位于账号页的二级页面，披风列表只在该页面打开时请求：按住模型拖动旋转，可切换史蒂夫/艾利克斯手臂模型、导入 PNG 皮肤、恢复默认皮肤或重新同步官方皮肤；Microsoft 账号的官方皮肤会自动同步手臂模型，导入本地皮肤并确认后会同步到该 Microsoft 账号（128/256 高清皮肤会等比缩小为 64×64/64×32 后上传），也可以在皮肤页手动重新上传本地皮肤。离线账号的本地皮肤仅用于 HCL 内的头像与 3D 预览，不会写入游戏；游戏内正版皮肤以 Microsoft 账号档案为准。Microsoft 访问令牌和刷新令牌使用当前 Windows 用户的 DPAPI 加密保存（`%APPDATA%\HCL\desktop\secrets`），启动前自动校验和续期。Microsoft 账号的皮肤页还会显示已拥有的官方披风，可切换或卸下，并在 3D 预览中显示当前披风。皮肤预览支持“显示披风”开关、“2D 展开图 / 3D 预览”切换和“保存皮肤到本地”按钮；3D 预览使用深度缓冲修复披风角度下的皮肤穿透，拖动帧会合并并临时降低渲染分辨率，拖动结束后恢复全分辨率。
- **任务控制**：进行中的游戏启动/安装、更新检查、更新下载与准备、资源下载和本地整合包导入都可在进度卡片或对话框中点 X 取消；更新弹窗的 X 只关闭弹窗，后台下载可在设置页继续查看和取消。
- **下载**：支持 Mojang 游戏版本、Fabric / Forge / NeoForge 加载器版本、Modrinth 模组/材质/光影/整合包，以及通过 Millida 代理获取的 CurseForge 模组。可按关键词搜索，并按游戏版本、加载器、分类和排序筛选；项目图标直接显示图案，不再叠加图标底色；项目详情按游戏版本分组显示版本，可选择兼容实例安装或仅下载。整合包支持 Modrinth `.mrpack`、CurseForge manifest、MultiMC/Prism 和通用 ZIP（无版本信息时可选择现有实例或新建实例）；可以把 `.zip`/`.mrpack` 拖入窗口；下载或导入前会弹出实例名称对话框，默认使用整合包名称，遇到同名实例会警告且不会自动改名；支持在整合包页导入本地文件。
- **实例**：Minecraft 版本 + Vanilla / Fabric / Forge / NeoForge 加载器；新建实例首次启动自动安装游戏文件、依赖库、资源和加载器；导入的版本直接使用 `.minecraft/versions` 中已有的版本描述启动，所需缺失文件仍会补齐。
- **Java**：自动发现 `JAVA_HOME`、系统 Java、常见安装目录和 `%APPDATA%\HCL\desktop\java`；缺少版本要求的 Java 时，从 Adoptium 下载 Windows x64 Temurin JRE，校验 SHA-256 后解压，下载失败时回退到本机可接受的 Java。设置页的 Java 页展示已检测运行时，可自动检测并手动导入 `java.exe`。
- **下载源**：官方源 / BMCLAPI 镜像；镜像失败自动回退官方源。
- **状态**：从 `{serverUrl}/api/status` 读取 HCL 服务器状态、玩家数、版本和延迟；支持添加/删除自定义服务器（地址、显示名称、备注），并直接探测在线、延迟、版本与人数。
- **内存**：可在设置中选择自动分配或手动设置。自动模式按本机物理内存的约四分之一设置游戏堆上限（四舍五入到 512 MB，限制 1–8 GB）；手动模式使用 1–16 GB 滑块。
- **更新**：设置页不再提供服务端地址编辑，改为与 Android 同款的应用更新检查：手动检查、每次打开/每天/每周/每月自动检查、每次发现新版本后显示更新弹窗、SHA-256 校验；可开启“自动下载更新包”，检测到新版本后自动准备更新包，更新后首次启动会显示更新成功提示。更新包从更新服务器下载，校验并解压到当前引擎目录旁的暂存目录；点击“重启并更新”后由内置更新助手在应用退出时替换 `app/`、`runtime/` 和引擎启动器并重新启动，失败时会尝试回滚并重启旧版本。单文件版中的引擎位于 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>`，自动更新会更新该引擎缓存；外层单文件 EXE 如需升级，请从发布页重新下载新版单文件。更新过程使用简洁进度展示，不再标出 1/2/3 步骤。
- **设置**：按游戏、Java、管理、启动器、关于分类。游戏页提供默认版本隔离、游戏窗口启动状态、游戏内存、F3 自定义信息、IP 协议偏好与进程优先级及启动游戏后的启动器可见性（保持不变、最小化、关闭启动器）；Java 页提供自动检测、手动导入和运行时列表；管理页提供首页实例删除方式、下载源和数据目录（同时显示 EXE 同目录的 `.hcl` 配置目录、用户数据目录与固定的 `.minecraft` 路径）及分别打开配置/用户数据目录的按钮；启动器页提供深色主题/强调色与应用更新；关于页显示版本信息。

## 当前范围与限制

- Windows 桌面版当前不包含 Android 版的实例重命名、崩溃日志导出和内嵌触控键位。这些功能以后可按需迁移。
- 自动更新检查在 HCL 运行期间执行，没有安装后台 Windows 服务；关闭 HCL 后不会在后台检查。
- 只在 Windows x64 上开发和验证。
- 单文件 EXE 首次启动需要解压内置引擎；之后复用 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>` 缓存。外层单文件本身需要重新下载新版，应用内更新只更新其中的引擎缓存。
- Microsoft 完整登录需要真实的 Microsoft/Minecraft 正版账号；设备代码申请、DPAPI 存取、官方皮肤同步和令牌刷新代码已实现，但自动测试环境无法完成真实账号的端到端登录，发布前应使用具备 Java 版授权的账号人工登录一次。
- 旧版本 Minecraft 的兼容性随版本而异；游戏安装与启动复用 Android 版内核的能力。

## 构建与运行

要求：

- Windows 10/11 x64
- JDK 17 或更新版本（完整 JDK；打包时需包含 `jmods`；已验证 JDK 25）
- 首次构建需要网络下载 Gradle 依赖

```powershell
cd desktop
.\gradlew.bat :app:run
```

界面使用 Compose Desktop。配置文件始终位于启动器 EXE 目录的 `.hcl`；用户数据默认位于 `%APPDATA%\HCL`。开发时可用 `HCL_DESKTOP_HOME` 指定用户数据目录，并用 `HCL_DESKTOP_EXE_DIR` 指向隔离的启动器目录（其下会创建 `.hcl` 配置目录）：

```powershell
$env:HCL_DESKTOP_HOME = "D:\HCL-Desktop-Data"
.\gradlew.bat :app:run
```

开发时可使用 `HCL_DESKTOP_SERVER_URL` 临时覆盖固定的更新/状态服务地址；正式版本不向用户显示服务端地址设置。更新助手的原目录替换逻辑可在开发测试中用 `HCL_DESKTOP_UPDATE_TARGET` 指向一个临时安装目录进行验证。

## 打包

> 打包注意：Windows 上的 `jlink` / `jpackage` 在读取含非 ASCII 字符的输出路径时会失败（本项目遇到的是 jlink 报“目录已存在”/路径解析异常）。`run` 和普通编译不受影响；如果仓库所在路径包含中文，请先把 `desktop/`、`android/engine/core/` 和 `android/engine/processors/` 复制到纯 ASCII 路径（例如 `C:\HCL`）再执行下面的打包命令。

生成便携应用目录：

```powershell
.\gradlew.bat :app:createDistributable
```

产物位于 `app/build/compose/binaries/main/app/HaiCubeLauncher/`。自动更新仍使用该目录生成的便携 ZIP（顶层目录保持 `HaiCubeLauncher/`），作为服务器的内部更新包：

```powershell
Compress-Archive -Path .\app\build\compose\binaries\main\app\HaiCubeLauncher -DestinationPath .\app\build\compose\binaries\main\app\HaiCubeLauncher.zip -Force
```

生成单文件 EXE：

```powershell
..\scripts\build-windows-single-exe.ps1 `
  -AppImageDir .\app\build\compose\binaries\main\app\HaiCubeLauncher `
  -Version 2.5.3 `
  -OutputExe .\dist\HaiCubeLauncher.exe
```

构建脚本使用 Windows 的 .NET Framework 4.x C# 编译器和 `desktop/single-exe/Program.cs`，把 app image 压缩后嵌入单个 EXE。引导器首次运行会解压到 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>`，并把外层 EXE 所在目录通过 `HCL_DESKTOP_EXE_DIR` 传给 Java 程序，确保 `.minecraft` 固定在外层 EXE 旁边。

`targetFormats(TargetFormat.Exe)` 和 `packageExe` 安装器目标已移除，不再需要 WiX；发布产物只有单文件 EXE，不再提供安装程序。

## 数据布局

启动器配置保存在 **EXE 所在目录的 `.hcl` 文件夹**，配置随启动器目录整体迁移：

```
<EXE 所在目录>/.hcl/settings.json          全局设置（主题、Java、首页实例删除方式等）
<EXE 所在目录>/.hcl/instances.json         实例记录与收藏状态
<EXE 所在目录>/.hcl/window.json            上次关闭/移动时的窗口位置（Dp）
```

账户信息与运行时数据保存在当前 Windows 用户目录的 `%APPDATA%\HCL`（可用 `HCL_DESKTOP_HOME` 覆盖用户数据根目录，但不改变启动器旁 `.hcl` 配置目录的位置）：

```
desktop/accounts.json                          账号列表
desktop/secrets/                               DPAPI 加密的令牌文件
desktop/skins/                                 官方皮肤与本地导入皮肤的头像缓存
desktop/capes/                                 官方披风纹理缓存
desktop/java/                                  自动下载的 Temurin JRE
desktop/cache/                                 下载缓存与更新暂存
desktop/logs/                                  启动器日志
desktop/single-instance.lock / .pid            单实例文件锁与当前实例 PID
instances/<id>/                                2.0.17 之前由 HCL 自建实例使用的旧目录，保留用于兼容
<EXE 所在目录>/.minecraft/logs/hcl-game-<实例ID>.log  按实例区分的 HCL 游戏日志
<EXE 所在目录>/.minecraft/runtimes/natives-<uuid>/   每次启动独立的本地库临时目录（退出后清理）
<EXE 所在目录>/.minecraft/                         固定的 Minecraft 根目录：新建实例的版本文件、依赖库与资源
<EXE 所在目录>/.minecraft/versions/<版本>/        导入版本的文件及其开启隔离时的游戏数据
<EXE 所在目录>/.minecraft/versions/<数据文件夹>/  新建实例开启隔离时的游戏数据（数据文件夹名由实例名派生）
```

从 2.5.1 及更早版本升级时，首次启动会把旧的 `%APPDATA%\HCL\desktop` 下的 `settings.json`、`instances.json`、`window.json` 自动移动到启动器旁 `.hcl`；账号列表、DPAPI 令牌、皮肤/披风缓存、Java、缓存和日志保持原位。设置页的“管理 → 数据目录”会同时显示 `.hcl` 配置目录和用户数据目录，并提供各自的打开按钮。

实例安装路径不再可配置。新建实例、导入目标以及版本隔离关闭时未隔离实例的共享游戏数据固定使用 EXE 同目录的 `.minecraft`（包括 `saves`、`mods`、`config` 与 `options.txt`）；如果该目录不可写，会提示无法创建游戏目录。已有实例和导入版本保留各自记录的原游戏目录。开启隔离的导入实例使用原有 `versions/<版本>`，新建实例使用 `.minecraft/versions/<数据文件夹>` 作为游戏数据目录。

单文件 EXE 的运行环境不在 `.minecraft` 中：引导器首次运行会把内置 app image 解压到 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>\`，之后复用该缓存。引导器通过 `HCL_DESKTOP_EXE_DIR` 告诉 Java 程序外层 EXE 的位置，因此游戏目录仍是外层 EXE 旁的 `.minecraft`。

实例设置的“从列表中删除”会移除 HCL 记录但保留文件；对位于 EXE 同目录 `.minecraft` 的版本，还会把版本文件夹名记录到 `settings.json` 的 `ignoredAutoImportVersions`，避免自动识别立即把它加回来；“删除实例文件夹”会删除该实例的隔离数据目录和版本核心文件夹，共享数据与外部 `.minecraft` 不会被删除。手动“导入实例”可以重新导入被忽略的版本。

## 验证记录

通过真实安装、真实启动和窗口截图验证：

- Minecraft 1.20.1：Vanilla、Fabric 0.20.1、Forge 47.4.29、NeoForge 1.20.1-47.1.106
- Minecraft 1.8.9：Vanilla、Forge 11.15.1.2318（Java 8 路径）
- 自动发现 Java 8/17/21/25；Adoptium API 与 Temurin 17 JRE 的 HTTP/1.1 重试下载和 SHA-256 校验
- 设备代码申请（Client ID 使用 HCL 已获批准的公共客户端）、Mojang session profile 皮肤同步、DPAPI 加解密
- 左侧 dock、账号、创建实例、版本选择、进度提示和启动后写入游戏日志
- 自绘标题栏拖动、最小化、关闭和窗口缩放；无最大化按钮/双击最大化；窗口圆角；首次启动居中并记住窗口位置；白底圆形图标；方形头像
- `.minecraft` 检测与实例导入，导入实例保留原文件夹，移除后仍可使用；通过一个只在导入的 `.minecraft` 中运行的测试版本验证直接启动路径
- 深色/浅色主题切换与强调色切换（卡片和页面背景随强调色变化）
- 自动/手动内存模式、手动滑块、设置页应用更新检查卡片与自动检查频率
- 2.0.12 便携版（`HaiCubeLauncher.exe`）在独立数据目录中验证下载页：Fabric 加载器版本列表、Modrinth 模组搜索/详情/筛选、Sodium 0.8.15 安装到 Fabric 1.21.1 实例，以及本地 `.mrpack` 的模组下载与覆盖文件写入
- 2.0.12 EXE 安装程序通过独立测试产品验证：桌面/开始菜单快捷方式选项同时出现并默认勾选、安装后两处快捷方式均创建、卸载后清理；最终安装文件名为 `HaiCubeLauncher-2.0.12.exe`
- 2.0.13 便携版（独立数据目录）验证：导入实例的复选框、全选/取消全选、单项选择和批量导入；实例列表不再显示“导入”标记；设置页的实例文件夹路径和“从路径导入所有实例”按钮可导入剩余版本并跳过已有版本
- 2.0.13 安装程序构建通过：EXE 图标为白底圆形社徽；WiX 安装向导使用同主题的横幅、欢迎和完成画面；安装包名称与版本为 `HaiCubeLauncher-2.0.13.exe`
- 2.0.14 便携版（独立数据目录）验证：首页显示单行实例胶囊、当前实例高亮、设置/删除按钮和右下角启动胶囊；实例设置页显示游戏核心状态、内容分类、模组的启用/禁用状态、文件大小与删除按钮；内容管理核心（枚举、导入扩展名校验、`.disabled` 重命名、删除、存档目录过滤）通过独立测试；关闭窗口后进程保持运行且窗口隐藏（系统托盘已安装）；下载页项目图标去掉底色。设置页的区块标题改为“实例安装路径”。
- 2.0.14 Windows EXE 构建通过，名称为 `HaiCubeLauncher-2.0.14.exe`；EXE 图标为白底圆形社徽，文件产品版本为 2.0.14。
- 2.0.15 桌面开发构建（独立数据目录）验证：账号页内嵌 3D 皮肤面板并截图核对，拖动可旋转模型；3D 渲染器覆盖正面、侧面、背面、俯视和 Alex 细臂；皮肤导入、恢复默认和史蒂夫/艾利克斯模型切换通过独立逻辑测试；托盘右键自绘菜单实测弹出与点击外部关闭；更新弹窗已移除 1/2/3 步骤；更新下载、校验、暂存和控制器状态转换通过独立冒烟测试，内置更新助手脚本在独立目录完成 `app/`、`runtime/` 和启动器替换并启动新版本。`npm test` 22/22；Android 2.0.15 APK（versionCode 49）、Windows 2.0.15 便携 ZIP 与 EXE 构建通过。
- 2.0.16 构建验证：`npm test` 22/22；桌面 `:app:compileKotlin`、Android `:app:assembleRelease`（versionCode 50）和 Windows 2.0.16 EXE / 便携 ZIP 构建通过；隔离/共享数据目录解析、设置和实例新字段序列化通过独立探针；窗口最大化辅助的窗口枚举回调冒烟通过。真实 Microsoft 账号的本地皮肤上传、真实 Minecraft 启动后的最大化/全屏窗口状态，以及新皮肤页/设置页的界面截图尚未在本轮验收。
- 2.0.17 路径修复验证：用现有 9 个导入实例的数据副本执行只读探针，确认隔离游戏目录均解析到原 `.minecraft/versions/<版本>`，并能枚举版本文件夹里的模组；用临时安装路径验证新建实例的游戏根目录为设置路径、数据目录为 `versions/<实例名>` 且重名自动加后缀；删除实例不再删除版本文件夹。`npm test` 22/22；Windows 2.0.17 EXE / 便携 ZIP 与 Android 2.0.17（versionCode 51）构建通过。未实际启动 Minecraft 进行端到端验收。
- 2.1.0 构建验证：`npm test` 22/22；桌面 `:app:compileKotlin` 与 Android `:app:compileDebugKotlin` 通过；Windows 2.1.0 EXE / 便携 ZIP 与 Android 2.1.0（versionCode 52）release APK 构建通过，APK 版本/签名与 Windows 产品版本已核对；Millida CurseForge 代理搜索接口实测返回 HTTP 200。新设置页/实例页的实际窗口交互、进程优先级、F3 自定义信息、官方披风账号切换、ZIP 拖入与命名对话框，以及 Android 的分享/ZIP 导入仅完成编译验证，尚未在真实输入与账号环境中做端到端验收。
- 2.1.1 构建验证：`npm test` 22/22；桌面 `:app:packageExe` / `:app:createDistributable` 与 Android `:app:assembleRelease` 通过；Windows 2.1.1 EXE / 便携 ZIP、Android 2.1.1（versionCode 53）release APK 构建通过，APK 版本/签名与 Windows 产品版本已核对。3D 披风模型通过离线多角度渲染对照验证。侧栏置顶、Java 选择、关闭/启动后行为、真实内容图标和紧凑输入框仅完成编译与逻辑验证，尚未在真实窗口中逐项点击验收。
- 2.1.2 构建验证：`npm test` 22/22；`android/engine/core` 新增回归测试（`gradlew :core:test`）通过，验证缺少 client 下载信息的版本描述会使用本地合并客户端 jar、缺失 jar 时仍报错；桌面 `:app:packageExe` / `:app:createDistributable`（JDK 25）与 Android `:app:assembleRelease` 通过；Windows 2.1.2 EXE / 便携 ZIP 与 Android 2.1.2（versionCode 54）APK 构建通过，版本和签名已核对。动画开关与 FCL 实例的真实窗口启动仍需实际验收；2.1.1 中同一实例的启动错误已定位为版本描述缺少 `downloads.client`。
- 2.2.0 构建验证：`npm test` 22/22；桌面 `:app:compileKotlin` / `:app:createDistributable`（JDK 25）通过，`:app:tasks --all` 中不再有 `packageExe` / `packageReleaseExe`；单文件 EXE 2.2.0（118,987,264 bytes）构建通过，产品版本为 2.2.0；在独立引擎根目录运行 `--extract-only` 成功解压 app image，用桩引擎验证引导器传递外层目录与引擎工作目录，并用 Java 探针验证 `HCL_DESKTOP_EXE_DIR` 与 Compose resources 回退都解析到对应 `.minecraft`；内部更新 ZIP 构建通过。设置页布局变化、真实窗口启动和游戏启动尚未做界面验收。
- 2.3.0 构建与运行验证：`npm test` 22/22；桌面 `:app:compileKotlin` / `:app:createDistributable`（JDK 25）通过；单文件 EXE 2.3.0（118,967,808 bytes，SHA-256 `1acc6ee97aba21c00343ca8be416d094c8be968157608e7ea0c06c2fd3a9b9a0`）构建通过。在独立 `HCL_DESKTOP_HOME` / `HCL_DESKTOP_EXE_DIR` 环境中启动单文件 EXE：自动导入 `.minecraft/versions` 的两个测试版本，运行期间新增的第三个版本在下一轮扫描（10 秒内）被识别，重启后不重复；从列表移除并写入 `ignoredAutoImportVersions` 的版本不会被自动重新导入；旧设置 `launcherVisibility = hide` 迁移为 `minimize`。单实例验证：最小化已有窗口后再次启动，第二个包装器和引擎进程均退出、已有窗口恢复且成为前台窗口，PID 文件保持不变；关闭测试窗口后引擎及其 jpackage 父进程全部退出。单文件引导器改为原生 `CreateProcessW` 启动子进程，避免 .NET Framework 在环境同时包含 `NO_PROXY`/`no_proxy` 时 `ProcessStartInfo.EnvironmentVariables` 抛异常。未实际点击手动导入 UI，也未启动游戏。
- 2.4.0 构建与运行验证：`npm test` 22/22；桌面 `:app:compileKotlin` / `:app:createDistributable`（JDK 25）通过；单文件 EXE 2.4.0（118,993,920 bytes，SHA-256 `505334179b28d993a3e5b3adfc9ebe79a4bdd1e2c7485d21f58caf0da8683a8c`）构建并启动通过。在独立 `HCL_DESKTOP_HOME` / `HCL_DESKTOP_EXE_DIR` 中运行 app image：点击首页第二行爱心后 1.20.6 置顶并显示实心红心，`favorite=true` 持久化且重启后仍置顶，当前选择不被爱心按钮改动；取消收藏后恢复原排序。点击“打开模组文件夹”打开 Explorer 到对应 `versions/1.20.6/mods`。模组、资源包、光影包、存档四分类均显示“打开…文件夹”和“粘贴剪贴板文件”按钮；用资源管理器文件清单验证模组 `.jar` 按钮粘贴及 Ctrl+V、光影 `.zip` 切到分类后直接 Ctrl+V、资源包文件夹粘贴、存档文件夹递归复制；再次粘贴同名存档文件夹被跳过并提示，目标文件未改动。单文件 EXE 在独立引擎根目录解压 2.4.0 并显示窗口，关闭后进程退出。另用 Java 探针分别以两个不同的 natives 目录构造 LaunchSpec，验证 JNA、LWJGL、Netty 的临时目录参数各自绑定到对应目录且不回落到共享 runtimes；不传入目录时仍保留旧默认。未实际同时启动两个 Minecraft 游戏进程，未启动游戏。
- 2.5.0 构建与运行验证：`npm test` 22/22；桌面 `:app:compileKotlin` / `:app:createDistributable`（JDK 25）通过；无版本号单文件 `HaiCubeLauncher.exe`（119,029,760 bytes，SHA-256 `b05f384ed203c593e12d8778aa504466678fad6503527f42acf639c86f920577`）与内部更新包 `HaiCubeLauncher.zip`（118,902,448 bytes，SHA-256 `c592a1fff1cdcc856dc3121cfd04dcd0d4d55d65b482ae746418342f1307529a`）构建通过，产品版本 2.5.0。使用现有 HCL 数据副本在独立 HOME 中验证：列表滚到底部收藏最后一个实例后自动回到首行，并显示收藏行与“未收藏”分割线；皮肤页显示 Aurora 披风，关闭“显示披风”后披风隐藏、重新打开后恢复，切到“2D 展开图”显示当前皮肤纹理且按钮变为“3D 预览”，点击“保存皮肤到本地”打开 PNG 保存对话框并成功导出（导出文件与当前皮肤一致）；加载后实际窗口拖动可旋转。深度缓冲渲染与旧画面按多组 yaw / pitch（含 yaw 180°、pitch -20°）对照，消除了背部衣物透出披风的问题；450×585 渲染基准约 4.0 ms/帧、279×363 拖动帧约 1.8 ms/帧，拖动用 conflate 的最新帧 worker。最终 `HaiCubeLauncher.exe` 在独立引擎根目录解压 2.5.0 并显示、关闭退出通过。未启动游戏。
- 2.5.1 构建与运行验证：`npm test` 22/22；桌面 `:app:compileKotlin` / `:app:createDistributable`（JDK 25）通过；单文件 `HaiCubeLauncher.exe`（119,038,464 bytes，SHA-256 `9ed4235a4b5075aacdce83388ec553e0085437d5cbe606b57c7d21a882f4b7b6`）与内部更新包 `HaiCubeLauncher.zip`（118,911,027 bytes，SHA-256 `f4272843bf541e43e2ef3584c0e40dd5e3a6f437281501a2cd94a15b18e57305`）构建通过，产品版本 2.5.1。独立进程探针验证 RunningGameTracker：两个同时运行的伪游戏进程被同时强制结束、子进程树随父进程一起结束、主动停止与自然退出可以区分、计数从 2 回到 0 且自然退出不会被误判为主动停止；最终单文件 EXE 在独立引擎根目录解压 2.5.1、启动、显示并关闭退出通过。为确认布局，用现有数据的隔离副本临时注入 2 个运行实例构建预览，截图核对启动胶囊左侧的圆形电源图标按钮；最终产物已恢复为 controller 的实际 StateFlow 计数并重新构建。未在本机实际启动 Minecraft 游戏进程。
- 2.5.2 构建与运行验证：`npm test` 22/22；桌面 `:app:compileKotlin` / `:app:createDistributable`（JDK 25）通过；单文件 `HaiCubeLauncher.exe`（119,043,584 bytes，SHA-256 `6c047f28ee78c76ac5701bd04de61bb376a8aa9cc3a316905e0c8db4b2361839`）与内部更新包 `HaiCubeLauncher.zip`（118,916,171 bytes，SHA-256 `93e2be1fb80e00a0dfb38908cd7b59aa2b68682549408b3ad8fe16800ac9be27`）构建通过，产品版本 2.5.2。隔离数据副本的窗口验证：默认 `instanceDeleteMode=list_only`，点击首页垃圾桶后实例记录从 13 降至 12、模拟版本文件夹保留；在设置 → 管理选择“删除实例文件夹”后设置写入 `delete_folder`，再次点击垃圾桶后记录从 12 降至 11、模拟版本文件夹被删除；右键首页实例进入对应实例设置而 `selectedInstanceId` 保持不变；左键点击实例行可选中版本，齿轮按钮会选中该实例并进入设置；点击爱心后右上角出现与启动进度卡片同款的圆角通知，启动胶囊已只剩“启动”和当前版本名称（无箭头与列表）；最终单文件 EXE 在独立引擎根目录解压 2.5.2、启动、显示并关闭退出通过。Android `:app:compileDebugKotlin` 与 `:app:assembleRelease` 通过；APK 版本 2.5.2（versionCode 60）、大小 22,639,066 bytes、SHA-256 `61ee8bcbc304669e43abebebf9aa5836783a44d1c669d2683cdc05daf5e31c92`，签名证书与 2.1.2/2.5.0/2.5.1 一致。Android 收藏、行点击选中、齿轮进设置、启动胶囊精简与右上角通知通过编译/构建验证；当前没有连接的模拟器或真机，未做 Android 实机 UI 冒烟。 配置/账户目录拆分验证：独立 `DesktopStore` 探针确认旧 `%APPDATA%\HCL\desktop` 中 settings.json / instances.json / window.json 首次启动迁移到启动器目录 `.hcl`、旧配置文件移除，accounts.json、secrets、skins、cache 等保留在用户目录并可正常加载；隔离 app image 与最终单文件 2.5.2 EXE 实测迁移后 `.hcl` 三份配置存在、旧配置消失、`.minecraft\versions\1.21.4` 仍被自动识别，设置 → 管理 → 数据目录显示 `.hcl` 配置目录、用户目录和 `.minecraft` 路径
- 2.5.3 构建与运行验证：`npm test` 22/22；桌面 `:app:compileKotlin` / `:app:createDistributable`（JDK 25）通过；单文件 `HaiCubeLauncher.exe`（119,046,144 bytes，SHA-256 `e0ace816e6ce53a5ded323f2a6f8706429dab66861a80733a8b9e0432520e4bd`）与内部更新包 `HaiCubeLauncher.zip`（118,918,459 bytes，SHA-256 `2842ad08b68eea3034c9ed96c73ace9427d5576664918c1bbd86753660b8f601`）构建通过，产品版本 2.5.3。更新下载器回归探针：本地 mock HTTP 服务先对首次请求返回 200、下一请求按 Range 返回 206，各发送 256 KiB 后主动断开；下载器分别发出 `Range: bytes=262144-` 与 `Range: bytes=524288-` 续传，最终 SHA-256 校验通过、进度到 1.0 且 `.part` 清理；另一探针让主 URL 返回 404，下载器使用清单中的 `githubPortableUrl` 备用源成功下载并通过校验；Downloader.shared 的原请求 `20s connect / 60s read` 超时仍由自动重试覆盖。另外对线上 2.5.2 的完整便携 ZIP 做了 200 秒完整 GET，118,916,171 字节且 SHA-256 为 `93e2be1fb80e00a0dfb38908cd7b59aa2b68682549408b3ad8fe16800ac9be27`，确认服务器源文件完好；更新清单 2.5.3 已带 `githubPortableUrl` 备用源。Android `:app:assembleRelease` 重试通过；APK 版本 2.5.3（versionCode 61）、大小 22,639,070 bytes、SHA-256 `0aa441b53bd7c4d3aaa741ef2e7dfc44d852b14a734ab0f413bac7cb81f70e0c`，V2 签名证书与旧版一致。Android 本版只同步版本号，未做模拟器/真机 UI 冒烟。

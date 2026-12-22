# 启动引擎移植方案（当前采用 Millida core/runtime）

目标：保留 HCL 当前的自有界面（首页实例、账号、下载、设置），在此基础上接入真正能启动 Minecraft Java 版的开源引擎。许可证已切换为 GPL-3.0-only。

## 当前采用的引擎

仓库：<https://github.com/millida/launcher-mobile>（GPL-3.0-only）

选择原因：它没有把启动逻辑耦合在 Compose 界面里，而是拆成了适合复用的模块：

- `core/`：纯 Kotlin/JVM 逻辑，负责版本解析、文件/资源安装、账户（含离线账户）、启动参数、运行时清单与校验。
- `runtime/`：Android Library + C/C++，负责 JVM 原生宿主、EGL/GL 桥接、输入队列、保持运行的前台服务；提供 `GameRunner`、`GameSurfaceView` 等入口。
- `bridge/`、`processors/`：LWJGL/GLFW 桥接 jar、Forge/NeoForge 安装处理器驱动。
- `app/`：上游自己的 Compose 界面，本项目不使用；HCL 保留自己的页面。但上游界面下面的窗口层实现（`PackRuntime`、`PackInputSink`、`SdlHost`、`SdlInputSink`、`TapTargetFile`、`GameGuards`、`GameTouchArea` 等）与桥接包装（`ZLBridge`、`LoggerBridge`、`ZLNativeInvoker`、`VMLauncher`、`CallbackBridge`）已移植到 HCL 应用模块；SDL3 的 `org.libsdl.app` Java 胶水类也一并接入。

上游的 Java 运行时、渲染器和桥接组件不随源码提交，而是通过 runtime manifest 下载并按 SHA-256 校验。当前上游清单地址为 `https://launcher-storage.millida.net/mobile/runtime/manifest.json`；在 HCL 正式发布前必须改为 HCL 自建的运行时清单/文件源（或明确评估后保留上游地址），并保留上游的 THIRD-PARTY 与 runtime_sources.json 声明。

## 已完成

- 引入 `engine/core`、`engine/runtime` 与 `engine/processors` 三个 Gradle 模块（`:core`、`:runtime`、`:processors`）。
- `:core` 以 Kotlin 2.4.21 编译通过。
- `:runtime` 的 Kotlin 与 NDK C++（arm64-v8a）编译通过，生成 AAR。
- 保留上游许可证、THIRD-PARTY、TRADEMARK 和 runtime_sources.json 到 `docs/upstream/millida/`，并更新 `NOTICE`。
- app 已依赖 `:runtime`，并新增独立 `:game` 进程的 `GameActivity`：
  - 直接使用 HCL 现有实例目录作为游戏文件 `GameLayout`（因此无需迁移实例文件布局）；
  - JRE、bridge 和渲染器另存在应用内部共享目录 `files/engine` 中。Android 链接器禁止 Java 进程从 `/storage/emulated/0/Android/data/...` dlopen 原生库，因此运行时不能在实例外部目录里；
  - 启动时用 `GameInstaller` 补齐版本/客户端/依赖库/资源，用 `RuntimeInstaller` 下载 JRE、bridge 和渲染器；
  - Fabric 实例通过 Millida `MetaLoaderInstaller` 安装 profile（版本 ID 形如 `1.18.2-fabric-0.20.1`）和加载器依赖，再走同一条启动链路；
  - Forge/NeoForge 实例通过 `ForgeFamilyInstaller` 安装加载器：下载安装包与依赖库，运行处理器，然后从生成的 profile 解析启动参数（`ForgeLaunch`）。处理器驱动来自 `:processors` 模块并作为 APK 资源打包；`GameActivity` 启动独立 `:installer` 进程中的 `ForgeProcessorService`，由该进程用已安装 JRE 运行 Java 方式执行处理器，主进程轮询进度/状态文件；`jobOf` 的路径白名单同时接受应用内部存储与外部文件目录，以适配 HCL 的实例布局；
  - Forge/NeoForge 首次启动会检查所基于的 Minecraft 版本文件并安装加载器，之后安装生成的 Forge profile；安装成功后把加载器、Minecraft 版本、加载器版本和 profile 版本写入实例目录的 `.hcl-loader-profile.txt`。下次启动只有在标记匹配、profile 可解析且所有 `produced` 处理器产物仍存在时才复用，否则重新安装加载器；`GameActivity` 在缓存命中时跳过 `:installer` 服务并直接进入游戏文件检查；
  - 用 `OfflineAuth` 构造离线 session、`LaunchSpecBuilder` 生成参数，改用运行时包自带的 ready-made 窗口层（`PackRuntime` + `VMLauncher`），由它在应用的 `:game` 进程里创建 JVM 并接管 EGL 窗口；`GameRunner` 自有窗口层保留在 runtime 模块中但不再用于 HCL 启动；
  - 为 JVM 参数补上 `-Djava.library.path`，使运行时包的 GLFW 类能通过 `System.loadLibrary("pojavexec")` 找到原生桥接；
  - 触摸控制：`GameTouchArea` 负责触屏视角、菜单光标、热键栏点击和触屏攻击；HCL 的 Compose 叠加层按 FCL 的 MBE 键位布局实现：左下十字方向键（W/A/S/D，支持组合斜向）、跳跃/潜行/疾跑/攻击/使用按钮、底栏背包/切换副手/丢弃、左上角 Esc，右上角相对鼠标/绝对鼠标切换按钮；顶部“布局”按钮进入编辑模式，可拖动主要控件并保存位置，支持复位 MBE 默认布局。MBE 的辅助面板、聊天与命令界面未复制；`GameActivity` 在首帧前后按运行时包相同节奏 arm 输入队列并同步窗口尺寸；游戏抓取鼠标时自动切换相对/绝对鼠标模式，也可手动切换；系统返回键在游戏中发送 Esc，游戏未运行时才退出 Activity；旧版世界内自动切换、摇杆移动与视角手势已在模拟器上验证；
  - 接入 SDL3 窗口层：当版本需要 SDL 窗口时，`GameActivity` 通过 runtime manifest 下载 SDL3 组件（`RuntimeInstaller.installSdl`），把 `InstalledSdl` 传给 `PackRuntime`；新增 Millida 的 `SdlHost`/`SdlInputSink` 和 `org.libsdl.app` Java 胶水类；HUD、游戏表面和返回键共用一个委托 `GameInputSink`，在 SDL3 与 GLFW 之间切换；SDL 库与 PackRuntime 的 GLFW 库一样在 Android 17 的 `System.load` 前设为只读；SDL3 版本（Minecraft 26.3+）现在可以进入启动路径，但仍属实验、待真机验收；
  - 目前放行原版（Vanilla）、Fabric、Forge 与 NeoForge 实例，包含 GLFW 与 SDL3 版本；
  - 通过 `nativeLibraryDir` 判断应用实际加载的 ABI，仅允许 arm64-v8a 启动；Java 8 版本（一般为 1.16.5 及更早）已放行，由 `PackRuntime` 的旧窗口兼容层和运行时清单中的 JRE 8 启动；首次准备会预下载 JRE 8，旧实例仍可能因版本/加载器差异无法启动，需真机逐项验收；
  - 错误时显示原因；退出游戏 Activity 时结束 `:game` 进程，避免重复创建 JVM；游戏运行中系统返回键发送 Esc，不直接结束游戏；
  - 启动器的保活前台服务已通过 manifest 覆盖到 `:game` 进程（否则 Android 15 会因服务未及时确认前台而杀死启动器进程）。
- JDK 25 下 app 依赖 runtime 的 debug APK 已构建成功。

验证进展：

- 在带 ARM 原生转译（libndk_translation）的 x86_64 Android 15 模拟器上，把 debug APK 限制为仅 arm64 原生库后，应用以 arm64 进程运行；`GameActivity`、游戏文件安装、运行时组件下载、Surface 绑定与 `GameRunner` 启动链路均已执行，JVM 从内部存储加载成功，并实际调用了旧版游戏的主类；
- 该旧版实例随后暴露出自家窗口层/Java 8 的不兼容（Java 17 编译的 GLFW bridge、旧版原生窗口库依赖等），因此 alpha.8 起明确阻止 Java 8 版本启动，待移植 Millida 原生窗口层后再支持；
- alpha.7 的运行时存放在外置应用目录会导致链接器拒绝加载；本轮已迁移到内部共享目录并验证 JVM 可从那里加载。
- 对 Minecraft 1.18.2（Java 17）与 Fabric 0.20.1 继续验证：引擎成功下载游戏文件、写入 Fabric profile（`versions/1.18.2-fabric-0.20.1/`）与 Fabric 库，并加载了 JRE 21 的 `libjvm.so`。随后在 **ARM 转译环境**下，JVM 初始化原生 stub 时崩溃（`MacroAssembler::zero_dcache_blocks`，`guarantee(val < (1ULL << nbits))`）。用测试专用参数 `-XX:-UseBlockZeroing`（及 `-XX:-UseCompressedOops`）越过该崩溃后，原来的自定义 GLFW 桥接层在 `glfwInit` 前报出 `NoSuchMethodError`（`GLFWVidMode$Buffer.position` 返回类型与 Minecraft 1.18.2 使用的 LWJGL 不一致）；这说明自有 Java 17 窗口层不适合作为默认路径；
- **2026-12 本轮结果**：把启动切到运行时包自带的 ready-made 窗口层（`PackRuntime`）后，修复了 VMLauncher 的 JLI 查找、`java.library.path`、JVM 环境传递和 ARM 转译下的进程创建问题，在同一个 Android 15 / x86_64 + ARM 转译模拟器上把 **Minecraft 1.18.2 + Fabric 0.20.1 启动到标题画面**；标题左下角显示 Minecraft 1.18.2 / HCL / Fabric。测试构建使用了以下**仅针对 ARM 转译环境的临时补丁，均未提交到正式源码**：
  - JVM 参数 `-XX:-UseBlockZeroing`、`-XX:-UseCompressedOops`，绕过转译环境下 JVM stub 初始化崩溃；
  - 去掉 `-Djdk.lang.Process.launchMechanism=FORK`，避免转译环境下 OSHI 的系统探测卡在 `ProcessImpl.forkAndExec`；
  - 把 arm64 的 `libz.so` 放入 JRE 的 `lib/` 并用 `System.load` 预加载 `libjli.so`，解决模拟器系统 `lib64` 为 x86_64、arm64 转译进程找不到 arm64 `libz` 的问题；
  - 通过临时 arm64 JNI 辅助库把启动器设置的 `MILLIDA_RENDER`、`LD_LIBRARY_PATH` 等环境变量写入转译后的 arm64 libc 环境，绕过 `Os.setenv` 只作用于 x86_64 宿主 libc 的问题。
  以上补丁不需要预期出现在真实 arm64 设备上，但意味着当前“到标题画面”的验收还不能替代真机验收。进入标题画面时可见非致命的 JNA/narrator 版本冲突（游戏 JNA 5.10.0 期望 native 6.1.2，而运行时包带的是 7.0.2），游戏仍继续加载并进入标题界面。
- **2026-12 触摸控制验收（alpha.11 工作）**：在同一模拟器测试构建上，Minecraft 1.18.2 + Fabric 已通过触摸光标点击标题画面的 Singleplayer 并进入 Create New World；左上角按钮可在光标/视角模式间切换，视角模式显示虚拟摇杆和动作键；HUD 的 Esc 按钮和系统返回键都返回到了标题画面；HUD 的攻击按钮点击了游戏当前光标位置（聚焦了 New World 输入框）。新建世界进入“Preparing for world creation”后，按 ARM 转译模拟器的生成速度，本轮没有等到世界完全生成，因此**世界内摇杆移动、跳跃/攻击手感、鼠标自动抓取的完整流程尚未验收**。
- **2026-12 Forge 验收（alpha.12 工作）**：在同一模拟器测试构建上，将 1.18.2 实例的加载器改为 Forge 40.2.0 后启动。`GameActivity` 下载运行时与 Forge 库，安装 70 项依赖并运行 5 个处理器步骤；安装日志以 `[millida] session end: net.millida.launcher.processors.ProcessorDriver.main returned normally` 结束；随后出现 `Launching target 'forgeclient'`、`Forge mod loading, version 40.2.0`、`MinecraftForge v40.2.0 Initialized`，并进入显示 `Forge 40.2.0 / Minecraft 1.18.2 / 2 mods loaded` 的标题画面，HCL 触摸 HUD 同时可见。处理器进程也使用了模拟器专用 JVM 参数。此次测试没有在空白实例目录上从零下载基础版本。
- **2026-12 NeoForge 冷启动与缓存验收（alpha.13 工作）**：在模拟器测试构建上新增一个完全空白的 Minecraft 1.20.1 实例，加载器选择 NeoForge 47.1.106。首次启动时应用下载基础游戏文件、NeoForge 安装包和依赖库，运行处理器进程；`install-neoforge-1.20.1-47.1.106.log` 以 `[millida] session end: net.millida.launcher.processors.ProcessorDriver.main returned normally` 结束，游戏日志出现 NeoForge 初始化，加载屏幕底部显示 `1.20.1-47.1.106`，随后进入带 HCL 触摸 HUD 的标题/首次引导画面。实例目录生成 `.hcl-loader-profile.txt`，内容为 `NeoForge / 1.20.1 / 1.20.1-47.1.106 / neoforge-1.20.1-47.1.106`。第二次启动时 `:installer` 进程没有出现、标记文件 mtime 不变，约半分钟后游戏日志进入 `Launching target 'forgeclient'`（`--version neoforge-1.20.1-47.1.106`），随后出现 `NeoForge v47.1.106 Initialized`。该轮宿主网络直连 `maven.neoforged.net` 不稳定，因此测试构建临时让加载器请求优先走 Millida 镜像；正式代码未改动下载优先级，仍是直连优先、失败后回退镜像。**Forge 的二次启动、处理器产物缺失后的重装路径以及真实 arm64 上的首次安装/处理器执行仍待验收。**
- **2026-12 世界内触摸验收（alpha.14 工作）**：在同一模拟器测试构建上启动 Forge 1.18.2。测试世界由宿主的 MC 1.18.2 服务器以 `level-type=flat` 预生成后复制到实例 `saves`，以避开转译模拟器中漫长的世界生成；测试环境还手工写入了与已安装 `1.18.2-forge-40.2.0` 对应的 `.hcl-loader-profile.txt`，以跳过加载器安装。进入世界后游戏抓取鼠标，HUD 左上角按钮自动由“视角”变为“光标”（即自动进入视角模式），虚拟摇杆和动作键出现，全程未手动切换模式。长按摇杆向前移动、在屏幕中部横滑改变视角后，按 HUD Esc 打开暂停菜单，HUD 自动切回光标模式并显示可见光标。保存世界并退出后解析 `playerdata`：`Pos=[-5.5,-60,13.968270118330127]`、`Rotation=[19.35000228881836,0]`；`level.dat` 的出生点为 `[0,-60,0]`，相对出生点水平位移约 15 格、偏航角约 19.35°。这验证了自动抓取模式切换、虚拟摇杆移动与触屏视角手势；**世界内跳跃/蹲下/攻击/使用按钮、软键盘文本输入和真实 arm64 手感尚未逐项验证。**

- **2026-12 alpha.22 验证**：在 Android 15 模拟器上用临时预览 Activity 渲染新的 MBE HUD，确认 2400×1080 横屏下摇杆、五个动作键、底栏三个背包键和顶部 Esc/视角键的位置及字形正常；在正式 App 上切换“纯黑主题”后确认设置页打开开关后实例页根背景变为 `#000000`。SDL3 路径仅完成编译，尚未在真实设备或用例环境中运行验证。
- **2026-12 alpha.23 验证**：在 Android 15 模拟器上验证下载页“安装目标”下拉框可选择实例并将下载按钮切换为“安装到所选实例”；用 `HCL-Import-Test.mrpack` 验证 `.mrpack` 导入创建新实例并解压 `overrides/`，再用带远程文件与 SHA-1/SHA-512 校验的 `HCL-File-Test.mrpack` 验证文件下载与覆盖文件写入；切换纯黑主题后确认设置页与下载页的卡片背景均为 `#000000`。
- **2026-12 alpha.24 验证**：真机诊断日志显示 26.4 在 Krypton 渲染器下于 `GL33C.glVertexAttribDivisor` 报“No context is current or a function that is not available”，随后 JVM 中止；原因是 26.3+ RenderPearl 需要 GL 3.3 入口而 Krypton 不提供。代码现按 `RendererChoice` 规则为 26.3+ 与 Sodium 系列选择 MobileGlues，待真机复测。模拟器上验证了首页单行实例列表、悬浮启动胶囊与版本下拉、实例设置的模组列表开关/禁用改名，以及下载详情页版本列表与“选择安装实例”弹窗。
- **2026-12 alpha.25 验证**：在 Android 15 模拟器上验证首页安装进度条、顶部半透明提示、启动胶囊箭头翻转、实例模组图标提取（真实 Sodium jar）、下载详情按 Minecraft 版本折叠/快捷跳转/点击版本打开目标弹窗、设置中的自动检查更新下拉框和官方源/BMCLAPI 下载源选项。应用更新自动检查、BMCLAPI 路由以及 MBE 十字方向键/布局编辑在本地编译通过，触控手感、自定义布局持久化与镜像实际提速仍需真机验收。
- **2026-12 alpha.26 验证**：按 FCL `TouchPad.java` 与 MBE 1.9.6 控制器数据补齐触控层：键盘按钮接入 `GameSurfaceView.toggleDirectKeyboard()`，聊天按钮发送 T 并唤起输入法；还原顶部键盘/聊天/F5/暂停按钮与左右功能面板（左侧快捷键、右侧 Enter/方向键/Ctrl+A/C/V/F2 等）；绝对/相对鼠标改为 FCL 的 CLICK/SLIDE 光标移动模式，与游戏抓取状态驱动的视角/光标模式解耦，光标在自由光标模式下始终显示并从屏幕中心开始。当前工作区编译通过，尚未在真机或模拟器游戏内验证键盘输入、侧面板和两条鼠标路径。
- **2026-12 alpha.27 验证**：按 MBE 参考继续修正触控：自由光标模式左侧增加 Shift/Ctrl/Tab/F3 与真实触摸板（触摸板通过 `CursorTouchpadHooks` 驱动同一个 CursorMark 并发送游戏指针），右侧动作区改为 MBE 十字格（上/中跳、左攻击、右使用、下潜行），疾跑移入左侧面板；功能面板移除全屏半黑遮罩并改为非模态，打开时游戏控件仍可用。当前工作区编译通过；真机交互仍需确认。
- **2026-12 2.0.0 验证**：主界面改为 `HorizontalPager` 左右滑动切页，并用 `SaveableStateHolder` 保留各页状态；`GameActivity` 正常退出时通过 `MainActivity` extra + `AppNavigation` 返回首页并重置首页详情状态；账号改为多账号存储（离线账号可添加/切换/重命名/删除，微软账号模型与入口预留但未实现 OAuth）；触控默认位置按用户要求调整（Shift/Ctrl 左移堆叠、Tab/F3 贴边小按钮、顶部四按钮收紧）。Release 构建通过；因 x86_64 模拟器拒绝运行游戏运行时，游戏退出返回、滑动手势、账号页与触控布局仍需 arm64 真机验收。
- **2026-12 2.0.1 验证**：账号头像改为从皮肤纹理截取头部正面（8×8 基础层 + 8×8 帽子/外层，支持 64×32 旧皮肤和 128/256 高清倍数），无自定义皮肤的离线账号可选史蒂夫/艾利克斯默认脸；账号皮肤对话框支持选择皮肤文件并截取头像、恢复默认及导出裁剪后的 64×64 PNG。Android 15 模拟器验证默认史蒂夫头像、从皮肤文件导入艾利克斯并更新账号头像、切换活动账号后首页刷新与导出 `Download/HCL/hcl-avatar-*.png`；Release 构建通过。
- **2026-12 2.0.2 验证**：移除下载项目版本卡片上的“点击此版本直接安装”提示，以及 Modrinth 搜索结果上方的说明文字；Modrinth 分类搜索增加筛选对话框，可按排序、Minecraft 版本、加载器（Fabric/Forge/NeoForge/Quilt 或 Iris/OptiFine）与 Modrinth 分类动态筛选，并显示已启用筛选数量与清除按钮。Android 15 模拟器验证模组分类加载、筛选对话框、输入 `1.20.1` + 下载量排序 + Fabric + optimization 分类筛选并返回结果；Release 构建通过。
- **2026-12 2.0.3 验证**：应用更新优先从 GitHub Releases 下载 APK，连接/读取超时或下载与校验失败后回退到更新服务器；更新清单新增 `githubApkUrl` 并在服务端保留该字段。账号头像改为方形（无圆角）。Android 15 模拟器分别验证：仅放行更新服务器时，测试版仍能从 GitHub Releases 取得 2.0.3 并通过 SHA-256；阻断 GitHub 后超时回退更新服务器取得同一安装包并通过校验。方形账号头像在首页确认；`npm test` 20/20，Release 构建通过。
- **2026-12 2.0.4 验证**：账号头像在头部正面基础/外层合成的基础上，增加第 8×8 外圈：当外层头发有非透明边缘时，把外层放大一像素绘制在脸后，透明镂空处显示背景，外层头发轮廓更明显；头像缓存前缀升级到 `face-v2`。下载搜索的“筛选”按钮与搜索栏、搜索按钮合并为同一行并统一 56dp 高度，筛选数量显示在按钮角标上。模组/材质/光影/整合包详情打开时默认不展开任何版本分组；项目头部与版本卡片、列表项目卡片都压缩高度（去掉列表“查看版本”行、版本卡片底部提示并减少内边距）。Android 15 模拟器用 Fengchunye 实际皮肤验证头像外层头发镂空、搜索栏高度与筛选角标、详情默认折叠及展开后的紧凑版本卡片；`npm test` 20/20，Release 构建通过。
- **2026-12 2.0.5 验证**：根据“头太小、头发太大”的反馈，将头像外圈外层头发从向外扩 1 格缩小为向外扩半格（最终头像为 9×9 单元、脸部占 8×9），保留透明镂空与背景透出；头像缓存前缀升级到 `face-v3`。Android 15 模拟器用 Fengchunye 皮肤确认头部相对头像变大、外层头发变窄；`npm test` 20/20，Release 构建通过。
- **2026-12 2.0.6 验证**：Tab/F3 移到常驻层（视角与光标模式均显示，仍可自定义布局）；自由光标左侧 Shift/Ctrl 改为与 F3/Tab 相同的 topSize 方块键；右侧五键动作十字格增加拖动视角回调，按住任一动作键时同指滑动会向 `GameInputSink.cursorDelta` 发送视角位移；屏幕触摸改为 `lookTap = MOUSE_RIGHT`（短按使用/放置，TapTarget 命中实体时仍为攻击），长按继续发送左键破坏，并把短按判定窗口对齐到长按阈值避免 200–250ms 空隙。Release 构建通过；真实 arm64 画面内的控件位置、动作键同指转视角与短按/长按手势仍需真机验证。
- **2026-12 2.0.7 验证**：按反馈把 Tab/F3 移入世界内层，背包/暂停菜单（光标模式）不再显示；Shift/Ctrl 改为与左右鼠标键相同的 `cursorButtonSize` 方块，并把 Ctrl 默认下移避免遮挡；自由光标改为白色 Windows 风格箭头（黑色描边和阴影），替换原来的圆形十字准星；全局操作提示从顶部移到页面底部、首页位于启动胶囊上方，并改为纯黑背景白字；启用 Java 8 旧版：移除 Java ≤8 拦截、在 `HclApplication` 中启用 `PhoneFit.legacyRuntime`（允许 1.13 前 Forge 的旧安装路径）、首次准备加入 JRE 8 下载，旧版仍按需复用运行时清单；README/设置页限制说明同步更新。Android 15 模拟器临时预览 HUD 验证：世界内显示 Tab/F3、光标模式隐藏，Shift/Ctrl 与左右鼠标键等大且不重叠，Windows 风格箭头正常；实际 HCL 设置页触发提示确认位于底部、黑底白字。Release 构建通过；Java 8/旧窗口层在真实 arm64 与旧版 Minecraft 上的实际启动仍需真机验证。
- **2026-12 2.0.8 验证**：所有视角模式下的 HUD 控件改为在外层挂一个不消费指针的拖动观察器（`TouchLook.kt` 的 `LocalTouchLookDrag`/`lookDragObserver`），控件自己的点击、按住 D-pad、Tab/F3、物品栏键、顶部栏和左右功能面板键手势继续工作，同时同一根手指越过 touch slop 后向相机发送 `cursorDelta`；光标/菜单模式和布局编辑时不挂载观察器。实测 1.8.9 原版没有 Millida 模组时短按实体只能发送右键；新增 `:touchagent` 纯 Java 8 模块，在 Vanilla 1.8.9 启动时通过 `-javaagent` 只读 `ave.S`（Minecraft 单例）与 `ave.s`（objectMouseOver）→`auh.d`（entityHit），按 HCL `TapTargetCodec` 的 MTT1 16 字节格式原位写入目标文件，使短按实体继续用左键攻击且短按方块仍为右键使用。宿主用 1.8.9 客户端类映射和伪 `ave`/`auh` 测试了 agent 的目标文件写入；模拟器临时预览验证顶部栏、D-pad、物品栏键、Tab/F3、右侧动作键和侧面板拖动均产生 `cursorDelta`、拖拽不再触发按钮点击，光标模式不产生视角移动。Release 构建通过；1.8.9 真机上的 JVM agent 启动、短按实体与长按破坏仍需 arm64 验收，其它 Java 8 版本尚无此目标读取器。**该单版本 agent 已在 2.0.9 按反馈撤回，不再随包提供。**
- **2026-12 2.0.9 验证**：按“只适配一个还不如不适配”的反馈撤回 `:touchagent` 单版本准星读取器，不再保留 Vanilla 1.8.9 专用补丁。接入已通过 Minecraft API 审批的 Microsoft 正版登录：默认 Client ID 为 `b9255dfc-01d9-45a9-8f57-d6d37d9aa58e`（构建可用 `-PhclMicrosoftClientId` 覆盖），账号管理新增设备代码登录对话框，登录使用内核 `MicrosoftAuth.startDeviceFlow`/`poll`/`refresh`，刷新令牌与 Minecraft 访问令牌写入 Android Keystore 加密的 `EncryptedSharedPreferences`，启动时自动校验并在过期前续期，`GameActivity` 改用 UUID/XUID/access token 构造正版 `GameSession`；离线账号路径保持原行为。JVM 参数日志与诊断包文本日志增加令牌/会话/用户名脱敏。设备代码端点实测能返回代码；Android 15 模拟器调试界面确认点击“登录微软账号”会显示 Microsoft 设备代码和浏览器入口。完整登录到 Minecraft 档案、每次启动的令牌续期和正版启动仍需用真实 Microsoft 账号在 arm64 真机验收；`npm test` 20/20，Release 构建通过。
- **2026-12 2.0.10 验证**：设备代码返回后自动写入剪贴板并打开 Microsoft 登录页（模拟器验证 Chrome 自动启动）；登录后通过 Minecraft profile API 或公开 session profile 端点获取官方皮肤，经 PNG 校验后保存为头像，并为微软账号增加 `autoSkin` 标记——登录时同步，应用启动时只补齐缺少的头像，手动选择皮肤或默认头像后不再自动覆盖，重新登录恢复同步。公开 session profile 端点要求带连字符的 UUID（裸 32 位 UUID 返回 HTTP 400），已修正。光标模式下按下“左键/右键”并拖动同一根手指会通过 `CursorTouchpadHooks` 移动自由光标，同时保持鼠标按键按下，覆盖背包/合成界面的按住拖动；视角模式下动作十字格“攻击/使用”键的按住拖动视角已用假输入事件复测仍有效。验证：调试包注入公开 Notch UUID 的模拟微软账号，成功下载官方皮肤并生成头像；模拟器的左/右键滑动持续产生 `cursorPosition` 且鼠标键保持按下；`npm test` 20/20，Release 构建通过。真实 Microsoft 账号的完整登录到游戏链路仍需真机验收。
- **2026-12 2.0.11 验证**：Android 背景与卡片表面颜色改为由所选强调色派生，Release APK 在纯 ASCII 路径下构建通过。Windows 桌面版同版本加入 `.minecraft` 导入、HaiCubeLauncher 标题栏、DWM 窗口圆角、首次启动居中与窗口位置记忆、移除最大化、自动/手动内存；在独立数据目录中验证导入测试版本直接启动（Java 17，手动/自动 Xmx 均生效）、移除导入不删除原文件夹、文件选择器回退、标题栏与位置恢复，以及 MSI 静默安装和卸载。`npm test` 22/22。
- **2026-12 2.0.12 验证**：Android 各页顶部品牌从 HCL 改为 HaiCubeLauncher。Windows 安装器改为 EXE，应用、安装程序、安装目录和快捷方式使用 HaiCubeLauncher 全称；安装向导提供桌面和开始菜单快捷方式选项，已用独立测试产品验证创建与卸载清理。下载页补齐加载器与 Modrinth 模组、材质、光影、整合包：验证 Fabric 加载器版本列表、模组搜索/筛选/详情、Sodium 安装到 Fabric 1.21.1 实例，以及本地 `.mrpack` 导入和覆盖文件写入。`npm test` 22/22；Android Release APK 与 Windows EXE 构建通过。
- **2026-12 2.0.13 验证**：Windows 导入实例加入逐项复选框、全选/取消全选和多选批量导入；实例列表不再显示导入标记，删除提示统一为实例删除。设置页新增实例文件夹路径（支持 `.minecraft`、其上级目录或其中的 `versions` 文件夹）和“从路径导入所有实例”按钮；在独立数据目录中验证全选/取消全选、单项导入、导入全部以及跳过已存在版本。安装程序 EXE 图标使用白底圆形社徽，WiX 安装向导的横幅、欢迎和完成画面改为同主题白蓝画面。Android 桌面显示名改为 HaiCubeLauncher。`npm test` 22/22；Android Release APK（versionCode 47）与 Windows EXE 构建通过。
- **2026-12 2.0.14 验证**：Windows 首页实例压缩为单行胶囊，复刻 Android 版的右下角悬浮启动胶囊，并保留当前实例高亮和设置/删除入口；新增实例设置页，可读取模组启用/禁用状态、切换模组/光影/资源包/存档分类，并提供启用开关、添加文件、删除和打开实例文件夹；设置页区块标题由“实例导入”改为“实例安装路径”；下载页 Modrinth 项目图标去掉额外底色；启动时注册系统托盘图标，关闭主窗口隐藏到托盘且进程继续运行。验证：独立数据目录下截图核对首页胶囊与实例设置页；内容管理核心通过独立测试（导入、扩展名校验、`.disabled` 重命名、目录过滤与删除）；通过窗口关闭确认进程存活且窗口隐藏。`npm test` 22/22；Android Release APK（versionCode 48，桌面标签 HaiCubeLauncher）与 Windows 2.0.14 便携版及 EXE 安装程序构建通过。
- **2026-12 2.0.15 验证**：Windows 账号页将账号列表与 3D 皮肤管理放在同一页，选中账号后直接显示皮肤面板，支持拖动旋转、重置视角、史蒂夫/艾利克斯手臂模型、导入 PNG、恢复默认和同步 Microsoft 官方皮肤；托盘右键菜单改为与主界面一致的圆角卡片（社徽、版本、显示主窗口、退出），不再使用原生 AWT 菜单；更新弹窗移除 1/2/3 步骤，改用简洁进度展示，Windows 更新改为下载并校验便携更新包后在安装目录暂存，应用退出时由内置更新助手替换 `app/`、`runtime/` 和启动器并重启，不再运行安装程序（2.0.14 及更早客户端第一次升级到 2.0.15 仍走旧安装器渠道）；进行中的游戏启动、更新检查/下载/准备、资源下载和本地整合包导入均可关闭或取消。验证：Skin3D 渲染器独立输出正面、侧面、背面、俯视和 Alex 细臂预览；桌面开发构建的独立数据目录截图核对账号页内嵌皮肤面板、拖动旋转；皮肤导入、恢复默认与模型切换通过独立测试；托盘自绘菜单实测右键弹出、点击托盘外关闭；更新清单下载、校验、暂存与控制器状态转换通过独立冒烟测试；内置 PowerShell 更新助手在独立目录完成 `app/`、`runtime/`、启动器替换并启动新版本；`npm test` 22/22；Android Release APK（versionCode 49）与 Windows 2.0.15 便携 ZIP 及 EXE 构建通过。
- **2026-12 2.0.16 验证**：两端版本设置新增版本隔离（跟随全局/开启/关闭），设置页新增全局默认版本隔离；关闭时未隔离版本共享游戏数据目录，开启时使用各实例独立的游戏数据目录（Android 使用 `instances/_shared` 作为共享目录，Windows 使用实例安装路径中的 `.minecraft`，空路径时回退 `%APPDATA%\.minecraft`）。Windows 还新增全局/版本的 Minecraft 游戏窗口启动状态（保持游戏设置/窗口化/最大化/全屏）；皮肤管理移至账号二级页，Microsoft 官方皮肤同步会读取手臂模型类型，导入本地皮肤并确认后上传到 Microsoft 账号，账号页移除离线账号副标题、“使用这个账号”按钮以及皮肤页多余说明，首页实例行改为只选中、齿轮进入设置。验证：`npm test` 22/22；Windows `:app:compileKotlin` 与 Android `:app:assembleRelease`（versionCode 50）通过；独立探针验证了隔离/共享数据目录解析、设置和实例新字段序列化，窗口最大化辅助的窗口枚举回调冒烟通过。真实 Microsoft 账号的本地皮肤上传、真实 Minecraft 启动后的最大化/全屏窗口状态，以及 Android 版本隔离的模拟器/真机 UI 路径尚未验收。
- **2026-12 2.0.17 验证**：修正 Windows 实例路径语义。开启版本隔离时，导入实例直接使用原有 `.minecraft/versions/<版本>` 作为游戏目录，模组、配置、存档和 options.txt 不再落到 HCL 自有目录；新建实例的版本文件、依赖库和资源安装到设置中的实例安装路径，并在同一路径的 `versions/<实例名>` 创建隔离数据目录（重名自动加后缀）。删除实例只移除 HCL 记录，不再删除版本文件夹或外部 `.minecraft` 数据。验证：用现有 9 个导入实例的数据副本执行只读路径探针，确认数据目录均解析到原 `versions/<版本>`，且能枚举其中的模组文件；用临时安装路径执行新建实例探针，确认实例游戏根目录为设置路径、隔离数据目录为 `versions/<实例名>`、重名实例自动获得 `-2` 后缀；`npm test` 22/22；Windows 2.0.17 EXE/便携 ZIP 与 Android 2.0.17（versionCode 51，版本同步）构建通过。本轮未实际启动 Minecraft 做端到端验收。
- **2026-12 2.1.0 验证**：双端新增一批 PCL 风格功能与内容源。Windows 设置页按“游戏 / Java / 管理 / 启动器 / 关于”分类，Java 管理支持自动检测、手动导入与运行时列表，新增 F3 自定义信息、IP 协议偏好、进程优先级；实例页改为侧栏分类、整页滚动、启动次数、内容多选与批量操作，并区分从列表删除与删除实例文件夹；账号页支持官方披风切换/卸下；状态页新增自定义服务器；更新支持自动下载与成功提示；下载页接入 Millida CurseForge 代理，整合包支持 Modrinth `.mrpack`、CurseForge 清单、MultiMC/Prism 与通用 ZIP，Windows 支持拖放。Android 同步新增实例游戏设置/管理分类、多选与快捷操作、自定义状态服务器、自动下载与更新成功提示、CurseForge 模组、ZIP 整合包文件选择/分享、命名对话框；F3 调试屏幕的版本信息显示 HaiCubeLauncher。验证：`npm test` 22/22；桌面 `:app:compileKotlin` 与 Android `:app:compileDebugKotlin` 通过；Android 2.1.0（versionCode 52）release APK、Windows 2.1.0 EXE 与便携 ZIP 构建通过；APK 元数据与签名证书与 2.0.17 一致；Millida CurseForge 代理搜索接口实测返回 HTTP 200。未进行真实窗口/模拟器上的拖放、Android 分享、实际整合包安装和 Microsoft 披风账号在线验收。
- **2026-12 2.1.1 验证**：Windows 设置页与实例设置的分类导航改为顶部标签；新增全局/实例“游戏 Java”选择（全局默认自动切换，实例默认跟随全局）；实例模组、资源包、光影包和存档显示真实图标，存档读取游戏生成的 `icon.png`；输入框保持紧凑高度而按钮不再额外增高；新增关闭窗口行为与启动游戏后的启动器可见性（保持/最小化/隐藏/关闭）；3D 披风模型改为 10×16×1 实体并修复默认 10.8° 倾角。Android 同步补充存档真实图标与 Downloads 搜索输入行紧凑高度。验证：`npm test` 22/22；桌面 `:app:packageExe` / `:app:createDistributable` 与 Android `:app:assembleRelease` 通过；Windows 2.1.1 EXE / 便携 ZIP 与 Android 2.1.1（versionCode 53）APK 构建通过；APK 版本/签名和 Windows 产品版本已核对；3D 披风通过离线多角度渲染对照验证。未进行真实窗口、真实 Microsoft 账号披风/皮肤和 Android 真机交互验收。皮肤与披风仍为账号二级页，披风列表仅在打开该页时请求。
- **2026-12 2.1.2 验证**：修复从 FCL 等第三方启动器导入的 Forge 1.7.2 实例因版本描述缺少 `downloads.client` 而无法启动的问题：本地存在合并客户端 jar 时直接使用，否则仍报错；新增 core 回归测试覆盖该路径。Windows 正常退出（退出码 0）不再显示退出码提示，异常退出仍提示。Windows 主页面、设置分类和实例分类切换加入淡入滑动动画；Android 顶部页面切换使用可关闭的动画设置；两端设置新增“界面切换动画”开关（默认开启）。验证：`npm test` 22/22；Android core `:core:test` 通过；Windows 2.1.2（JDK 25）EXE / 便携 ZIP 与 Android 2.1.2（versionCode 54）APK 构建通过，版本和签名已核对。用户现场使用的 FCL 导入 Forge 1.7.2 实例配置已在只读检查中定位，修复后的真实启动仍需用户重启更新后验证；动画与设置页交互未进行实际窗口验收。
- **2026-12 2.2.0 验证**：Windows 改为 PCL 风格单文件 EXE（.NET Framework 4.x 引导器内嵌 app image），移除 WiX 安装程序、安装器资源和 `packageExe` 目标。首次运行将引擎解压到 `%LOCALAPPDATA%\HaiCubeLauncher\engine\<版本>`，并把外层 EXE 目录通过 `HCL_DESKTOP_EXE_DIR` 传给 Java。移除设置里的实例安装路径与“从路径导入所有实例”，新建实例与未隔离实例的共享目录固定为 EXE 同目录 `.minecraft`；已有实例保留原路径。验证：`npm test` 22/22；桌面 `:app:compileKotlin`、`:app:createDistributable`（JDK 25）通过，单文件 EXE 2.2.0（118,987,264 bytes）构建成功；在独立引擎根目录运行 `--extract-only` 解压成功，桩引擎验证引导器传递外层目录/工作目录，Java 探针验证环境变量与 Compose resources 回退都解析到对应 `.minecraft`；内部便携更新 ZIP 构建成功。真实窗口中的设置页变化与实际启动游戏未进行界面验收。
- **2026-12 2.3.0 验证**：Windows 保留首页手动导入，并定时（10 秒）自动识别 EXE 同目录 `.minecraft/versions` 中的实例；已有实例按游戏目录与版本/数据文件夹去重，列表移除的版本写入 `ignoredAutoImportVersions` 避免立即被重新识别，手动导入可恢复。删除 `DesktopTray`/`TrayMenu` 与隐藏到托盘选项，关闭窗口直接退出；游戏启动后的可见性只保留保持不变/最小化/关闭启动器，旧 `hide` 设置迁移为最小化。新增文件锁单实例检测（`%APPDATA%\HCL\desktop\single-instance.lock` 与 PID 文件），重复启动通过 JNA Win32 恢复、置顶并前置已有窗口。单文件引导器改用原生 `CreateProcessW` 传递子进程环境，修复继承环境同时包含 `NO_PROXY`/`no_proxy` 时 .NET Framework 的异常。验证：`npm test` 22/22；桌面编译与 `:app:createDistributable` 通过；单文件 EXE 2.3.0（118,967,808 bytes）构建通过；独立数据环境中验证自动识别启动时已有版本与运行期间新增版本、不重复导入、忽略已移除版本、`hide` 设置迁移；验证最小化后重复启动可恢复并前置已有窗口、第二实例退出、PID 不变；关闭窗口后引擎和 jpackage 父进程全部退出。未实际点击手动导入 UI，也未启动游戏。
- **2026-12 2.4.0 验证**：Windows 首页实例行在齿轮设置按钮旁加入心形收藏按钮，收藏实例置顶显示（首页列表及启动胶囊下拉均收藏优先、组内保持原顺序），`favorite` 字段持久化。模组、资源包、光影包、存档四个实例内容分类新增“打开对应文件夹”和“粘贴剪贴板文件”按钮，内容页按 Ctrl+V 触发同一粘贴动作；从 Windows 文件拖放剪贴板（AWT `javaFileListFlavor`）读取 Explorer 复制的文件或文件夹，模组接受 `.jar`/`.zip`，资源包和光影包接受 `.zip` 及文件夹，存档接受世界存档文件夹；文件沿用既有导入并替换同名文件，文件夹递归复制且遇到同名文件夹跳过。验证：`npm test` 22/22；桌面编译与 `:app:createDistributable`（JDK 25）通过；单文件 EXE 2.4.0（118,993,920 bytes）构建并启动通过；独立数据环境中以真实窗口验证收藏置顶/取消/重启持久化、打开模组文件夹定位到正确目录、模组按钮与 Ctrl+V、光影切换分类后 Ctrl+V、资源包文件夹粘贴、存档文件夹粘贴与重复文件夹跳过提示。未启动游戏。另修复多实例并发启动：桌面启动每次创建 uuid 命名的独立 `runtimes/natives-<uuid>`，通过 `LaunchRequest.nativesDirectory` 让 `natives_directory` 及 JNA/LWJGL/Netty 临时目录指向该目录，游戏退出后清理（陈旧 7 天的目录在下次启动清理）；HCL 游戏日志改为 `logs/hcl-game-<实例ID>.log`。验证：以 Java 探针用两个不同的 natives 目录构造 `LaunchSpec`，确认上述三类 JVM 参数分别指向对应目录且不回落到共享 runtimes，空目录参数保留旧默认；未实际同时启动两个游戏进程。
- **2026-12 2.5.0 验证**：Windows 收藏实例后自动滚回首行，收藏与未收藏之间显示“未收藏”分割线；分发文件改为不带版本号的 `HaiCubeLauncher.exe` 与内部 `HaiCubeLauncher.zip`，版本仍由更新清单与 Release 标签区分。桌面皮肤预览新增显示披风开关、2D 展开图 / 3D 预览切换和保存本地 PNG 按钮；3D 渲染由整面排序改为逐像素深度缓冲，修复披风角度下的皮肤透出，并将拖动渲染改为 conflate 单 worker（拖动时 0.62 倍分辨率），修复加载后的旋转卡顿。验证：`npm test` 22/22；桌面编译、`:app:createDistributable`、无版本号 2.5.0 单文件 EXE 与 ZIP 构建通过；用现有数据的隔离副本实际窗口验证收藏滚动与分割、披风显示开关、2D/3D 切换、拖动旋转和皮肤保存；与旧渲染多角度对照确认披风穿透修复；450×585 基准约 4.0 ms/帧、拖动帧约 1.8 ms/帧。未实际启动游戏。
- **2026-12 Android 2.5.0 验证**：Android 与 Windows 版本号同步为 2.5.0（versionCode 58），Android 分发文件统一为不带版本号的 `HaiCubeLauncher.apk`。屏幕方向键不再有按住/滑动拖动视角效果：左下十字方向键的 `TouchSlot` 设置 `dragLook = false`；右侧功能面板的 ↑/↓/←/→ 四个方向键设置 `allowLookDrag = false`。功能面板的视角观察器从整个面板下沉到各个按钮，除四个方向键外其它面板按键的按住拖动视角行为保持不变；D-pad 仍只发送 W/A/S/D 移动输入。验证：`:app:compileDebugKotlin` 与纯 ASCII 路径下 `:app:assembleRelease` 通过；APK badging 为 versionCode 58 / versionName 2.5.0，`apksigner` v2 验签通过且签名证书 SHA-256 与 2.1.2 相同（`dc5ee5d257f615726ebda51c8f0a5ab80c859934181a48cee7d7d2eacdc1c226`）。触摸事件改动通过代码路径检查与编译验证，尚未在真机游戏内复测拖动方向键。
- **2026-12 2.5.1 验证**：Windows 首页启动胶囊左侧新增圆形电源按钮：本次启动器会话中有 Minecraft 进程运行时显示，点击后强制结束全部运行中的游戏进程及其子进程，并抑制主动结束实例的异常退出提示。实现为独立 `RunningGameTracker`（并发 PID 表、主动停止标记、强制结束进程树与运行计数 StateFlow），控制器在启动成功后登记进程、退出后移除并仅在非主动停止的非零退出码时提示异常。独立 Java 进程探针实测两个伪游戏进程与父子进程树均被强杀、计数回到 0、自然退出不误判；临时注入运行计数的隔离 UI 预览截图确认电源按钮位于胶囊左侧且为圆形。桌面编译、app image、无版本号 2.5.1 单文件 EXE 与 ZIP 构建通过，单 EXE 独立根目录启动/关闭冒烟通过；Android 同步 versionName 2.5.1 / versionCode 59，release APK（22,637,150 bytes，SHA-256 `b724882c105cd7340430603c746318eef16b68690c6d20b8d8f9d1a75d576cc2`）构建与同签名验签通过。未在真机或本机实际启动 Minecraft。
- **2026-12 2.5.2 验证**：Windows 首页实例行最右侧新增垃圾桶快速删除按钮；设置 → 管理 → 首页实例删除新增 `instanceDeleteMode`（`list_only` 默认仅移除记录，`delete_folder` 同时删除实例隔离游戏数据和版本核心文件夹，共享数据不删），旧设置缺省值归一化为 `list_only`；右键实例行进入实例设置但不修改 `selectedInstanceId`，左键和齿轮保持选中行为。启动胶囊的箭头、下拉菜单与版本列表移除，只显示当前版本并点击启动。全局通知与启动操作卡片统一放在右上角 Column 中，使用同款圆角 18dp / surfaceContainerHigh / tonal 3 / shadow 8 / 18dp 内边距的卡片；Android 同步相同右上角通知样式（`TopRightNotice` + `SnackbarHost`，背景 `surfaceContainerHigh`），收藏功能加入 `GameInstance.favorite` 持久化、爱心按钮、收藏置顶、未收藏分割线、收藏后滚回首行；Android 首页点击实例只选中版本并显示“当前”，右侧齿轮进入实例设置；Android 启动胶囊同样移除箭头与下拉列表。验证：桌面编译、app image、2.5.2 EXE/ZIP 构建通过；隔离数据副本窗口测试覆盖垃圾桶 list-only/delete_folder、设置持久化、右键不选中、左键/齿轮选中、右上角通知、无箭头胶囊与最终单 EXE 启动关闭；Android 编译和 release 构建通过、APK versionCode 60 / versionName 2.5.2 且同签名验签通过；无 Android 模拟器/真机连接，未做实机 UI 冒烟。 配置/账户目录拆分验证：独立 `DesktopStore` 探针确认旧 `%APPDATA%\HCL\desktop` 中 settings.json / instances.json / window.json 首次启动迁移到启动器目录 `.hcl`、旧配置文件移除，accounts.json、secrets、skins、cache 等保留在用户目录并可正常加载；隔离 app image 与最终单文件 2.5.2 EXE 实测迁移后 `.hcl` 三份配置存在、旧配置消失、`.minecraft\versions\1.21.4` 仍被自动识别，设置 → 管理 → 数据目录显示 `.hcl` 配置目录、用户目录和 `.minecraft` 路径
- **2026-12 2.5.3 验证**：Windows 更新下载改为可恢复：下载包下载失败/中断/timeout 后保留 `.part`，下一次请求携带 HTTP Range 续传，`206` 会校验 Content-Range 起点；服务器忽略 Range 返回 `200` 时自动从零覆盖；写完后先校验 `portableSize` 与 SHA-256，通过后才重命名为正式缓存；任一 URL 连续无进展 24 次后尝试下一个 URL（`portableUrl` → `githubPortableUrl`），有进展的尝试不消耗重试次数，HTTP 永久 4xx 快速切换源。验证：桌面编译/app image/2.5.3 EXE+ZIP 构建通过；mock 服务器两次强制断开后第三段续传下载成功（Range 起点 262144、524288，hash 匹配，进度 1.0，`.part` 清理）；主 URL 404 时 GitHub 备用 URL 下载成功；线上 2.5.2 便携 ZIP 全量 GET（118,916,171 bytes，SHA-256 匹配）确认服务器源完整；2.5.3 更新清单已写入 `githubPortableUrl`。Android 仅同步版本号至 2.5.3/61，APK 重建并同签名验签成功；未做 Android 真机 UI 冒烟。

**Java 8/17+ 原版/Fabric/Forge/NeoForge 版本在 arm64 真机上的实际游戏启动仍待验证。**

构建验证环境：NDK `27.0.12077973`、CMake `3.22.1`、JDK 25、SDK platform 37。当前 Windows 工作区路径含中文时 CMake 会在 C++ 编译器检测阶段崩溃，因此引擎模块需在纯 ASCII 路径下构建；这是 Windows/CMake 的路径限制，不是源码问题。

## 下一步

1. 在 arm64 真机上验收原版/Fabric/Forge/NeoForge 离线启动并收集日志；确认 PackRuntime 路径和 `:installer` 处理器服务在真机上的 JLI、环境、渲染与输入行为。
2. 在真实 arm64 上验收 MBE 风格触摸控制；继续验证世界内跳跃/蹲下/攻击/使用按钮和文本输入（软键盘），并完善灵敏度与设置。
3. 在 Android 17 真机上验收已接入的 SDL3 窗口层（Minecraft 26.3+，使用 `SdlHost`/`SdlInputSink`）；26.4 还需确认已切换到 MobileGlues 渲染器并能越过标题画面；重点观察窗口抓到鼠标后的 SDL 输入、相对鼠标、返回键和退出流程。
4. 继续验收 Forge 的二次启动、处理器产物缺失后的重装路径，以及 NeoForge/Forge 在真实 arm64 上的首次安装与处理器执行；确认 Java 8 旧版在 PackRuntime 路径下的窗口/JRE 行为，并逐项验证 1.16.5/1.12.2 等旧版本（含旧 Forge 安装路径）。
5. 把 runtime manifest 改为 HCL 自建或明确授权的组件源，保持 SHA-256 校验和上游声明。
6. 在 arm64 真机上验证 Microsoft 正版登录的完整链路（设备代码 → Xbox Live → XSTS → Minecraft 档案 → 游戏启动），并确认刷新令牌续期、删除账号时令牌清理以及日志中不含访问令牌；配置来源见 [microsoft-login.md](microsoft-login.md)。

## 此前评估过的候选（仅供参考）

### mc-launcher-core

仓库：<https://github.com/wenjinglabs/mc-launcher-core>（GPL-3.0，从 ZalithLauncher2 2.7.2 抽取）

- 2026-10 的最新提交仍处于 M0/M1；`io.launchcore.core.LaunchCore.create()` 会直接抛出 `NotImplementedError`。
- 没有可用的 Maven/JitPack 发布；不能作为依赖直接使用。

### ZalithLauncher2

仓库：<https://github.com/ZalithLauncher/ZalithLauncher2>（GPL-3.0）

- 真正可用的实现仍在 app 模块中，依赖 `ZLApplication`、UI、桥接层和渲染组件；抽取它相当于拆整个应用。
- 资源规模大（assets 与 jniLibs 均超过 180 MB），需要按需下载。
- 结论：不直接从 Zalith 抽取；Millida 的 runtime 包也包含来自该生态的运行时组件，按其 THIRD-PARTY 声明保留归属。

### PojavLauncher

仓库：<https://github.com/PojavLauncherTeam/PojavLauncher>（LGPL-3.0，已归档）

- 提供了 Android 上的 JVM/LWJGL/渲染与原生桥接方案，是 ZalithLauncher2 引擎血统的来源。

### Pojlib

仓库：<https://github.com/QuestCraftPlusPlus/Pojlib>（LGPL-3.0，默认分支 `QuestCraft-6.0.0`）

- 面向 QuestCraft（Meta Quest VR）的 Android 启动器库，Java + JNI，约 48 个 Java 文件。
- 宿主 Activity 直接嵌入 Unity（`UnityPlayerActivity`、`UnityPlayer`），渲染环境固定为 `POJLIB_RENDERER=LightThinWrapper`，还依赖 QuestCraft 的 Unity 场景与渲染器；无法直接嵌入普通 Android Compose 应用。

## 当前风险

- 当前 APK 已接通 Java 8/17+ 原版、Fabric 与 Forge 启动链路，并在 ARM 转译模拟器上用临时补丁到达 Minecraft 1.18.2 + Fabric/Forge 标题画面；alpha.22 又接入 SDL3 窗口层，但两者都尚未在 arm64 真机上验收；Java 8 旧版的窗口/JRE 兼容性也尚未在真机上验收；对外只能标注为实验功能。
- 运行时组件只有 arm64（JRE/渲染器）；本机通过 ARM 原生转译验证了 JVM 与主类加载，但仍需要 arm64 真机做图形/输入在内的最终验收。
- 运行时组件来自上游存储，正式发布前需要解决自建镜像、下载校验和许可证合规。
- 触摸控制已换成 MBE 十字方向键、键盘/左右功能面板与 CLICK/SLIDE 鼠标模式，并加入自定义布局编辑；旧的初版触摸层曾在模拟器上验证菜单光标点击、模式切换、HUD 按钮与返回键、世界内主动抓取时摇杆和视角手势，世界内动作按钮、新的软键盘输入/侧面板/鼠标模式与真实 arm64 手感仍未验收。Forge/NeoForge 加载器已接入：Forge 40.2.0 与 NeoForge 47.1.106 在模拟器上到达标题画面，NeoForge 空白实例冷启动与第二次启动的加载器缓存复用已验证；Forge 二次启动、缺文件恢复、真机处理器执行仍待验收。SDL3 版本已接入启动路径但未真机验收，且 26.4 刚修复 Krypton 缺 GL 函数的问题（改用 MobileGlues）；Java 8 旧版已放行，使用旧窗口兼容层，仍需真机验收。
- 在本工作区（非 ASCII 路径）构建引擎原生模块会触发 Windows/CMake 崩溃；需要 ASCII 路径构建或在 CI/真机环境验证。

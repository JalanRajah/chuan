# Chuan Browser 的 WebView 验收

## 线上行为

默认使用 AndroidX WebKit 1.12.1。设备上的系统 WebView 版本独立于这个依赖。必须支持 `MULTI_PROFILE`。不支持时保留更新提示，不打开默认会话。现有五个 `WebSession` 方法和账号接口不变，Android 负责页面与资源的生命周期。

```mermaid
stateDiagram-v2
    [*] --> 待选择
    待选择 --> 绑定账号: 底栏首绘后或用户先点选
    绑定账号 --> 加载中: 绑定并配置完成
    绑定账号 --> 等待重试: 创建或配置失败
    加载中 --> 等待重试: 主文档失败或请求抛错
    加载中 --> 可见: 接受主文档提交或完成
    可见 --> 失活: 切站、覆盖或暂停
    失活 --> 可见: 原实例同账号恢复
    失活 --> 已释放: 回收或重置
    加载中 --> 已释放: 渲染器退出
    可见 --> 已释放: 渲染器退出
    已释放 --> 绑定账号: 重新选中或手动重试
    等待重试 --> 绑定账号: 缺失实例
    等待重试 --> 加载中: 仍有可用实例
```

图中省略了加载过程中切换和遮挡的组合。实际实现分开管理文档和交互权限。隐藏页可以完成自身导航，不能发布为当前页。遮挡时可保留画面，媒体与焦点已撤销。应用停止即清备用页、头像缓存和读取任务，持续停止 30 秒后再尝试回收隐藏阅读页。`onStart` 会取消延迟回收。旧系统的运行中低内存信号优先回收最久未选中的普通页。强压力回收可能丢失滚动位置、表单和局部历史。回收不清 Cookie、存储或账号记录。

导航回调先校验实例、主文档、地址与重定向链。旧版 WebViewClient 没有传递导航对象，同址重试和 A → B → A 的极端乱序仍有歧义。手动重试优先使用同账号、已知 GET 的规范帖子或首页。登录参数、验证码和 POST 内容不用于重建，错误页不会自动刷新。Instagram 保留原有的窄范围官方登录入口处理。

## 复现与回退

在 `android/` 下执行。Windows 使用 `.\gradlew.bat`。`local` 变体使用包名 `app.chuan.browser.local`，可与原浏览器共存，允许通过 shell 分析性能。升级同一安装必须沿用签名。避免卸载原浏览器或清除原浏览器数据。

```sh
./gradlew :shared:testDebugUnitTest :app:testDebugUnitTest :app:testPreviewUnitTest
./gradlew :app:lintBrowser :app:lintPreview :app:assembleBrowser :app:assembleLocal
./gradlew :app:connectedDebugAndroidTest
```

最后一条需要已连接的测试设备。`ProfileIsolationTest` 使用独立的调试包、随机测试 Profile 和同一个离线 HTTPS 来源。先用原生 Cookie 管理器检查两站、三份身份及重建行为，再用禁用网络加载的文档检查同站双账号的 Cookie、localStorage、IndexedDB 各自独立。缺少多 Profile 能力时应拒绝建页，并把同源存储用例标为跳过。通过拒绝路径不代表通过同源测试。

`RendererRecoveryTest` 在 API 29 及以上且支持多 Profile 的测试设备上运行。它将目标地址映射到离线文档，使用真实的系统 WebView 和应用的页面回调。终止测试页的渲染进程后，检查失效视图已移除，手动重试新建实例并恢复同一个 Profile 和规范帖子地址。请使用独立测试设备，避免干扰同进程的其他调试页面。

| Gradle 参数 | 独立试验内容 | 边界 |
| --- | --- | --- |
| 无 | 1.12.1 基线 | 抖音可在 Wi‑Fi 下提前创建，其余网站按需创建。合格备用账号页至多一页 |
| `-Pchuan.disableScriptPause=x,dy` | 只关闭 X 与抖音的网页媒体暂停，可用编号为 `ig`、`x`、`xhs`、`dy` | 只在支持独立静音时生效。关闭抖音脚本暂停时，同步禁用其预加载和主动续播。原生静音、WebView 暂停和内容检查不变 |
| `-Pchuan.limitLowRam=true` | 低 RAM 设备尝试保留当前站和最近一站 | 保护登录、验证和编辑页，软上限可临时突破 |
| `-Pchuan.recoverRenderer=true` | 仅非崩溃退出、当前可交互、已确认公开 GET 的页面可自动重建 | 下一轮主线程复核平台与绑定，同一身份 60 秒内至多一次。重复失败交给用户 |
| `-Pchuan.nextWebKit=true` | 单独把类库换到 1.16.0 | 仍使用同一个 WebViewClient 决定 UI 和策略 |
| `-Pchuan.warmUp=true` | 1.16.0 进程级后台初始化 | 不预建页面、加载账号或发站点请求。结果回调无权导航 |
| `-Pchuan.traceNavigation=true` | 1.16.0 导航观测 | 支持 `NAVIGATION_LISTENER` 才记事件，监听器不改变 UI |

最后两项自动使用 1.16.0。先做单独升级的对照，再分别打开实验。示例命令为 `./gradlew :app:assembleLocal -Pchuan.warmUp=true`。取消参数并重新构建可关闭所有实验。各组输出路径相同，采样前核对 APK、签名、包名和系统 WebView 版本。

媒体脚本默认对四站的顶层阅读页启用。单站出现兼容问题时可用 `./gradlew :app:assembleLocal -Pchuan.disableScriptPause=x` 独立回退该站，再检查播放位置、解码和串音。无原生独立静音时保留手势和脚本保护。传入未知编号会使构建失败。网页用例 `reader-media.html` 与 `reader-media-rollback.html` 分别检查启用和关闭时的行为。

### 不联网复测高风险分支

| 测试类 | 复测重点 |
| --- | --- |
| `BrowserBindingTest` | 保留真实的 Profile 工厂、阅读脚本与设置流程，替换系统能力查询和绑定调用。分别注入缺失多 Profile、绑定抛错和脚本注册异常 |
| `BrowserEngineTest`、`BrowserProfilesTest` | 四站切换、换号峰值、旧头像结果、取消恢复、编辑页保留和后台回收 |
| `DocumentLoadTest`、`BrowserTabsTest` | 主文档地址滞后、限流、证书拒绝、重定向、历史及错误恢复 |
| `BrowserStartupTest`、`PageObservationTest` | 首次选择、暂停时钟、视觉回调和慢加载状态 |
| `DouyinPreloadTest`、[抖音播放离线测试](../android/app/src/test/web/reader-douyin.html) | Wi‑Fi 限制、预加载页交接和回收、后台静音暂停、切回续播和手动暂停 |
| `BrowserScreenTest` | 四个平台切换和等待期间不显示加载进度条或慢加载提示，网页顶部可点按，主页面加载失败时保留重试入口 |
| `WebKitStartupTest` | 仅在 1.16.0 构建内编译。用测试替身模拟预热立即抛错、延迟报错，以及早于启动回调的选站 |

运行 `./gradlew :app:testDebugUnitTest -Pchuan.nextWebKit=true` 检查仅升级类库的路径，再改为 `-Pchuan.warmUp=true` 验证启动入口接入。测试替身不连接站点，无法测量实际渲染速度、存储隔离或可听音频。

## 抖音预加载验收

当前页显示后，在已验证、非计费且不含移动网络的默认 Wi‑Fi 上延后约 1.2 秒准备抖音。每个浏览器 Activity 最多尝试一次。只有支持独立静音和文档起始脚本、内存充足的设备才会发起请求。网站可能记录访问，测试优先用独立的 `local` 包。

1. 先仅连接移动网络，确认没有 `Chuan.prepareDouyin`。切到合格的 Wi‑Fi 后确认只创建一页。切离 Wi‑Fi、应用退到后台、内存紧张或两分钟未打开，未使用的页面应销毁。
2. 分别在预加载途中和完成后点击抖音。核对同账号复用、无第二次首页加载，且没有额外进度条。换账号、打开指定帖子、预加载失败时不能误用旧页。
3. 用同一模拟器、相同 WebView 和相近的前台停留时间对照。分别记录预加载耗时、选中到可见首帧、选中到视频画面连续推进。使用测试页的 `requestVideoFrameCallback` 时，核对当前可见视频的媒体时间也在增加。封面、隐藏帧、音频和单次 `playing` 事件都不能证明连续出画。
4. 切站和退后台后核对原生静音和播放位置。再次进入时仅续播被中断的视频。手动暂停、打开设置面板或快速切走时不得自动抢播。测试代码不记录网页内容、视频地址、账号或 Cookie。

## 性能测量

用同一设备、系统 WebView、屏幕刷新率、编译模式、网络和测试账号交错采样。低 RAM 和普通设备、API 28 与 35、60 Hz 与高刷新率分开记录。先对每个场景探索 30 次，关键组再做至少 100 次有效观测，报告 P50、P95、有效数、取消、失败和超时。重复采样使用受控页面，真实网站仅低频抽查，遇到限流停止。

1. **冷启动。** 区分首次创建账号、保留数据的进程冷启、暖启。使用 Macrobenchmark 的 `StartupTimingMetric` 或 Perfetto 的 Android App Startups。单次人工复核可执行 `adb shell am start -S -W -n app.chuan.browser.local/app.chuan.BrowserActivity`。`am start -W` 只用于核对启动，不计作网页首帧。
2. **网页内容。** 在 Android Studio System Trace 或 Perfetto 中选中本机测试包，启用应用 Trace、调度、帧时间线、磁盘和 Binder。按下表核对分段开销，用无敏感数据的受控标记和屏幕呈现轨迹校准。登录、内容和错误分开记录。`reportFullyDrawn` 是应用级辅助信号。
3. **四站热切。** 先逐个打开四站并确认已就绪，分别测试每一对平台的两个方向，共 12 条路径。每次只点目标平台一次，避免把重复点按、手动刷新或打开新帖混入热切。用 [Perfetto SQL](webview-switches.sql) 在单进程轨迹内按起点、终点和复用类型分组。`ig.x` 表示从 Instagram 切到 X，`x.ig` 单独统计。没有原实例时起点为 `none`。`unobserved` 含取消、失败、跟踪结束或无回调，需回看轨迹。`predraw` 只用于定位耗时，用户可见帧以实际呈现为准。
4. **内存。** 在首站、四站、四站加备用、停止后 0、30、120 秒及恢复后采集 `adb shell dumpsys meminfo app.chuan.browser.local`。结合 Perfetto 对可归属的渲染进程按 PID 去重，无法确认归属时单列。连续切换至少 20 轮，核对重建、解码、耗电、滚动位置及重新登录代价。
5. **视频与错误。** 分别核对原生静音、播放位置和解码活动。覆盖切站、全屏、锁屏、动态新增媒体、跨域 iframe 及 Web Audio。脚本只能暂停受支持的顶层阅读页媒体。对照网络错误、限流、持续空壳、登录白底、渲染器退出和共享渲染器多视图退出。不得通过降级 TLS、开放来源、开启远程调试或清除账号数据来恢复。

| Perfetto 事件 | 读法 |
| --- | --- |
| `Chuan.dockPreDraw`、`Chuan.select.<起点>.<终点>` | 原生底栏绘制前、平台选择被接收 |
| `Chuan.provider`、`Chuan.activeProfile`、`Chuan.webView`、`Chuan.setProfile` | 系统引擎首次能力查询、账号解析、构造与绑定，注意嵌套事件不可重复相加 |
| `Chuan.readerAsset`、`Chuan.installReader`、`Chuan.idleProfileCleanup` | 脚本读取和注册、首次可用页面后的空闲清理 |
| `Chuan.create`、`Chuan.configure`、`Chuan.loadUrl`、`Chuan.reload` | 创建与主动加载次数。站内导航和网络重定向应结合站点记录核查 |
| `Chuan.reuseReady`、`Chuan.reuseLoading`、`Chuan.reuseError` | 已就绪、加载中、错误页面复用 |
| `Chuan.commitVisible`、`Chuan.pageFinished` | 宿主接受的主文档事件。完成只在缺少提交时作为回退 |
| `Chuan.visualState`、`Chuan.visualPreDraw` | DOM 可绘制等待及后续绘制前标记。取消也会结束等待，需核对绘制标记 |
| `Chuan.readerCandidate`、`Chuan.signIn`、`Chuan.error` | 首次可用状态的分类。欢迎和官方验证入口归入安全页面组 |
| `Chuan.rendererGone`、`Chuan.destroy` | 异常退出清理和普通回收 |

### 复现应用阶段跟踪

[Perfetto 配置](webview-local.pbtxt)只指定 Local 包作为应用跟踪目标，另含系统活动管理事件和进程名称。请使用没有私人数据的专用测试机，关闭其他应用，原始轨迹留在本地。整机轨迹可能包含其他进程信息。只需在项目根目录打开终端，确认 adb 只连接该设备，并为每轮使用新的文件名。以下命令适用于支持输入重定向的 shell 和 Windows 命令提示符。

```sh
adb shell perfetto --background-wait --txt -c - -o /data/misc/perfetto-traces/chuan-001.pftrace < docs/webview-local.pbtxt
```

命令返回进程号后开始操作。记录冷启时，先关闭测试包再启动。记录热切换时，先完成四站加载，再开始采集并按顺序点选。每条轨迹只测一种场景。确认有效窗口内没有其他页面导航。采样满 180 秒会自动停止，之后执行以下命令。若系统不支持 `--background-wait`，去掉该参数，在另一个终端操作并等采集命令退出。

```sh
adb pull /data/misc/perfetto-traces/chuan-001.pftrace .
trace_processor_shell query --format csv -f docs/webview-switches.sql chuan-001.pftrace
```

也可在本地 Perfetto 界面打开轨迹并运行同一个 SQL。初次选站应当出现 `cold_or_rebuild`。只有 `warm` 行反映已就绪页面的复用。若 `observed` 为 0，保留该行作为缺失样本，不能把空分位数当作零毫秒。本配置用于核对调用顺序和次数。测量真实屏幕呈现另需帧时间线。

**首轮验收目标**为热切换实际呈现 P95 不超过 100 ms，额外构造与主文档请求为零。启动试验要求 TTID P95 增幅不超过 5%，受控首内容 P95 改善目标为 10%。后台 120 秒后可归属 PSS 中位数降低目标为 15%。失活 1 秒后连续观察 5 秒，播放位置增量不超过 0.1 秒，无可听串音。跨身份读写、旧回调污染、自动重试循环和宿主退出均阻断放行。以上均为目标，不能从单元测试、桌面 Chromium 或软件模拟器推断已达标。

跟踪只使用固定事件名、平台枚举和进程内临时序号。不得记录网址、查询参数、账号、Cookie、页面正文、表单或登录截图。

# <img src="artwork/autosocial.svg" width="48" height="48" align="center" alt=""> autosocial

Android 上的 Instagram、X、小红书和抖音专用浏览器。默认打开 [Instagram Reels](https://www.instagram.com/reels/)，底栏依次为 Instagram、[X 主页](https://x.com/home)、[小红书发现页](https://www.xiaohongshu.com/explore)和[抖音推荐页](https://www.douyin.com/?recommend=1)。点按或水平拖动底栏切换网站。切回已打开的标签会复用原页面，再点当前图标则重新打开该平台的默认入口。

项目使用 Kotlin Multiplatform 和 Compose Multiplatform，目前只配置 Android 目标。浏览器的原生界面和业务逻辑使用 Kotlin。每个平台各自由独立的系统 Android WebView 加载，登录验证和视频播放由平台网页处理。

## 在 Android 模拟器预览

1. 在本地仓库根目录运行 `git switch main` 和 `git pull --ff-only origin main`，保留仓库中的 `android/`、`shared/` 和 `preview/` 三个目录。
2. 用 Android Studio 打开 **`android/`**，等待 Gradle 同步。在 Device Manager 中启动一台模拟器，推荐 Android 15（API 35）。
3. 打开 **View → Tool Windows → Build Variants**，将 `app` 的 Active Build Variant 设为 **`preview`**，选择模拟器并点击 **Run ▶**。首次构建的环境要求见下文。
4. 想看真实网页时，将 `app` 切换到 **`debug`**，再点击 **Run ▶**。两版使用不同的应用 ID，可以同时安装。

要单独看原生账号切换卡片，安装 `preview` 后在终端运行以下命令。卡片会自动展开，示例账号只存在于预览进程内。可以点选账号，或收起后切换平台，再长按当前平台图标。

```sh
adb shell am start -n app.chuan.browser.preview/app.chuan.AccountPreviewActivity
```

**autosocial Preview** 直接打开[四平台离线预览](preview/)。默认显示 Instagram，点底栏第二个图标可看 X。四个平台都让内容铺满屏幕。点右上角的放大镜，液态玻璃搜索框向左展开。切换平台会清空搜索词。预览应用不申请联网权限，提交时只显示本地提示，无需登录或安装 Node.js。

同一条 `main` 分支包含上述构建变体。新搜索框目前只在 `preview` 中，Gradle 会从 `preview/` 打包单文件 `Chuan-Brand.html`。也可以[下载该文件](https://github.com/JalanRajah/chuan/raw/refs/heads/main/preview/Chuan-Brand.html)在浏览器里打开。使用独立浏览器时，主动提交搜索会在新标签页打开当前平台的搜索网址。

**autosocial** 以阅览模式打开真实网站。可滚动看帖、打开图文和播放视频，点按或横向拖动玻璃底栏切换平台，上下拖动可移动底栏。长按当前平台图标打开账号列表。本机收藏、系统分享导入和媒体上传暂时停用。

## 在电脑上构建

准备 Android Studio、JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。设置 `JAVA_HOME`、`ANDROID_HOME`，也可以在 `android/local.properties` 设置 `sdk.dir`。Android Studio 打开仓库的 `android/` 目录，等待 Gradle 同步，选择 `app` 运行。共享模块在相邻的 `shared/` 目录，请保留整个仓库。首次构建需要连接 Google Maven 和 Maven Central。

也可在启动模拟器后，通过命令行安装和打开离线预览。Windows PowerShell 在项目根目录执行以下命令。

```powershell
Set-Location android
.\gradlew.bat :app:installPreview
adb shell am start -n app.chuan.browser.preview/app.chuan.PreviewActivity
```

macOS 或 Linux 可使用 Gradle Wrapper。

```sh
cd android
./gradlew :app:installPreview
adb shell am start -n app.chuan.browser.preview/app.chuan.PreviewActivity
```

| 构建变体 | 应用 ID | 用途 |
| --- | --- | --- |
| preview | `app.chuan.browser.preview` | 离线样例，无需账号 |
| browser | `app.chuan.browser` | 本机测试，关闭应用调试，使用开发机调试签名 |
| debug | `app.chuan.browser.debug` | Android Studio 开发和自动化测试 |
| local | `app.chuan.browser.local` | 可与浏览器并存的独立测试包，允许通过 adb 和 Perfetto 分析性能 |
| release | `app.chuan.browser.release` | 未签名发行构建，发布前需自行签名 |

需要浏览器测试包时，在 `android/` 目录运行 `./gradlew :app:assembleBrowser`，输出为 `app/build/outputs/apk/browser/app-browser.apk`。

Android 9 或更高版本可安装。浏览器版的登录会话隔离需要系统 WebView 支持 `MULTI_PROFILE`。不支持时会提示更新，应用不会退回共用会话。各平台可能限制内嵌浏览器登录或某些操作。暂未接入相机拍摄和跨站授权回调。

## 切换本机账号

- 在 X 里点左上角三横杠，侧栏左上方显示当前账号头像，下方依次显示「正在关注」和「关注者」。点「账号管理」可以保存当前 X 会话、添加账号或切换到已保存的 X 账号。这里只管理 Chuan 在本机保存的会话，登录状态由 X 官网确认。
- 展开 X 侧栏时，应用从当前网页的本人导航控件读取头像和账号标识，只显示与该标识匹配的关注数和关注者数。网页未提供的数字显示「—」，明确为零时显示「0」。每次打开时重新读取，计数不写入本地存储，也不另行请求个人主页。
- 网页限制读取图片时，仅在当前会话和账号标识都匹配时复用本机缩略图，否则显示默认人像。打开侧栏不会注册账号或刷新未读数。其他平台的侧栏暂时留空。
- 长按选中的平台图标，在弹出的列表里选择账号。再点当前账号、点列表外或按系统返回键可收起列表。弹层动效参考 [Liquid Glass Select](https://liquidglass.onemorethink.dev/docs/select)。
- 切换到另一个已保存的账号后，蓝色水波从所选账号行中心向外扩散。动效取自 [Action Button 的 Sweep](https://liquidglass.onemorethink.dev/docs/action-button)。Android 13 及以上支持实时折射，旧系统使用渐变波纹。关闭系统动画后直接切换。
- 账号卡片由 Compose 绘制，参考 [Glass Card 的磨砂样式](https://liquidglass.onemorethink.dev/docs/card)。默认宽 214 dp，每行至少 48 dp。账号较多时可在卡片内滚动。Android 12 及以上开启硬件加速时，只模糊卡片下方的网页。其他情况下使用较浓的半透明底色。
- 原来的网页会话会保留。打开账号列表时如能从官网导航识别本人昵称，应用会在本机记住该账号。无法识别时，先在官网登录，再点「保存当前账号」设置本机昵称。手动保存只给网页会话命名，无法验证登录状态。
- 点「添加账号」会为同一平台打开独立的网页会话。自行在官网登录后再次长按图标。中途切回已保存账号时，未完成的会话会保留，下次添加可继续。
- 切回上一个账号时，应用会优先恢复已加载的帖子页面和浏览位置。全应用最多额外保留一个暂停且静音的网页。登录、验证、加载中和错误页面不参与复用。退到后台或收到内存回收通知时会释放备用网页，登录配置仍然保留。没有可复用页面时从平台首页加载。
- 打开账号管理后先显示本机列表，头像在后台解码。应用在内存中最多复用 16 张缩略图，网页角标稍后更新。
- 账号列表右侧的数字取自该账号上次打开列表时网页提供的消息角标，超过 99 显示「99+」，未提供显示「—」。不后台轮询。列表中头像无法读取时使用渐变圆形图案。

## 浏览图文与视频

- 点左上角的三横杠，半透明毛玻璃侧栏从左边滑入，上下延伸至屏幕边缘，右侧渐变过渡到清晰画面。视频或帖子保持原位。点侧栏外或按系统返回键收起。Android 12 及以上开启硬件加速时可实时模糊下方画面，其他情况使用半透明底色。
- 登录、验证和欢迎页避开系统栏与玻璃底栏。输入法弹出时底栏暂时收起。
- X 时间线和小红书发现页从状态栏下方开始，列表可以从玻璃底栏后面滚过。打开帖子详情时，网页为底栏留出空间，返回后恢复列表布局。
- Instagram Reels 和抖音推荐视频延伸到屏幕上下边缘，保留系统时间、电量和手势条。抖音播放时只在底栏上方显示进度条，可点按或拖动跳转。
- 首次打开 Reels 或 X 可能要求登录。若 Instagram 显示官网欢迎页，点「Log in（登录）」进入表单，在官方网页完成登录或验证。登录后若未自动进入 Reels，再点一次底栏的 Instagram 图标。遇到 429 时请稍后再试。
- 小红书标签使用网页版「发现」入口。网站可能自动转到 [rednote](https://www.rednote.com/explore)，两个官网在同一标签内打开。为避免手机版只显示下载页，这个标签请求桌面网页并允许缩放。
- 小红书发现页按两列瀑布流排列笔记。封面保留原比例，标题最多两行，下一张笔记排在较短的列下方。网页提供的作者和点赞数仅供查看。
- 发现页和笔记详情出现 rednote 登录弹窗时，点左侧「小红书」进入官网手机号页并预选中国大陆 `+86`，点右侧「rednote」查看官网国际登录选项。左上角可返回重选，右上角关闭弹窗。实际站点、可用账号和扫码所需的应用由平台决定。若官网改版，请在原登录页手动选择区号。验证码、协议确认和登录均由用户在官网操作。
- 抖音标签加载抖音官网的推荐流。上下滑动切换作品，网页端可播放的内容以平台当前提供的为准。抖音的浏览会话和其他平台相互独立。
- 当前页显示后，若默认网络为已验证、不按流量计费的 Wi‑Fi，应用会使用当前抖音会话提前打开一次推荐页。官网可能记录这次访问并缓冲视频。预加载页保持静音和暂停，点击抖音后复用该页并尝试播放当前视频。移动网络下仍可手动打开抖音。
- 未打开的预加载页最多保留两分钟。切离 Wi‑Fi、应用退到后台或内存紧张时会提前释放。低内存设备、无法独立静音或无法在文档开始时安装播放保护的 WebView 不预加载。
- 页面优先显示帖子。应用隐藏已识别的站点导航、搜索、发布及互动控件，保留媒体播放和必要的登录验证。站点改版或页面语言变化可能影响控件识别。
- 在支持独立静音的设备上，切站、打开账号面板或离开应用时先静音原页，再请求暂停阅读页的音视频。切回抖音会尝试续播切站时中断的视频。手动暂停的影片保持暂停。其他平台仍由网站决定是否续播。不支持独立静音的设备需要点按播放，且不保留备用账号页。系统返回键可退出网页全屏。
- 打开、刷新或切换平台时，应用不显示网页加载进度条或慢加载提示。主页面加载失败时仍可点「重试」。若网站拒绝访问且没有返回页面，应用显示状态码。单张图片或视频资源请求失败不会替换整个页面。

## 结构

| 目录 | 职责 |
| --- | --- |
| [shared/src/commonMain](shared/src/commonMain/kotlin/app/chuan/) | 平台顺序、会话控制接口、帖子链接校验、收藏数据模型、Compose 界面和交互 |
| [android/app/src/main](android/app/src/main/kotlin/app/chuan/) | 系统 WebView、独立配置文件、[阅览路径](android/app/src/main/kotlin/app/chuan/Reader.kt)、[页面显示规则](android/app/src/main/assets/reader.js)、全屏与返回 |
| [android/app/src/preview](android/app/src/preview/) | 离线网页样例和原生账号切换预览 |
| [shared/src/commonTest](shared/src/commonTest/kotlin/app/chuan/) | 共享行为和链接校验测试 |
| [android/app/src/test](android/app/src/test/kotlin/app/chuan/) | WebView 导航、页面状态、标签静音、媒体选择、Room 读写及升级兼容性 |
| [android/app/src/testDebug](android/app/src/testDebug/kotlin/app/chuan/) | Robolectric 上的 Compose 交互测试 |

修改 [Network.kt](shared/src/commonMain/kotlin/app/chuan/Network.kt) 内的枚举顺序即可更改冷启动平台和底栏排列。启动时优先显示底栏。除了符合条件的抖音预加载，各网站首次打开时才创建 WebView。常规切站复用同一账号的页面和历史记录。连续退到后台 30 秒后，应用会尝试释放未选中的阅读页，尽量保留登录、验证和编辑页。系统内存紧张时可能提前回收。重建页面会丢失滚动位置和部分历史，能确认归属时优先返回公开帖子，否则回到平台首页。进程重启后按默认平台冷启动。

[BrowserController](shared/src/commonMain/kotlin/app/chuan/BrowserController.kt) 通过 `WebSession` 调用宿主，当前阅览模式不连接 `BookmarkStore`。账号列表通过 `AccountSessions` 获取当前平台的展示资料，网页会话由 Android WebView 隔离和保存。

[Reader.kt](android/app/src/main/kotlin/app/chuan/Reader.kt) 为每个平台声明欢迎页、信息流、详情和沉浸式视频的路径。Compose 和 [reader.js](android/app/src/main/assets/reader.js) 使用同一份规则。新增路径时，先按页面用途选择布局，只在对应平台内补充网页样式。登录、验证路径单独允许访问，不应用阅览样式。

## 隐私和升级

- 长按当前图标时，[账号脚本](android/app/src/main/assets/account.js)仅在允许阅览的官网页面读取本人导航控件和消息角标。昵称、账号标识、可用的小头像和上次角标数字保存在应用私有目录。不会读取私信内容、登录表单或导出会话凭据。
- 网页通过 HTTPS 直接加载。仅对已配置的官网顶层页面加载随包附带的阅览脚本，用于隐藏网页控件和限制导航。小红书标签只接受同站顶层网页的登录遮罩显示和关闭信号，使状态栏和底栏与弹窗背景同步。脚本不采集帖子正文、输入内容或 Cookie，不向网页暴露原生方法。
- 页面限制用于减少误操作，平台仍可记录浏览或播放行为。平台要求登录时仍需通过官方验证。应用不会自动登录、发布内容或代为确认弹窗。
- 旧版本的本机收藏和独立登录配置会保留。阅览模式不打开收藏数据库，不接收 Android 分享链接，不启动系统文件选择器或外部应用。
- 浏览器版延续 `library.db` 的 v1 数据结构、应用 ID 和站点配置键。使用同一签名更新同一包名可以保留已有应用数据。遇到签名冲突请勿直接卸载，卸载会清除本机资料。数据库位于应用私有目录，未额外加密，请勿在备注中保存敏感凭证。

## 测试

在 `android/` 执行下面的命令。Windows 将 `./gradlew` 替换为 `.\gradlew.bat`。

```sh
./gradlew :shared:testDebugUnitTest :app:testDebugUnitTest :app:testPreviewUnitTest :app:lintBrowser :app:lintPreview
```

自动化测试覆盖四平台标签切换、阅览路径、登录跳转和错误重试。收藏和媒体选择组件保留独立的回归测试。手动验收时检查图文滚动、帖子详情、全屏播放、系统返回和平台切换，确认网页导航、编辑入口和功能菜单没有遮挡内容。

在 Chrome 中打开 [小红书登录卡离线测试](android/app/src/test/web/xhs-login.html)，可检查翻转、返回层级、区号列表延迟加载和键盘焦点。此页面使用本地模拟弹窗，不连接平台或提交表单。

[小红书瀑布流离线测试](android/app/src/test/web/xhs-feed.html)使用本地模拟笔记，检查封面比例、标题换行、宽度变化、滚动时卡片回收和底栏留白。

[媒体离线测试](android/app/src/test/web/reader-media.html)使用本地画布生成视频，检查遮挡、动态播放、恢复和内容探测。[WebView 验收说明](docs/webview-validation.md)包含同源双账号测试、内存回收、性能测量和实验开关。

依赖的 Apache 2.0 许可文本随 APK 一起打包。

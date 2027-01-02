# <img src="artwork/autosocial.svg" width="48" height="48" align="center" alt=""> autosocial

Android 上的 Instagram、X、小红书和抖音专用浏览器。底栏默认依次为 [Instagram Reels](https://www.instagram.com/reels/)、[X 主页](https://x.com/home)、[小红书发现页](https://www.xiaohongshu.com/explore)和[抖音推荐页](https://www.douyin.com/?recommend=1)。点按或水平拖动底栏切换网站。切回已打开的标签会复用原页面，再点当前图标可打开该平台的功能菜单。

项目使用 Kotlin Multiplatform 和 Compose Multiplatform，目前只配置 Android 目标。浏览器的原生界面和业务逻辑使用 Kotlin。每个平台各自由独立的系统 Android WebView 加载，登录验证和视频播放由平台网页处理。

## 体验最新的 X 网页预览

在 `preview/` 目录运行 `npm ci` 和 `npm run dev`，在开发服务器网址末尾加上 `#x`。顶部可横滑切换「为你推荐」「正在关注」和示例列表。点「＋」选择要显示的列表。已选中「为你推荐」时，再点下箭头可打开「暂停话题推送」。首帖可以切换译文和原文。帖子下方可试用回复、转发、喜欢、浏览量、书签和分享。

网页和 Android 离线预览包使用[本地示例数据](preview/)。Android Studio 的 `debug` 版通过 WebView 直接打开各平台官网。四个平台分别参考各自 iOS 客户端的布局，保留 Android 的系统栏、手势和输入法。

## 在 Android 模拟器预览

1. 在本地仓库根目录运行 `git switch main` 和 `git pull --ff-only origin main`，保留仓库中的 `android/`、`shared/` 和 `preview/` 三个目录。
2. 用 Android Studio 打开 **`android/`**，等待 Gradle 同步。在 Device Manager 中启动一台模拟器，推荐 Android 15（API 35）。
3. 在 **View → Tool Windows → Build Variants** 里选 `app` 的 **`debug`**，选择模拟器并点击 **Run ▶**。模拟器中的应用叫 **autosocial**。同包名更新会继续使用原来的本机登录会话。
4. 未设置起始页时，调试应用打开 X。点已选中的 X 图标，选择「切换账号 → 添加账号」，在应用内的 x.com 页面完成登录。登录中途点左上角返回，可以回到原有账号。站点未提供昵称时，列表显示「X 会话 1」等本机标签。

X 的首页、列表、帖子、翻译、视频和互动由官网显示和处理。推荐与关注使用官网标签，点击玻璃底栏中已选中的 X 可打开快捷菜单。选择「搜索」打开 X 探索页，选择「个人资料」打开已识别的当前账号主页。打开过的帖子链接可从「历史」重新进入。登录后在官网执行点赞、转发、收藏等操作会影响真实账号。

[分平台样式](android/app/src/debug/assets/ios/)在匹配的页面调整布局。X 调整时间线、字号、头像、引用卡片和操作行，Instagram 与抖音保留全屏视频、调整作者与字幕，小红书按双列展示笔记。可见列表和功能由官网、语言及登录状态决定。网页结构变化或 WebView 无法识别样式时，部分元素可能仍是网页版。

切换 X 首页时间线时，预览版的列表和下划线一起横滑。联网版等官网确认选中标签后移动下划线，能识别列表容器时让正文轻移入场。动效约 0.34 秒，遵循系统的「减少动态效果」偏好。官网未切换标签或在登录页时不播放。

### 仅检查离线示例

在 **autosocial Preview** 的 X 页再点底栏 X 并选择「设置」，其他平台可点左上角的齿轮，设置面板就会从当前内容底部滑入。点第一行「设置起始页」，选择下次启动时要显示的平台。点第二行「平台管理」，在顶部搜索平台名，点结果将对应图标转到正面。长按图标拖到上方玻璃底栏，松手即可添加。长按底栏里的图标可调整顺序，拖出后松手或点右上角的减号即可移除。转盘下方列出四个平台，点右侧头像切换示例账号。按返回键可先收起账号列表，再逐层回到设置和阅读内容。

如需单独调试旧的原生账号切换卡片，安装 `preview` 后在终端运行以下命令。这个独立调试入口中的数据只存在于预览进程内，点「添加账号」同样使用外部浏览器。

```sh
adb shell am start -n app.chuan.browser.preview/app.chuan.AccountPreviewActivity
```

**autosocial Preview** 直接打开[四平台离线预览](preview/)，默认显示 Instagram。再点底栏选中的 X，选择「搜索」可查找示例帖子。其他平台点右上角的放大镜展开搜索框。预览应用不申请联网权限，无需登录或安装 Node.js。

在离线预览中，点按图标或沿底栏左右滑动都能切换平台。滑动时高亮跟随手指，松手才切换。滑回原平台松手会继续阅读。单独点按当前蓝色图标，会调暗画面并在屏幕中央从上到下展开该平台的[玻璃功能按钮](https://liquidglass.onemorethink.dev/docs/button-group)。例如，选中 X 后再点 X，点「正在关注」就会进入本地关注时间线。顶部时间线旁不另外显示 Chuan 工具栏。要回到原来的阅读位置，再点 X 选择「为你推荐」，也可以按系统返回键。每个平台的最后一个按钮都是「切换账号」。点菜单外或再点当前图标可直接收起菜单。底栏固定在屏幕底部中央，竖滑和原地长按均不会切换平台。

Gradle 会从 `preview/` 打包单文件 `Chuan-Brand.html`。也可以[下载该文件](https://github.com/JalanRajah/chuan/raw/refs/heads/main/preview/Chuan-Brand.html)在浏览器里打开。独立浏览器中的 X 只搜索示例，其他平台主动提交后会在新标签页打开对应搜索网址。

**原生阅览版**（`browser`、`local`、`release`）保留 Compose 界面和原有阅读限制。要调试新版联网界面，请选 `debug`。可滚动看帖、打开图文和播放视频，玻璃底栏固定在屏幕底部中央，距系统安全区底边 20dp。点按或横向滑动可切换平台。再点已选中的平台图标，可以打开该平台的起始内容或切换本机账号。长按当前平台图标再松手会保留阅读位置。本机收藏、系统分享导入和媒体上传暂时停用。

## 在电脑上构建

准备 Android Studio、JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。设置 `JAVA_HOME`、`ANDROID_HOME`，也可以在 `android/local.properties` 设置 `sdk.dir`。Android Studio 打开仓库的 `android/` 目录，等待 Gradle 同步，选择 `app` 运行。共享模块在相邻的 `shared/` 目录，请保留整个仓库。首次构建需要连接 Google Maven 和 Maven Central。

也可在只连接一台模拟器时通过命令行安装并打开调试应用。Windows PowerShell 在项目根目录执行以下命令。

```powershell
Set-Location android
.\gradlew.bat :app:installDebug
adb shell am start -n app.chuan.browser.debug/app.chuan.LiveActivity
```

macOS 或 Linux 可使用 Gradle Wrapper。

```sh
cd android
./gradlew :app:installDebug
adb shell am start -n app.chuan.browser.debug/app.chuan.LiveActivity
```

| 构建变体 | 应用 ID | 用途 |
| --- | --- | --- |
| preview | `app.chuan.browser.preview` | 离线样例，无需账号 |
| browser | `app.chuan.browser` | 本机测试，关闭应用调试，使用开发机调试签名 |
| debug | `app.chuan.browser.debug` | Android Studio 默认调试入口，新版 UI 和真实账号 |
| local | `app.chuan.browser.local` | 可与浏览器并存的独立测试包，允许通过 adb 和 Perfetto 分析性能 |
| release | `app.chuan.browser.release` | 未签名发行构建，发布前需自行签名 |

需要浏览器测试包时，在 `android/` 目录运行 `./gradlew :app:assembleBrowser`，输出为 `app/build/outputs/apk/browser/app-browser.apk`。

Android 9 或更高版本可安装。浏览器版的登录会话隔离需要系统 WebView 支持 `MULTI_PROFILE`。不支持时会提示更新，应用不会退回共用会话。各平台可能限制内嵌浏览器登录或某些操作。暂未接入相机拍摄和跨站授权回调。

## 本机账号

再次点按底栏当前平台的图标，在功能菜单最下方选择「切换账号」。也可以从「设置」进入「平台管理」，点任一平台右侧的头像。两处共用同一份账号列表，蓝色对勾标记当前账号。点其他账号可切换，点当前账号只收起菜单。

- 「切换账号」按键上移后固定在上方，白色列表只显示该平台的账号。账号较多时可以在列表内上下滑动，点按键或空白处可回到功能菜单。
- 在功能菜单中选择账号后回到该平台。原生浏览器的 Instagram、X、小红书分别提供 Reels、首页、发现入口。抖音依次提供「推荐」「关注」「喜欢」「收藏」，底部保留「切换账号」。
- `debug` 支持从「平台管理」进入目标账号，添加时为新账号打开独立的官网登录页。原生浏览器在平台管理中切换后保留设置页，若更改的是其他平台，下次访问该站时再打开对应会话。
- 原生浏览器只切换本机已有的 WebView 账号。登录状态由官网确认，账号列表不会创建登录会话。网页和预览 APK 使用示例资料，选择按平台保存在本机，停用本地存储时只在本次预览中生效。

## 浏览图文与视频

- 新版 X 再点底栏中的 X 打开「设置」。其他平台或原生阅览版可点左上角齿轮。圆角面板从底部升起，顶部露出一小段变暗的原页面。点左上角的 ×、轻点面板上方或下拉面板可回到原来的视频或帖子。短距离慢拉后松手，面板会回弹。
- 在「平台管理」里点返回箭头，或按系统返回键，回到设置首页。再按一次系统返回键即可继续阅读。
- 点「设置起始页」从四个平台中选择一个，蓝色对勾表示已选项。选择后立即保存到本机，下次冷启动生效。当前网站、底栏顺序和阅读位置保持不变。点选单外或按返回键可取消选择。原生浏览器、预览 APK 和网页预览各自保存偏好。
- 在「平台管理」顶部输入平台名、缩写或旧称（例如 IG、推特、RedNote）。点击匹配项或按键盘搜索键可定位图标。搜索框聚焦后留空约两秒，会显示有内容的分类入口。点空白处或按返回键收起搜索。匹配只在本机完成，不保存关键词，不访问社交网站。
- 转盘下方按平台列出账号。点右侧头像或箭头，账号浮层会覆盖在列表上，空间不够时向上展开。蓝色对勾表示当前账号。点浮层外或按返回键收起，其他行保持原位。此处仅供查看，移除底栏快捷入口不会隐藏对应的平台行。
- 原生浏览器优先显示本机已保存的账号。当前网页能识别本人身份时，会临时补充昵称、标识和可用头像。页面不会为此打开其他网站、读取私信角标或新建账号。已保存的账号仍可能需要重新登录。网页与预览 APK 使用示例资料。
- 下方轮播可左右滑动或点按定位。长按图标后拖入上方底栏，在蓝色插入位置松手。已有图标会移动到新位置。长按底栏内的图标可以排序，靠近两端会自动滚动。只有松手时才保存新顺序。
- 拖出底栏后松手，或点图标右上角的减号，可移除快捷入口。移除不会删除账号、切换当前页面或更改起始页。即使清空底栏，也可点左上角齿轮，进入「平台管理」重新添加图标。普通横滑可以查看超出宽度的图标，普通下拉可以收起面板。
- 网页预览、预览 APK 和 debug 版的轮播共用 [8 枚本地示例](preview/src/fixtures/carousel/examples.json)，共 12 枚图标。这些示例可在管理页试排，不会出现在主屏底栏和起始页列表，也不会创建账号或请求网站。browser、local 和 release 包只展示已接入平台。
- 登录、验证和欢迎页避开系统栏与玻璃底栏。输入法弹出时底栏暂时收起。
- X 时间线和小红书发现页从状态栏下方开始，列表可以从玻璃底栏后面滚过。打开帖子详情时，网页为底栏留出空间，返回后恢复列表布局。
- Instagram Reels 和抖音推荐视频延伸到屏幕上下边缘，保留系统时间、电量和手势条。抖音播放时只在底栏上方显示进度条，可点按或拖动跳转。
- 首次打开 Reels 或 X 可能要求登录。若 Instagram 显示官网欢迎页，点「Log in（登录）」进入表单，在官方网页完成登录或验证。登录后若未自动进入 Reels，再点一次底栏的 Instagram 图标。遇到 429 时请稍后再试。
- 小红书标签使用网页版「发现」入口。网站可能自动转到 [rednote](https://www.rednote.com/explore)，两个官网在同一标签内打开。为避免手机版只显示下载页，这个标签请求桌面网页并允许缩放。
- 小红书发现页按两列瀑布流排列笔记。封面保留原比例，标题最多两行，下一张笔记排在较短的列下方。网页提供的作者和点赞数仅供查看。
- 发现页和笔记详情出现 rednote 登录弹窗时，点左侧「小红书」进入官网手机号页并预选中国大陆 `+86`，点右侧「rednote」查看官网国际登录选项。左上角可返回重选，右上角关闭弹窗。实际站点、可用账号和扫码所需的应用由平台决定。若官网改版，请在原登录页手动选择区号。验证码、协议确认和登录均由用户在官网操作。
- 抖音默认打开推荐流。再次点按抖音图标，可返回推荐、查看关注动态，或打开当前抖音账号的喜欢和收藏列表。点击这些入口只导航到官网，不会更改关注、点赞或收藏状态。登录及内容可用性由抖音网页版决定。离线预览使用本地示例数据。
- 当前页显示后，若默认网络为已验证、不按流量计费的 Wi‑Fi，应用会使用当前抖音会话提前打开一次推荐页。官网可能记录这次访问并缓冲视频。预加载页保持静音和暂停，点击抖音后复用该页并尝试播放当前视频。移动网络下仍可手动打开抖音。
- 未打开的预加载页最多保留两分钟。切离 Wi‑Fi、应用退到后台或内存紧张时会提前释放。低内存设备、无法独立静音或无法在文档开始时安装播放保护的 WebView 不预加载。
- 新版 X 保留官网的帖子操作。其他站点和原生阅览模式仍隐藏部分导航、发布及互动控件。站点改版或页面语言变化可能影响控件识别。
- 在支持独立静音的设备上，切站、打开账号面板或离开应用时先静音原页，再请求暂停阅读页的音视频。切回抖音会尝试续播切站时中断的视频。手动暂停的影片保持暂停。其他平台仍由网站决定是否续播。不支持独立静音的设备需要点按播放，且不保留备用账号页。系统返回键可退出网页全屏。
- 打开、刷新或切换平台时，应用不显示网页加载进度条或慢加载提示。主页面加载失败时仍可点「重试」。若网站拒绝访问且没有返回页面，应用显示状态码。单张图片或视频资源请求失败不会替换整个页面。

## 结构

| 目录 | 职责 |
| --- | --- |
| [shared/src/commonMain](shared/src/commonMain/kotlin/app/chuan/) | 平台顺序、会话控制接口、帖子链接校验、收藏数据模型、Compose 界面和交互 |
| [android/app/src/main](android/app/src/main/kotlin/app/chuan/) | 系统 WebView、独立配置文件、[阅览路径](android/app/src/main/kotlin/app/chuan/Reader.kt)、[页面显示规则](android/app/src/main/assets/reader.js)、全屏与返回 |
| [android/app/src/debug](android/app/src/debug/) | 联网调试入口、分平台网页样式、受限的本地界面消息和 X 时间线快捷入口 |
| [android/app/src/preview](android/app/src/preview/) | 离线网页样例和原生账号切换预览 |
| [shared/src/commonTest](shared/src/commonTest/kotlin/app/chuan/) | 共享行为和链接校验测试 |
| [android/app/src/test](android/app/src/test/kotlin/app/chuan/) | WebView 导航、页面状态、标签静音、媒体选择、Room 读写及升级兼容性 |
| [android/app/src/testDebug](android/app/src/testDebug/kotlin/app/chuan/) | Robolectric 上的 Compose 交互测试 |

[Network.kt](shared/src/commonMain/kotlin/app/chuan/Network.kt) 的枚举顺序决定底栏顺序。启动时按本地保存的平台 ID 选择起始页。未设置或目标不可用时，打开当前列表的第一个平台。启动时优先显示底栏。除了符合条件的抖音预加载，各网站首次打开时才创建 WebView。常规切站复用同一账号的页面和历史记录。连续退到后台 30 秒后，应用会尝试释放未选中的阅读页，尽量保留登录、验证和编辑页。系统内存紧张时可能提前回收。重建页面会丢失滚动位置和部分历史，能确认归属时优先返回公开帖子，否则回到平台首页。进程重启后按默认平台冷启动。

[BrowserController](shared/src/commonMain/kotlin/app/chuan/BrowserController.kt) 通过 `WebSession` 调用宿主，当前阅览模式不连接 `BookmarkStore`。两个账号入口通过 `AccountSessions.observePlatformAccounts` 读取展示资料，只在点选其他已保存的账号后调用 `selectSavedAccount`，网页会话由 Android WebView 隔离和保存。

[Reader.kt](android/app/src/main/kotlin/app/chuan/Reader.kt) 为每个平台声明欢迎页、信息流、详情和沉浸式视频的路径。Compose 和 [reader.js](android/app/src/main/assets/reader.js) 使用同一份规则。新增路径时，先按页面用途选择布局，只在对应平台内补充网页样式。登录、验证路径单独允许访问，不应用阅览样式。

## 隐私和升级

- 调试应用在 打开面板和完成登录等时机从当前站点的导航区更新账号显示信息。[账号脚本](android/app/src/main/assets/account.js)只使用昵称、账号标识和可用的头像。登录和验证由站点自己的 WebView 处理。
- `debug` 直接显示 X 原网页，不向本地界面复制帖子正文、媒体或互动数字。X 历史仅在内存中保留最近打开的最多 80 条规范帖子链接，切换 X 账号或关闭会话后清空。应用内菜单使用受限的本地消息，只有随包加载的界面能调用该接口。登录表单、Cookie 和会话令牌不会传给本地界面。
- 网页通过 HTTPS 直接加载。网站样式和时间线快捷操作只对允许的官网顶层页面生效。推荐和关注的快捷操作只触发识别出的官网时间线标签。小红书标签只接受同站顶层网页的登录遮罩显示和关闭信号。
- 页面限制用于减少误操作，平台仍可记录浏览或播放行为。平台要求登录时仍需通过官方验证。应用不会自动登录、发布内容或代为确认弹窗。
- 旧版本的本机收藏和独立登录配置会保留。阅览模式不打开收藏数据库，不接收 Android 分享链接，不启动系统文件选择器或外部应用。
- 浏览器版延续 `library.db` 的 v1 数据结构、应用 ID 和站点配置键。使用同一签名更新同一包名可以保留已有应用数据。遇到签名冲突请勿直接卸载，卸载会清除本机资料。数据库位于应用私有目录，未额外加密，请勿在备注中保存敏感凭证。

## 测试

在 `android/` 执行下面的命令。Windows 将 `./gradlew` 替换为 `.\gradlew.bat`。

```sh
./gradlew :shared:testDebugUnitTest :app:testDebugUnitTest :app:testPreviewUnitTest :app:lintBrowser :app:lintPreview
```

自动化测试覆盖四平台标签切换、阅览路径、登录跳转和错误重试。收藏和媒体选择组件保留独立的回归测试。手动验收时检查图文滚动、帖子详情、全屏播放、系统返回和平台切换，确认网页导航、编辑入口和功能菜单没有遮挡内容。

在 `android/app/src` 目录运行 `python3 -m http.server 8086 --bind 127.0.0.1`，用新版 Chrome 打开 [X 原网页样式测试](http://127.0.0.1:8086/test/web/reader-x.html)。[本地测试页](android/app/src/test/web/reader-x.html)验证标签、引用帖、原有事件、页面跳转和登录样式隔离，无需真实账号。

在 Chrome 中打开 [小红书登录卡离线测试](android/app/src/test/web/xhs-login.html)，可检查翻转、返回层级、区号列表延迟加载和键盘焦点。此页面使用本地模拟弹窗，不连接平台或提交表单。

[小红书瀑布流离线测试](android/app/src/test/web/xhs-feed.html)使用本地模拟笔记，检查封面比例、标题换行、宽度变化、滚动时卡片回收和底栏留白。

[媒体离线测试](android/app/src/test/web/reader-media.html)使用本地画布生成视频，检查遮挡、动态播放、恢复和内容探测。[WebView 验收说明](docs/webview-validation.md)包含同源双账号测试、内存回收、性能测量和实验开关。

依赖的 Apache 2.0 许可文本随 APK 一起打包。

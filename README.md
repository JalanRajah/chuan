# Chuan Browser

Android 上的 Instagram 和 X 专用浏览器。默认启动时直接打开 [Instagram Reels](https://www.instagram.com/reels/)，另一项打开 [X 主页](https://x.com/home)。点按或水平拖动底栏切换网站。切回已打开的标签会复用原页面，再点当前图标则重新打开该平台的默认入口。

项目使用 Kotlin Multiplatform 和 Compose Multiplatform，目前只配置 Android 目标。浏览器的原生界面和业务逻辑使用 Kotlin。两个网站各自由系统 Android WebView 加载，登录、点赞、评论和视频播放由网页处理。

## 在 Android 模拟器预览

1. 在本地仓库根目录运行 `git switch main` 和 `git pull --ff-only origin main`，保留仓库中的 `android/`、`shared/` 和 `preview/` 三个目录。
2. 用 Android Studio 打开 **`android/`**，等待 Gradle 同步。在 Device Manager 中启动一台模拟器，推荐 Android 15（API 35）。
3. 打开 **View → Tool Windows → Build Variants**，将 `app` 的 Active Build Variant 设为 **`preview`**，选择模拟器并点击 **Run ▶**。首次构建的环境要求见下文。
4. 想看真实网页时，将 `app` 切换到 **`debug`**，再点击 **Run ▶**。两版使用不同的应用 ID，可以同时安装。

**Chuan Preview** 直接打开[离线样例](preview/)，Instagram 使用本地短视频，X 使用静态图文。应用不申请联网权限，无需登录或安装 Node.js。构建时只会从 `preview/` 打包 `Chuan-Brand.html`。也可以[下载该文件](https://github.com/JalanRajah/chuan/raw/refs/heads/main/preview/Chuan-Brand.html)在浏览器里打开。

**Chuan Browser** 直接打开真实网站，保留网页自己的操作按钮。长按当前选中的平台图标可打开浏览器菜单。两版都支持点按、横向拖动切换平台和上下拖动调整位置。选中的图标为蓝色，未选中的 Instagram 使用彩色渐变，X 使用黑底白标。浏览器版用 Compose 绘制透明底栏，透光与按压效果和离线样例中的 WebGL 透镜略有差异。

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
| local | `app.chuan.browser.local` | 另装一份独立的本机测试包 |
| release | `app.chuan.browser.release` | 未签名发行构建，发布前需自行签名 |

需要浏览器测试包时，在 `android/` 目录运行 `./gradlew :app:assembleBrowser`，输出为 `app/build/outputs/apk/browser/app-browser.apk`。

Android 9 或更高版本可安装。浏览器版的登录会话隔离需要系统 WebView 支持 `MULTI_PROFILE`。不支持时会提示更新，应用不会退回共用会话。各平台可能限制内嵌浏览器登录或某些操作。暂未接入相机拍摄和跨站授权回调。

## 浏览图文与视频

- 首次打开 Reels 或 X 可能要求登录。请在官方网页完成登录或验证。Instagram 的登录跳转通常带有返回 Reels 的地址，若登录后停在其他页面，可再点 Instagram 图标。
- 真实帖子、视频流、点赞以及评论控件由各平台的手机网页提供。显示内容取决于账号、网络和网页版本，手机网页的布局可能与原生客户端不同。
- 具备独立标签静音能力时，允许网页自行控制视频起播，应用切入后台或切换平台会静音非活动页面。其他设备可能需要点按播放。网页发起全屏播放后可用系统返回键退出。
- 主页面长时间没有显示时可以重试。若网站拒绝访问且没有返回页面，应用显示状态码。单张图片或视频资源请求失败不会替换整个页面。
- 可在错误页或长按当前图标打开的菜单中选择「外部打开」。确认后由系统打开当前帖子的公开链接或平台默认入口。不会传递登录地址、查询参数或 Chuan 的登录状态。外部浏览器和平台客户端使用各自的会话。

## 上传图片和视频

1. 在 Instagram 或 X 手机网页中打开平台自己的发布界面，点添加图片或视频。
2. 在 Android 系统照片选择器中选取已有的媒体。设备不支持照片选择器时会打开系统文件选择器。是否允许多选及可接受的媒体类型由网页决定。
3. 确认选择后，当前网页即可读取所选媒体，可能立即开始上传。预览、编辑、格式与大小限制、发布及上传进度由平台网页处理。有些账号或移动网页可能没有视频发布入口。

应用仅临时访问所选文件，不申请读取完整相册的权限，不在本机收藏中保存媒体副本。取消选择、切换平台或重新加载网页会放弃尚未交给网页的选择。已交给网站的文件由网站处理。

## 结构

| 目录 | 职责 |
| --- | --- |
| [shared/src/commonMain](shared/src/commonMain/kotlin/app/chuan/) | 平台顺序、会话控制接口、帖子链接校验、收藏数据模型、Compose 界面和交互 |
| [android/app/src/main](android/app/src/main/kotlin/app/chuan/) | 系统 WebView、独立配置文件、[媒体选择](android/app/src/main/kotlin/app/chuan/WebMediaPicker.kt)、全屏、系统分享、返回和 Room 持久化 |
| [android/app/src/preview](android/app/src/preview/) | 在独立的 WebView 中加载随包附带的离线样例 |
| [shared/src/commonTest](shared/src/commonTest/kotlin/app/chuan/) | 共享行为和链接校验测试 |
| [android/app/src/test](android/app/src/test/kotlin/app/chuan/) | WebView 导航、页面状态、标签静音、媒体选择、Room 读写及升级兼容性 |
| [android/app/src/testDebug](android/app/src/testDebug/kotlin/app/chuan/) | Robolectric 上的 Compose 交互测试 |

修改 [Network.kt](shared/src/commonMain/kotlin/app/chuan/Network.kt) 内的枚举顺序即可更改冷启动平台和底栏排列。每个网站首次打开时才创建 WebView。屏幕切换后，同一 Activity 中的页面、滚动位置和历史记录继续保留。进程重启后回到第一个网站，网站可能要求重新验证。

[BrowserController](shared/src/commonMain/kotlin/app/chuan/BrowserController.kt) 通过 `WebSession` 调用宿主，借助 `BookmarkStore` 读写本机收藏。界面只接收域名、返回和前进状态、加载进度、错误提示和可收藏的规范链接。增加其他平台目标时，需要为其实现网页承载、存储和系统事件处理。

## 隐私和升级

- 网站通过 HTTPS 直接加载。Chuan 不会读取帖子正文、注入脚本或导出登录 Cookie。站外 HTTPS 链接由用户确认后交给外部应用。
- 长按已选中的平台图标可打开菜单，使用网页导航、本机收藏和重置本站登录。重置仅影响当前站点在 Chuan 内的配置文件，不会清除收藏或另一个站点的登录。
- 本机收藏支持链接导入、Android 文本分享、标题、标签与备注。导入时去除跟踪参数，只有主动选择打开原文才会访问该链接。
- 浏览器版延续 `library.db` 的 v1 数据结构、应用 ID 和站点配置键。使用同一签名更新同一包名可以保留已有应用数据。遇到签名冲突请勿直接卸载，卸载会清除本机资料。数据库位于应用私有目录，未额外加密，请勿在备注中保存敏感凭证。

## 测试

在 `android/` 执行下面的命令。Windows 将 `./gradlew` 替换为 `.\gradlew.bat`。

```sh
./gradlew :shared:testDebugUnitTest :app:testDebugUnitTest :app:testPreviewUnitTest :app:lintBrowser :app:lintPreview
```

自动化测试通过模拟会话和本地文件提供器覆盖交互，运行时无需真实账号。媒体测试覆盖系统选择器与网页文件回调之间的流程。真机上可在两个网站分别使用非敏感测试图片和短视频验证添加、取消后重选、预览及移除。在网页支持时还可验证多选。发布会影响真实账号。

真机验证时先冷启动打开 Instagram，登录后上滑浏览两条 Reels。切到 X 查看图文和视频，确认后台站点没有声音。再切回 Instagram 检查页面是否保留，重复点按图标检查能否返回 Reels。另需验证输入法、视频全屏与系统返回、断网重试、从外部分享帖子和覆盖安装。依赖的 Apache 2.0 许可文本随 APK 一起打包。

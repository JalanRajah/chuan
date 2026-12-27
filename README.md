# Chuan Browser

Android 上的 Instagram 和 X 专用浏览器。应用打开后直接加载底栏第一个网站的手机网页版，默认是 Instagram。点按或水平拖动底栏可以切换网站，再点当前图标回到对应网站的首页。

项目使用 Kotlin Multiplatform 和 Compose Multiplatform，目前只配置 Android 目标。所有应用界面和业务逻辑都使用 Kotlin。两个网站各自由系统 Android WebView 加载，登录、点赞、评论和视频播放由网页处理。

## 离线体验新版底栏

在 [preview](preview/) 中可查看透明玻璃底栏的截图和源码。也可以[下载单文件预览](https://github.com/JalanRajah/chuan/raw/refs/heads/main/preview/Chuan-Brand.html)，用浏览器打开，体验点按、横滑切换和上下拖动。预览使用本地模拟内容，独立于 Android 应用。

## 在电脑上构建

准备 Android Studio、JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。设置 `JAVA_HOME`、`ANDROID_HOME`，也可以在 `android/local.properties` 设置 `sdk.dir`。Android Studio 打开仓库的 `android/` 目录，等待 Gradle 同步，选择 `app` 运行。共享模块在相邻的 `shared/` 目录，请保留整个仓库。首次构建需要连接 Google Maven 和 Maven Central。

Windows PowerShell 在项目根目录执行以下命令。

```powershell
Set-Location android
.\gradlew.bat :app:assembleBrowser
adb install -r app/build/outputs/apk/browser/app-browser.apk
```

macOS 或 Linux 可使用 Gradle Wrapper。

```sh
cd android
./gradlew :app:assembleBrowser
adb install -r app/build/outputs/apk/browser/app-browser.apk
```

| 构建变体 | 应用 ID | 用途 |
| --- | --- | --- |
| browser | `app.chuan.browser` | 本机测试，关闭应用调试，使用开发机调试签名 |
| debug | `app.chuan.browser.debug` | Android Studio 开发和自动化测试 |
| local | `app.chuan.browser.local` | 另装一份独立的本机测试包 |
| release | `app.chuan.browser.release` | 未签名发行构建，发布前需自行签名 |

Android 9 或更高版本可安装。登录会话隔离需要系统 WebView 支持 `MULTI_PROFILE`。不支持时会提示更新，应用不会退回共用会话。各平台可能限制内嵌浏览器登录或某些操作。暂未接入相机拍摄和跨站授权回调。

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
| [shared/src/commonTest](shared/src/commonTest/kotlin/app/chuan/) | 共享行为和链接校验测试 |
| [android/app/src/test](android/app/src/test/kotlin/app/chuan/) | 网页媒体选择与回调、导航安全边界、Room 读写及升级兼容性 |
| [android/app/src/testDebug](android/app/src/testDebug/kotlin/app/chuan/) | Robolectric 上的 Compose 交互测试 |

修改 [Network.kt](shared/src/commonMain/kotlin/app/chuan/Network.kt) 内的枚举顺序即可更改冷启动平台和底栏排列。每个网站首次打开时才创建 WebView。屏幕切换后，同一 Activity 中的页面、滚动位置和历史记录继续保留。进程重启后回到第一个网站，网站可能要求重新验证。

[BrowserController](shared/src/commonMain/kotlin/app/chuan/BrowserController.kt) 通过 `WebSession` 调用宿主，借助 `BookmarkStore` 读写本机收藏。界面只接收域名、返回和前进状态、加载进度、错误提示和可收藏的规范链接。增加其他平台目标时，需要为其实现网页承载、存储和系统事件处理。

## 隐私和升级

- 网站通过 HTTPS 直接加载。Chuan 不会读取帖子正文、注入脚本或导出登录 Cookie。站外 HTTPS 链接由用户确认后交给外部应用。
- “⋯”菜单提供网页导航、本机收藏和重置本站登录。重置仅影响当前站点在 Chuan 内的配置文件，不会清除收藏或另一个站点的登录。
- 本机收藏支持链接导入、Android 文本分享、标题、标签与备注。导入时去除跟踪参数，只有主动选择打开原文才会访问该链接。
- 浏览器版延续 `library.db` 的 v1 数据结构、应用 ID 和站点配置键。使用同一签名更新同一包名可以保留已有应用数据。遇到签名冲突请勿直接卸载，卸载会清除本机资料。数据库位于应用私有目录，未额外加密，请勿在备注中保存敏感凭证。

## 测试

在 `android/` 执行下面的命令。Windows 将 `./gradlew` 替换为 `.\gradlew.bat`。

```sh
./gradlew :shared:testDebugUnitTest :app:testDebugUnitTest :app:lintBrowser
```

自动化测试通过模拟会话和本地文件提供器覆盖交互，运行时无需真实账号。媒体测试覆盖系统选择器与网页文件回调之间的流程。真机上可在两个网站分别使用非敏感测试图片和短视频验证添加、取消后重选、预览及移除。在网页支持时还可验证多选。发布会影响真实账号。

其他真机验证项包括网站登录、切换后滚动位置、输入法、视频全屏与系统返回、断网重试、从外部分享帖子和覆盖安装。依赖的 Apache 2.0 许可文本随 APK 一起打包。

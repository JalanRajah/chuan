# Chuan Browser · Android

专用于 Instagram 和 X 的轻量浏览器。打开应用，直接进入底栏第一个平台的手机网页版。当前顺序是 Instagram、X。只有点击第二个平台时才会创建它的网页。未登录时，网站可能显示登录页。

## 使用

- 点击底栏切换网站。再次点击已选中的图标，会回到该网站首页。平台顺序由 [platforms](src/data/model.ts) 定义，启动页和底栏共用这份配置。
- 登录、浏览、点赞、评论和视频播放都在网站内操作。网页自行决定可用功能。应用没有混合动态页。
- 打开底栏「⋯」可以后退、前进、刷新、管理本机收藏或重置本站登录。支持直接收藏单条帖子的规范链接，也可以通过 Android 分享菜单或「本机收藏」导入链接。
- 系统返回键先退出全屏或关闭菜单和弹窗，然后回退当前网站的历史。没有可回退页面时退出应用。切换网站时保留各自当前页面。进程重启时重新打开列表首项。

## 本地构建

需要 Node.js 24、JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。设置 `JAVA_HOME`、`ANDROID_HOME`，确保 Android Studio 能找到 npm。在项目根目录执行以下命令。Windows PowerShell 可将 `./gradlew` 换为 `.\gradlew.bat`。

```sh
npm ci
cd android
./gradlew :app:assembleBrowser
adb install -r app/build/outputs/apk/browser/app-browser.apk
```

此测试包的应用 ID 为 `app.chuan.browser`，使用本机调试签名，关闭应用调试。可以与原来的 Chuan 并排安装，登录状态和收藏相互独立。Android Studio 的 debug 变体也进入新版，应用 ID 为 `app.chuan.browser.debug`。开发者签名不同的同包名 APK 无法覆盖安装。

Android 9 及以上版本可安装。请使用较新的 Android System WebView，至少要达到 111，另需支持 WebMessageListener 和 MULTI_PROFILE。部分手机系统缺少这些功能，应用会提示更新。平台可能限制嵌入式浏览器登录，跨站授权、文件上传、摄像头和第三方应用跳转可能无法使用。

## 开发和验证

- `npm run dev` 在电脑预览底栏、菜单和收藏。预览中的官网链接会打开新标签，登录态不会同步给手机。完整浏览流程需要在 Android 上测试。
- `npm test` 运行离线单元测试。运行 `npx playwright install chromium` 后可以用 `npm run test:ui` 验证两种启动顺序、窄屏布局、平台切换、收藏和重置。也可以设置环境变量 `CHROMIUM_PATH` 使用本机 Chromium。这组测试模拟 Android 消息，不访问真实平台。
- 在 `android/` 下运行 `./gradlew :app:testBrowserUnitTest :app:lintBrowser`。真机需另测登录验证、输入法、网页视频全屏、切换时的页面状态和系统返回。
- [旧版聚合阅读器](docs/reader.md) 保留为独立的 reader 变体，方便对照。新版 APK 不包含旧版的采集脚本、样例动态或媒体代理。

## 架构与隐私

| 模块 | 职责 |
| --- | --- |
| [Browser.tsx](src/browser/Browser.tsx) 和 [useBrowser.ts](src/browser/useBrowser.ts) | 本地 React 界面、GlassTabBar、菜单和网页可用区域 |
| [BrowserActivity.kt](android/app/src/browser/kotlin/app/chuan/BrowserActivity.kt) | 装载本地资源、处理 Android 安全区域和返回手势、接收分享 |
| [BrowserTabs.kt](android/app/src/browser/kotlin/app/chuan/BrowserTabs.kt) | 两个按需创建的 Android WebView，各自管理会话、网页历史和全屏 |
| [BrowserPolicy.kt](android/app/src/browser/kotlin/app/chuan/BrowserPolicy.kt) | 校验网页地址，向本地 UI 提供域名、导航状态、加载进度和可收藏的帖子链接 |
| [Library.kt](android/app/src/main/kotlin/app/chuan/Library.kt) | 保存链接、标题、标签和备注到应用私有的 Room 数据库 |

应用直接加载官网，使用系统 WebView 的默认移动端标识。每个平台使用独立的 WebView 配置文件，登录会话由 WebView 管理。应用不向平台页面注入脚本，不读取帖子正文或登录表单。只有本机打包的界面能使用原生消息桥。站外 HTTPS 链接由用户确认后交给外部应用处理。

重置会切换到新的站点配置文件并清理旧 Cookie 和网站存储，残留的旧配置会在后续启动时尝试删除。重置只作用于本应用的本机数据，不会撤销其他设备的登录。收藏数据库没有额外加密，请勿在备注里保存密钥。

## 组件许可

[GlassTabBar](https://liquidglass.onemorethink.dev/docs/tab-bar) 和 [GlassMenu](https://liquidglass.onemorethink.dev/docs/menu) 使用官方注册表的[底栏源码](https://liquidglass.onemorethink.dev/r/tab-bar.json)和[菜单源码](https://liquidglass.onemorethink.dev/r/menu.json)，UI SDK 的两项依赖固定在 `0.1.0-beta.13`。组件和动效的 MIT 声明位于 `public/liquid-glass-license.txt`，前端依赖声明由 Vite 输出到 `dependencies.md`。项目自有代码的开源许可证和正式签名仍由作者在公开发布前确定。

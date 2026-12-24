# Chuan · Android

一个本地优先的 Instagram 和 X 内容浏览与收藏工具。当前为 `0.1.0-alpha.1` 开发版，适合继续修改界面、适配数据和验证交互。

## 先在手机上试用

1. 安装调试 APK，打开后会看到带「示例」标记的四条本机动态。示例无需登录，不发起平台请求。可以点正文放大查看，点书签收藏。
2. 底栏的 Chuan 图标显示「全部」动态，点 Instagram 或 X 图标只看对应平台。右上角「⋯」菜单可进入「来源」「收藏」和「我的」。收藏页也能用底栏筛选，和首页分别记住本次浏览的选择。
3. 在「来源」选择 Instagram 或 X，在平台网页自行登录并进入平台首页，再点右上角「完成」。验证成功会关闭示例模式。重复以上步骤连接另一平台。也可展开「自定义接口」，验证并保存已获授权的只读 JSON 地址。
4. 点「⋯」里的「导入链接」，粘贴 Instagram 或 X 帖子链接，也可以从其他应用通过 Android 的纯文本分享菜单发送给 Chuan。确认链接后可填写标题、标签和备注。导入不会自动访问网页。重复导入相同的规范链接会更新原记录。
5. 在「我的」切换纯文字阅读或示例模式，查看隐私说明及组件许可。清空收藏需要确认，保留接口配置。卸载将移除本机资料。

在首页再点一次底栏已选中的图标，会回到顶部并刷新当前内容。Instagram 刷新关注动态及其中可用的视频，X 刷新当前的「为你推荐」或「正在关注」。点已选中的「全部」或右上角「⋯」里的「刷新动态」会刷新所有已连接来源。点其他平台只切换视图，收藏页的底栏只做筛选。

Android 的登录来源使用各平台自己的网页会话。登录 X 后，首页默认读取「为你推荐」，可切换到「正在关注」，选择保存在本机。向下浏览接近列表底部时，会沿原页面继续加载，自动去重并保留已显示的帖子。单看 X 推荐时保留平台顺序，和 Instagram 关注帖一起显示时按批次合并。读取范围受网页版功能、页面布局、账号验证和网络条件影响，不能保证完整时间线。浏览器版用于界面和 JSON 接口开发，不读取电脑上的平台登录状态。

滑到可播放的视频时，Chuan 会在卡片内静音播放。点画面暂停或继续，左下角控制声音，右下角进入全屏。滑走、切到其他页面或进入后台会暂停播放。「纯文字阅读」隐藏配图和视频。平台未提供可用视频时，可以点正文进入详情，再点「打开原文」。

## 本地构建

需要 Node.js 24 LTS、JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。将 `JAVA_HOME`、`ANDROID_HOME` 指向本机安装目录，也可在 `android/local.properties` 设置 `sdk.dir`。首次安装依赖和构建需要网络。

在项目根目录执行以下命令。Android Studio 可直接打开 `android/`，确保其构建环境能找到 npm。Windows 下将 `./gradlew` 换成 `gradlew.bat`。

```sh
npm ci
npm test
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Gradle 会执行 `npm run build:android`，将前端资源打入 APK，无需开发服务器。调试版应用 ID 为 `app.chuan.debug`，Android 9 起可安装。界面要求 Android System WebView 111 或更高版本并支持 WebMessageListener。缺少 WebGL2 或启用减少动画时，底栏可直接切换。

使用个人账号时，建议在普通零售系统的自用手机上安装本地版。运行 `./gradlew :app:assembleLocal`，安装 `app/build/outputs/apk/local/app-local.apk`。此包使用本机调试签名，ID 为 `app.chuan.local`，关闭应用调试并排除样例，与调试版的数据相互独立。它仅用于本地测试。登录还要求 WebView 支持独立配置文件（MULTI_PROFILE）。

`./gradlew :app:assembleRelease` 生成未签名包，ID 为 `app.chuan`，不含样例。发布签名和私钥由维护者管理。本地重新构建的调试签名可能不同，无法覆盖另一签名的同包名安装。建议开发时使用自己的构建或单独设备，避免卸载丢失收藏。

## 前端迭代

```sh
npm run dev
npm run build
npm run preview
```

- `npm run preview:file` 生成独立的 `dist/Chuan.html`，方便检查 UI。浏览器预览用 localStorage，受浏览器的本地文件和跨域访问限制。它与 APK 的数据相互独立。
- `npm test` 用两份样例检查字段、日期、长 ID、重复项、路径和链接校验。
- `npx playwright install chromium` 后可执行 `npm run test:ui`。也可以把 `CHROMIUM_PATH` 指向已安装的 Chromium。测试使用拦截的模拟响应，涵盖读源、失败隔离、收藏增删改、窄屏和键盘。截图在 `test-results/`。
- 原生单元测试使用仅在测试进程受信的本地 HTTPS 服务，检查两份样例读取、请求方法、Cookie 隔离、错误状态、重定向、内容类型和响应大小。生产包不含测试证书。
- Room 测试使用 Robolectric 和原生 SQLite，关闭数据库后重新打开，验证更新、去重、排序、单条移除和清空。首次运行会下载 Android 测试运行时。
- 在目标真机补测系统分享、返回手势、动态字体、深色模式、输入法避让、底栏拖动、慢网和断网。浏览器测试无法衡量手机上的 WebGL 性能。

## 代码导航

| 路径 | 职责 |
| --- | --- |
| `src/App.tsx`、`src/ui.tsx`、`src/styles.css` | 页面状态、对话框、共享组件、主题和布局 |
| `src/screens/` | 平台底栏与功能菜单、首页、来源配置、收藏列表与编辑器 |
| `src/components/liquid-glass/` | GlassTabBar、GlassMenu、玻璃渲染与本地性能适配 |
| `src/data/model.ts`、`adapters.ts`、`links.ts` | 内容模型、平台字段映射、地址和原文校验 |
| `src/data/useFeeds.ts`、`runtime.ts`、`preview.ts` | 独立读取、合并与错误处理，原生消息协议与开发预览 |
| `fixtures/` | 脱离平台的自定义样例与调试照片 |
| `android/app/src/main/kotlin/app/chuan/` | 本地 WebView 宿主、HTTPS 读取与 Room 数据库 |
| `android/app/schemas/` | Room 结构快照，升级时保留历史版本并添加迁移 |
| `tests/`、`android/app/src/test/` | 前端、契约和原生单元测试 |

[接口配置与样例](docs/sources.md)说明输入格式、限制和下一步如何接实际字段。[长期方案](docs/android-plan.md)记录最初的研究和后续设想，当前版本的范围以上文为准。

## 玻璃动效与性能

首页菜单使用 GlassMenu 的 `quick` 节奏。连续慢帧期间，`render-budget.ts` 暂时限制玻璃画布的像素密度，静止后恢复。页面文字、媒体和着色器保持原样。底栏只采样覆盖区域内的帖子，`data-glass-stack` 仅适用于按垂直位置排列、互不重叠的普通文档流子元素。

更新上游组件时请保留 `engine.ts` 的动画计时与采样适配、`glass-popup.tsx` 的固定背景判断及 `dom-snapshot.ts` 的可见范围查询。运行 `npm test`、`npm run test:ui` 后，在启用 WebGL2 的设备上复查首页滚动、菜单展开和底栏拖动。

## 本机数据与许可

用户收藏保存在应用私有 Room 数据库。模式、地址、路径和随机会话配置名保存在 SharedPreferences。已排除系统备份和设备迁移。没有额外的数据库加密，不要在地址、标签或备注里存放密钥。Chuan 界面只加载本地资源和经过校验的图片及视频。登录页与阅读页在独立 WebView 中运行，无法使用 Chuan 原生消息桥。登录时应用请求关闭 WebView 调试，调试系统镜像仍可能允许调试。

[GlassTabBar](https://liquidglass.onemorethink.dev/docs/tab-bar) 和 [GlassMenu](https://liquidglass.onemorethink.dev/docs/menu) 使用官方注册表的[底栏源码](https://liquidglass.onemorethink.dev/r/tab-bar.json)和[菜单源码](https://liquidglass.onemorethink.dev/r/menu.json)，UI SDK 的两项依赖固定在 `0.1.0-beta.13`。组件和动效的 MIT 声明位于 `public/liquid-glass-license.txt`，前端依赖声明由 Vite 输出到 `dependencies.md`。调试照片见 [来源及 Unsplash 许可](fixtures/credits.txt)。项目自有代码的开源许可证和正式签名仍由作者在公开发布前确定。

# Chuan · Android

一个本地优先的 Instagram 和 X 内容浏览与收藏工具。当前为 `0.1.0-alpha.1` 开发版，适合继续修改界面、适配数据和验证交互。

## 先在手机上试用

1. 安装调试 APK，打开后会看到带「示例」标记的四条本机动态。示例无需登录，不发起平台请求。可以点正文放大查看，点书签收藏。
2. 在「首页」或「收藏」点 ＋，粘贴 Instagram 或 X 帖子链接，也可以从其他应用通过 Android 的纯文本分享菜单发送给 Chuan。确认链接后可填写标题、标签和备注。导入不会自动访问网页。重复导入相同的规范链接会更新原记录。
3. 在「来源」点 Instagram 或 X，展开「查看 JSON 样例」。有获准使用的地址后，填入 HTTPS 地址和可选的 JSON 路径，点「测试并保存」。原生弹窗会显示目标地址。校验成功后切换到接口模式。保留示例模式时不会自动读取已配置的来源。
4. 在「我的」切换纯文字阅读或示例模式，查看隐私说明及组件许可。清空收藏需要确认，保留接口配置。卸载将移除本机资料。

应用没有内置已验证的 IG 或 X 内部接口。样例字段是本项目约定的输入格式。当前只处理文本与原文链接，示例配图随调试包安装。没有平台登录、自动抓取、凭证管理、在线互动、搜索、话题时间线或 AI 功能。仅支持 Android，浏览器版用于界面开发。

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
| `src/App.tsx`、`src/ui.tsx`、`src/styles.css` | 四个导航入口、对话框、共享组件、主题和布局 |
| `src/screens/` | 首页、来源配置、收藏列表与编辑器 |
| `src/components/liquid-glass/` | 指定的 GlassTabBar 组件与动效，保留上游源码和许可 |
| `src/data/model.ts`、`adapters.ts`、`links.ts` | 内容模型、平台字段映射、地址和原文校验 |
| `src/data/useFeeds.ts`、`runtime.ts`、`preview.ts` | 独立读取、合并与错误处理，原生消息协议与开发预览 |
| `fixtures/` | 脱离平台的自定义样例与调试照片 |
| `android/app/src/main/kotlin/app/chuan/` | 本地 WebView 宿主、HTTPS 读取与 Room 数据库 |
| `android/app/schemas/` | Room 结构快照，升级时保留历史版本并添加迁移 |
| `tests/`、`android/app/src/test/` | 前端、契约和原生单元测试 |

[接口配置与样例](docs/sources.md)说明输入格式、限制和下一步如何接实际字段。[长期方案](docs/android-plan.md)记录最初的研究和后续设想，当前版本的范围以上文为准。

## 本机数据与许可

用户记录保存在应用私有 Room 数据库。非敏感的模式、地址和路径保存在 SharedPreferences。已排除系统备份和设备迁移。没有额外的数据库加密，不要在地址、标签或备注里存放密钥。页面只能装载 APK 本地资源。发布构建关闭 WebView 调试。

[GlassTabBar](https://liquidglass.onemorethink.dev/docs/tab-bar) 使用 [官方注册表源码](https://liquidglass.onemorethink.dev/r/tab-bar.json)，UI SDK 的两项依赖固定在 `0.1.0-beta.13`。组件和动效的 MIT 声明位于 `public/liquid-glass-license.txt`，前端依赖声明由 Vite 输出到 `dependencies.md`。调试照片见 [来源及 Unsplash 许可](fixtures/credits.txt)。项目自有代码的开源许可证和正式签名仍由作者在公开发布前确定。

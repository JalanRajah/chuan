# Chuan Reader · 旧版阅读器

这里保留了旧版聚合阅读器的交互说明，供维护和对照使用。当前默认入口为 [Chuan Browser](../README.md)。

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

## 运行旧版

在仓库根目录运行 `npm ci`，然后执行 `npm run dev:reader`。可用 `npm run test:reader` 运行旧版交互测试。Android 端在 `android/` 下运行 `./gradlew :app:assembleReader :app:testReaderUnitTest`，安装 `app/build/outputs/apk/reader/app-reader.apk`。包名为 `app.chuan.reader`。

旧版专用代码位于 `android/app/src/reader/`，单元测试位于 `android/app/src/testReader/`。参见[接口配置](sources.md)和[最初的架构方案](android-plan.md)。

## 玻璃动效与性能

首页菜单使用 GlassMenu 的 `quick` 节奏。连续慢帧期间，`render-budget.ts` 暂时限制玻璃画布的像素密度，静止后恢复。页面文字、媒体和着色器保持原样。底栏只采样覆盖区域内的帖子，`data-glass-stack` 仅适用于按垂直位置排列、互不重叠的普通文档流子元素。

更新上游组件时请保留 `engine.ts` 的动画计时与采样适配、`glass-popup.tsx` 的固定背景判断及 `dom-snapshot.ts` 的可见范围查询。运行 `npm test`、`npm run test:reader` 后，在启用 WebGL2 的设备上复查首页滚动、菜单展开和底栏拖动。

## 本机数据与许可

用户收藏保存在应用私有 Room 数据库。模式、地址、路径和随机会话配置名保存在 SharedPreferences。已排除系统备份和设备迁移。没有额外的数据库加密，不要在地址、标签或备注里存放密钥。Chuan 界面只加载本地资源和经过校验的图片及视频。登录页与阅读页在独立 WebView 中运行，无法使用 Chuan 原生消息桥。登录时应用请求关闭 WebView 调试，调试系统镜像仍可能允许调试。

[GlassTabBar](https://liquidglass.onemorethink.dev/docs/tab-bar) 和 [GlassMenu](https://liquidglass.onemorethink.dev/docs/menu) 使用官方注册表的[底栏源码](https://liquidglass.onemorethink.dev/r/tab-bar.json)和[菜单源码](https://liquidglass.onemorethink.dev/r/menu.json)，UI SDK 的两项依赖固定在 `0.1.0-beta.13`。组件和动效的 MIT 声明位于 `public/liquid-glass-license.txt`，前端依赖声明由 Vite 输出到 `dependencies.md`。调试照片见 [来源及 Unsplash 许可](../fixtures/credits.txt)。项目自有代码的开源许可证和正式签名仍由作者在公开发布前确定。

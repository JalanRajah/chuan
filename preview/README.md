# Chuan 侧边栏与站内搜索预览

底栏从左到右为 Instagram、X、小红书和抖音。启动时先看到 Instagram 的冲浪画面。切换到 X 可以滚动阅读图文，小红书展示双列笔记，抖音播放本地短视频。帖子和账号均为示例。

## 运行

- **Android 模拟器** 选用同一条 `main` 分支的 [`preview` 构建变体](../README.md#在-android-模拟器预览)。应用使用内置的 `Chuan-Brand.html`，无联网权限。提交搜索后会提示未发送搜索词。访问真实网页的 `debug` 变体沿用原有界面。
- **浏览器** 下载 [Chuan-Brand.html](https://github.com/JalanRajah/chuan/raw/refs/heads/main/preview/Chuan-Brand.html) 并打开。预览内容都在单文件内，输入时没有远程请求。主动提交后会在新标签页打开当前平台的搜索网址，实际结果受平台登录和访问条件影响。
- 在独立预览的网址末尾加上 `#ig`、`#x`、`#xhs` 或 `#dy` 可指定启动平台。

## 交互

- 点击左上角的三横杠，液态毛玻璃侧栏从屏幕顶部铺到底部，靠右逐渐变透明。当前视频或帖子保持原位，侧栏外的内容仍然清晰。点击侧栏外、按 Esc 或 Android 系统返回键收起。
- 在 X 侧栏左上角可看到当前示例账号的头像和「正在关注」「关注者」两项统计。点击下方的「账号管理」打开与长按 X 图标相同的列表。切换账号后，头像和两项数字一起更新。示例选择只在本次预览中生效，不连接真实账号。
- 点击右上角的放大镜或按 Ctrl / Command + K，液态玻璃搜索框向左展开，最大宽度 240 px，高度 38 px。收起时只显示放大镜，点击区域为 48 × 48 px。按 Esc 收起。Android 预览也支持系统返回键。
- 占位文字和查询目标跟随当前平台。切换平台会清空输入，并保留各自的阅读位置。再次点选当前平台可回到顶部。
- 点按或横向拖动切换平台，竖向拖动调整底栏位置，长按当前平台可预览账号切换。底栏保留彩色应用图标，选中图标变为蓝色。键盘聚焦底栏后可用方向键、Home 和 End 切换。
- 选择其他账号时，[蓝色水波](https://liquidglass.onemorethink.dev/docs/action-button)从该行中心向外扩散。再次点按或滑动可立即操作，开启“减少动态效果”后直接切换。
- 点击抖音视频可暂停或继续，拖动进度条可跳转。

## 本地开发

在 `preview/` 下使用 Node.js 24 和 npm。

```sh
npm ci
npm test
npm run build
```

`npm run dev` 启动开发服务器。要把修改同步给 Android 模拟器，将 `dist/Chuan-Brand.html` 复制到本目录覆盖 `Chuan-Brand.html`，再运行 `preview`。仅运行 Android 版无需前端工具链。

`src/platform.ts` 描述各平台的搜索能力，`src/Search.tsx` 负责 [Seek](https://bencho.dev/blocks/seek?corner=18) 式展开动效和提交。未配置搜索的站点只显示提示。新增平台时要同时注册对应的底栏项和内容面板。

`src/account-wave.ts` 使用 [Sweep](https://liquidglass.onemorethink.dev/docs/sweep) 的波纹时间曲线和渲染器。静态画面支持折射，播放中的视频保留实时画面并叠加波纹。无 WebGL2 时使用 CSS 渐变。

`src/lib` 基于 [GlassTabBar](https://liquidglass.onemorethink.dev/docs/tab-bar) 和 [GlassCard](https://liquidglass.onemorethink.dev/docs/card) 的 MIT 版源码。底栏沿用 Card 的透明材质和 Tab Bar 的弹簧透镜。无可用 WebGL2 时改用 CSS 玻璃，支持减少动态效果。[LICENSES.txt](LICENSES.txt) 列出素材和组件许可。依赖许可也随单文件提供。

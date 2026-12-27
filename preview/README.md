# Chuan 离线预览 · 品牌图标与蓝色选中态

未选中时，Instagram 用彩色渐变图标，X 用黑底白标。选中时只显示蓝色线标，保留 Clear 透明玻璃和原有的按压透镜。

这是 IG 和 X 的本地界面样例。预览只使用随附的视频和图片，无需登录或联网。Android 的 [preview 构建变体](../README.md#在-android-模拟器预览) 会打包当前目录下的 `Chuan-Brand.html`。其他构建变体使用真实网站。

![Instagram 与 X 的透明玻璃底栏在深浅背景、视频和图片上的选中效果](Brand-Detail.png)

## 体验

[下载 Chuan-Brand.html](https://github.com/JalanRajah/chuan/raw/refs/heads/main/preview/Chuan-Brand.html)，保存后用浏览器打开，无需安装开发工具。Instagram 页可播放随附的短视频，X 页是静态图文示例。

- 点按图标或左右拖动切换平台，上下拖动可调整底栏位置。
- 点击视频可暂停或继续播放，拖动进度条可跳转。
- 用键盘聚焦底栏后，可使用方向键、Home 和 End 切换平台。

## 本地构建

使用 Node.js 24 和 npm，在仓库的 `preview/` 目录中运行以下命令。

```sh
npm ci
npm run build
```

使用 `npm run dev` 可本地调试。`npm run build` 将脚本、样式、媒体和许可声明打包到 `dist/Chuan-Brand.html`。更新仓库中的单文件预览时，将构建结果复制到当前目录的 `Chuan-Brand.html`。

## 实现

- `src/main.tsx` 提供两个示例页面和只含图标的底栏，库内的文字标签保留给屏幕阅读器。
- `src/style.css` 设置选中蓝色、普通图标色及尺寸。宽度为 412 像素时，底栏约为 110 × 48 像素。
- `src/dock.ts` 处理上下拖动，避免竖向拖动误切换。横向交互交给 Tab Bar。
- `src/lib` 基于 [GlassTabBar](https://liquidglass.onemorethink.dev/docs/tab-bar) 和 [GlassCard](https://liquidglass.onemorethink.dev/docs/card) 的 MIT 版源码。原版 Tab Bar 的 surface 不包含 clear。此处为其增加 Card 使用的 clear 材质，保留组件原有的液态透镜和弹簧参数。玻璃和透镜通过同一引擎绘制，视频帧直接参与折射。无 WebGL2 时使用透明 CSS 底色，系统开启减少动态效果时简化切换。
- `LICENSES.txt` 列出素材来源与组件许可。前端依赖的许可随离线 HTML 一同提供。

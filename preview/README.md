# Chuan 平台菜单与内容预览

玻璃底栏默认从左到右为 Instagram、X、小红书和抖音。默认起始页为 Instagram 的冲浪画面。切换到 X 可以滚动阅读图文，小红书展示双列笔记，抖音播放本地短视频。帖子和账号均为示例。

## 运行

- **X 交互预览** 按[本地开发](#本地开发)启动开发服务器并打开 `/#x`，或在浏览器打开构建生成的 `dist/Chuan-Brand.html`。Android 预览包使用仓库中的 `preview/Chuan-Brand.html`，包含同一套 X 时间线和帖子操作。
- **Android 模拟器** 选择 [`debug`](../README.md#在-android-模拟器预览)，用独立 WebView 访问真实网站。再次点选中的 X，选择「切换账号 → 添加账号」进入官网。X 正文、媒体和互动由官网处理。[网页样式](../android/app/src/debug/assets/ios/)按各平台的 iOS 布局调整。`preview` 仅供检查离线样例，无联网权限。
- **浏览器** 下载 [Chuan-Brand.html](https://github.com/JalanRajah/chuan/raw/refs/heads/main/preview/Chuan-Brand.html) 并打开。预览内容都在单文件内，输入时没有远程请求。X 只筛选本地帖子，其他平台主动提交后会在新标签页打开当前平台的搜索网址，实际结果受平台登录和访问条件影响。
- 在独立预览的网址末尾加上 `#ig`、`#x`、`#xhs` 或 `#dy` 可指定启动平台。

## 交互

- 在 X 再点底栏当前图标并选择「设置」，其他平台点左上角的齿轮，设置面板直接从底部滑入，上方露出一小段变暗的原页面。预览链接可加 `#settings` 直达设置页。
- 点左上角的 ×、轻点面板上方或下拉面板可继续阅读。慢拉一小段后松手，面板会回弹。按 Esc 或 Android 系统返回键可逐层返回。
- 点「设置起始页」，选中 Instagram、X、小红书或抖音。选项右侧的蓝色对勾表示当前起始页。点选单外、按 Esc 或 Android 返回键会取消。选完仍保留当前阅读内容，刷新网页或重新启动预览后生效。
- 网页将起始平台 ID 写入本机的 `chuan.startPage`。没有保存记录或平台已移除时自动选第一项。使用 `#ig`、`#x`、`#xhs` 或 `#dy` 的预览链接会临时指定平台，移除片段后刷新即可查看保存的起始页。
- 进入「平台管理」（预览链接可加 `#platforms` 直达），在顶部搜索平台名或简称，例如「推特」「IG」「小红书」。点击结果，或用方向键和回车确认，对应图标会转到正面。搜索只在本机匹配，不会修改底栏、起始页或当前平台。
- 空搜索框聚焦约两秒后，右侧会浮出当前有内容的分类。选择分类可单独浏览「已添加」「可添加」或「示例」。点空白处或按返回键可退出搜索。
- 搜索框下方是可编辑的底栏，下方轮播按需显示 4 个可用平台和 8 枚示例图标。点按或左右滑动可浏览图标，长按约 0.4 秒，图标本身会在原位轻轻放大。直接松手会复位，拖到上方底栏再松手即可添加。重复拖入同一图标只会改变位置。示例可以试排，仅在管理页显示。
- 底栏和转盘位于页面中上部。下方列出 Instagram、X、小红书和抖音，右侧叠放各自的示例头像。点击 X 的头像可在浮层中切换三个账号，当前账号带有蓝色对勾。浮层根据可用空间向上或向下展开，不改变平台行的位置。轻点外部、按 Esc 或在预览 APK 中按返回键收起。选中账号后保持在平台管理页。底栏排序不会改变列表顺序。
- 长按上方图标拖动排序。空间不足时可以横滑，拖动中停在边缘会自动滚动。拖出底栏后松手或点右上角减号移除。清空后仍可点左上角齿轮，进入「平台管理」重新添加。底栏顺序保存在本机的 `chuan.dockPlatforms.v1`，与页面、账号和起始页分开。
- 键盘聚焦轮播后可用左右方向键、Home 和 End 选图标，Enter 或空格添加。聚焦减号后按左右方向键排序，按 Enter 移除。拖动时按 Esc 取消操作。平时按 Esc 或点左上角箭头返回设置，面板下拉或点面板上方可直接回到原来的内容。
- X 的搜索入口在底栏 X 菜单中，也可按 Ctrl / Command + K，输入时匹配示例帖、引用和作者。其他平台点右上角放大镜或按快捷键打开液态玻璃搜索框。按 Esc 或 Android 系统返回键收起。
- 占位文字和查询目标跟随当前平台。切换平台会清空输入，并保留各自的阅读位置。
- 点按其他平台图标，或沿底栏左右滑动，松手切到高亮的平台。可以一次滑过多个图标，滑回当前平台松手不会弹出菜单。底栏固定在屏幕底部中央，距安全区底边 20px。竖滑和原地长按均不切换内容。键盘聚焦底栏后可用方向键、Home 和 End 切换平台。
- 再点当前蓝色图标，背景变暗，屏幕中央从上到下依次显示各个功能。每项是独立的浅色 [Liquid Glass Button Group](https://liquidglass.onemorethink.dev/docs/button-group) 胶囊，始终显示图标和名称。横屏或分屏高度不足时，底栏会暂时隐藏，避免遮挡功能按钮。极窄的分屏可以上下滚动查看所有入口。
- 四组菜单都以「切换账号」结尾。点按后，其他功能暂时收起，按键上移并固定。白色实底列表从下方展开，根据账号数量调整高度。超出可用空间时只滚动列表，重新打开时当前账号会自动进入视野。
- 点标题、空白处或按返回键可回到功能菜单。平台管理里的头像按钮保留 [GlassSelect](https://liquidglass.onemorethink.dev/docs/select) 效果，两处选中的账号同步，其他平台保持不变。
- 用 `?accounts=many#ig` 预览每个平台各有 14 个账号时的滚动效果。测试账号只存在于当前预览，不会覆盖普通预览保存的账号。
- X 参考 iOS 客户端的横滑时间线。点击「正在关注」或其他列表时，下划线和帖子同步滑动约 0.34 秒，每个列表保留阅读位置。开启系统「减少动态效果」后直接切换。点「＋」可增减示例列表。首帖可点「显示原文」切换译文。其他平台保留顶部返回箭头。切回时保留上次打开的内容页。
- 已选中「为你推荐」时，再点标题或下箭头，底部弹出「暂停话题推送」。九个话题可多选，每个话题从开启时起暂停 24 小时。关掉单项可提前恢复，点「重置」恢复全部。选择按示例账号保存在本机，刷新后继续计时，仅过滤推荐页的示例帖。「正在关注」、列表、搜索和历史不受影响。联网版由 X 官方网页提供实际功能，本地选择不会同步到 X。
- 网页预览中，再点一次选中的 X 可打开「为你推荐」「正在关注」「历史」「个人资料」「搜索」「设置」，底部保留「切换账号」。点「为你推荐」回到原来的阅读位置。「历史」按示例账号记录本次打开网页后看过的帖子，重复浏览只显示最近一次，刷新后清空。「个人资料」随示例账号切换。以上内容不会与真实 X 账号同步。
- X 在线预览的配图下方依次是回复、转发、喜欢、浏览量、书签和分享。点柱形图查看浏览量。点转发可选择直接转发或引用，点帖子右上角「⋯」可关注、取消关注或查看书签。示例账号各自保留本次页面中的操作，刷新后清空。回复和引用只在本次预览里可见。
- 分享普通示例帖时，复制的是指向预览站点的链接，例如 `?post=orbit#x`。打开链接会把对应示例帖放在首位。链接不包含当前账号和回复。分享个人资料里的示例帖时仅使用正文。手机不支持系统分享时仍可复制。
- 想取消选择，可以点菜单外的空白处、再点当前图标或按返回键。仅展开和收起菜单不会重置视频进度或播放状态。
- 键盘聚焦选中图标后按 Enter 或空格展开，上下键切换功能，Home 和 End 跳至两端。按 Enter 或空格选中，按 Esc 返回。开启「减少动态效果」后跳过展开和收起动效。
- 点击抖音视频可暂停或继续，拖动进度条可跳转。再次点按底栏抖音图标可查看「关注」「喜欢」或「收藏」。点「推荐」回到原视频，保留播放位置和暂停状态。

## 网页源码中的平台功能菜单

以下内容入口都使用本地示例。Instagram「快拍」点画面左右两侧切换图片，「Reels」和抖音「推荐」可点按暂停或继续播放本地短片。抖音的关注动态、喜欢和收藏列表均为演示，不会读取或更改真实账号。

在 x86 和 x86_64 的 Android 标准模拟器中，预览包会启用组件自带的 CSS 毛玻璃，避开软件显卡绘制折射时的兼容问题。底栏支持点按和横滑，滑动时蓝色图标和高亮滑块指示落点。手机和独立网页在支持 WebGL 2 时使用完整的折射效果。

| 平台 | 示例入口 |
| --- | --- |
| Instagram | 快拍、Reels、探索 |
| X | 为你推荐、正在关注、历史、个人资料、搜索、设置 |
| 小红书 | 笔记、同城、话题 |
| 抖音 | 推荐、关注、喜欢、收藏 |

[platform.ts](src/platform.ts) 定义平台菜单，[PlatformActions.tsx](src/PlatformActions.tsx) 渲染图标，[dock.ts](src/dock.ts) 区分点按与滑动。X 在 [XPreview.tsx](src/XPreview.tsx) 处理横向时间线、列表和本地搜索，由 [XTopicSheet.tsx](src/XTopicSheet.tsx) 管理话题暂停，由 [XFeed.tsx](src/XFeed.tsx) 展示示例帖。联网版只让 [SiteControls.tsx](src/SiteControls.tsx) 展示必要的辅助控件。其余平台的本地内容见 [sectionData.ts](src/sectionData.ts) 和 [ActionContent.tsx](src/ActionContent.tsx)。

## 本地开发

在 `preview/` 下使用 Node.js 24 和 npm。

```sh
npm ci
npm test
npm run build
```

`npm run dev` 启动开发服务器。要把修改同步给 Android 模拟器，将 `dist/Chuan-Brand.html` 复制到本目录覆盖 `Chuan-Brand.html`，再运行 `debug`。仅运行 Android 版无需前端工具链。

检查长按动效时，分别按住正中和两侧的图标。图标应以自身中心为原点平滑放大约 10%，保持原来的颜色和轮廓。拖入底栏时，只有与底栏重叠的部分出现玻璃折射。轻微移动手指时图标应留在原位，底栏减号保持可见。松手后检查转盘位置和底栏顺序均未变化。

检查拖动折射时，在支持 WebGL 2 的浏览器打开 `#platforms`，将 Mastodon 图标拖到底栏右端，停留 5 秒。拖动时图标与玻璃重叠的部分应有折射，沿底栏移动时高光应跟随手指，松手后只留一枚正常大小的图标。长按换位，途中停留 3 秒，分别测试松手、移出再移入和取消。检查原位、落点、玻璃边缘和搜索框都没有放大的图标残影。使用 CSS 降级模式时可以验证高光和拖放，但无法验证 WebGL 折射。

`src/platform.ts` 描述各平台的搜索能力，`src/Search.tsx` 负责其他平台的 [Seek](https://bencho.dev/blocks/seek?corner=18) 式展开动效和提交。未配置搜索的站点只显示提示。新增平台时要同时注册对应的底栏项和内容面板。

`src/AppSettingsPane.tsx` 定义设置面板和标题栏，`src/StartPagePicker.tsx` 负责起始平台选择，`src/settingsPull.ts` 处理面板下拉手势。[`src/PlatformManagementPage.tsx`](src/PlatformManagementPage.tsx) 使用底栏的平台列表和图标，轮播布局位于 [`src/platformRing.ts`](src/platformRing.ts)。[`src/dockEditor.ts`](src/dockEditor.ts) 处理长按、落点、边缘滚动和本地保存。主屏按顺序展示已固定的真实平台，搜索和功能菜单仍由当前平台决定。

X 预览中的账号和帖子是虚构示例。首帖头像 `launch-avatar.webp` 和火山插图 `volcano.webp` 为此次预览生成，仅用于本地样例。

额外的 8 个示例图标来自 [Simple Icons](https://simpleicons.org/)，仅用于设计预览。前端和 Android debug 版共用 [examples.json](src/fixtures/carousel/examples.json)。示例只记录用于排列的图标 ID，没有登录或跳转地址。来源及标志权利说明见 [NOTICE.txt](src/fixtures/carousel/NOTICE.txt)。

「平台管理」在应用内改编自 [React Bits Circular Carousel](https://reactbits.dev/c/components/circular-carousel) 的 orbit 布局和手势逻辑，保留了手动对齐，移除了示例照片、入场旋转和自动播放。作者及 MIT + Commons Clause 条款见 [LICENSES.txt](LICENSES.txt)。

`src/lib` 基于 [GlassTabBar](https://liquidglass.onemorethink.dev/docs/tab-bar)、[GlassSearch](https://liquidglass.onemorethink.dev/docs/search)、[GlassCard](https://liquidglass.onemorethink.dev/docs/card) 和 [GlassButtonGroup](https://liquidglass.onemorethink.dev/docs/button-group) 的 MIT 版源码。底栏沿用 Card 的透明材质和 Tab Bar 的弹簧透镜。无可用 WebGL2 时改用 CSS 玻璃，支持减少动态效果。[LICENSES.txt](LICENSES.txt) 列出素材和组件许可。依赖许可也随单文件提供。

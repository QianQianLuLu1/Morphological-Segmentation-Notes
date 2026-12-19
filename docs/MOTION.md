# 拆词记 · 交互动效实现与验证

本文分为三部分：前半部分描述**当前源码（交互动效二期）**的实际实现；后半部分保留**一期调试包 `790c…`** 的截图、帧时间和滚动测量，作为历史证据。历史数据不代表当前二期源码的性能或完整界面。

当前二期调试包为 `release/交互动效二期/拆词记-交互动效二期-调试版.apk`，演示录像为 `release/交互动效二期/拆词记-交互动效二期-演示.mp4`。调试包 ID 为 `com.chaiciji.app.debug`，与原正式版并存，收藏和学习数据各自保存。

## 一、当前实现（二期）

### 材质、背景取样与点触光感

- [Glass](../app/src/main/java/com/chaiciji/app/Glass.java) 为每个窗口维护一套材质配置。「真实」「自然」「柔和」的模糊半径分别为 6 dp、14 dp、24 dp，并同时调整着色层浓度和取样分辨率；默认「自然」，选择保存在本机偏好中。
- 背景由 `Glass.Source` 通过 `RenderNode` 记录显示列表。`Glass.Pane` 只在硬件加速且存在可用显示列表时进行降采样和 `RenderEffect` 模糊；没有可用背景时提高底色不透明度作为回退。
- 首页卡包与横屏侧栏不直接与页面内容重叠，页面取样只在标签页内容与悬浮导航重叠时启用。导航取样还会叠入底层纸张背景，且不把自身画进取样源。
- 切换材质时，在两个固定半径的模糊结果之间按 `Motion.SWAP`（212 ms）插值，不在每帧重新创建模糊效果。中途再次切换会保留上一次结果，最多缓存两份样本。
- 「点触光感」由 [Motion](../app/src/main/java/com/chaiciji/app/Motion.java) 的 `Press` 和 `Light` 实现。按下时在控件局部坐标点亮径向光晕，松开后约 196 ms 内衰减；触摸被列表接管、取消、禁用、视图移除或无障碍操作结束时清理状态。它监听触摸事件但不拦截原有点击、拖动和开关行为。

### 页面过渡与返回手势

- [PageMotion](../app/src/main/java/com/chaiciji/app/PageMotion.java) 负责标签切换、二级页打开/关闭、详情展开、翻面及同主题卡包切换。真实的新页面立即加入视图树并接收输入；旧页面只作为短期绘制层保留，在退场完成后移除。
- 接入系统预测式返回回调。系统提供手势进度时，当前页面随进度缩放、轻微平移、纵向随手指偏移并变淡；取消时回弹到原位，完成时执行原返回动作。屏幕左右边缘均可触发，方向由手势边缘决定。
- 打开已获得卡片时，[PaperFlight](../app/src/main/java/com/chaiciji/app/PaperFlight.java) 把详情与原卡片位置连接起来；关闭详情时收回原位置并恢复焦点。普通标签与二级页使用透明度、短位移和纸张色过渡，快速反向切换时只保留当前可见的旧页面，避免多层叠加。
- 当前过渡时长常量为：按下 78 ms、松开 196 ms、短反馈 165 ms、替换 212 ms、标签 252 ms、页面 288 ms、纸张 345 ms。退出动画约 128–150 ms；这些数值位于 `Motion` 和 `PageMotion` 中。

### 拆包、卡牌与列表反馈

- [PackStage](../app/src/main/java/com/chaiciji/app/PackStage.java) 负责包装、撕口、碎片、粒子、发光与高刷新率请求。静止阅读后停止重绘并释放持续高刷请求；减少动态效果时会关闭或压缩粒子与翻面动画。
- [CardTurn](../app/src/main/java/com/chaiciji/app/CardTurn.java) 按绝对时间采样翻面轨迹，不依赖逐帧累加。首张时长为 `896 + 稀有度 × 28` ms，后续卡片为 `716 + 稀有度 × 26` ms；轨迹包含升起、缩放、Y 轴翻转、回弹和正面停稳。
- `Motion.FoilSweep` 在卡面翻转中段绘制沿卡面移动的斜向反光；`Motion.Deck` 在五连抽未揭开时绘制至多两层错位牌堆边缘。首张牌仍复用拆包阶段的碎片和光效。
- [Screens](../app/src/main/java/com/chaiciji/app/Screens.java) 的图鉴筛选、学习评分和详情加入模式使用就地更新、焦点保持与位移动画；「我的」页的收集进度使用 `CollectionMeter` 渐进填充。评分和筛选只替换变化的内容，保留列表位置和标题。
- 无障碍方面，答案揭晓前不把隐藏释义放入文本或无障碍树；翻面动画期间场景不向无障碍服务暴露临时层；过渡中的退场页不接收输入和焦点。

### 减少动态效果与测试边界

打开「我的 → 偏好设置 → 减少动态效果」，或把系统动画时长设为零后，页面过渡、返回手势缩放、粒子、翻面、点触光晕和填充动画会停止或直接落到终态，但撕包、提示、查看答案、评分、返回和焦点恢复仍可执行。震动由独立开关控制。

当前源码的自动化用例盘点：

| 测试类 | 类型 | 用例数 |
| --- | --- | ---: |
| [RulesTest](../app/src/test/java/com/chaiciji/app/RulesTest.java) | JVM | 4 |
| [CardTurnTest](../app/src/test/java/com/chaiciji/app/CardTurnTest.java) | JVM | 1 |
| [StoreTest](../app/src/androidTest/java/com/chaiciji/app/StoreTest.java) | Android 设备 | 2 |
| [ViewTest](../app/src/androidTest/java/com/chaiciji/app/ViewTest.java) | Android 设备 | 4 |
| [InteractionTest](../app/src/androidTest/java/com/chaiciji/app/InteractionTest.java) | Android 设备 | 10 |

JVM 单测、Lint 与设备测试的执行边界和最近结果统一记录在[测试记录](TESTS.md)。二期新增的返回手势、纸张过渡、牌堆和扫光尚未形成与一期同等规模的双模拟器帧时间实测；没有新版实测数据时，不把一期帧率套用到当前源码。

---

## 二、一期历史验收与测量（`790c…`）

以下内容均对应一期调试包，发布于 2026 年 12 月 16 日，适用于 Android 12 及以上。它保留在 `release/动效升级/`，用于追溯一期材质和点触方案；当前源码已在其上加入二期过渡和卡牌动效。

### 一期界面与点触

「点触光感」开关本身是实时预览。切换三档可观察开关背后的蓝色圆弧、星形和橙色底纹，也可打开首页模式选择或在图鉴向上滚动，观察卡片颜色透过悬浮导航。选择存于本机，默认「自然」，点触光感默认开启。

| 真实 · 6 dp | 自然 · 14 dp | 柔和 · 24 dp |
| --- | --- | --- |
| 保留更多轮廓和底色 | 模糊纹理，保留色块 | 增强雾面，弱化底层细节 |
| ![真实](screens/motion/clear.png) | ![自然](screens/motion/natural.png) | ![柔和](screens/motion/soft.png) |

表中数值为一期模糊半径。材质同时改变着色层浓度；背景取样和模糊在文字、图标下方绘制。系统可能因硬件、节能状态或设置限制跨窗口模糊，此时弹窗会提高底色不透明度；关闭系统跨窗口模糊后，应用内硬件模糊仍可独立工作。

| 触点发光 | 关闭光感后按在同一位置 | 模式弹窗 |
| --- | --- | --- |
| ![光感开启](screens/motion/contact.png) | ![光感关闭](screens/motion/off.png) | ![跨窗口模糊](screens/motion/mode.png) |

在 Android 15 的 810 × 1800 原图中，对预览区 `x ∈ [280,580)`、`y ∈ [1159,1240)` 分别求 RGB 三通道像素标准差再取平均，一期三档依次为 **11.99、7.04、3.44**；重启后「柔和」仍为 3.44。该数值描述纹理对比度，包含着色和模糊的共同影响。

同一按压位置 (460,1192) 的 RGB 从关闭时的 (205,215,228) 变为开启时的 (231,236,242)；离开光心的 (318,1192) 各通道变化不超过 1。两张截图均在按住期间采集，随后发送取消事件。

### 一期交互路径

| 场景 | 一期可观察的反馈 |
| --- | --- |
| 首页和导航 | 切换词池时包装透色渐变，选中底片连续滑动；底部导航常驻，横屏移到侧边。 |
| 拆包和翻面 | 包装从首页位置过渡到拆封区；沿封口拖动时局部亮起，松手保留撕痕；五连抽结果依次出现。 |
| 学习与复习 | 切换模式只更新下方内容；提示、释义逐步出现，单词标题保留；回答后显示评分，评分后进入下一词。 |
| 图鉴和详情 | 筛选就地更新，详情从所点卡片位置展开，加入其他模式直接更新按钮，返回恢复列表位置。 |
| 我的和弹窗 | 收集进度渐进填充，开关、历史项与弹窗响应按压。 |

| 撕到一半 | 挑战模式 | 查看答案 | 五连抽结果 |
| --- | --- | --- | --- |
| ![保留撕痕](screens/motion/tear.png) | ![回想](screens/motion/challenge.png) | ![释义](screens/motion/answer.png) | ![本包一览](screens/motion/summary.png) |

| 学习自评 | 图鉴 | 滚动后 | 已得卡详情 |
| --- | --- | --- | --- |
| ![自评](screens/motion/grade.png) | ![收藏图鉴](screens/motion/grid.png) | ![滚动](screens/motion/grid-moved.png) | ![加入学习](screens/motion/detail.png) |

![横屏提示](screens/motion/hint.png)

一期同样支持「我的 → 偏好设置 → 减少动态效果」及系统动画时长设为零：仍可撕包、切换、答题和评分，漂浮、粒子、翻转、位移动画和点触光晕停止，选中状态和即时按压明暗保留。

### 一期实现记录

- `Glass` 使用 Android 12 的 `RenderNode` 复用背景绘制指令，以 `RenderEffect` 在控件范围内降采样模糊；切档在两个半径的结果间过渡。首页和横屏导航直接取纸张背景，竖屏滚动页取下方实时内容，没有逐帧截屏或像素读回。
- `Motion` 统一按压、回弹、入场与光感，按下时以局部坐标点亮渐变并裁切到控件轮廓；滚动接管、取消、禁用、列表复用和视图移除时清理反馈。
- `ChoiceBar`、`Popups`、`PackStage`、`MainActivity` 负责选择器、原生弹窗、包装和揭晓中断；`WordSheet` 在揭晓前不把隐藏答案放进文本或无障碍树。以上文件名与职责延续到当前源码，但二期已增加 `PageMotion`、`PaperFlight`、`CardTurn`、`FoilSweep`、`Deck` 与 `CollectionMeter` 等实现。

### 一期自动化与场景记录

一期调试 APK 的 SHA-256 为 `790c509b70e56fa4f1af10412a716d76eae36956260b00a369ac57da5e001006`，对应 `release/动效升级/拆词记-动效升级-调试版.apk` 与 `release/动效升级/SHA256.txt`。当时在一期源码快照上记录的结果如下：

| 项目 | 一期记录 | 验证点 |
| --- | --- | --- |
| `RulesTest` | 4 / 4 | 抽卡、筛选、复习间隔、刷新率选择 |
| `StoreTest` | Android 12、15 各 2 / 2 | 真实词库抽取、持久化、满图鉴、历史及进度 |
| `ViewTest` | 两台各 3 / 3 | 续撕、隐藏答案、重复揭晓保护、局部光感、开关、减少动效及取消触摸 |
| `InteractionTest` | 两台各 4 / 4 | 快速切页、旧页参与短暂绘制、设置恢复、分段选择与焦点 |
| Android Lint | 通过 | 一期构建的 `lintDebug` 未发现问题 |

一期场景复核记录包括：Android 15 离线选择「六级 · 挑战」，半撕后转横屏再回竖屏保留撕痕，翻面时切后台可恢复；图鉴打开详情并加入另一模式后保留滚动位置；Android 12 在减少动态效果和系统动画为零时仍可拆包，弹窗在启用/禁用模糊间切换仍可用；640 × 1280、320 dpi、130% 字号下检查了窄屏图鉴、横屏首页与评分布局。

**一期演示录像** 位于 `release/动效升级/拆词记-交互动效演示.mp4`，从 Android 15 模拟器直接录制，720 × 1600、约 44 秒，无音轨。章节可跳至 1.2 秒的材质和光感、8.9 秒的词池、13.8 秒的续撕和五连抽、29 秒的学习、36.1 秒的图鉴。

## 三、一期拆包与翻面帧时间（历史数据）

[一期数据](performance/motion/final/)来自上述 `790c…` 调试 APK。两台 x86_64 模拟器分别运行，采样期间未录屏。两者均为 320 dpi、竖屏、系统动画开启、词池「全部」、模式「入门」、材质「自然」、点触光感开启、减少动态效果关闭。模拟器使用 WHPX 和主机 GPU，Vulkan 关闭。

| 系统与屏幕 | 呈现帧 / 24 秒 | 平均帧率 | 18 个窗口范围 | 各窗口 P95 最大值 | 最长间隔 | 系统标记丢帧 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [Android 12 · 720 × 1520 · 90 Hz](performance/motion/final/api31.csv) | 2,156 | 89.83 fps | 88.5–91 fps | 14.01 ms | 32.37 ms | 0 |
| [Android 15 · 810 × 1800 · 120 Hz](performance/motion/final/api35.csv) | 2,831 | 117.96 fps | 106–120 fps | 14.18 ms | 29.97 ms | 6 |

每台连续做三轮。每轮从操作前计时，取单抽撕包 2 秒、五连抽撕包 2 秒和第 2 至 5 张翻面各 1 秒。以 Perfetto 的 SurfaceFlinger 显示帧去重并排除丢弃帧，合计 8 秒。时间标记精度约 10 ms，单个短窗口边界可能相差一帧。系统的 `Dropped Frame` 计数只反映被丢弃的应用图层帧，迟到帧仍可能呈现。

Android 12 第一轮五连抽出现 32.37 ms 间隔，三轮平均距离 90 fps 约 0.17 fps；Android 15 最慢的 1 秒出现在第三轮第 2 张。上述测量只对应一期指定场景和设备，未接入实体手机，不能据此保证当前二期的刷新率、持续发热后的性能或马达手感。

### 一期诊断期的波动

下面保留一期调试过程中各自独立的三轮样本，来自不同的中间构建和主机负载，不能直接推断某一项改动的性能收益：

| 中间构建 SHA-256 前八位 | Android 12 平均 fps | Android 15 平均 fps | 说明 |
| --- | ---: | ---: | --- |
| `030a67e3` | [88.38](performance/motion/before/api31.csv) | [108.88](performance/motion/before/api35.csv) | 导航按需取样之前 |
| `f356b479` | [59.67](performance/motion/concurrent/api31.csv) | [63.33](performance/motion/concurrent/api35.csv) | 试用额外底色缓存，主机负载波动明显，单窗口最低 14 fps；未采用该缓存 |
| `bbcff4db` | — | [56.54](performance/motion/pre-bridge/api35.csv) 和 [113.58](performance/motion/pre-bridge-repeat/api35.csv) | 退出转场修正前的同一构建两批结果；复测三轮主机平均 CPU 负载约 64%、50%、37%，对应 103.50、117.38 和 119.88 fps |

一期最终包去掉了额外底色缓存，仅在滚动内容与导航重叠时取样页面；修正了旧页面移除时布局标志被清空导致退出过渡跳过的逻辑。原 1.0.0 对照数据见[原版帧率报告](PERFORMANCE.md)。

### 一期实时模糊下的图鉴滚动

Android 12、90 Hz，图鉴未加筛选。每次从图鉴顶部开始，在相同位置沿纵向从 (364,1220) 滑到 (364,756)，每档连续滑动 3 次，每次 1.6 秒。取下发指令后第 0.3 秒至第 1.3 秒，9 个窗口共呈现 **810 帧**。输入延迟和松手后的惯性段未作为单独指标。查看[各档逐段结果](performance/motion/final/album.csv)。

| 材质 | 呈现帧 / 3 秒 | 平均帧率 | 最差窗口 P95 | 最长间隔 | 系统标记丢帧 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 真实 | 270 | 90.00 fps | 12.93 ms | 14.54 ms | 0 |
| 自然 | 270 | 90.00 fps | 13.20 ms | 14.42 ms | 0 |
| 柔和 | 270 | 90.00 fps | 13.62 ms | 14.92 ms | 0 |

### 一期轨迹复算方法

使用 [JDK 17、Android SDK 35 和项目 Wrapper](BUILD.md)。已缓存构建依赖时，可离线执行：

```powershell
.\gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest
```

[采集脚本](../tools/record_frames.py)默认操作原正式包；测量当前调试包需加 `--debug`，设备号取 `adb devices` 的输出。脚本假设应用停在竖屏抽卡首页且没有未揭开的卡包；若存在未完成卡包或停在其他页面，脚本会拒绝运行。第一条命令会新增 6 次抽卡记录，第二条需要先切至图鉴顶部；坐标对应 720 × 1520 设备。

```powershell
python -B tools/record_frames.py --debug --serial emulator-5592 --out build/measure/draw1
python -B tools/record_frames.py --debug --serial emulator-5592 --out build/measure/album1 --album-swipe 364 1220 756
```

使用 Python 3.12 与 `perfetto==0.59.1` 运行[分析脚本](../tools/analyze_frames.py)。首次使用可能需要下载对应版本的 Trace Processor。下面的命令用于复算归档的一期轨迹并输出 CSV：

```powershell
$traces = Get-ChildItem -LiteralPath docs/performance/motion/final -Filter '*.trace' | Sort-Object Name
python -B tools/analyze_frames.py @($traces.FullName)
```
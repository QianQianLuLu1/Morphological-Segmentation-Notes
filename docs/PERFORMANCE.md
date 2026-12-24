# 拆词记 · 拆卡动画帧时间

## 1.0.1 调试版

高刷新率性能状态为 **已确认（用户验收）**。2026 年 12 月 21 日在 Android 15 模拟器、22 日在 Android 12 模拟器上复测。没有测量实体手机的持续帧率和发热降频。安装包 SHA-256 为 `74eba5982c652f6a8f0555c7aea09d0801a33d6d04278544c1383a100e32aee6`，与[设备回归](TESTS.md)使用的包一致。

| 系统与屏幕 | 操作 | 总帧数 / 采样秒数 | 平均帧率 | 最低单窗口帧率 | 最大呈现间隔 |
| --- | --- | ---: | ---: | ---: | ---: |
| Android 12 · 90 Hz | 两轮单抽与五连抽 | 1,434 / 16 | 89.625 fps | 87.5 fps | 36.18 ms |
| Android 12 · 90 Hz | 三次图鉴滑动 | 269 / 3 | 89.67 fps | 89 fps | 15.94 ms |
| Android 15 · 120 Hz | 两轮单抽与五连抽 | 1,898 / 16 | 118.625 fps | 115 fps | 34.98 ms |
| Android 15 · 120 Hz | 三次图鉴滑动 | 180 / 3 | 60 fps | 60 fps | 24.89 ms |

两台均在断网、默认字号、系统动画 1 倍下运行独立调试应用。每轮取单抽和五连首张各 2 秒，后续四张各 1 秒。图鉴从顶部开始，每次滑动 1.6 秒，取中间 1 秒。Android 12 的滑动坐标为 (364, 1220) 至 (364, 756)，Android 15 为 (400, 1460) 至 (400, 780)。按所选窗口总呈现帧数除以总秒数计算均值。

应用在拆包和翻面时请求当前分辨率下的高刷新率，进入图鉴时释放请求。Android 12 两次单抽分别为 87.5 和 88.5 fps，第二轮五连首张出现 36.18 ms 的呈现间隔。Android 15 第一轮五连首张有 1 帧被系统标记为 `Dropped Frame`，其余采样窗口均为 0。第二轮五连第 2 张的最大呈现间隔为 34.98 ms。该 120 Hz 模拟器的三次图鉴滑动均为 60 fps。

统计按固定时间窗口内的呈现帧计数，时间边界可能让 90 Hz 屏幕的个别 1 秒窗口计入 91 帧。观察到的单帧间隔仍有超过一个刷新周期的情况。这组数据不保证每个窗口或每款设备都持续达到 90 fps。

验证记录 ZIP 的 `api31/performance/` 和 `api35/performance/` 含原始 Perfetto 轨迹、配套时间标记与分段 CSV。使用[采集脚本](../tools/record_frames.py)的 `--debug` 选项可重测。在源码根目录复算时，将下例中的目录指向已解压的记录，并保留轨迹旁同名 JSON。

```powershell
$traces = Get-ChildItem -Path '验证记录/api*/performance/*.trace'
python -B tools/analyze_frames.py @($traces.FullName)
```

## 震动反馈（历史）

2026 年 12 月 20 至 21 日，用项目原有的[采集脚本](../tools/record_frames.py)和[分析脚本](../tools/analyze_frames.py)对照两个调试包。首张卡出袋的实现、采样窗口和动画时长在两版间保持一致。[反馈时机与节流](HAPTICS.md)和[系统输出记录](TESTS.md)另列。

| 调试包 | SHA-256 |
| --- | --- |
| [修改前 · 首张卡出袋](performance/haptics/before/) | `6e76f764a471deefe148ee55c230e3ab7d6cd5f9fec15e67d540eabe2fb1bd3a` |
| [修改后 · 震动反馈](performance/haptics/after/) | `438c77484879ae02e9ad73e8f7770475a849107e993a4041f1aba933a7ebfb42` |

使用两台专用 x86_64 模拟器，Android 12 为 720 × 1520、90 Hz，Android 15 为 810 × 1800、120 Hz，均为 320 dpi。竖屏、全部词池、入门、系统动画倍率 1，关闭减少动态效果。系统触感开启，正常响铃，勿扰关闭。除单独比较开关的组别外，应用震动保持开启。两版都使用 `com.chaiciji.app.debug`，不录屏，不挂载测试输出端。

每轮从手势开始统计单抽和五连抽各 2 秒，从点击「下一张」开始统计后续四张各 1 秒，共 8 秒。离袋阶段取单抽 [640, 1440) ms、五连抽 [710, 1510) ms，各包含计划划动末尾 100 ms 和随后 700 ms。实际到达撕口终点的时刻会受输入事件影响。子窗口已包含在全程中。

全程与离袋的 fps 按总呈现帧数除以对应秒数计算。P95 列为各个窗口内帧间隔的第 95 百分位中最大的一个，最长列为各窗口内最大间隔。丢帧仅统计应用层标记为 `Dropped Frame` 的记录。表内的[主机 CPU](performance/haptics/host.csv)为各轮每秒总负载的加权均值，包含操作准备时间和其他主机活动，无法据此单独计算应用的 CPU 开销。

### 连续三轮

每个系统、每个包连续三轮，全程 24 秒，离袋合计 4.8 秒。点击包名可查看逐窗数据，点击离袋 fps 查看子窗口。

| 顺序 | 系统和包 | 主机 CPU | 总帧数 | 全程 fps | P95 / 最长 ms | 丢帧 | 离袋 fps | P95 / 最长 ms | 丢帧 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 连续 | [Android 12 · 修改前](performance/haptics/before/api31.csv) | 13.65% | 2,161 | 90.04 | 16.38 / 22.10 | 0 | [90.21](performance/haptics/before/api31-reveal.csv) | 12.68 / 13.15 | 0 |
| 连续 | [Android 12 · 修改后](performance/haptics/after/api31.csv) | 15.96% | 2,161 | 90.04 | 13.49 / 21.61 | 0 | [90.42](performance/haptics/after/api31-reveal.csv) | 13.76 / 18.03 | 0 |
| 连续 | [Android 15 · 修改前](performance/haptics/before/api35.csv) | 13.67% | 2,876 | 119.83 | 10.17 / 17.73 | 1 | [119.17](performance/haptics/before/api35-reveal.csv) | 11.03 / 17.73 | 1 |
| 连续 | [Android 15 · 修改后](performance/haptics/after/api35.csv) | 24.91% | 2,819 | 117.46 | 24.64 / 89.37 | 0 | [118.75](performance/haptics/after/api35-reveal.csv) | 11.48 / 26.88 | 0 |

### 交替安装

每组在重启专用模拟器后开始，每轮重新覆盖安装并核对 APK 摘要，保留应用数据。分别按[旧、新、新、旧](performance/haptics/paired/)和[新、旧、旧、新](performance/haptics/reverse/)运行，用于观察先后顺序与当时负载的影响。每组中每个包全程 16 秒，离袋合计 3.2 秒。

Android 12 首次按新、旧、旧、新采样时，第三轮在旧包的 `flip2` 后读取 `/proc/uptime` 发生 ADB 12 秒超时，时间标记不完整。验证记录的 `api31/recheck/` 中另存这组前两轮与中断轨迹。下表只取重启模拟器后按相同顺序完整采集的四轮，保留原脚本与超时。

| 顺序 | 系统和包 | 主机 CPU | 总帧数 | 全程 fps | P95 / 最长 ms | 丢帧 | 离袋 fps | P95 / 最长 ms | 丢帧 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 旧新新旧 | [Android 12 · 修改前](performance/haptics/paired/api31.csv) | 14.91% | 1,438 | 89.88 | 12.72 / 22.47 | 0 | [89.69](performance/haptics/paired/api31-reveal.csv) | 12.74 / 18.79 | 0 |
| 旧新新旧 | [Android 12 · 修改后](performance/haptics/paired/api31.csv) | 18.46% | 1,436 | 89.75 | 12.99 / 23.34 | 0 | [89.69](performance/haptics/paired/api31-reveal.csv) | 13.16 / 21.47 | 0 |
| 新旧旧新 | [Android 12 · 修改前](performance/haptics/reverse/api31.csv) | 11.15% | 1,438 | 89.88 | 12.93 / 25.31 | 0 | [89.69](performance/haptics/reverse/api31-reveal.csv) | 12.97 / 25.31 | 0 |
| 新旧旧新 | [Android 12 · 修改后](performance/haptics/reverse/api31.csv) | 11.59% | 1,440 | 90.00 | 12.93 / 21.38 | 0 | [90.00](performance/haptics/reverse/api31-reveal.csv) | 12.86 / 15.12 | 0 |
| 旧新新旧 | [Android 15 · 修改前](performance/haptics/paired/api35.csv) | 24.31% | 1,903 | 118.94 | 10.38 / 23.38 | 0 | [116.88](performance/haptics/paired/api35-reveal.csv) | 11.65 / 23.38 | 0 |
| 旧新新旧 | [Android 15 · 修改后](performance/haptics/paired/api35.csv) | 28.68% | 1,910 | 119.38 | 10.73 / 17.24 | 1 | [119.06](performance/haptics/paired/api35-reveal.csv) | 10.45 / 17.24 | 1 |
| 新旧旧新 | [Android 15 · 修改前](performance/haptics/reverse/api35.csv) | 26.98% | 1,913 | 119.56 | 10.25 / 19.17 | 0 | [119.69](performance/haptics/reverse/api35-reveal.csv) | 10.23 / 17.74 | 0 |
| 新旧旧新 | [Android 15 · 修改后](performance/haptics/reverse/api35.csv) | 15.45% | 1,916 | 119.75 | 10.45 / 18.00 | 0 | [119.06](performance/haptics/reverse/api35-reveal.csv) | 11.38 / 18.00 | 0 |

### 同一调试包切换震动

这组[补充采样](performance/haptics/switch/)只使用修改后的调试包。每个系统单独重启模拟器，全程不换包。四轮依次为开、关、关、开。每轮先进入「我的」检查或修改震动开关，再退出进程、从冷启动进入首页。确认偏好和系统配置后按原脚本操作。每种状态各取两轮，全程 16 秒、离袋 3.2 秒。用服务历史复核开启时存在输出，关闭时无新增请求。抽出的词和等级仍然随机。

| 顺序 | 系统和包 | 主机 CPU | 总帧数 | 全程 fps | P95 / 最长 ms | 丢帧 | 离袋 fps | P95 / 最长 ms | 丢帧 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 开、关、关、开 | [Android 12 · 关](performance/haptics/switch/api31.csv) | 17.28% | 1,436 | 89.75 | 13.66 / 22.56 | 0 | [89.69](performance/haptics/switch/api31-reveal.csv) | 13.69 / 22.56 | 0 |
| 开、关、关、开 | [Android 12 · 开](performance/haptics/switch/api31.csv) | 23.72% | 1,438 | 89.88 | 13.17 / 32.16 | 0 | [90.00](performance/haptics/switch/api31-reveal.csv) | 13.31 / 19.19 | 0 |
| 开、关、关、开 | [Android 15 · 关](performance/haptics/switch/api35.csv) | 22.06% | 1,913 | 119.56 | 10.21 / 23.09 | 0 | [118.44](performance/haptics/switch/api35-reveal.csv) | 12.80 / 23.09 | 0 |
| 开、关、关、开 | [Android 15 · 开](performance/haptics/switch/api35.csv) | 16.40% | 1,916 | 119.75 | 10.14 / 24.46 | 0 | [119.06](performance/haptics/switch/api35-reveal.csv) | 10.12 / 24.46 | 0 |

### 窗口边界与结论

对于上述 36 条原始轨迹，另用[窗口边界表](performance/haptics/boundary.csv)复核 216 个全程窗口。表中 `leading_ms` 和 `trailing_ms` 分别为跨过窗口起点和终点的相邻帧间隔。`app_deadlines_missed` 统计这些窗口内开始且带有 `App Deadline Missed` 标记的应用帧。迟到的帧仍可能显示，和系统标记丢帧分开统计。跨界间隔也可能包含应用主动停止绘制的时间。

| 分组 | Android 12 应用帧错过截止时间 | Android 15 应用帧错过截止时间 |
| --- | ---: | ---: |
| 连续三轮，旧 / 新 | 1 / 1 | 7 / 27 |
| 旧新新旧，旧 / 新 | 3 / 3 | 17 / 5 |
| 新旧旧新，旧 / 新 | 1 / 1 | 7 / 4 |
| 同一新版，震动关 / 开 | 2 / 4 | 8 / 6 |

- **Android 12** 连续三轮新旧包均为 90.04 fps。两组交替安装中，新版的总帧数分别比旧版少 2 帧和多 2 帧。同包开启震动后，最长间隔从 22.56 增至 32.16 ms，出现在第 4 轮五连抽拖动的 247.36–279.52 ms。各组均有应用迟到的帧，均无系统标记丢帧。所有窗口中跨起点和跨终点的最长间隔分别为 14.42、13.09 ms。
- **Android 15** 新版连续三轮平均 117.46 fps，旧版为 119.83 fps。新版第 2 轮单抽只有 185 帧，22 个应用帧错过截止时间。跨起点间隔为 53.33 ms，最长呈现间隔在拖动的 291.67–381.04 ms，达 89.37 ms。当时轨迹上有应用迟到、缓冲积压和 SurfaceFlinger CPU 截止时间错过的标记，该轮主机 CPU 峰值为 100%。最长跨终点间隔为 11.81 ms。旧包在连续组、新包在「旧新新旧」交替组各有 1 帧被系统标记丢帧，两次均发生在离袋阶段。
- **同包开关对照** 两个系统在震动关闭的两轮中都没有新增应用震动记录，开启的两轮各有 6 组揭晓。每轮 Android 12 均记录 27 条，Android 15 展开 25 条且明确标出省略了两次同类刻度。验证记录的 `perf/switch/api35-aggregation.txt` 保留了两组原文。省略项不参与时长计算。

两组交替安装和同包开关对照没有重现 89.37 ms 的长间隔，未观察到可重复的持续降帧。以上采样保留首次长间隔，不能单独确定其成因，也无法排除厂商马达、系统调度或高负载下的偶发影响。原始轨迹、时间标记和边界复核脚本在本次验证记录包中，复算时沿用原脚本和相邻的同名 JSON。

---

## 首张卡出袋过渡（历史）

2026 年 12 月 20 日在相同配置的专用模拟器上比较两个调试包。两版均使用 `com.chaiciji.app.debug`。见[实现与时序](MOTION.md)和[设备测试](TESTS.md)。

**三轮连续单抽和五连抽中，新版在 90 Hz 和 120 Hz 模拟器上分别平均呈现 89.96 和 119.63 fps，系统标记丢帧均为 0。** 单次首次拆卡仍可能出现长间隔。Android 15 重启及交替安装测试中观察到迟到和丢帧，详见下方各组原始记录。

| 安装包 | SHA-256 |
| --- | --- |
| [修改前 · 交互动效二期](performance/reveal/before/) | `6be7c97d4d46d02e6ec9251f57788b3ec8cb915e9491d57f9bf13b07f66d2696` |
| [修改后 · 首张卡出袋](performance/reveal/after/) | `6e76f764a471deefe148ee55c230e3ab7d6cd5f9fec15e67d540eabe2fb1bd3a` |

### 撕开到离袋

每轮有单抽与五连抽两次开袋。为集中观察过渡，从[采集脚本](../tools/record_frames.py)下发的 740 ms 和 810 ms 手势中各取最后 100 ms，并继续观察 700 ms。相对于操作前的时间标记，单抽取 [640, 1440) ms，五连抽取 [710, 1510) ms。这是便于复算的近似区间，实际撕开时刻受输入延迟和手指越过封口阈值的时刻影响。三轮合计 6 个窗口、4.8 秒。

| 系统与版本 | 呈现帧 | 平均帧率 | 各窗口 P95 最大值 | 最长帧间隔 | 系统标记丢帧 |
| --- | ---: | ---: | ---: | ---: | ---: |
| [Android 12 · 修改前](performance/reveal/before/api31-reveal.csv) | 432 | 90.00 fps | 12.25 ms | 14.12 ms | 0 |
| [Android 12 · 修改后](performance/reveal/after/api31-reveal.csv) | 430 | 89.58 fps | 12.97 ms | 26.89 ms | 0 |
| [Android 15 · 修改前](performance/reveal/before/api35-reveal.csv) | 576 | 120.00 fps | 9.97 ms | 17.41 ms | 0 |
| [Android 15 · 修改后](performance/reveal/after/api35-reveal.csv) | 574 | 119.58 fps | 10.06 ms | 16.61 ms | 0 |

两台设备修改后最长间隔均发生在第一次单抽。Android 12 在操作标记后约 751 ms 出现 26.89 ms 间隔，有应用迟到帧，其余五次最长 13.47 ms。Android 15 首次为 16.61 ms，其余五次最长 12.59 ms。本次将页面布局、被袋口遮挡的卡背和隐藏正面的准备分开调度，保留原来的 64 ms 引导时间。调试中将这些工作放在同一帧的中间版本曾测到 25.34 ms。

### 完整拆卡流程

沿用项目原来的 18 个窗口。每轮单抽、五连抽首张各取 2 秒，五连抽第 2 至 5 张各取 1 秒，合计 8 秒。三轮共 24 秒，包含手势、首次创建卡面、翻面与落地。上表的出袋窗口包含在这些区间内。

| 系统与版本 | 呈现帧 | 平均帧率 | 各窗口 P95 最大值 | 最长帧间隔 | 系统标记丢帧 |
| --- | ---: | ---: | ---: | ---: | ---: |
| [Android 12 · 修改前](performance/reveal/before/api31.csv) | 2,153 | 89.71 fps | 12.53 ms | 44.20 ms | 0 |
| [Android 12 · 修改后](performance/reveal/after/api31.csv) | 2,159 | 89.96 fps | 12.85 ms | 26.89 ms | 0 |
| [Android 15 · 修改前](performance/reveal/before/api35.csv) | 2,879 | 119.96 fps | 10.12 ms | 17.41 ms | 0 |
| [Android 15 · 修改后](performance/reveal/after/api35.csv) | 2,871 | 119.63 fps | 9.91 ms | 29.54 ms | 0 |

Android 15 修改后第二轮五连抽有一次 29.54 ms 间隔，从起划标记后约 80 ms 开始，尚在拖动封条。该处轨迹同时出现合成器与应用错过截止时间的记录。完整流程的平均帧率略有波动，不能把单次长帧或不到一个刷新周期的差异全部归因于出袋动画。

### Android 15 完整流程交替对照

在同一台 120 Hz 模拟器上再按「旧、新、新、旧」各安装并跑一轮单抽和五连抽，共 24 张。每次保留已有记录，重启应用并进入首页后使用相同的采集脚本。每版有 16 秒的[完整流程](performance/reveal/alternating-full/api35-full.csv)，其中包含 4 次[出袋过渡](performance/reveal/alternating-full/api35-reveal.csv)，共 3.2 秒。

| 版本 | 主机平均 CPU 占用 | 全程帧数与平均帧率 | 出袋帧数与平均帧率 | 出袋最长间隔 | 全程系统标记丢帧 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 修改前 | 16.97% | 1,912 帧 · 119.50 fps | 380 帧 · 118.75 fps | 25.80 ms | 0 |
| 修改后 | 16.12% | 1,919 帧 · 119.94 fps | 384 帧 · 120.00 fps | 11.69 ms | 0 |

这组连续拆卡中两版主机负载接近，新版未见持续帧率下降。主机占用率每秒采一次，取整轮采集期间的平均值，包含界面定位和等待时间。下方的重启和安装测试为独立样本。

### 重启后的首次单抽

在已有记录的测试设备上强制停止并重启应用，进入单抽后以 740 ms 划开，收下卡片再开始下一次。每组独立重启 5 次，按相同的 800 ms 出袋窗口统计，未混入三轮连续拆卡结果。

| 系统与版本 | 呈现帧 / 4 秒 | 各次最长间隔（ms） | 系统标记丢帧 |
| --- | ---: | --- | ---: |
| [Android 12 · 修改前](performance/reveal/restarts/api31-before/api31-reveal.csv) | 360 | 23.25、13.08、13.61、12.59、12.80 | 0 |
| [Android 12 · 修改后](performance/reveal/restarts/api31-after/api31-reveal.csv) | 360 | 13.41、12.59、12.93、12.45、12.79 | 0 |
| [Android 15 · 修改后首测](performance/reveal/restarts/api35-after/api35-reveal.csv) | 479 | 16.01、16.69、10.84、10.25、10.53 | 0 |
| [Android 15 · 修改前补测](performance/reveal/restarts/api35-before/api35-reveal.csv) | 463 | 17.45、17.70、17.55、25.00、27.53 | 0 |
| [Android 15 · 紧接补测再装新版](performance/reveal/restarts/api35-repeat/api35-reveal.csv) | 413 | 51.01、27.06、27.95、24.14、16.70 | 1 |

Android 12 的五次重启都没有复现 26.89 ms 的间隔。Android 15 的新版首测中前两次有应用迟到帧。测试前应确认系统动画时长实际为 1 倍，关闭过系统动画后应显式恢复。一次仍处于减少动态效果状态的运行没有完整翻转，未作为动画样本。

Android 15 再次装回新版的第一抽中，[51.01 ms 间隔](performance/reveal/restarts/api35-repeat/cold1.trace)从起划后约 782 ms 开始，应用和系统合成器均有迟到记录。这次拖动封条时已出现 50.9 ms 间隔，落定期间也有 45.1 ms 间隔。[第四抽](performance/reveal/restarts/api35-repeat/cold4.trace)在约 1396 ms 有一帧被标记丢弃，同一显示帧标识下另有一帧成功呈现。重启测试没有同步记录主机负载，无法从中分离系统和应用的影响。

### Android 15 交替安装复测

为检查运行顺序的影响，在同一个模拟器上按「旧、新、新、旧」重复三轮，每次均用 `adb install -r` 保留记录，等待 1.2 秒后重新启动并单抽。每版各取 6 个 800 ms 窗口，按[实际执行顺序](performance/reveal/alternating/api35-reveal.csv)保存。每次从起划前到手势结束后约 1.48 秒，每 100 ms 记录一次主机整体 CPU 占用。

| 版本 | 主机平均 CPU 占用 | 呈现帧 / 4.8 秒 | 平均帧率 | 各窗口 P95 最大值 | 最长帧间隔 | 系统标记丢帧 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 修改前 | 34.09% | 551 | 114.79 fps | 15.41 ms | 33.07 ms | 2 |
| 修改后 | 45.00% | 530 | 110.42 fps | 16.50 ms | 26.16 ms | 1 |

这组新版的平均呈现帧率较低，最长间隔较短。第 7 次（新版）起划后前 600 ms 主机 CPU 占用已达约 72%，拖动期间出现 41.9 ms 间隔。可见负载随时间变化，主机统计也包含模拟器自身的开销。两组都出现迟到及丢帧，无法据此断言新版在重启或高负载下始终流畅。

### 全新安装后的首次单抽

另在两台新建的 Android 12 模拟器上各装一版，使用同一套配置和 740 ms 手势，各采集一次首次单抽。[这两个 800 ms 窗口](performance/reveal/first-install/api31-reveal.csv)均呈现 71 帧，系统标记丢帧均为 0。修改前 P95 为 12.71 ms，最长 23.10 ms，修改后 P95 为 12.48 ms，最长 21.19 ms。两次长间隔都在起划后约 745 ms，位于手势结束与首次布局附近。

另开一次带视图跟踪的诊断运行，观察到首次测量和多次着色器编译。该次没有复现上述长间隔，且额外跟踪会影响时序，因此只用于排查。两个版本的首次单抽都可能出现迟到帧，现有样本不足以确定单一原因。

### 采样与复算

使用 Android Emulator 的 x86_64 AOSP 映像、WHPX、主机 GPU、关闭 Vulkan。Android 12 为 720 × 1520、90 Hz，Android 15 为 810 × 1800、120 Hz。前三轮连续拆卡对照从新安装开始，两个模拟器分开运行。均为 320 dpi 竖屏、默认字号、「全部 · 入门」、材质「自然」、点触光感开启、减少动态效果关闭、系统动画 1 倍。采样期间未录屏，实录和像素测试另做。

[分析脚本](../tools/analyze_frames.py)统计 Perfetto FrameTimeline 中与 MainActivity 对应的 SurfaceFlinger 实际呈现帧，按显示帧标识去重并排除丢弃帧。P95 使用同一窗口内相邻呈现的间隔。平均帧率按总帧数除以总秒数，时间标记精度约为 10 ms，短窗口边界可能差一帧。系统标记丢帧只统计 `Dropped Frame`，已经呈现的迟到帧仍可能造成较长间隔。模拟器受到主机负载影响，不能据此保证实体机全程无迟到帧。

原始 `.trace`、操作时间 `.json` 和结果 CSV 同目录保存。`.load.json` 仅记录每轮测试时的主机整体 CPU 使用率，供排查负载波动。按下方命令可复算任一版，重启和首次安装的补测样本仅含单抽标记。

```powershell
python -m pip install perfetto==0.59.1
foreach ($version in 'before','after') {
    $files = Get-ChildItem "docs/performance/reveal/$version/*.trace" | Sort-Object Name
    python -B tools/analyze_frames.py @($files.FullName)
    python -B tools/analyze_frames.py --reveal @($files.FullName)
}
foreach ($group in Get-ChildItem 'docs/performance/reveal/restarts' -Directory) {
    $cold = Get-ChildItem -LiteralPath $group.FullName -Filter '*.trace' | Sort-Object Name
    python -B tools/analyze_frames.py --reveal @($cold.FullName)
}
$first = Get-ChildItem 'docs/performance/reveal/first-install/*.trace' | Sort-Object Name -Descending
python -B tools/analyze_frames.py --reveal @($first.FullName)
$alternating = Get-ChildItem 'docs/performance/reveal/alternating/*.trace' | Sort-Object Name
python -B tools/analyze_frames.py --reveal @($alternating.FullName)
$full = Get-ChildItem 'docs/performance/reveal/alternating-full/*.trace' | Sort-Object Name
python -B tools/analyze_frames.py @($full.FullName)
python -B tools/analyze_frames.py --reveal @($full.FullName)
```

新采集时使用 `python -B tools/record_frames.py --debug --serial emulator-5574 --out build/measure/run1`，替换成实际设备号和未用过的输出路径。每轮会真实新增 6 张卡，请从没有未完成卡包的调试版竖屏首页开始。

---

## 原 1.0.0 拆卡动画帧率报告（历史）

下文记录原 1.0.0 签名正式版的测量。一期调试包数据见[动效说明的历史章节](MOTION.md#三一期拆包与翻面帧时间历史数据)和[对应轨迹](performance/motion/)。

2026 年 12 月 16 日对签名正式版 1.0.0 进行测量。APK SHA-256 为 `4368d6325b0687d23ea766be63f56de821c40ed84145f922f15b1d72a4a742e8`。

### 结果

| Android 模拟器 | 采集区间 | 已呈现帧 | 平均帧率 | 各窗口范围 | ≥ 90 fps 窗口 | 最差窗口 P95 帧间隔 | 最长帧间隔 | 系统标记丢帧 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [12，90 Hz](performance/final/api31.csv) | 24 s | 2,163 | 90.13 fps | 89–91 fps | 17 / 18 | 13.24 ms | 15.04 ms | 0 |
| [15，120 Hz](performance/final/api35.csv) | 24 s | 2,878 | 119.92 fps | 119–121 fps | 18 / 18 | 11.17 ms | 25.33 ms | 1 |

两台模拟器的平均帧率达到 90 fps 目标。90 Hz 第二轮第 3 张的 1 秒窗口计到 89 帧，窗口内最长间隔为 13.65 ms。120 Hz 第一轮单抽首段出现 25.33 ms 间隔，该轮第 5 张另有 1 帧被系统标记丢弃。**尚未用实体高刷手机验证持续帧率、发热降频与震动手感。** 这些数据不能保证所有手机、所有窗口都达到 90 fps。演示录像用于查看交互，录屏帧率不能用来验收应用帧率。

### 设备与采样

使用 Android Emulator 37.3.10、x86_64 AOSP 系统映像、WHPX 和主机 GPU，模拟器 Vulkan 功能关闭。Android 12 分辨率为 720 × 1520，抽取六级范围；Android 15 分辨率为 810 × 1800，抽取全部范围。两者均竖屏、密度 320 dpi、关闭应用内「减少动态效果」、系统动画开启。每轮从首页开始，采样期间未录屏。

[采集脚本](../tools/record_frames.py)在正式应用中操作真实卡包，每台做三轮，每轮包含 1 次单抽和 1 次五连抽。Perfetto 记录 `android.surfaceflinger.frametimeline` 和 `linux.process_stats`。向设备发送操作前读取 `/proc/uptime`，将时间写入与轨迹同名的 JSON。每轮合计 8 秒。

| 标记 | 操作 | 从操作前开始的固定时长 |
| --- | --- | ---: |
| tear1 | 单抽划开封口、碎片、第一张升起翻转 | 2 s |
| tear5 | 五连抽划开封口到第一张翻面 | 2 s |
| flip2 至 flip5 | 每次点击「下一张」后自动升起、翻面 | 各 1 s |

[分析脚本](../tools/analyze_frames.py)只选取与应用 MainActivity 图层关联的 SurfaceFlinger 显示帧。按显示帧标识去重，取显示帧的结束时间，排除无效时长及丢弃帧。统计半开窗口内的实际呈现数，再除以窗口时长。总平均以全部窗口的帧数除以总秒数。每个窗口的 P95 取相邻呈现间隔排序后第 95 百分位，上表列出这些 P95 的最大值。丢帧列单独统计应用图层被系统标为 `Dropped Frame` 的条数，不能涵盖所有迟到的帧。

窗口包含输入与下一张出现之间的处理时间，排除了主动阅读的停留时间。设备时间标记精度约 10 ms，帧间距也有波动，固定 1 秒边界可能相差一帧。例如 91 帧的单个窗口不能用来推断屏幕超过 90 Hz。可查看[原始轨迹、时间和逐段结果](performance/final/)。

### 原版针对慢帧的修改

保留 Android 12 的[优化前结果](performance/api31.csv)和对应轨迹。上一版 APK 的 SHA-256 为 `a901091e3412f7fbfe7453c62ce757b301667ff899a55b8d7819bf1962d28d00`。同一测量方法下为 2,157 帧 / 24 秒，平均 89.88 fps；第二轮第 5 张只有 87 fps，P95 间隔达 16.98 ms。原版最终包将下一张纸卡的部分布局工作移到读卡期间，重新跑完三轮。模拟器会受到主机负载影响，测量差异不能完全归因于某一项具体改动。

- [MainActivity](../app/src/main/java/com/chaiciji/app/MainActivity.java) 在该版翻面结束 96 ms 后，空闲时预排至多一张下一卡。它不加入当时视图树，点击下一张并完成本地事务后才核对词卡和模式并决定是否复用。
- 原版使用硬件图层、透视距离、真实 Y 轴旋转和正背切换。动画结束释放图层，正面回到原尺寸显示。
- [PackStage](../app/src/main/java/com/chaiciji/app/PackStage.java) 缓存包装图、渐变和路径，复用 156 个粒子对象，按系统绘制时机刷新。揭示后星光在约 3.4 秒内淡出，静止阅读时停止重绘并释放高刷请求。
- 同分辨率下优先选择 90 至 120 Hz 中最高的可用档；若只有更高档，选择其中最低的一个，如 144 Hz。系统最终决定实际刷新率。画面没有依赖固定的每帧延时。

### 测量与复算方法

开发机使用 Python 3.12 和 `perfetto==0.59.1` 分析。Perfetto 首次运行可能需要下载配套的 trace processor。以下命令分别复算已收录的原版三轮数据：

```text
python -m pip install perfetto==0.59.1
python -B tools/analyze_frames.py docs/performance/final/api31-1.trace docs/performance/final/api31-2.trace docs/performance/final/api31-3.trace
python -B tools/analyze_frames.py docs/performance/final/api35-1.trace docs/performance/final/api35-2.trace docs/performance/final/api35-3.trace
```

重新采集时，应用需停在竖屏首页且没有未揭开的卡包。脚本默认面向正式包，测量调试包时追加 `--debug`；设备号通过 `adb devices` 查看。**每轮会实际新增六次抽卡记录**，脚本不清空数据，建议在测试安装或模拟器上运行，并为各轮使用不同输出路径：

```text
python -B tools/record_frames.py --serial emulator-5582 --out build/measure/run1
python -B tools/analyze_frames.py build/measure/run1.trace
```

若厂商系统限制 Perfetto 或屏幕比例导致操作定位失败，脚本会报错退出；此时检查录制提示并重新采集。卡包操作、系统高刷请求与实际显示结果需要分开核对。实体机还可在系统触感开启时确认四档触感，并在连续操作和热机状态复测。

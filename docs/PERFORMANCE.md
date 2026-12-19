# 原 1.0.0 拆卡动画帧率报告（历史）

本页记录**原 1.0.0 签名正式版**的帧率测量，不是当前交互动效二期源码的性能结论。一期调试包的测量见[动效说明的历史章节](MOTION.md#三一期拆包与翻面帧时间历史数据)和[对应轨迹](performance/motion/)；当前二期源码尚未形成同等范围的新版帧时间实测。

2026 年 12 月 16 日对签名正式版 1.0.0 进行测量。APK SHA-256 为 `4368d6325b0687d23ea766be63f56de821c40ed84145f922f15b1d72a4a742e8`。

## 结果

| Android 模拟器 | 采集区间 | 已呈现帧 | 平均帧率 | 各窗口范围 | ≥ 90 fps 窗口 | 最差窗口 P95 帧间隔 | 最长帧间隔 | 系统标记丢帧 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [12，90 Hz](performance/final/api31.csv) | 24 s | 2,163 | 90.13 fps | 89–91 fps | 17 / 18 | 13.24 ms | 15.04 ms | 0 |
| [15，120 Hz](performance/final/api35.csv) | 24 s | 2,878 | 119.92 fps | 119–121 fps | 18 / 18 | 11.17 ms | 25.33 ms | 1 |

两台模拟器的平均帧率达到 90 fps 目标。90 Hz 第二轮第 3 张的 1 秒窗口计到 89 帧，窗口内最长间隔为 13.65 ms。120 Hz 第一轮单抽首段出现 25.33 ms 间隔，该轮第 5 张另有 1 帧被系统标记丢弃。**尚未用实体高刷手机验证持续帧率、发热降频与震动手感。** 这些数据不能保证所有手机、所有窗口都达到 90 fps。演示录像用于查看交互，录屏帧率不能用来验收应用帧率。

## 设备与采样

使用 Android Emulator 37.3.10、x86_64 AOSP 系统映像、WHPX 和主机 GPU，模拟器 Vulkan 功能关闭。Android 12 分辨率为 720 × 1520，抽取六级范围；Android 15 分辨率为 810 × 1800，抽取全部范围。两者均竖屏、密度 320 dpi、关闭应用内「减少动态效果」、系统动画开启。每轮从首页开始，采样期间未录屏。

[采集脚本](../tools/record_frames.py)在正式应用中操作真实卡包，每台做三轮，每轮包含 1 次单抽和 1 次五连抽。Perfetto 记录 `android.surfaceflinger.frametimeline` 和 `linux.process_stats`。向设备发送操作前读取 `/proc/uptime`，将时间写入与轨迹同名的 JSON。每轮合计 8 秒。

| 标记 | 操作 | 从操作前开始的固定时长 |
| --- | --- | ---: |
| tear1 | 单抽划开封口、碎片、第一张升起翻转 | 2 s |
| tear5 | 五连抽划开封口到第一张翻面 | 2 s |
| flip2 至 flip5 | 每次点击「下一张」后自动升起、翻面 | 各 1 s |

[分析脚本](../tools/analyze_frames.py)只选取与应用 MainActivity 图层关联的 SurfaceFlinger 显示帧。按显示帧标识去重，取显示帧的结束时间，排除无效时长及丢弃帧。统计半开窗口内的实际呈现数，再除以窗口时长。总平均以全部窗口的帧数除以总秒数。每个窗口的 P95 取相邻呈现间隔排序后第 95 百分位，上表列出这些 P95 的最大值。丢帧列单独统计应用图层被系统标为 `Dropped Frame` 的条数，不能涵盖所有迟到的帧。

窗口包含输入与下一张出现之间的处理时间，排除了主动阅读的停留时间。设备时间标记精度约 10 ms，帧间距也有波动，固定 1 秒边界可能相差一帧。例如 91 帧的单个窗口不能用来推断屏幕超过 90 Hz。可查看[原始轨迹、时间和逐段结果](performance/final/)。

## 原版针对慢帧的修改

保留 Android 12 的[优化前结果](performance/api31.csv)和对应轨迹。上一版 APK 的 SHA-256 为 `a901091e3412f7fbfe7453c62ce757b301667ff899a55b8d7819bf1962d28d00`。同一测量方法下为 2,157 帧 / 24 秒，平均 89.88 fps；第二轮第 5 张只有 87 fps，P95 间隔达 16.98 ms。原版最终包将下一张纸卡的部分布局工作移到读卡期间，重新跑完三轮。模拟器会受到主机负载影响，测量差异不能完全归因于某一项具体改动。

- [MainActivity](../app/src/main/java/com/chaiciji/app/MainActivity.java) 在该版翻面结束 96 ms 后，空闲时预排至多一张下一卡。它不加入当时视图树，点击下一张并完成本地事务后才核对词卡和模式并决定是否复用。
- 原版使用硬件图层、透视距离、真实 Y 轴旋转和正背切换。动画结束释放图层，正面回到原尺寸显示。
- [PackStage](../app/src/main/java/com/chaiciji/app/PackStage.java) 缓存包装图、渐变和路径，复用 156 个粒子对象，按系统绘制时机刷新。揭示后星光在约 3.4 秒内淡出，静止阅读时停止重绘并释放高刷请求。
- 同分辨率下优先选择 90 至 120 Hz 中最高的可用档；若只有更高档，选择其中最低的一个，如 144 Hz。系统最终决定实际刷新率。画面没有依赖固定的每帧延时。

## 测量与复算方法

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
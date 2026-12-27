# 测试与复核

## 验证范围

下表对应 2026 年 12 月 27 日的 **1.3.0 调试包**（`com.chaiciji.app.debug`，versionCode 5）。数据来自该次交付的验证记录。后续修改的测试结果以各次运行输出为准。

| 项目 | 交付时的结果 |
| --- | --- |
| 构建与数据 | 6 组共 23 项 JVM 测试、11 项 Python 词库测试通过，Android Lint 未发现问题 |
| 词库和发音 | 与 1.2.0 逐行比对，5,377 张词卡、5,515 条读音记录一致，语音资产摘要一致。新增 600 条拆词，其中四级 473 条、六级新增 127 条 |
| 离线升级 | Android 12（API 31）和 Android 15（API 35）的 x86_64 模拟器均从 1.2.0 直接升级。学习库从版本 3 升到 4，样本中原有 11 张业务表内容保持一致，未完成的卡包可按原顺序继续 |
| 设备回归 | 两台模拟器最终完整运行各 96 项通过，均无失败、无跳过。小屏大字号各复测 9 项、横屏各复测 4 项，均包含在这 96 项内 |

设备用例覆盖抽卡与评分、每日目标和备考计划、自动补包、跨模式复习、小测续答、错词、闪卡与金卡补发、拆词展示、语音、无障碍操作和焦点恢复。升级样本中的打卡与答题表为空。另用 1.2.0 导出的模拟学习记录验证旧备份恢复、奖励补发和恢复撤销，格式 2 的用例还覆盖未完成的小测和备考计划。

**Android 12 触感存在偶发异常。** 拆包中途暂停的用例曾在恢复后读到 `REVEAL 0`，完整回归通过后单独复测仍出现过。另有提示或确认反馈缺失的记录。[触感策略](HAPTICS.md)会舍弃迟到超过 64 毫秒的请求，原记录缺少实际暂停与揭晓的先后时间，无法确认原因。独立诊断测试记录了 17 次暂停和恢复，均未观察到恢复后重播。该结果不能排除原问题。

本轮未评测实体手机的触感、持续高刷、功耗、实际听感或真人使用 TalkBack 的体验。拆词提示经过结构检查，未由独立语言教师逐条审定。1.3.0 交付的是调试包。

### 复核原交付文件

若持有 `release/备考与成就升级/`，可用同目录的 `SHA256.txt` 分别核对原 APK、源码 ZIP 和验证记录 ZIP。原 APK 的 SHA-256 为 `6208995d8cb0fecb1acb52571f8da952e003592e6c3e71435e31fc062c205de6`。验签见[校验 APK](BUILD.md#校验-apk)。

从验证记录 ZIP 解压后的 `Chaiciji-verify/` 目录运行 `python -B check_records.py`，可复核记录清单、升级前后的数据、测试结果和触感专项日志。命令末尾可选传入原 APK 路径以比对摘要。原源码包在当时的工具链和同一调试证书下复建，所得 APK 摘要与交付包一致。其他构建环境和签名可能得到不同结果。

## 本地检查

按[构建说明](BUILD.md)准备 JDK 17 和 Android SDK。以下 PowerShell 命令在工程根目录运行，Python 检查以 3.12 为例。依赖已缓存时可给 Gradle 添加 `--offline`。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python -B tools/test_build_lexicon.py
python -B tools/build_lexicon.py --verify
python -B tools/verify_apk.py app/build/outputs/apk/debug/app-debug.apk --debug
```

`--verify` 对照母表校验已有词库。需要重建词库或核对外部原件时，参见[词库复核](LEXICON.md)。逐条合成检查见[离线发音](SPEECH.md)。

## 设备测试

`.\gradlew.bat :app:connectedDebugAndroidTest` 在已连接的设备上运行调试测试。默认跳过由 `motionProfile` 控制的 13 项用例。运行完整套件时，可在该命令中加上 `"-Pandroid.testInstrumentationRunnerArguments.motionProfile=true"`，或按下方步骤用 `adb` 指定一台测试设备。

完整测试会向调试应用写入抽卡、评分、答题和目标记录。请使用专用测试设备或模拟器。为复现完整动效，使用默认字号和 1 倍系统动画，关闭应用内「减少动态效果」。运行前收完进行中的卡包，确保启动后能回到抽卡首页。测试异常中断后也要检查卡包状态。

使用 SDK Platform Tools 的 `adb` 指定一台设备。将示例序列号替换成 `adb devices` 中的目标设备。若尚未配置 `adb` 的搜索路径，可先执行第一行。

```powershell
$env:Path = "$env:ANDROID_HOME\platform-tools;$env:Path"
adb devices
$serial = 'emulator-5554'
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
adb -s $serial install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $serial shell am instrument -w -e motionProfile true com.chaiciji.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

- 复测**覆盖升级**时，先在离线测试设备安装与待测包签名相同的 1.2.0 调试版，完成一包五连抽和 5 次自评。第二包停在第 2 张，记录卡号、收藏、学习进度和到期时间。用上面的 `install -r` 覆盖安装，打开应用核对数据并收完该包，再执行完整测试。迁移规则见[学习库升级与回滚](BUILD.md#学习库升级与回滚)。
- 检查**小屏和横屏布局**时，可以复用交付时的小屏设置（640 × 1280、320 dpi、200% 字号）。横屏专项先固定设备横屏，再运行下方示例。`requireLandscape` 让[布局用例](../app/src/androidTest/java/com/chaiciji/app/StudyFlowTest.java)检查横屏状态，屏幕方向仍由设备控制。复测后还原设备设置。

```powershell
adb -s $serial shell am instrument -w -e requireLandscape true -e class 'com.chaiciji.app.StudyFlowTest#prepDraftSurvivesRotationAndCanBeCancelled' com.chaiciji.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

## 帧时间采集与复算

下面的命令复用前文的 `$serial`，在支持 Perfetto FrameTimeline 的测试设备上操作调试应用。每次采集使用新的 `--out` 前缀，脚本会在同一目录生成 `.trace` 和同名 `.json`。两者配套使用。建议记录设备、刷新率、动画设置和应用版本，测量时避免同时录屏。

[抽卡与滚动采集脚本](../tools/record_frames.py)通过 `--debug` 选择调试包，省略时操作正式包。按场景分别准备界面。

1. 采集**拆卡动画**前，收完进行中的卡包，回到竖屏抽卡首页。一次单抽和一次五连抽会实际增加 6 条抽卡记录。

   ```powershell
   python -B tools/record_frames.py --debug --serial $serial --out build/measure/draw1
   ```

2. 采集**图鉴滚动**前，先打开有足够结果可滚动的图鉴，回到列表顶部。`--album-swipe` 依次接收横坐标、起点和终点的纵坐标，单位为像素。下例用于 720 × 1520 竖屏，其他屏幕按列表位置调整。

   ```powershell
   python -B tools/record_frames.py --debug --serial $serial --out build/measure/album1 --album-swipe 364 1220 756
   ```

3. 采集**页面交互**时，[交互脚本](../tools/record_interactions.py)固定使用调试应用。在竖屏抽卡首页选中「入门」，确认该模式至少有两个待学新词。脚本清除图鉴筛选、打开详情、切换标签并将一个新词评为「记住了」。

   ```powershell
   python -B tools/record_interactions.py --serial $serial --out build/measure/actions1
   ```

[分析脚本](../tools/analyze_frames.py)在开发机上运行，向标准输出写入 CSV，可同时接收多条轨迹。首次运行可能下载 Trace Processor，离线时可让 `CHAICIJI_TRACE_PROCESSOR` 指向本机可执行文件。以下命令分别分析已采集的场景，也可单独复算[已有轨迹](performance/final/)。

```powershell
python -m pip install perfetto==0.59.1
python -B tools/analyze_frames.py build/measure/draw1.trace
python -B tools/analyze_frames.py --reveal build/measure/draw1.trace
python -B tools/analyze_frames.py build/measure/album1.trace build/measure/actions1.trace
python -B tools/analyze_frames.py docs/performance/final/api31-1.trace
```

| 场景 | 统计窗口 |
| --- | --- |
| 拆卡 | 单抽与五连抽首张各 2 秒，后续四张各 1 秒，每轮共 8 秒 |
| `--reveal` | 相对撕包标记，单抽取 [640, 1440) 毫秒，五连抽取 [710, 1510) 毫秒。区间包含在拆卡窗口内，适用于带 `tear1` 或 `tear5` 标记的轨迹 |
| 图鉴 | 连续滑动 3 次，每次 1.6 秒，取操作后 0.3 至 1.3 秒 |
| 页面交互 | 按 JSON 中各段的实际时长统计，包含主动停顿，FPS 列留空 |

脚本选取与应用主界面图层关联的 SurfaceFlinger 显示帧，按显示帧标识去重，排除时长无效或被丢弃的帧。固定窗口的平均帧率用呈现帧数除以采样秒数，多窗口汇总时用总帧数除以总秒数。`p95_ms` 和 `max_ms` 分别表示窗口内相邻呈现间隔的第 95 百分位和最大值。`dropped` 仅统计系统标为 `Dropped Frame` 的应用图层帧，迟到的帧仍可能呈现。

若采集中断、界面定位失败或缺少时间标记，检查设备状态后换新前缀重采。固定窗口边界可能相差一帧。保留的轨迹只描述各次采样时的版本和设备，无法据此推断 1.3.0 在实体手机上的持续帧率。

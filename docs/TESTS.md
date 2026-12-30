# 测试与复核

## 选择检查范围

按变更选择最小必要检查。下表的时间限制适用于助手执行测试，脚本本身不会按这些总时限自动退出。

| 任务 | 选择的检查 | 测试总预算 |
| --- | --- | --- |
| 仅修改文档 | 核对事实、命令、路径、链接、锚点、格式及受影响的文件清单。无需构建或启动模拟器 | 每个任务累计最多 5 分钟 |
| 日常开发和修复 | 运行直接相关的用例或构建任务。构建、词库或打包资源变动时，按需选用本机验收 | 同一任务共用上述 5 分钟 |
| 用户明确要求设备验收、完整验收或正式发版 | 按要求选择单系统或双系统回归。完整验收与正式发版使用双系统 | 专项验收单独累计最多 30 分钟 |

自动运行、构建等待、人工核对和复测均计入相应预算。切换命令或系统不重新计时。修复后最多复测一次，仅检查受影响部分。已通过且未受后续改动影响的检查无需重复。

日常不自动启动模拟器或完整验收。环境缺失、剩余时间明显不足时，记录未验证项及原因。到达上限就停止测试，保留失败记录和日志。跳过、超时、中断和缺少环境都不能记为通过。

## 自动化验收

在工程根目录运行[验收脚本](../tools/acceptance.py)。本机验收使用 Python 3.12 和[构建环境](BUILD.md)。**不传参数会依次运行两个系统的设备测试。** 下列命令按需选一条。

| 范围 | 命令 |
| --- | --- |
| 仅本机 | `python -B tools/acceptance.py --local` |
| 本机和 Android 12 | `python -B tools/acceptance.py --api 31` |
| 本机和 Android 15 | `python -B tools/acceptance.py --api 35` |
| 本机和两个系统 | `python -B tools/acceptance.py` |

- `--local` 与 `--api` 互斥。Gradle 依赖已缓存时可加 `--offline`，这个选项只传给 Gradle。设备阶段始终会在安装前断开模拟器的网络。
- 设备阶段另需 SDK Platform Tools、Android Emulator、x86_64 硬件虚拟化及所选系统镜像 `system-images;android-31;default;x86_64` 或 `system-images;android-35;default;x86_64`。脚本从 `ANDROID_HOME` 或 `ANDROID_SDK_ROOT` 查找 SDK，不下载镜像。`--gpu` 可选 `auto`（默认）、`host`、`swiftshader`。
- 涉及旧版数据兼容时，在设备验收命令后加 `--upgrade-from "release/离线学习核心升级/拆词记-v1.6.0-调试版.apk"`。将示例路径换为已有的 1.6.0 调试包，它须与本次调试 APK 签名相同。`release/` 不随源码提供。该参数不能与 `--local` 合用。

每次运行会打印独立目录 `build/acceptance/<时间戳>/`。按本次 `report.json` 的 `mode`、`status`、`steps` 和 `seconds` 核对执行范围、结果和耗时。构建完成后可核对 `apk_sha256`、`test_apk_sha256`，指定旧包并校验成功后还有 `previous_sha256`。设备日志和截图位于对应的 `api31/` 或 `api35/` 目录。

`PASS` 仅表示本次所选范围通过。`RUNNING` 表示尚无完成结论。`FAIL` 返回非零退出码，脚本在失败阶段停止。查看该阶段的错误与日志，修复后按剩余预算决定是否复测。单独执行下方命令时，直接报告实际执行的项目和结果。

## 验证范围

- **本机**　构建调试 APK 与测试 APK，执行 JVM 单元测试、Android Lint 和 Python 测试，核对词库、签名、包名、权限及离线资源。
- **设备**　[设备脚本](../tools/acceptance_device.py)创建临时空白 AVD，核对随机设备名和 API 后才操作。引导时设为每天 1 词，完成一次自评并跳过小测，重启应用后两次回看今日总结。随后清空临时调试数据，启用 `motionProfile` 运行设备套件，Android 13 及以上预授通知权限。脚本核对已安装 APK 的摘要以及测试方法的开始与结束记录。缺项、重复、跳过、失败或中断均无法通过。
- **覆盖升级**　仅在指定旧包时，先用旧版学习，保留数据安装新版，再回看总结并核对数据。随后另用新版空白数据运行常规检查。迁移规则见[学习库升级与回滚](BUILD.md#学习库升级与回滚)。
- **数据核对**　学习与回看流程直接读取 `learning.db` 的快照，检查完整性、外键及[备份定义](../app/src/main/java/com/chaiciji/app/Backup.java)中 32 张表的行数和内容摘要。这一步未操作系统文件选择器，不能据此确认实际导出、换机恢复或撤销流程通过。
- **验证边界**　设备套件操作调试包。正式包需另做[签名和 APK 校验](BUILD.md#校验-apk)。模拟器结果不能证明真机触感、扬声器听感、麦克风音质、持续刷新率或完整 TalkBack 体验。

## 本地检查

以下 PowerShell 命令用于单项检查或定位失败阶段。只运行与改动相关的部分。例如，核对震动策略可用 `.\gradlew.bat :app:testDebugUnitTest --tests "com.chaiciji.app.HapticPolicyTest"`，核对验收脚本可用 `python -B tools/test_acceptance.py`。

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
python -B -m unittest discover -v -s tools
python -B tools/build_lexicon.py --verify
python -B tools/verify_apk.py app/build/outputs/apk/debug/app-debug.apk --debug
```

`--verify` 对照母表校验已有词库。重建词库或核对外部原件见[词库复核](LEXICON.md)。逐条合成检查见[离线发音](SPEECH.md)。

仅修改[交互动效](MOTION.md)的计算或时序时，可以运行以下 JVM 用例。它们覆盖触摸压缩、弹簧倍率、返回距离、不同采样频率的滑动和翻面阶段。

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "com.chaiciji.app.MotionSpecTest" --tests "com.chaiciji.app.CardTurnTest"
```

## 设备测试

自动化设备验收使用脚本创建的临时模拟器，保留开发者手机和已有模拟器数据。下方命令供开发者在独立、可丢弃的测试模拟器上定位专项问题。测试会写入抽卡、评分、答题和目标记录。使用全新调试数据，避免已有卡包、挑战和关卡进度影响用例。

先用 `adb devices` 确认测试模拟器的序列号并替换示例值。完整动效使用默认字号、1 倍系统动画，并关闭应用内「减少动态效果」。Android 13 及以上的通知送达用例需要通知权限，拒绝授权的流程须另行验证。

```powershell
$env:Path = "$env:ANDROID_HOME\platform-tools;$env:Path"
adb devices
$serial = 'emulator-5554'
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
adb -s $serial install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
if ([int](adb -s $serial shell getprop ro.build.version.sdk) -ge 33) {
    adb -s $serial shell pm grant com.chaiciji.app.debug android.permission.POST_NOTIFICATIONS
}
```

按需选择设备套件或单项测试。设备套件使用 `motionProfile=true` 启用写入与交互用例。

[MotionFlowTest](../app/src/androidTest/java/com/chaiciji/app/MotionFlowTest.java) 针对搜索结果更新和返回焦点、译文恢复、返回回弹中断、快速折叠与减少动态效果。[StudyFlowTest](../app/src/androidTest/java/com/chaiciji/app/StudyFlowTest.java) 同时检查换题时返回键保持焦点、旧按钮失效和答案不可见。仅构建测试 APK 无法确认这些设备用例通过。

```powershell
adb -s $serial shell am instrument -w -e motionProfile true com.chaiciji.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

小屏布局可用 640 × 1280、320 dpi、200% 字号检查。横屏专项先用 `adb -s $serial shell wm fixed-to-user-rotation enabled` 和 `adb -s $serial shell wm user-rotation lock 1` 固定方向，再用 `adb -s $serial shell am get-config` 确认横屏。`requireLandscape` 让[布局用例](../app/src/androidTest/java/com/chaiciji/app/StudyFlowTest.java)检查横屏状态，实际方向由系统控制。

```powershell
adb -s $serial shell am instrument -w -e requireLandscape true -e class 'com.chaiciji.app.StudyFlowTest#prepDraftSurvivesRotationAndCanBeCancelled' com.chaiciji.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

复测后还原测试模拟器的屏幕尺寸、字号、外观、旋转锁定和 `wm fixed-to-user-rotation` 设置。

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

3. 采集**页面交互**时，[交互脚本](../tools/record_interactions.py)固定使用调试应用。先收完进行中的卡包，在四六级学习页展开「分模式学习」，选中「入门」，确认至少有两个待学新词和可见的「学习新词」按钮。保持该区域展开，在同一会话切回竖屏抽卡首页。脚本清除图鉴筛选、打开详情、切换标签并将一个新词评为「记住了」。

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

若采集中断、界面定位失败或缺少时间标记，先记录原因，仅在剩余预算内用新前缀复测。固定窗口边界可能相差一帧。保留的轨迹只描述各次采样时的版本和设备，无法据此推断当前版本在实体手机上的持续帧率。

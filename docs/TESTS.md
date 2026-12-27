# 测试与复核

## 验证范围

### 1.4.0 调试版

本次安装包为 `com.chaiciji.app.debug`，versionCode 6，SHA-256 为 `48c7d2e400135b5e1fc888594d80d07a8766d06a6eb6e0ab5c68933802436a5e`。设备验证先在飞行模式下关闭 Wi-Fi 和移动数据，检查默认网络为空，再核对已安装的 `base.apk` 摘要。

| 项目 | 核对结果 |
| --- | --- |
| 构建与规则 | 8 组共 33 项 JVM 测试、15 项制库测试和 2 项语音复核脚本测试通过。Android Lint 未发现问题 |
| 升级兼容性 | 两个 APK 中 5,377 条主词记录、5,515 条读法和 600 条旧拆词逐行一致。卡号与主词映射的摘要保持一致 |
| 新词库 | 1,244 张拆词卡、5,377 条译文和对应句音、5,845 条扩展词、20,706 条词书关联。对照原始大纲、ECDICT、两份词频样本以及 843 句外部例句的原文与署名 |
| 签名与资源 | 与原交付的 1.3.0 调试版签名相同。核对模型、两套声线、四种 ABI、原生库与 APK 对齐、许可和权限清单。没有网络或精确闹钟权限 |
| 覆盖安装 | Android 12 和 Android 15 的 x86_64 模拟器均从 1.3.0 成功升级，原有 16 张业务表逐行一致，未完成的卡包按原顺序收完 |
| 设备回归 | 两台模拟器各通过 120 项，均无失败、无跳过。完整套件包含 13 项触感与动效测试、12 项离线语音测试 |
| 布局专项 | 两台设备各复测 16 项窄屏大字号和 11 项固定横屏，均无失败、无跳过。专项选自完整套件，两台设备的用例名单相同。可按 `device-tests.csv` 逐项核对 |

在空白目录中只放入 6 份 TSV 词表和 3 个制库脚本，使用 Python 3.12.10、SQLite 3.49.1 离线制库。生成的 SQLite 文件与交付版本逐字节相同。复核脚本及输入摘要见验证包的 `regenerate.py` 和 `build/regenerated.json`。

#### 查词与批量导入

从交付 APK 提取 11,222 个词条，在开发机调用同版 Java 查词和导入代码。把每条英文转为大写后检索，完整词库内的原词和 120 个别名都能找到对应卡片。逐卡核对第一个中文汉字的匹配，另对归一化后至少三个字符的 11,188 个词条去掉首尾字符，检查中间片段能否匹配。直接添加时保留原卡号。

将全部拼写与释义作为两批 CSV 输入预览。按自建词书的拼写规则合并 90 条重复项，保留 11,132 条，未发现无效行。TXT 预览接受了 10,000 行文件，拒绝了 10,001 行文件。复核程序见验证包 `probe_dictionary.py` 及 `DictionaryProbe.java`。实际的文件选择与存储另在模拟器上验证。

#### 离线语音

在开发机以 1.0 倍速实际合成全部 **33,474 组**英美读音，另以 0.8 倍和 1.2 倍各合成 **82 组**。未发现缺失、静音、异常时长或同一卡片在同一批次产生相同波形的情况。每一种读法和口音各计一组，表中时长为裁去首尾静音之前的毫秒数。

| 内容 | 1.0 倍全量 | 1.0 倍时长 | 另两档各抽测 | 0.8 倍时长 | 1.2 倍时长 |
| --- | ---: | --- | ---: | --- | --- |
| 四六级单词 | 11,030 | 400 至 2200 | 40 | 500 至 2700 | 325 至 1925 |
| 四六级例句 | 10,754 | 1675 至 4900 | 18 | 2075 至 5950 | 1475 至 4325 |
| 扩展词 | 11,690 | 600 至 2175 | 24 | 775 至 2775 | 500 至 1875 |

按类别与口音，从正常语速记录中分别选取时长和音素序列长度两端的样本，再加入 `a`、`tomato`、`lead`、`wind`、`bass`、`record` 的读法，并补齐英美音。三个类别的时长差值中位数都随慢速增加、快速减少。抽测脚本与原始数字见验证包中的 `sample_speeds.py` 和 `speech/`。

四六级第一批合成开始时尚未加入扩展词，因此其日志中的词库摘要与最终包不同。扩展词单独合成，两批 CSV 最后逐条对照交付 APK 的单词、卡号、读法、口音和音素输入，并核对词库、模型和声线。主机 ONNX Runtime 为 1.31.1，Android 为 1.28.0。检查只验证能产生符合阈值的信号，未对每组音频人工听辨。可按[离线语音复核步骤](SPEECH.md#构建与复核)运行带 `--apk` 的复核命令。

#### 覆盖升级与恢复

1. 从原交付的 1.3.0 APK 开始，完成第一包五连抽和 5 次自评，留下 1 次打卡、1 条测试错题和备考计划。第二包停在第 2 张。覆盖安装后核对学习库从版本 4 升到 5 的完整性、外键及原 16 张表逐行内容，再核对剩余 3 张的顺序、全部 10 张收藏和原复习进度。
2. 独立的设备用例还覆盖旧学习库迁移、备份格式 1 和 2、恢复中断回滚、错误文件、预览后文件变化、奖励校验、同一单词在不同词书的评分及复习、同日只打卡一次和错题提前复习。
3. Android 15 使用系统文件选择器向「Travel Notes」导入 UTF-8 CSV。预览得到 5 条可导入、1 条重复、2 条错误。学习 2 词打卡，再答错 2 题。两条提前复习时间均为当地次日零点。四六级抽卡和图鉴仍为空。
4. 从应用导出格式 3 的 `.ccj`，删除示例词书，检查打卡日期保留。选择刚导出的文件恢复，再撤销恢复。导出文件内容、恢复后的 23 张业务表和原始样本逐项一致。撤销后与删除词书后的样本一致。样例备份仅含模拟记录，在日常手机上恢复它会整体替换本机数据。
5. 将 Android 15 的同一份备份传入 Android 12 专用模拟器，先核对文件摘要。通过空白学习库和系统文件选择器恢复，23 张表与 Android 15 导出前完全一致。冷启动后打开词书，已打卡状态保留。

#### 通知与外观

Android 15 先在默认关闭状态打开提醒，拒绝系统权限，再次开启并授权。预约当地时间 23:00，切到后台，系统在 23:01:27 将通知加入队列。点击后进入学习页，返回抽卡仍可从第 1 张继续五连抽。设备登记了次日 23:00 的新提醒。这是非精确提醒，本次延迟约 87 秒，其他手机的延迟取决于系统策略。

将专用模拟器从上海时区切换为东京时区，下一次触发的绝对时间提前了一小时，提醒时间仍是当地 23:00。切回上海时区后重启设备，核对启动标识改变、接收器被唤起和系统闹钟记录恢复。已打卡跳过、同日不重复发送和取消通知另有规则与设备用例。

同一台模拟器在系统深色下手动改为浅色，再手动设为深色并把系统切回浅色。应用保留手动选择，重新选择跟随系统后回到浅色。截图和原始界面见验证包中的 `diagnostics/`、`reminders/` 和[使用指南](GUIDE.md)。

#### 复测与限制

- 调试期间高负载下曾有触感请求缺失。[触感策略](HAPTICS.md)会丢弃迟到超过 64 毫秒的请求。一次旧暂停用例的诊断显示，21:51:02.117 请求暂停，21:51:02.279 已揭晓，21:51:05.559 才实际暂停。新版用例在离袋后固定动画时点，先断言尚未翻面，再走真实暂停和恢复，保留不重播的断言。该诊断只解释了记录到的这一次时序。
- Android 12 的中间构建曾在大字号复测中出现一次 5,035 毫秒的失焦超时，缺少当时的应用主线程栈。两台设备的最终测试分别运行，避免同时争用模拟器资源。Android 12 模拟器的图形日志还出现过无效颜色缓冲区错误，未确定与应用操作的因果关系。该设备的最终横屏截图可正常查看，11 项横屏复测通过，相关应用事件记录未见崩溃或无响应。
- Android 15 的大字号专项出现过跳帧。最终包在另外的连续界面操作中记录到 5,204 毫秒的焦点超时和 5,002 毫秒的按键超时。采样时应用主线程分别在系统渲染器和输入法处理中。后一次日志显示从绘制指令开始到交换缓冲区约 10.7 秒，系统键盘同期跳过 409 帧。仅凭这两次采样无法确认全部原因。重启模拟器后，使用同一 APK 连续三次冷启动，进入考研词书输入 `ability`、打开详情并返回，再切换系统外观。系统事件记录中未再次出现应用无响应或崩溃。前后记录均保留在验证包的 `diagnostics/`。
- 测试覆盖模拟器上的功能、调用和数据变化。没有在实体手机上评估马达手感、持续高刷、功耗、逐句听感或真人使用 TalkBack 的体验。结构和来源校验无法替代独立语言专家对译文、读音和拆词的逐条审定。

#### 复核交付文件

交付目录为 `release/词书与学习体验升级/`。先用 `SHA256.txt` 核对收到的 APK、两个 ZIP、说明和截图。解压验证记录，在 `Chaiciji-verify/` 中运行 `python -B check_records.py`，可用 Python 3.12 标准库检查文件摘要、测试清单、升级前后数据、备份样本和语音记录。末尾可传入交付 APK 的实际路径，进一步核对包内数据和全部语音输入。也可以使用 `--release` 指向包含 `SHA256.txt` 的交付目录，同时核对所有交付文件与两个 ZIP 的完整性。该脚本复核已有记录。要在新环境中重新执行构建、设备操作或合成，参见下方命令。

```powershell
python -B check_records.py --release '实际路径/词书与学习体验升级'
```

验证包中的 `build/source.json` 记录源码对应的本地提交、文件总数及源码包摘要。源码 ZIP 带有全部构建资源，按原项目打包规则排除 `docs/词库复核原件.zip`，该文件用于核对词表来源。复建使用解压后的独立目录、同机缓存与调试证书。构建日志和 APK 校验结果分别见 `build/rebuild.log` 和 `build/rebuild-apk.txt`。不同工具链、增量构建状态和证书均可能影响安装包摘要。

#### 独立构建对照

在同机解压源码，使用相同的 JDK、Android SDK 和调试证书，以 `--offline --no-build-cache` 构建。交付 APK 与独立构建都通过签名、权限、资源与对齐校验。**本次两个 APK 的 SHA-256 不同**。覆盖安装、模拟器回归和截图对应本节开头的 `48c7d2e4…` 调试包。交付目录只提供这一份 APK。

- 两次编译生成的 138 个 Java 类文件内容相同。APK 中 131 个文件的名称相同，存放顺序不同。除 `classes3.dex` 外，其余 130 个文件解压后逐字节一致。
- 在该 DEX 的 5,810 个字符串中，差异集中在一条 D8 编译器生成的校验值表，涉及 44 个自动生成的 Lambda 类。字符串长度相差 2 字节，随之变化的部分包括后续偏移、对齐和文件校验信息。
- 2,548 个代码项所在的 279,048 字节区段、调试信息及 Android Build Tools 35.0.1 的 `dexdump -a -d` 输出均逐字节相同。复核脚本检查了类定义、注解和数据偏移。比对结果仅说明这两次构建的差异。

两份安装包及代码区段的摘要见验证记录 `build/build-comparison.json`。若另有复建包，可用同包的 `compare_builds.py` 核对。脚本针对本次产物的布局编写，遇到其他差异时会停止。

### 1.3.0 历史记录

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

#### 复核 1.3.0 的原交付文件

若持有 `release/备考与成就升级/`，可用同目录的 `SHA256.txt` 分别核对原 APK、源码 ZIP 和验证记录 ZIP。原 APK 的 SHA-256 为 `6208995d8cb0fecb1acb52571f8da952e003592e6c3e71435e31fc062c205de6`。验签见[校验 APK](BUILD.md#校验-apk)。

从验证记录 ZIP 解压后的 `Chaiciji-verify/` 目录运行 `python -B check_records.py`，可复核记录清单、升级前后的数据、测试结果和触感专项日志。命令末尾可选传入原 APK 路径以比对摘要。原源码包在当时的工具链和同一调试证书下复建，所得 APK 摘要与交付包一致。其他构建环境和签名可能得到不同结果。

## 本地检查

按[构建说明](BUILD.md)准备 JDK 17 和 Android SDK。以下 PowerShell 命令在工程根目录运行，Python 检查以 3.12 为例。依赖已缓存时可给 Gradle 添加 `--offline`。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
python -B tools/test_build_lexicon.py
python -B tools/test_speech_metrics.py
python -B tools/build_lexicon.py --verify
python -B tools/verify_apk.py app/build/outputs/apk/debug/app-debug.apk --debug
```

`--verify` 对照母表校验已有词库。需要重建词库或核对外部原件时，参见[词库复核](LEXICON.md)。逐条合成检查见[离线发音](SPEECH.md)。

## 设备测试

`.\gradlew.bat :app:connectedDebugAndroidTest` 在已连接的设备上运行调试测试。默认跳过由 `motionProfile` 控制的 13 项用例。运行完整套件时，可在该命令中加上 `"-Pandroid.testInstrumentationRunnerArguments.motionProfile=true"`，或按下方步骤用 `adb` 指定一台测试设备。

完整测试会向调试应用写入抽卡、评分、答题和目标记录。请使用专用测试设备或模拟器。为复现完整动效，使用默认字号和 1 倍系统动画，关闭应用内「减少动态效果」。运行前收完进行中的卡包，确保启动后能回到抽卡首页。测试异常中断后也要检查卡包状态。Android 13 及以上需在专用测试设备允许本应用发送通知，否则通知送达用例会跳过。拒绝授权的操作需另行测试。

使用 SDK Platform Tools 的 `adb` 指定一台设备。将示例序列号替换成 `adb devices` 中的目标设备。若尚未配置 `adb` 的搜索路径，可先执行第一行。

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
adb -s $serial shell am instrument -w -e motionProfile true com.chaiciji.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

- 复测**覆盖升级**时，先在离线测试设备安装与待测包签名相同的 1.3.0 调试版，按[覆盖升级与恢复](#覆盖升级与恢复)准备样本。用上面的 `install -r` 覆盖安装，打开应用核对数据并收完该包，再执行完整测试。迁移规则见[学习库升级与回滚](BUILD.md#学习库升级与回滚)。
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

若采集中断、界面定位失败或缺少时间标记，检查设备状态后换新前缀重采。固定窗口边界可能相差一帧。保留的轨迹只描述各次采样时的版本和设备，无法据此推断当前版本在实体手机上的持续帧率。

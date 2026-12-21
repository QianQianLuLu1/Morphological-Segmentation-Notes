# 验收与测试记录

## 震动反馈

2026 年 12 月 20 至 21 日验证独立调试包 `com.chaiciji.app.debug`，SHA-256 为 `438c77484879ae02e9ad73e8f7770475a849107e993a4041f1aba933a7ebfb42`。两台专用 x86_64 模拟器使用同一包。见[完整场景、时长和实机复核步骤](HAPTICS.md)、[系统服务统计](performance/haptics/system.csv)及[帧时间对比](PERFORMANCE.md)。

| 自动化检查 | 结果 | 验证边界 |
| --- | --- | --- |
| [HapticPolicyTest](../app/src/test/java/com/chaiciji/app/HapticPolicyTest.java) | JVM 8 / 8 | 逐拍时间与振幅、低能力节奏、占用期、优先级、过期、快速关开、同包同序号去重及系统状态组合 |
| [RulesTest](../app/src/test/java/com/chaiciji/app/RulesTest.java)、[CardTurnTest](../app/src/test/java/com/chaiciji/app/CardTurnTest.java) | JVM 6 / 6 | 原抽卡、复习、筛选及轨迹 |
| [HapticTest](../app/src/androidTest/java/com/chaiciji/app/HapticTest.java) | Android 12、15 各 11 / 11 | 真实控件加可记录的输出端。单抽与五连抽、关包和续抽、答案与三档评分、加入、筛选、弹窗与错误、按键及取消、长按、减少动态效果、暂停、旧回调、开关和设备能力 |
| [ViewTest](../app/src/androidTest/java/com/chaiciji/app/ViewTest.java)、[InteractionTest](../app/src/androidTest/java/com/chaiciji/app/InteractionTest.java)、[StoreTest](../app/src/androidTest/java/com/chaiciji/app/StoreTest.java) | Android 12、15 各 22 / 22（8 + 12 + 2） | 封条刻度与无障碍直开、页面重建、焦点、预测式返回、出袋像素、图鉴和存储。复用测试辅助方法，原断言保留 |
| Android Lint 和 [APK 校验](../tools/verify_apk.py) | 通过 | 无 Lint 问题。包名、最低 API、签名、对齐、离线资产及权限允许列表通过。保留项目已有的路径选项与 Gradle 9 兼容提示 |

共 14 项 JVM 测试、每台 33 项设备测试，完整通过的运行中 Android 12 用时 54.714 秒、Android 15 用时 70.808 秒，包含需要 `motionProfile` 的真实抽卡与学习流程。设备测试通过 `Haptics.Device` 注入无马达、无调幅、禁用、查询抛异常和波形中途停用。两台系统都调用真实 Android 波形构造函数创建四种可调幅和四种无调幅效果。实际是否能感到每一拍，需用相应实体马达验证。

### 独立调试包的系统复核

使用 Android 12 API 31（720 × 1520、90 Hz）和 Android 15 API 35（810 × 1800、120 Hz），均为 320 dpi。通过 ADB 操作屏幕，分别在动作前和结果出现后读取 `dumpsys vibrator_manager`，按包名和请求时间去掉历史记录。每组只统计对应操作，不计进入准备页的点击。核对 `USAGE_TOUCH`、请求数、波形及系统结束状态。未附加测试记录器，也未修改抽取结果。

- 系统触感关闭、静音、勿扰的「优先」「仅闹钟」「完全静音」、应用开关关闭均为 0 次。系统触感关闭、完全勿扰和应用关闭分别做了整次撕开。仅震动模式、恢复正常以及重新打开应用开关均可反馈。Android 12 的静音与仅震动通过系统音量面板切换，并确认还原原音量。
- 两段各 650 ms 半撕续划共 8 次请求，依次为 5 次刻度、撕开确认、离袋和正面波形。120 ms 快划合并为 4 次。系统动画倍率设为零后，740 ms 拖动为 4 次刻度和 1 组揭晓。五连抽 840 ms 划开首张为 7 次，之后每张各 2 次。数量针对本次输入和设备，跳过刻度或合并更快操作是预期行为。
- 选项重复点击无反馈，弹窗打开及外部点击关闭各 1 次。长按许可页文字，开关开启时 1 次，关闭时 0 次。人工核对两种状态的模拟器截图，均出现选区、手柄与操作菜单。没有触觉硬件可供体验。

两台模拟器各检查 69 组操作，含 62 组常规界面检查、2 组边缘手势和 5 组开关与减少动态效果复核。每台得到 114 条记录，其中 104 条原生反馈、10 条正面波形。228 条均标为触摸用途并正常结束。同一操作内未观察到相邻请求时间重叠或前一条被替换。四档独立测试和性能采样时的系统历史另行统计。

| 操作 | Android 12 | Android 15 |
| --- | --- | --- |
| 分别冷启动后进入单抽、切至「我的」、打开学习模式弹窗 | 各 10 / 10 | 各 10 / 10 |
| 无等待连续切换 12 次词池 | 3 次反馈，开始间隔最短 113 ms | 3 次反馈，开始间隔最短 132 ms |
| 120 ms 划开后，撕开确认 → 首张离袋 → 正面的请求间隔 | 299 ms、277 ms | 294 ms、283 ms |
| 实际新卡波形，按普通、稀有、史诗、传说计 | 7、2、1、0 | 8、0、2、0 |
| 挑战模式给提示、查看答案、最后一词「记住了」 | 每步 1 次，最后为 `CLICK` | 每步 1 次，最后为 `CONFIRM` |
| 未获得卡、暂无待学新词 | 各 1 次 `DOUBLE_CLICK` | 各 1 次 `REJECT` |
| 清除筛选、重复清除、系统按键返回首页 | 1、0、0 次 | 1、0、0 次 |
| 拖动关闭「点触光感」再点击恢复 | `TEXTURE_TICK`、`TICK` 各 1 次 | `TOGGLE_OFF`、`TOGGLE_ON` 各 1 次 |
| 系统动画 1 倍，打开「减少动态效果」后 740 ms 拖动单抽 | 4 次刻度和 1 组史诗揭晓 | 4 次刻度和 1 组普通揭晓 |
| 打开、关闭「减少动态效果」 | 每次 1 条 | 每次 1 条 |
| 从屏幕左边缘返回封条页的上级、关闭模式弹窗 | 0、1 次 | 0、1 次 |

所有冷启动样本均核对目标控件已出现，并且每次只新增一条记录。Android 12 的系统历史主要展示最终效果，Android 15 还展示请求常量。三种评分的保存与防双击由设备用例核对。独立调试包这组挑战练习在「记住了」之后已无待学新词，随后的练习入口同时验证空队列警告。

### 揭晓与翻面的时间对照

从五连抽的系统记录取每张最后两次输出的开始时间之差。首张比较卡底离袋到正面，后续比较起翻到正面。对照 [CardTurn](../app/src/main/java/com/chaiciji/app/CardTurn.java) 原来的曲线，稀有度编号 `r` 为 0 至 3，首张设计间隔为 `(896 + 28 × r) × (0.56 − 0.25)` ms，后续为 `(716 + 26 × r) × 0.528` ms。

| 顺序 | Android 12 实抽 | 设计 / 服务记录 ms | Android 15 实抽 | 设计 / 服务记录 ms |
| --- | --- | ---: | --- | ---: |
| 第 1 张 | 普通 | 277.76 / 279 | 普通 | 277.76 / 285 |
| 第 2 张 | 稀有 | 391.78 / 404 | 史诗 | 405.50 / 421 |
| 第 3 张 | 普通 | 378.05 / 397 | 普通 | 378.05 / 400 |
| 第 4 张 | 稀有 | 391.78 / 408 | 普通 | 378.05 / 398 |
| 第 5 张 | 普通 | 378.05 / 400 | 普通 | 378.05 / 399 |

后续四张的轻触请求在启动动画时发出，正面按动画实际跨过阈值的帧触发。两次输出间隔还受起帧、逐帧取样与系统调度影响。这组记录用于复核顺序与大致间隔，无法量出屏幕像素变亮到马达起振之间的延迟。

### 四档专项与返回手势

为覆盖实际抽卡没有遇到的等级，独立测试包 `HapticSystemProbe` 在前台调用相同调试 APK 的 `Haptics.reveal`。每档使用不同卡位，500 ms 后重发同包同卡位，再等待 140 ms 进入下一档。未替换震动输出端，未改词库或抽取结果。两台系统都只接收 4 次，依次为下表的四组波形。逐拍时间、停顿和振幅与设计一致，振幅按系统显示精度比对。关闭系统触感后再做一遍，两台均为 0 次。

| 档位 | 设计总时长 | Android 12 服务起止间隔 | Android 15 服务起止间隔 |
| --- | ---: | ---: | ---: |
| 普通 | 18 ms | 20 ms | 21 ms |
| 稀有 | 87 ms | 90 ms | 90 ms |
| 史诗 | 173 ms | 174 ms | 177 ms |
| 传说 | 333 ms | 336 ms | 336 ms |

服务起止间隔含系统处理开销，无法据此推算马达启动延迟或手感。专项测试源码、分系统的 `v5-tiers.json` 和临时安装步骤随验证记录提供。该测试包不打入应用。

两台专用模拟器均临时启用系统手势导航，进入单抽封条页后从左边缘向右划动，再打开模式弹窗并做相同操作。两次都回到同时有单抽和五连抽入口的首页。前者没有应用震动，后者为一次关闭反馈。已恢复两台模拟器原来的导航方式。这里只看调试应用发起的请求，系统自身的返回手势触感由系统决定。

### 复测与限制

在项目根目录使用已备好离线依赖的开发环境。通过 `adb devices` 确认专用测试设备，若连接多台设备，先将 `$env:ANDROID_SERIAL` 设成目标序列号。运行前确认没有待收下的卡包、系统动画为 1 倍。曾把系统时长设为零再删除设置，模拟器仍保持无动画，复测时应显式选回 1 倍。震动测试会在用例结束后恢复其修改的偏好，真实抽取和评分会写入测试库。

```powershell
.\gradlew.bat --offline :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug --rerun-tasks
python -B tools/verify_apk.py app/build/outputs/apk/debug/app-debug.apk --debug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e motionProfile true com.chaiciji.app.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell settings get system haptic_feedback_enabled
adb shell settings get global animator_duration_scale
adb shell settings get global zen_mode
adb shell dumpsys audio | Select-String 'mode \(external\)'
adb shell dumpsys vibrator_manager | Select-String 'com\.chaiciji\.app\.debug'
```

中间版本的 Android 12 冷启动测试中，曾有 1 次模式弹窗打开后没有触感。诊断构建复现了等待主线程 65–68 ms 后超过时限。当前版本在绘制时并行检查系统设置，页面替换和打开弹窗都在首帧提交时核对目标、会话和结果时效。动画到达正面后，由工作线程完成检查并直接提交波形。

Android 15 首次完整运行时，一次筛选未收到预期的 `SELECT`，随后模拟慢查询的用例在 5 秒内没有等到恢复，测试进程退出。同一时段出现 6 秒以上的图形绘制停顿。重启专用模拟器后，用同一份 APK 和测试包完整复跑，33 项全部通过，用时 70.808 秒。随后单独选取上述两项连续复测三轮，6 次均通过，未放宽断言或超时时间。首次输出和复测结果均保留在验证记录中。无法从这次运行单独确定根因。调度器会舍弃超过计划时间 64 ms 的事件，卡顿时可能漏掉一次提示。实机检查项目见[震动反馈](HAPTICS.md)。

---

## 首张卡出袋过渡（历史）

2026 年 12 月 20 日复测调试包 `com.chaiciji.app.debug`。APK SHA-256 为 `6e76f764a471deefe148ee55c230e3ab7d6cd5f9fec15e67d540eabe2fb1bd3a`。参见[动效实现](MOTION.md)、[实录截图](GUIDE.md#拆开第一包)和[帧时间对比](PERFORMANCE.md)。

### 自动化测试

| 项目 | 本次结果 | 覆盖内容 |
| --- | --- | --- |
| [RulesTest](../app/src/test/java/com/chaiciji/app/RulesTest.java) | JVM 4 / 4 | 抽卡、筛选、复习间隔与刷新率选择 |
| [CardTurnTest](../app/src/test/java/com/chaiciji/app/CardTurnTest.java) | JVM 2 / 2 | 四档首张卡在袋内保持不透明、等比例且不翻转，正背面只切换一次，首张与后续卡面停稳 |
| [StoreTest](../app/src/androidTest/java/com/chaiciji/app/StoreTest.java) | Android 12、15 各 2 / 2 | 真实词库抽取、持久化、满图鉴、历史与进度 |
| [ViewTest](../app/src/androidTest/java/com/chaiciji/app/ViewTest.java) | Android 12、15 各 8 / 8 | 首次布局前无障碍拆卡、延迟 760 ms 返回结果、稀有度光晕、超宽屏卡底离袋、撕口恢复、隐藏答案与触摸取消 |
| [InteractionTest](../app/src/androidTest/java/com/chaiciji/app/InteractionTest.java) | Android 12、15 各 12 / 12 | 真实视图的出袋顺序、侧边遮挡、标题和底部裁剪、重建后的进度和卡号，以及导航、焦点、学习与筛选 |
| Android Lint | 通过 | `lintDebug` 报告 `No issues found.` |

出袋测试在单抽页面给实际卡背临时加上颜色标记，采样缩小后的视图绘制结果。卡背上提前应完全隐藏，随后先露一条边再露出大面积，袋身能滑过竖屏操作区，封条不遮住标题。特别长的竖屏上，袋身开始淡出后才到达操作区，因此底栏检查会延续到翻面初段。超宽屏测试从进度 25% 到 48% 逐点核对卡底，防止放大时重新进入袋内。像素采样只在测试包中执行。设备帧时间另用未附加测试程序的应用采集。

### 模拟器手势复测

Android 12 使用 720 × 1520、90 Hz，Android 15 使用 810 × 1800、120 Hz，两台均为 320 dpi。默认选「全部 · 入门」，每台连续做三轮单抽和五连抽。另用 `adb shell input` 滑动真实卡包，并用卡面编号和调试应用私有库的只读查询交叉检查。下表为 Android 15 的实测。

| 操作 | 实测结果 |
| --- | --- |
| 竖屏五连抽，半撕松手后继续 | 只撕一次。首卡 3864 从袋口露出，接着依次为 2940、0818、1589 和 1160。每张的序号、卡号与本包一览一致。 |
| 横屏单抽 | 首卡 4104 在左栏从袋内露出，离袋后再铺开，右栏按钮可用。 |
| 撕一半，竖屏转横屏再转回 | 两次都保留撕痕和续撕提示，记录未增加。续划后得到 3590。 |
| 刚撕完转横屏，或翻面中从横屏转竖屏 | 分别恢复 0397 和 5252。转回后仍是同一包、同一张，已显示数量为 1，没有重播或重复记账。 |
| 揭晓时切后台、系统动画改为 0、强制停止并重开 | 分别保留 4357、1737、4844，恢复为可读状态，包数与抽取次数每次各增加 1。 |
| 应用内减少动态效果、系统动画时长设为 0 | 分开测试，撕完即显示 1609、3104 的可读正面，均可收下。 |
| 窄屏、超宽屏与倍率 | 640 × 1280、130% 字号下竖屏 220 ms 快划、0.5 倍时长，横屏 1160 ms 慢划、2 倍时长。2240 × 672 横屏按 1 倍时长验证。实录中均未见中间空帧、卡背从侧边溢出或袋口再次遮住已离袋的卡底。 |
| 长屏竖向与横向 | 672 × 2240 竖屏 740 ms 划开得到 0834，袋身自然滑入空白底栏。另在 672 × 2240、2240 × 672、810 × 1800、1800 × 810 分别运行出袋像素检查，均通过。 |

Android 12 也完成了半撕转屏、续撕、刚撕开转屏和翻面中转屏。续撕得到 2844，后两次转屏分别恢复 1448 和 1165，记录数与卡号一致。另在横屏运行卡背像素检查，通过。竖屏单抽 0822 的实录中，袋口随下滑逐渐露出卡背，离袋后再放大翻面。

两台设备的 `base.apk` 摘要与交付包一致。[APK 校验脚本](../tools/verify_apk.py)已核对调试标记、包名、签名、对齐、权限及内置离线资产。调试证书与二期一致。Gradle 仍有项目原有的实验性路径选项和 Gradle 9 兼容性提示。

### 复测命令

使用[构建说明](BUILD.md)中的工具链。真实拆卡与评分用例会向调试应用写入学习记录，在专用测试设备上使用默认字号、1 倍动画并关闭「减少动态效果」。将示例设备号换为 `adb devices` 列出的目标。复用测试设备时，先打开调试应用并收下尚未完成的卡包，确认回到有「单抽」「五连抽」的首页。否则启动时会恢复上次的卡片，从首页开始的用例会找不到导航。

```powershell
.\gradlew.bat --offline :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
$env:ANDROID_SERIAL = 'emulator-5574'
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e motionProfile true com.chaiciji.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

默认运行会跳过需要 `motionProfile` 的用例。复测含首次布局前的无障碍点击、方向键撕包和 Activity 重建。真实方向变化另用系统旋转锁定指令切换，并检查界面和数据。未连接实体手机，厂商系统的调度、热机与马达手感仍需实机确认。

---

## 原 1.0.0 签名正式版验收记录（历史）

下文只记录原签名正式版 1.0.0 的验收情况，测试日期为 2026 年 12 月 16 日。交付版为 Android 原生单 APK，应用 ID `com.chaiciji.app`，版本号 1，最低 API 31，目标 API 35。

| 项目 | 校验结果 |
| --- | --- |
| 签名 APK SHA-256 | `4368d6325b0687d23ea766be63f56de821c40ed84145f922f15b1d72a4a742e8` |
| 签名证书 SHA-256 | `c1e0abed274ba7f92bce414953ac84ec52680f6ba6063976214fc6aed391ea58` |
| 内置 SQLite SHA-256 | `89fee2686b909555a265d2b773ae0dd656ec54f5b1bc9befb4f106c3705c31eb` |
| 签名及对齐 | apksigner 通过，单一签名者，RSA 3072 位，v3 有效；zipalign 通过 |
| 正式配置 | 无调试标记，无额外 ABI 动态库，无需分包 |
| 实际申请权限 | `android.permission.VIBRATE` 和 AndroidX 定义的同签名权限 `com.chaiciji.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`。无 INTERNET、网络状态或存储权限 |

[校验脚本](../tools/verify_apk.py)检查打包后的清单、签名和对齐，验证 ZIP 完整性，从 APK 解出词库、摘要和许可逐字节比对工程中的资产。通过[词库校验](LEXICON.md)，5,377 行均与大纲相应行一致，英文例句均唯一且包含目标词形。843 条外部例句已与源数据核对。词义与读音仍可继续接受人工校勘。

### 断网全新安装

对两个 Android 模拟器使用没有应用数据的系统镜像。开启飞行模式，关闭 Wi-Fi 和移动数据，核对 `airplane_mode_on = 1`、`Active default network: none`。在此状态下安装签名成品、首次启动、抽卡、查看学习与图鉴。两个设备均可从零收藏进入首页，安装后设备上 `base.apk` 的 SHA-256 均与上表一致。操作过程中没有账号、网络或资源下载提示。

| 测试设备 | 实测操作与结果 |
| --- | --- |
| Android 12，API 31，SE1A.220826.006.A1 / 10064458 | 选择六级五连抽。撕开一部分后松手，续划完成。第 2 张 fury（卡号 2107）处强制停止应用，重开仍是同一张。继续至本包一览，五张为 detergent、fury、flush、complexion、blaze，均为六级，无重复，无强制评分。 |
| Android 15，API 35，AE3A.240806.019 / 12368160 | 默认范围完成 3 轮单抽和五连抽，共 18 张。再选四级挑战模式五连抽，首张 age 查看提示后旋转，仍隐藏释义。第 2 张 hold 切换至进阶并手动加入。第 3 张 mainstream（卡号 2926）时重启整个模拟器，开机标识已变化。应用仍恢复到进阶第 3 / 5 张。查看答案、转横屏、继续至 van 和 imperial，挑战队列 2 张、进阶 4 张，hold 在两档中独立保存。 |

Android 12 另以 640 × 1280 像素、320 dpi、字体 130% 验证窄屏和横屏布局，包括图鉴、返回导航、滚动和首页操作区。更多画面见[界面截图与使用方法](GUIDE.md)，所有原版截图均来自当时版本的 Android 模拟器。

![320 dp 短边、130% 字体下的横屏图鉴](screens/15-small-grid.png)

### 学习、筛选与升级

在同签名的前序候选版上，将 credential 分别加入三个模式。入门选择「忘了」得到 5 分钟，进阶「模糊」得到 6 小时，挑战「记住了」得到 7 天。重启 Android 12 模拟器后逐一核对，三个到期时间均保留。图鉴「六级 × 史诗 × 已获得」仍有两张，独立于抽卡选择。另观察到 bruise 的待复习数从 0 自动增加到 1，并可再次评分。覆盖安装同签名版本保留了原收藏和记录。原版最终包重新进行了断网安装、进程恢复、整机重启与模式切换测试。

### 原版自动化测试

| 测试 | 原版通过项 | 覆盖内容 |
| --- | ---: | --- |
| [RulesTest](../app/src/test/java/com/chaiciji/app/RulesTest.java) | 4 / 4 | 15,000 次模拟五连抽，优先未收集、余量不足回填、同拼写排重、交叉筛选、三档间隔、连续记住翻倍与 60 天上限，以及 7 组屏幕刷新率 |
| [StoreTest](../app/src/androidTest/java/com/chaiciji/app/StoreTest.java) | 两台各 2 / 2 | 设备读入正式词库，在内存中抽取 10,000 包并验证范围与五连排重。临时数据库验证未完成包、重复操作、关闭重开、各模式独立、到期边界和历史 |
| [ViewTest](../app/src/androidTest/java/com/chaiciji/app/ViewTest.java) | 两台各 2 / 2 | 单抽及五连抽的偏离虚线、反向、从中间开始、断点续撕、尺寸变化，及进阶和挑战卡面揭晓前隐藏字段不出现在文字控件中 |
| Android Lint | 通过 | 原版 `lintDebug` 无问题；Gradle 仍提示路径检查的实验性设置和将来升级到 Gradle 9 的兼容性提醒 |

满图鉴测试在独立临时库中预置 5,374 张已得卡，每张在三档都有已安排的复习时间。最后一包先补齐 zoo、zoology 和 zoom，再回填两张旧卡。揭开第 4 张时关闭并重开数据库，从第 5 张继续。然后再抽一包全是旧卡，重开数据库核对全部 5,377 张收藏、5,376 包历史、三档原有的 16,122 条进度及到期时间。只有当前模式新增 3 张待学卡，重复抽取未重置复习记录。

原版设备自动化使用独立调试包；手动流程、签名和正式版帧率使用原交付包。参见[构建与复测](BUILD.md)、[原版帧率报告及原始数据](PERFORMANCE.md)、[依赖许可](LIBRARIES.txt)。

### 原版复现边界

原交付机在依赖就绪后，以独立目录解压源码，离线执行 [Windows 签名构建脚本](../tools/build_release.ps1)，复用相同工具链和签名，结果与交付 APK 逐字节一致。开发机首次获取依赖可联网，私钥单独保管。

原版测试基于 Android 12 和 15 的 x86_64 模拟器，未接入实体手机。实际马达强度、系统对高刷请求的响应、热机后的帧率和个别厂商系统的安装策略仍需要在目标设备上复核。卸载应用或清除应用数据会丢失本地记录。

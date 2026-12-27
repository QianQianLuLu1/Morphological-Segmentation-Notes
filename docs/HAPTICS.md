# 拆词记 · 震动反馈

实体手机震动体验、TalkBack 无障碍体验均为 **已确认（用户验收）**。自动化检查使用模拟器验证动作、请求、选字和焦点。下文原始系统调用记录来自「震动反馈」调试包，1.0.1 回归结果另见[测试记录](TESTS.md)。

1.0.1 在图鉴筛选引发重新布局时，等结果画面提交后再发选择或清除反馈，避免布局耗时占掉请求有效期。用户重复点选、纯列表重绘及已离开的页面均不补震。许可页的新定位按钮仅在滚动位置实际改变时反馈。

「我的 → 偏好设置 → 震动反馈」默认开启，仍使用本机 `preferences` 中的 `vibrate`。关闭时不震，打开时在系统允许的情况下确认一次。点触光感、材质、减少动态效果和震动分别控制。

## 改动前的入口与遗漏

原实现有两处显式输出。卡包未撕动时的 `MainActivity.sealed().hint(false)` 直接请求 `CLOCK_TICK`。新卡首次正面或无动画显示时，`MainActivity.vibrate(tier)` 在主线程查询系统与马达，创建四组数组并播放其中一组。有马达但不能调幅时，原来把所有非零幅值改成默认强度，仍保留最长 80 ms 的单拍。系统开关和应用开关的检查分散，显式波形未声明触摸用途。可选文字的原生长按由系统独立处理。

逐处核对了触摸、按键、无障碍动作、分段控件、开关、列表项、按钮、对话框、返回、动画采样和异步读写回调。原先没有统一处理有效拖动、续撕、离袋、后续起翻、学习、筛选及错误，也无法在退出页面所属的前台会话后统一作废旧请求。现由 [Haptics](../app/src/main/java/com/chaiciji/app/Haptics.java) 输出，[HapticPolicy](../app/src/main/java/com/chaiciji/app/HapticPolicy.java) 仲裁时间和优先级。操作是否成功仍由原来负责该操作的界面或数据回调判断。

## 触感和时间

普通交互使用 `ViewCompat.performHapticFeedback`，每个事件只调用一次。设备根据系统触感设置决定物理时长、强度以及是否执行，应用无法指定准确毫秒数。下表的保护时间用于合并事件，不表示马达通电时长。自定义波形的毫秒数在下一表单列。

| 语义 | AndroidX 触感常量 | 优先级 | 同类最小间隔 | 发出后对同级及更低级的保护 |
| --- | --- | ---: | ---: | ---: |
| `TICK` 封条刻度 | `SEGMENT_FREQUENT_TICK` | 0 | 80 ms | 110 ms |
| `HANDLE` 文字选择手柄 | `TEXT_HANDLE_MOVE` | 0 | 80 ms | 110 ms |
| `HINT` 起点提示 | `SEGMENT_FREQUENT_TICK` | 0 | 400 ms | 110 ms |
| `SELECT` 轻触选择 | `SEGMENT_TICK` | 1 | 60 ms | 110 ms |
| `ON`、`OFF` 开关 | `TOGGLE_ON`、`TOGGLE_OFF` | 1 | 两者共用 80 ms | 110 ms |
| `HOLD` 长按选字 | `LONG_PRESS` | 1 | 120 ms | 110 ms |
| `CONFIRM` 动作确认 | `GESTURE_END` | 2 | 90 ms | 110 ms |
| `SUCCESS` 已成功完成 | `CONFIRM` | 3 | 120 ms | 110 ms |
| `WARNING` 用户操作被拒绝或失败 | `REJECT` | 4 | 400 ms | 170 ms |
| `REVEAL` 新卡正面 | `CombinedVibration` 一次性波形 | 5 | 同包同序号至多一次 | 波形全长与 40 ms 取较大值 |

- 同类间隔和保护时间同时生效。例如两次普通选择至少相隔 110 ms，两次起点提示至少 400 ms。参考模拟器的系统轻触记录约 100–105 ms，缩到 60–80 ms 时出现过前一请求被替换，因此用 110 ms 保护连续轻触。
- 所有请求共用一个待发位置。更高优先级可以取代尚未发出的弱提示。已发出原生反馈时，下一次更高优先级的请求至少与其相隔 40 ms。若保护期剩余不超过 40 ms，则等它结束。等候不超过 40 ms。到达计划时刻后迟到超过 64 ms 即丢弃，避免界面已经变化才补震。
- 自定义波形播放期间不插入其他震动，也不排队补播。包号和已展示序号按现有存储的递增顺序去重。切后台、关闭开关或重建页面不会重播已看到的正面。系统原生反馈的实际尾音由设备管理，更高优先级操作仍可能使系统提前结束旧反馈。
- Android 12 由现有 AndroidX Core 兼容映射较新的常量。选择和开启回退为 `CONTEXT_CLICK`，频繁刻度和关闭回退为 `CLOCK_TICK`。系统拒绝或忽略一次原生触感后，不用强制波形再补一次。

### 原生单次反馈的观测时长

以下抽样取每条请求的结束时间减开始时间，见[按操作汇总的服务记录](performance/haptics/system.csv)及验证包的原始 JSON。系统决定每次触感的物理波形，服务起止间隔包含系统处理，不能用来设定或推断马达通电时长。系统没有请求移动手柄反馈时，应用不会主动填充。

| 原生触感 | 操作记录 | Android 12 | Android 15 |
| --- | --- | ---: | ---: |
| 拖动刻度 | `partial` 前五次 | 101–105 ms | 102–104 ms |
| 起点提示 | `hint` | 106 ms | 104 ms |
| 选择 | `rapid12` | 101–104 ms | 102–106 ms |
| 打开震动 | `preference-on` | 102 ms | 102 ms |
| 拖动关闭点触光感 | `light-drag-off` | 103 ms | 102 ms |
| 长按选字 | `hold-True` | 43 ms | 33 ms |
| 查看答案确认 | `study-answer` | 102 ms | 101 ms |
| 学完最后一词 | `grade` | 105 ms | 102 ms |
| 未获得卡警告 | `unavailable` | 161 ms | 162 ms |

### 四档正面节奏

时间列从第一拍开始，依次为震动、停顿、震动，单位为毫秒。实际数组以 0 ms 初始等待开头，停顿幅值为 0，重复索引为 −1。完整节奏沿用原有数值。无调幅时保留拍数和停顿，缩短通电时间，使用系统默认振幅。

| 稀有度 | 有调幅的时间 | 各拍振幅 | 总时长 | 无调幅的时间 | 总时长 |
| --- | --- | --- | ---: | --- | ---: |
| 普通 | 18 | 72 | 18 ms | 12 | 12 ms |
| 稀有 | 20 / 43 / 24 | 84 / 121 | 87 ms | 12 / 43 / 15 | 70 ms |
| 史诗 | 24 / 38 / 35 / 34 / 42 | 92 / 138 / 184 | 173 ms | 12 / 38 / 15 / 34 / 18 | 117 ms |
| 传说 | 30 / 38 / 40 / 42 / 55 / 48 / 80 | 115 / 158 / 209 / 245 | 333 ms | 12 / 38 / 15 / 42 / 18 / 48 / 21 | 194 ms |

## 系统和生命周期

- 仅在前台、应用开关开启、目标已挂载且可见且允许触感、设备有马达、系统触感开启、铃声为正常或仅震动、勿扰过滤器为 `INTERRUPTION_FILTER_ALL` 时执行。静音、仅优先、仅闹钟、完全勿扰及未知铃声或过滤状态均不发出。查询服务失败时静默降级。
- 每个 Activity 共用一个调度器，弹窗也使用它。单个工作线程检查 `VibratorManager`、`AudioManager`、`NotificationManager` 及 `HAPTIC_FEEDBACK_ENABLED`，预建并缓存该设备的四个 `VibrationEffect`。主线程负责检查视图和调用原生 View 反馈。正面出现时，主线程核对可见性，工作线程检查系统设置后直接提交波形，避免再等待一次界面绘制。两线程只在修改调度状态时短暂同步，查询和输出均在锁外执行。波形使用 `VibrationAttributes.USAGE_TOUCH`，不用跳过系统限制的标志。保留原有 `VIBRATE`，未申请通知、勿扰策略、音频控制或其他新权限。
- 抽卡入口、标签切换、按钮返回和引起重新布局的筛选通过 `Ui.pageFeedback` 关联目标页面。新页与弹窗共用 `Haptics.onFirstFrame`，通过 `OneShotPreDrawListener` 在绘制首帧时并行检查本次操作的系统设置。硬件加速时等 `registerFrameCommitCallback` 通知缓冲区已提交，软件绘制时等本次绘制返回。1.0.1 每隔约 40 ms 检查一次，含首次最多 6 次。首帧提交、会话失效或不允许反馈时停止。只复用本次操作在 64 ms 以内的允许结果。检查未完成、结果过期或请求需要等待时，仍按普通请求重新检查。目标页面或弹窗已被替换时不震。当前页已完成布局的操作无需再等一帧。
- 关闭开关和 `onPause` 使会话失效，清除待发事件并请求取消波形。恢复时不回放。异步读写、动画及弹窗显示回调检查原会话。原生反馈交给系统后不能保证立即中断，因此快速关开仍保留原生保护时间。
- Android 10 起，勿扰过滤变更广播仅向具有策略访问权的应用发送。除首帧的短暂检查以外，逐事件查询，仅在多拍波形尚未结束时每隔约 40 ms 复核。短拍可能在设置变化被察觉前结束。无持续后台轮询，`onDestroy` 关闭工作线程。
- 减少动态效果和系统动画时长为零均沿用原有判断。仍保留拖动、提示、选择、学习等操作反馈，直接显示新卡时只发对应稀有度节奏。未改 `CardTurn` 时长、撕口判定、抽取规则、评分、词库、布局或采样脚本。

## 场景覆盖对照

下表中的类型对应上方的时长及节流表。各入口还需通过统一的系统和生命周期检查。「设备用例」使用真实界面，在输出接口记录触感类型和顺序。「系统记录」使用非插桩调试包和 `dumpsys vibrator_manager`，只统计调试应用自己的新记录。「代码核对」指复用入口，未逐个制造该分支。

| 场景 | 类型与触发时机 | 触发位置 | 验证 |
| --- | --- | --- | --- |
| 单抽、五连抽入口、继续拆卡 | 目标页首帧提交后仍是当前页时 `SELECT`。恢复一张已看过的卡只响应用户的继续动作 | [MainActivity](../app/src/main/java/com/chaiciji/app/MainActivity.java) 的 `drawButton`、`sealed`、`resumeCard` | 设备用例，核对立刻返回、续抽包号和无重复揭晓，冷启动进入单抽两版各 10 / 10 |
| 封条初次拖动与续撕 | 本次按住后第一次实际向前推进时 `TICK`。沿用封条坐标右移大于 4 的判定 | [PackStage](../app/src/main/java/com/chaiciji/app/PackStage.java) 的 `onTouchEvent`、`advance` → `sealed.notch` | 视图用例及系统记录，半撕续划合计 5 次刻度 |
| 封条进度、方向键 | 首次跨过 25%、50%、75% 时 `TICK`。同一输入跨多档只发一次，倒退不重计。方向右键每次推进四分之一 | `PackStage.advance`、`onKeyDown` | 视图用例核对起撕和各档，设备用例连续三次右键只输出一次 |
| 只点卡包或滑动未起撕 | 原有黄色箭头提示出现时 `HINT`。已有撕痕时的续撕说明、松手、恢复撕痕不震 | `PackStage.performClick`、`restoreFront` → `sealed.hint` | 设备用例、视图用例及系统记录 |
| 完全撕开、无障碍直接开包 | 封口到达终点时 `CONFIRM` 一次，最后一步不再发刻度。无障碍点击直达终点。直接显示正面时跳过确认 | `PackStage.advance`、`performAccessibilityAction` → `sealed.torn` | 设备用例和系统记录，快划合并中途刻度 |
| 单抽和五连抽的首张出袋 | 首次 `turn.extraction >= 1` 时 `SELECT`，对应首张进度 25%。若同帧已到正面只取揭晓 | `MainActivity.card` 的动画更新回调，读取 [CardTurn](../app/src/main/java/com/chaiciji/app/CardTurn.java) | 两种包的设备用例、出袋像素和轨迹用例 |
| 五连抽第 2–5 张 | 「下一张」写入后，序号确实前进且动画开始时 `SELECT`。按下时不抢先震 | `MainActivity.card` 的 `advance` 回调与 `pendingFlip` | 设备用例逐张核对显示序号、起翻和正面顺序 |
| 四档新卡揭晓 | `front` 首次变为真，与 `glow.turn()` 同一回调发 `REVEAL`。首张约 56%，后续约 52.8%。无动画时在新正面就绪后只发对应波形 | `MainActivity.card` → `Haptics.reveal`、`HapticPolicy.firstReveal` | JVM 逐拍比对，两台系统各构建 8 条波形，核对实际抽卡并单独验证全部四档的[系统输出](TESTS.md#四档专项与返回手势) |
| 收下卡片、本包一览、后续行动 | 关包写入完成后 `CONFIRM` 一次。再点「返回抽卡」「去学习」才 `SELECT` | `MainActivity.card`、`openTab`、[Screens](../app/src/main/java/com/chaiciji/app/Screens.java) 的 `summary` | 单抽、五连抽和减少动态效果设备用例 |
| 给我提示、查看答案 | 提示首次出现时 `SELECT`，答案从隐藏变为可见时 `CONFIRM`。已显示、自动恢复和初始入门释义静默 | [WordSheet](../app/src/main/java/com/chaiciji/app/WordSheet.java) 的 `render`、`showHint`、`showAnswer` | 抽卡页和学习页设备用例，连续查看答案一次 |
| 学习新词、到期复习、自评 | 实际进入练习时 `SELECT`。普通评分成功后 `CONFIRM`。最后一张或当天首次达标时发一次 `SUCCESS`，两者同时发生也只发一次 | `Screens.ReviewSession.advance`、`grades` | 设备用例覆盖三种评分、双击及完成。复习共用回调，间隔由规则和存储测试验证 |
| 加入某模式 | 抽卡或详情手动加入且写入成功时 `SUCCESS`。自动入列、已有勾选和禁用按钮不震 | `MainActivity.card`、`Screens.detail` | 两个入口的设备用例，核对已加入状态 |
| 标签、词池、学习模式、材质 | 用户实际改变选择后 `SELECT`。重复、忙碌时被拒的导航、初始化和程序设值不震 | [ChoiceBar](../app/src/main/java/com/chaiciji/app/ChoiceBar.java) 点击回调、`MainActivity.chooseMode`、`Popups.choices` | 标签、模式和材质设备用例。两台系统快速切换词池 12 次均合并为 3 次 |
| 记录、学习列表、详情、许可、跨页入口和页面返回按钮 | 成功进入或主动返回时 `SELECT`。记录等待异步查询成功。系统页面返回与手势进度、取消和恢复焦点不加震 | `MainActivity.bar`、`openTab`、`Screens.history`、`openEnrolled`、`detail`、`credits` | 设备用例、手势与焦点回归，两版均实际边缘滑回首页。旧会话的记录查询不补震 |
| 选择框、复习规则、关于、例句来源 | 弹窗首帧提交时 `SELECT`。选择不同项、点取消、外部点击、返回关闭或「知道了」各一次 `SELECT`。选中当前项、程序替换或销毁不震 | [Popups](../app/src/main/java/com/chaiciji/app/Popups.java) 的 `show`、`choices`、`message`、`dismiss` | 设备用例、外部点击和边缘手势复核。规则弹窗有系统记录，例句来源共用消息框 |
| 图鉴筛选 | 考试级别、稀有度统计块或下拉选项实际改变时 `SELECT`。有条件可清除时 `CONFIRM`。结果刷新、空结果或重复清除不震 | `Screens` 的图鉴控件与 `filter`、`ChoiceBar`、`Popups.choices` | 设备用例、状态筛选和重复清除系统记录，筛选身份回归 |
| 震动反馈、点触光感、减少动态效果 | `OnCheckedChange` 写入后按状态发 `ON` 或 `OFF`。震动开关关闭自身静默。禁用 Switch 的额外原生输出 | `Screens.toggle`、`Haptics.preference` | 设备用例和系统记录，实测拖动与点击各一次，关闭震动后操作其他开关静默 |
| 未获得卡、暂无待学新词、用户操作读写失败 | 出现实际不可用提示时 `WARNING`，替代弹窗打开轻触。点「重试」「去抽卡」为 `CONFIRM`，失败重现受 400 ms 限制。首次自动载入失败不震 | `Screens` 的图鉴卡片、`ReviewSession.advance`、`credits`、`MainActivity.update`、`Popups.message` | 设备用例点锁卡、空队列、模拟读写异常。许可文件损坏和重试按钮代码核对 |
| 可选文字长按、移动选择手柄 | 系统实际请求长按选字时 `HOLD`，请求手柄移动时 `HANDLE`。保留原生选区与操作菜单 | [Ui](../app/src/main/java/com/chaiciji/app/Ui.java) 的 `selectable`，用于许可页及文字弹窗 | 设备用例验证两种请求及开关。手柄是否发出请求由系统决定 |
| 普通按下、滚动、取消按压、无效控件、自动事件 | 无额外反馈。包括点触光晕、漂浮、扫光、列表刷新、倒计时、预排下一张、初次加载、旋转、自动续抽以及后台返回 | `Motion`、`PackStage`、`MainActivity`、`Screens` 不在这些节点请求震动 | 触摸取消、恢复、按键、界面重建与会话用例，纯视觉节点代码核对 |

## 开源来源与选择依据

| 来源 | 许可、兼容性和维护 | 使用方式 |
| --- | --- | --- |
| [AndroidX Core](https://github.com/androidx/androidx/blob/androidx-main/core/core/src/main/java/androidx/core/view/HapticFeedbackConstantsCompat.java) 和[官方发布记录](https://developer.android.com/jetpack/androidx/releases/core) | AndroidX 由 Android 团队持续维护。项目已解析到 `androidx.core:core:1.13.0`，本地 POM 标注 Apache-2.0，AAR 的最低 API 为 19，低于项目的 31。[项目依赖清单](LIBRARIES.txt) 已含坐标和许可 | 直接调用项目已有的 `ViewCompat` 与 `HapticFeedbackConstantsCompat`，核对实际 1.13.0 的兼容映射。无需另打包振动库，调度策略可以脱离框架单测 |
| [Android 触感设计原则](https://developer.android.com/develop/ui/views/haptics/haptics-principles)、[交互反馈](https://developer.android.com/develop/ui/views/haptics/haptic-feedback)、[触感 API](https://developer.android.com/develop/ui/views/haptics/haptics-apis) | Android 官方维护。[内容许可](https://developer.android.com/license)通常为文档 CC BY 4.0、示例代码 Apache-2.0，例外以各页标注为准 | 参考原生语义常量、节制使用、与视觉事件同步及按马达能力降级的建议。常规动作保留系统调校，四档揭晓才使用自定义波形 |
| [AOSP Android 15 的 VibrationSettings](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-15.0.0_r1/services/core/java/com/android/server/vibrator/VibrationSettings.java) 与 [NotificationManager 文档](https://developer.android.com/reference/android/app/NotificationManager#ACTION_INTERRUPTION_FILTER_CHANGED) | AOSP 该文件为 Apache-2.0，平台接口随 Android SDK 提供 | 核对触摸用途、系统强度和勿扰变更通知的限制。主动抑制静音及所有勿扰模式，允许仅震动，这是应用选择的保守策略 |

没有复制外部实现、引入新依赖、改变最低 API 或申请额外权限。新增第三方库体积为零。逐个比较两个调试 APK 解包后的文件，只有 `classes3.dex` 内容不同，长度由 234,996 增至 259,104 字节，增加 24,108 字节。调试 APK 的压缩与对齐会影响文件总大小。系统输出由可替换的 `Haptics.Device` 隔离，纯 Java 测试不用模拟 Android 系统服务。

## 验证记录

Android 12 和 15 的独立界面采样各覆盖 69 组操作，分别得到 114 条触摸反馈记录，均正常结束。冷启动进入单抽、切换到「我的」、打开模式弹窗各验证 10 次，两版合计 60 次。每次目标界面均已出现，且只有一条反馈。另用同一应用的揭晓入口逐档检查，四档波形在两版系统均逐拍匹配，重复卡位与关闭系统触感时无新增记录。

见[两版 Android 的测试与复测命令](TESTS.md)、[逐场景系统记录](performance/haptics/system.csv)和[原包与新版帧时间对照](PERFORMANCE.md)。系统记录中的 `min_duration_ms`、`max_duration_ms` 来自系统服务报告的起止时间，包含服务和驱动开销。`min_start_gap_ms` 是同一操作中相邻请求开始时间的最小间隔。单次输出、无输出和多次独立冷启动没有可比较的连续间隔，留空。硬件波形时长以本文上方设计表为准。

## 实机复核步骤

使用独立的调试安装，先记下应用开关、系统触感、铃声、勿扰与动画倍率。每组结束后恢复原值。以下步骤会产生抽卡和学习记录。

1. 打开触感和应用开关，在正常、仅震动、静音及各勿扰模式下切换词池、撕包和读卡。只有前两种且勿扰关闭时应有反馈。分别关闭应用开关、系统触感再试。若厂商提供独立触摸强度，将其调到零，检查系统是否抑制触摸输出。
2. 慢划到一半，松开、旋转，再沿黄色箭头续撕。确认起撕、续撕及三个刻度能分辨，旋转和松手时无额外震动。再用约 120 ms 快划，确认不会把跳过的刻度连续补齐。检查方向键和无障碍直接点击。
3. 各做一次单抽与五连抽，区分离袋、后续起翻和亮出正面。记录实际抽到的等级并对照四档节奏。分别开启应用减少动态效果、系统动画倍率零，正面直接出现时不应有额外撕开或起翻震动。
4. 在出袋和较长揭晓中按 Home，再回到应用。确认不补震且卡号不变。关闭应用震动后，长按许可文本仍可选字并调整选区，滚动和普通按下不震。用 TalkBack 和预测式返回手势复核焦点、取消与返回。系统或辅助服务自身的反馈由系统单独控制。
5. 用无马达、仅开关式马达和可调幅实体设备分别检查。无马达应继续正常操作，开关式马达只保留短拍和间隔。对比震感是否过强、过弱或被厂商合并，检查震动是否与实际出袋、翻面和评分结果同步。

模拟器可确认请求和服务处理结果，无法感受机械强度、实测驱动延迟或代表厂商系统。特别短的脉冲可能被硬件忽略，选择手柄的触感也取决于系统配置。以上步骤保留供更换设备时复核，验收状态见页首。

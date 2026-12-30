# 拆词记 · 震动反馈

「我的 → 偏好设置 → 震动反馈」默认开启，保存在本机 `preferences` 的 `vibrate` 项。关闭时不震，重新打开时会在系统允许的情况下提示一次。震动和点触光感、材质、减少动态效果各有独立设置。

[Haptics](../app/src/main/java/com/chaiciji/app/Haptics.java) 负责检查系统状态并发出反馈。[HapticPolicy](../app/src/main/java/com/chaiciji/app/HapticPolicy.java) 决定请求的优先级、间隔和揭晓节奏。界面在动作生效或数据写入成功后提交相应请求。

## 触感和时间

普通交互通过 `ViewCompat.performHapticFeedback` 请求系统触感。表中的保护时间用于合并连续请求，实际强度和持续时间由设备决定。

| 语义 | 反馈方式 | 优先级 | 同类最小间隔 | 发出后对同级及更低级的保护 |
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
| `REVEAL` 新卡正面 | `CombinedVibration` 一次性波形 | 5 | 每本词书同包同序号至多一次 | 波形全长与 40 ms 取较大值 |

- 同类最小间隔和保护时间同时生效。两次普通选择至少相隔 110 ms，两次起点提示至少相隔 400 ms。
- 调度器只保留一条待发请求。较高优先级可以替换尚未发出的弱提示，距上一次原生反馈至少 40 ms。若保护期只剩 40 ms 以内，则等它结束。超过预定发送时刻 64 ms 的请求会被丢弃。
- 自定义波形播放期间，其他请求直接丢弃。调度器为每本内置词书分别记录最近揭晓的包号和包内序号。只有包号更大，或同包内序号更大时，才接受新的揭晓请求。切换词书后可继续各自的卡包。恢复备份或撤销恢复成功后，调度器清空这些记录。
- Android 12 上，AndroidX 将选择和开启映射到 `CONTEXT_CLICK`，将频繁刻度和关闭映射到 `CLOCK_TICK`。系统拒绝原生反馈时，应用不会再补发波形。

### 四档正面节奏

时间列按震动、停顿交替列出，单位为毫秒。数组以 0 ms 等待开头，重复索引为 −1。有调幅能力的马达按表中各拍振幅输出，停顿时振幅为 0。开关式马达使用默认振幅，缩短每拍的通电时间并保留拍数与停顿。

| 稀有度 | 有调幅的时间 | 各拍振幅 | 总时长 | 无调幅的时间 | 总时长 |
| --- | --- | --- | ---: | --- | ---: |
| 普通 | 18 | 72 | 18 ms | 12 | 12 ms |
| 稀有 | 20 / 43 / 24 | 84 / 121 | 87 ms | 12 / 43 / 15 | 70 ms |
| 史诗 | 24 / 38 / 35 / 34 / 42 | 92 / 138 / 184 | 173 ms | 12 / 38 / 15 / 34 / 18 | 117 ms |
| 传说 | 30 / 38 / 40 / 42 / 55 / 48 / 80 | 115 / 158 / 209 / 245 | 333 ms | 12 / 38 / 15 / 42 / 18 / 48 / 21 | 194 ms |

## 系统和生命周期

- 应用在前台，目标视图已挂载、可见且允许触感，应用震动开关开启，设备有马达，才会请求输出。系统触感设置 `HAPTIC_FEEDBACK_ENABLED` 需为 1，未设置时默认按 1 处理。铃声模式需为正常或仅震动，勿扰过滤器需为 `INTERRUPTION_FILTER_ALL`。静音、勿扰或系统查询抛出异常时跳过反馈。
- 每个 Activity 与其弹窗共用一个调度器。主线程检查视图并调用原生反馈。工作线程查询系统设置，缓存四档 `CombinedVibration`，在新卡正面出现时通过 `VibratorManager` 提交波形。应用使用 `VIBRATE` 权限，波形用途为 `VibrationAttributes.USAGE_TOUCH`。
- [Ui.pageFeedback](../app/src/main/java/com/chaiciji/app/Ui.java) 将反馈关联到目标页面。新页、弹窗及需要重新布局的筛选通过 `Haptics.onFirstFrame` 等待首帧。硬件加速时等待缓冲区提交，软件绘制时等待本次绘制返回。目标已被替换则取消请求。
- 首帧绘制期间每隔约 40 ms 检查系统状态，含首次最多 6 次。仅当请求可以立即发出时，才复用本次操作 64 ms 内的允许结果。否则重新查询。多拍波形播放时每隔约 40 ms 复核，条件变化会请求取消波形。短拍可能在系统状态变化被发现前结束。
- 关闭震动或进入 `onPause` 会使当前会话失效、清空待发事件并取消自定义波形。异步回调会核对会话，回到前台不补震。已交给系统的原生反馈可能继续到结束。`onDestroy` 时关闭工作线程。

## 场景与触发点

| 场景 | 请求时机 | 主要实现 |
| --- | --- | --- |
| 单抽、五连抽和继续拆卡 | 进入目标页时请求 `SELECT`。继续已揭晓的卡片不会再次触发正面波形 | [MainActivity](../app/src/main/java/com/chaiciji/app/MainActivity.java) |
| 拖动封条 | 起撕、续撕实际前进及跨过 25%、50%、75% 时请求 `TICK`。同一次输入跨多档只发一次，倒退不重计。方向右键每次推进四分之一 | [PackStage](../app/src/main/java/com/chaiciji/app/PackStage.java) |
| 点击卡包、撕开封条 | 尚无撕痕时，起点提示请求 `HINT`。撕到终点或无障碍直接开包请求 `CONFIRM`，最后一步不再发刻度 | `PackStage`、`MainActivity` |
| 离袋与翻面 | 首张离袋时、后续卡片开始翻面时请求 `SELECT`。首次露出正面时请求 `REVEAL`。同一帧跨过离袋和正面切换时只请求揭晓 | [CardTurn](../app/src/main/java/com/chaiciji/app/CardTurn.java)、`MainActivity` |
| 收卡与加入模式 | 关包写入完成后请求 `CONFIRM`。手动加入学习模式成功时请求 `SUCCESS`，自动入列和自动补包不逐张反馈 | `MainActivity`、[Screens](../app/src/main/java/com/chaiciji/app/Screens.java) |
| 提示与答案 | 用户首次展开提示时请求 `SELECT`，从隐藏切换到完整答案时请求 `CONFIRM`。恢复界面时不重播 | [WordSheet](../app/src/main/java/com/chaiciji/app/WordSheet.java) |
| 学习与复习 | 进入练习请求 `SELECT`。普通自评成功后请求 `CONFIRM`，完成本批或当天首次达标时改为一次 `SUCCESS` | `Screens.ReviewSession` |
| 每日目标与备考计划 | 保存成功时请求 `SUCCESS`，在计划页结束备考并恢复手动目标时请求 `CONFIRM` | [StudyPages](../app/src/main/java/com/chaiciji/app/StudyPages.java)、[ExamPages](../app/src/main/java/com/chaiciji/app/ExamPages.java) |
| 单词测试与随堂小测 | 提交后答对请求 `SUCCESS`，答错请求 `WARNING`。自评或答题解锁卡面、勋章时不叠加反馈 | [PracticePages](../app/src/main/java/com/chaiciji/app/PracticePages.java)、`Screens` |
| 备份与恢复 | 进入恢复预览请求 `SELECT`，弹出替换确认或读写失败请求 `WARNING`。导出、恢复或撤销成功请求 `SUCCESS` | [BackupPages](../app/src/main/java/com/chaiciji/app/BackupPages.java) |
| 图鉴与成就 | 改变筛选（含「有拆解」）或进入成就中心请求 `SELECT`。清除已有条件请求 `CONFIRM`，点未获得卡请求 `WARNING` | `Screens` |
| 标签、词池、模式、材质与弹窗 | 选择发生变化或用户取消弹窗时请求 `SELECT`。重复选择、程序替换和销毁不额外反馈 | [ChoiceBar](../app/src/main/java/com/chaiciji/app/ChoiceBar.java)、[Popups](../app/src/main/java/com/chaiciji/app/Popups.java) |
| 偏好与选字 | 开关状态变化请求 `ON` 或 `OFF`，关闭震动本身保持静默。系统请求长按选字、移动手柄时分别使用 `HOLD` 和 `HANDLE` | `Screens.toggle`、`Ui.selectable` |

普通按下、取消按压、滚动、列表重绘、页面返回手势和焦点恢复不额外触发震动。开启「减少动态效果」或将系统动画时长设为零时，仍保留封条拖动与新卡揭晓，跳过撕开确认、离袋和起翻反馈。详见[动效实现](MOTION.md)。

## 复核方法

[HapticPolicyTest](../app/src/test/java/com/chaiciji/app/HapticPolicyTest.java) 验证节流、四档波形、交替切换词书时的揭晓去重和记录重置。[HapticTest](../app/src/androidTest/java/com/chaiciji/app/HapticTest.java) 通过可替换的 `Haptics.Device` 记录请求与顺序，检查暂停与恢复后是否重复播放。按[验证范围](TESTS.md#验证范围)选择检查，操作步骤见[设备测试](TESTS.md#设备测试)和[帧时间采集与复算](TESTS.md#帧时间采集与复算)。

[系统服务采样示例](performance/haptics/system.csv)中的时长包含系统处理开销，不能据此推算马达通电时间。模拟器可以核对请求和系统处理结果，实际强度、延迟与厂商差异需要在目标设备上体验。

如需在真机上核对触感，下列操作会产生抽卡和学习记录。请使用专用测试安装，记录设备原有的触感、铃声、勿扰和动画设置，复核后还原。

1. 在正常、仅震动、静音和勿扰模式下切换词池、撕包，分别关闭应用开关、系统触感再试。比较系统触摸强度对反馈的影响。
2. 慢划至一半，松手并旋转屏幕，再续撕。检查起撕、续撕及刻度，快划时观察是否出现连续补震。用方向键和无障碍操作复核开包。
3. 各做一次单抽与五连抽，按实际稀有度核对离袋、起翻与正面节奏。分别启用减少动态效果和零动画倍率，确认直接揭晓时只保留正面波形。
4. 出袋或揭晓时切到后台再返回，检查卡号是否保持不变、揭晓反馈是否重复。关闭应用震动后，用 TalkBack 和文字选择手柄检查焦点与选字功能。系统和辅助服务可能自行提供反馈。
5. 条件允许时对比无马达、开关式马达和可调幅马达的设备，留意短拍是否被忽略或合并。

## 参考资料

- [AndroidX Core 的触感常量](https://github.com/androidx/androidx/blob/androidx-main/core/core/src/main/java/androidx/core/view/HapticFeedbackConstantsCompat.java)与[发布记录](https://developer.android.com/jetpack/androidx/releases/core)。项目依赖版本和许可见[依赖清单](LIBRARIES.txt)。
- Android 官方的[触感设计原则](https://developer.android.com/develop/ui/views/haptics/haptics-principles)、[交互反馈](https://developer.android.com/develop/ui/views/haptics/haptic-feedback)和[触感 API](https://developer.android.com/develop/ui/views/haptics/haptics-apis)。
- [AOSP 的 VibrationSettings](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-15.0.0_r1/services/core/java/com/android/server/vibrator/VibrationSettings.java) 与 [NotificationManager 文档](https://developer.android.com/reference/android/app/NotificationManager#ACTION_INTERRUPTION_FILTER_CHANGED)说明系统强度设置与勿扰状态通知的限制。

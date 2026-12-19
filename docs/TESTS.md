# 验收与测试记录

本页先记录当前源码（交互动效二期）的可执行验证状态，再保留原 1.0.0 签名正式版的历史验收记录。一期调试包的专项结果见[动效说明](MOTION.md)。

## 当前源码验证（交互动效二期）

2026 年 12 月 18 日在当前工作区实际执行：

```powershell
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
```

结果：

| 项目 | 最近结果 | 说明 |
| --- | --- | --- |
| [RulesTest](../app/src/test/java/com/chaiciji/app/RulesTest.java) | 4 / 4 通过 | 抽卡、筛选、复习间隔、刷新率选择 |
| [CardTurnTest](../app/src/test/java/com/chaiciji/app/CardTurnTest.java) | 1 / 1 通过 | 翻面轨迹的采样、落地与可读状态 |
| Android Lint | 通过 | `app/build/reports/lint-results-debug.txt` 输出 `No issues found.` |
| 设备自动化测试 | 未在本次环境执行 | 需连接 Android 设备或模拟器后运行 `:app:connectedDebugAndroidTest` |

当前源码的设备测试共 16 项，按类盘点如下；这里只记录用例数量，不把历史通过结果当作本次实测：

| 测试类 | 当前用例数 | 主要覆盖 |
| --- | ---: | --- |
| [StoreTest](../app/src/androidTest/java/com/chaiciji/app/StoreTest.java) | 2 | 真实词库抽取、持久化、满图鉴、历史及进度 |
| [ViewTest](../app/src/androidTest/java/com/chaiciji/app/ViewTest.java) | 4 | 撕口与断点续撕、答案隐藏、取消触摸、点触反馈 |
| [InteractionTest](../app/src/androidTest/java/com/chaiciji/app/InteractionTest.java) | 10 | 快速切页、旧页退场、焦点与返回、设置恢复、筛选保持 |

构建环境、调试包校验和设备测试命令见[构建与签名](BUILD.md)。调试包使用独立包名和调试证书，测试数据与正式版隔离。

---

## 原 1.0.0 签名正式版验收记录（历史）

本页以下内容记录原签名正式版 1.0.0 的验收情况，测试日期为 2026 年 12 月 16 日。交付版为 Android 原生单 APK，应用 ID `com.chaiciji.app`，版本号 1，最低 API 31，目标 API 35。它不等于当前二期调试包的验证结果。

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
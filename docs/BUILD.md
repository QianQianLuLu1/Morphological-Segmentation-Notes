# 构建、签名与校验

[当前工程](../app/build.gradle)构建拆词记 1.15.0（versionCode 17），支持 Android 12（API 31）及以上设备。调试版的应用 ID 为 `com.chaiciji.app.debug`，正式版为 `com.chaiciji.app`，两者可以并存，数据各自独立。

## 构建调试版

从仓库根目录或源码 ZIP 解压后的 `Chaiciji/` 目录运行命令。下文以 PowerShell 为例，macOS 和 Linux 将 `.\gradlew.bat` 换为 `./gradlew`。

| 项目 | 工程配置 |
| --- | --- |
| Java 与 Android SDK | JDK 17、Platform 35、Build Tools 35.0.1。compileSdk 和 targetSdk 均为 35。设备调试另用 Platform Tools 中的 `adb` |
| 构建工具 | [Android Gradle Plugin 8.7.3](../build.gradle)、[Gradle Wrapper 8.13](../gradle/wrapper/gradle-wrapper.properties) |
| 原生评分 | SDK Manager 中的 NDK 28.1.13356709 与 CMake 3.22.1。四种 ABI 通过 JNI 调用 [Pronunciada](../tools/pronunciada.md)，共用 ONNX Runtime Android |
| 运行依赖 | AndroidX Activity 1.10.1、RecyclerView 1.4.0、DynamicAnimation 1.1.0、Concurrent Futures 1.2.0、ONNX Runtime Android 1.28.0、[本地固定版本](LIBRARIES.txt)的 Tink Android 1.24.0 |
| 测试依赖 | JUnit 4.13.2、AndroidX Test Runner 1.6.2、Test Ext JUnit 1.2.1 |

让 `JAVA_HOME` 和 `ANDROID_HOME` 分别指向本机 JDK 与 Android SDK。使用 Android Studio 时也可在项目设置中指定 Gradle JDK 和 SDK 路径。

```powershell
.\gradlew.bat --version
.\gradlew.bat :app:assembleDebug
```

输出文件为 `app/build/outputs/apk/debug/app-debug.apk`，使用开发机的调试证书签名。首次构建可能从 Gradle、Google Maven 和 Maven Central 下载依赖。Wrapper 分发包和相应任务的依赖已缓存时，可加 `--offline`。源码已包含词库、[模型与声线](SPEECH.md)，构建 APK 无需 Python 或重新制库。

在 Windows 上，如果工程路径含中文，且 `configureCMakeDebug` 在识别 Clang 时以 `CXX1429`、退出码 `-1073740791` 失败，可将工程放在仅含英文和数字的路径下重试。也可以给当前工程临时映射一个空闲盘符，从该盘符根目录调用 Gradle。`acceptance.py` 会把盘符解析回真实路径，使用验收脚本时需确保 Gradle 实际收到的工程路径不含中文。

[交互动效](MOTION.md)使用 AndroidX 的 Java 弹簧接口。首次构建需在本机缓存 `androidx.dynamicanimation:dynamicanimation:1.1.0` 和它引用的 `org.jspecify:jspecify:1.0.0`。应用运行时继续离线使用。

按变更[选择检查范围](TESTS.md#选择检查范围)。需要运行 JVM 测试或 Android Lint 时，可分别追加 `:app:testDebugUnitTest` 或 `:app:lintDebug`。

## 签名正式版

常规覆盖安装需要应用 ID 相同、签名兼容且版本码（`versionCode`）不降低。不同电脑的调试证书可能不同。更新已发布的正式版时使用原签名密钥。卸载或清除数据会丢失本机记录，支持导出的版本可先[备份](GUIDE.md#备份与换机)。

Gradle 从构建进程读取以下环境变量。

| 变量 | 用途 |
| --- | --- |
| `CHAICIJI_KEYSTORE` | 签名密钥库路径，推荐使用工程目录外的绝对路径 |
| `CHAICIJI_STORE_PASSWORD` | 密钥库密码 |
| `CHAICIJI_KEY_ALIAS` | 密钥别名，默认 `chaiciji` |
| `CHAICIJI_KEY_PASSWORD` | 密钥密码，缺省时沿用密钥库密码 |

运行 `.\gradlew.bat :app:assembleRelease`。配置了有效的密钥库和密码时生成 `app/build/outputs/apk/release/app-release.apk`。缺少前两项中的任一项时，输出同目录下的 `app-release-unsigned.apk`，需完成签名后才能安装。

Windows 也可用[签名辅助脚本](../tools/build_release.ps1)，将示例路径换成本机的密钥库。脚本执行正式版构建和调试版 JVM 测试，输出 APK 摘要。设置 Android SDK 环境变量时还会调用 `apksigner` 验签。

```powershell
.\tools\build_release.ps1 -KeyStorePath 'C:\private\chaiciji-release.p12'
```

可用 `-Alias` 指定别名，`-Offline` 启用离线构建，`-CredentialPath` 读取由 `Export-Clixml` 保存的 `PSCredential`。未提供密钥库密码时，脚本会交互询问，结束时恢复其改动的环境变量。

## 校验 APK

[校验脚本](../tools/verify_apk.py)使用 Python 标准库和 Build Tools 35.0.1。下列 Python 命令以 3.12 为例。脚本查找 `ANDROID_HOME` 或 `ANDROID_SDK_ROOT`，也可用 `--sdk` 指定 SDK 根目录。对实际生成的包选择相应命令。

```powershell
python -B tools/verify_apk.py app/build/outputs/apk/debug/app-debug.apk --debug
python -B tools/verify_apk.py app/build/outputs/apk/release/app-release.apk
```

`--debug` 同时检查调试包 ID 和可调试标记，省略时校验正式包。`--cert` 后接可信来源提供的签名证书 SHA-256，核实签名者。APK 自身的 SHA-256 用于核实文件内容。

脚本核对签名、包名、版本、入口、SDK、权限、对齐及内置资源。[应用清单](../app/src/main/AndroidManifest.xml)声明震动、本地通知、开机后的提醒重排和跟读录音所需权限。麦克风硬件可选，应用只在用户开始跟读录音时请求麦克风权限。APK 还允许 AndroidX 的应用私有权限。应用未申请网络、精确闹钟或共享存储读写权限，选择备份和词书文件由系统文档选择器授权。

对当前版本的 APK，脚本逐字节比对工程中的词库、校验文件和许可说明，核对两份 Creative Commons 法律正文。脚本还按[语音资源清单](../tools/speech_assets.txt)检查模型、声线、许可、4 种 ABI 的原生库、ELF 加载段对齐和模型压缩状态。另核对语境材料、评分模型、美音目标索引、JNI 符号及 Tink 实现，并排查 MP3、WAV、OGG 文件。旧版 APK 的词库等资源按各自的交付摘要校验。

## 源码归档

```powershell
python -B tools/package_source.py build/Chaiciji-source.zip
```

[归档脚本](../tools/package_source.py)读取工作区中的文件，按路径和后缀收集工程、Wrapper、源码、内置资产、工具及文档，按固定顺序和时间写入 `Chaiciji/`。归档包含符合规则的未跟踪文件。`app/src/androidTest/assets/` 中的 `history-v1.ccj`、`history-v2.ccj`、`history-v3.ccj` 和 `history-v4.ccj` 仅供设备测试验证旧格式兼容性。

归档不包含 `release/`、`.work/`、构建输出、密钥库、开发机配置或 `docs/` 下的 ZIP。脚本只生成源码 ZIP。用 `Get-FileHash -Algorithm SHA256 -LiteralPath build/Chaiciji-source.zip` 计算摘要，交付时同步更新对应的摘要清单。源码或文档变更后，重新归档的文件摘要也会改变。

## 学习库升级与回滚

[掌握情况复核](../app/src/main/java/com/chaiciji/app/Mastery.java)读取已有自评和首答记录，复用薄弱词的七天查询。两种[自由练习](../app/src/main/java/com/chaiciji/app/DrillPages.java)只用页面状态恢复本轮作答。1.9.0 的[单词拼练](../app/src/main/java/com/chaiciji/app/QuickDrill.java)随原卡保存本题选择和反馈。自由练习只在用户明确加入复习时向 `priority` 或 `custom_priority` 写入优先安排，按词书、卡号和加入时间撤销本批新增项。抽卡的「拆词记忆」开关存于本机偏好，仅新安装默认开启。跨书熟词开关按内置书编号保存在本机。正式抽测沿用首答记录，词根家族由本书金卡计算。

当前只读词库为版本 7（含 `extra_examples`），学习库 `learning.db` 为版本 8，备份格式为 5。近七天的薄弱词由 [WeakWords](../app/src/main/java/com/chaiciji/app/WeakWords.java) 在后台按记录中的本地日期计算，排序只作用于已到期的复习项。首次引导状态和首次选择的词书保存在应用偏好设置中。[Store](../app/src/main/java/com/chaiciji/app/Store.java) 在应用私有目录安装并校验词库。学习记录按永久卡号关联，重排与上下架通过[词库母表](LEXICON.md)的 `display_order` 和 `active` 调整，保留原卡号与主词的映射。

- 从学习库版本 1 升级时，先验证原有 5,377 个卡号与主词，再建立 `library` 和 `catalog`。版本 2、3 在已有目录上补充词卡级别并同步。此后打开数据库时，词库摘要变化才触发重新同步。
- 版本 1、2 根据评分提交顺序补齐学习日、首次学习和连续自评信息，末尾连续两次「忘了」的词进入错词本。版本 3 保留已有的学习日、目标、打卡和测试记录。
- 版本 4 新增 `exam_plan`、`auto_packs`、`finishes`、`daily_rounds` 和 `daily_questions`。升级时按卡号回放自评，首次连续两次「记住了」解锁闪卡。升金只回放解锁时间之后的答题记录，旧日志中恰好同毫秒的答题不计入。
- 版本 5 新增 `early_reviews`、`books`、`book_terms`、`book_progress`、`book_reviews`、`book_answers` 和 `book_days`。预置四本备考词书，保留原有业务表。升级不会重放既往错题。新答错的题另记提前复习时间，下次自评后移除该安排。用户自建词书从编号 5 开始，其中的词条用本地负编号关联，可引用具体的内置读音。
- 版本 6 增加 `book_owned`、`book_finishes`、`book_packs`、`book_draws`、`priority`、`book_goal_days`、`play_rounds`、`play_questions` 和 `book_themes`。复用四六级旧表。重建 `book_answers` 保留原主键并允许新题型，重建 `schedule` 视图以同时考虑错题和手动优先安排。四本内置备考书从历史自评补发收藏和闪卡，从闪卡之后的首答记录补发金卡，同毫秒的旧答题按保守规则处理。按已有证据继承单书达标日。旧版同日多书只保存一次打卡，无法推算其余词书的达标情况。
- 版本 7 新增 `custom_priority`，以自建词条的正编号为唯一外键，另存加入时间。删除自建词条时级联清除。升级时只建空表，不重排旧的到期时间。正式答错后的短间隔由下次自评事务查询最近 7 个本地日期的记录决定。

- 版本 8 增加本机用时样本、同步组状态、待传变动和回执。未启用同步时不访问文件夹。原有卡包和学习日志沿用原编号。不同设备的未完成卡包可一并保留，按创建时间继续，未揭晓的卡片保持预留。

迁移事务失败会回滚，保留原库及版本号。若发现卡号缺失、复用或历史记录引用未知卡号，先修复兼容性再重试。卸载应用会清除本地学习库，降级安装也无法撤销已提交的迁移。

[备份格式](../app/src/main/java/com/chaiciji/app/Backup.java)与数据库版本分开管理。格式 5 保存 33 张业务表及卡号和主词映射的摘要，兼容格式 1 的 11 张表、格式 2 的 16 张表、格式 3 的 23 张表和格式 4 的 32 张表。恢复旧格式时自建优先队列为空。格式 3 恢复时也会补算四本备考书的收藏和奖励。恢复格式 1 时补算奖励，读取格式 1、2 时建立空进度的四本备考词书。普通备份用 GZIP 压缩并附 SHA-256 校验。加密导出把相同的逻辑备份封装在带版本和随机盐的 [Tink 加密流](../app/src/main/java/com/chaiciji/app/ProtectedFile.java)内。派生密钥使用 PBKDF2-HMAC-SHA256、600,000 次迭代与 16 字节随机盐。每个文件使用 Tink 的 AES-256-GCM-HKDF Streaming AEAD，流段为 64 KiB，文件头和用途参与认证。解密通过后才交给备份解析器。预览时在临时库验证记录关系、卡面、小测、词书、词条、挑战和主题。确认恢复时重新校验文件，并保存和试读本机副本，再在同一事务中替换数据与撤销指针。撤销副本保存在应用私有目录。恢复或撤销会清除本机计时样本并暂停文件夹同步。

[本机自动备份](../app/src/main/java/com/chaiciji/app/AutoBackup.java)默认关闭。`ACTION_OPEN_DOCUMENT_TREE` 只接受系统本地存储提供的子目录，持久化读写授权。`JobScheduler` 按天调度并沿用已有的开机权限。学习数据库工作线程串行生成快照，文件线程先在独立临时库试读快照，再写临时文件、回读、改名并核对摘要。仅按当前安装保存的 URI 和摘要[轮换最近 3 份](../app/src/main/java/com/chaiciji/app/BackupRotation.java)，不会扫描并按文件名删除。授权、写入记录和任务状态均不写入 `.ccj`。

[加密文件夹同步](CLOUD-SYNC-PLAN.md)与每日自动备份使用独立的目录授权、密钥和调度任务。长期使用的凭据由 Android Keystore 包装。录音、偏好和设备本机计时不进入备份或同步包。

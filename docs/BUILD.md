# 构建、签名与校验

[当前工程](../app/build.gradle)构建拆词记 1.7.0（versionCode 9），支持 Android 12（API 31）及以上设备。调试版的应用 ID 为 `com.chaiciji.app.debug`，正式版为 `com.chaiciji.app`，两者可以并存，数据各自独立。

## 构建调试版

从仓库根目录或源码 ZIP 解压后的 `Chaiciji/` 目录运行命令。下文以 PowerShell 为例，macOS 和 Linux 将 `.\gradlew.bat` 换为 `./gradlew`。

| 项目 | 工程配置 |
| --- | --- |
| Java 与 Android SDK | JDK 17、Platform 35、Build Tools 35.0.1。compileSdk 和 targetSdk 均为 35。设备调试另用 Platform Tools 中的 `adb` |
| 构建工具 | [Android Gradle Plugin 8.7.3](../build.gradle)、[Gradle Wrapper 8.13](../gradle/wrapper/gradle-wrapper.properties) |
| 运行依赖 | AndroidX Activity 1.10.1、RecyclerView 1.4.0、Concurrent Futures 1.2.0、ONNX Runtime Android 1.28.0 |
| 测试依赖 | JUnit 4.13.2、AndroidX Test Runner 1.6.2、Test Ext JUnit 1.2.1 |

让 `JAVA_HOME` 和 `ANDROID_HOME` 分别指向本机 JDK 与 Android SDK。使用 Android Studio 时也可在项目设置中指定 Gradle JDK 和 SDK 路径。

```powershell
.\gradlew.bat --version
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

输出文件为 `app/build/outputs/apk/debug/app-debug.apk`，使用开发机的调试证书签名。首次构建可能从 Gradle、Google Maven 和 Maven Central 下载依赖。Wrapper 分发包和相应任务的依赖已缓存时，可加 `--offline`。源码已包含词库、[模型与声线](SPEECH.md)，构建 APK 无需 Python 或重新制库。设备测试见[复测步骤](TESTS.md#设备测试)。

## 签名正式版

常规覆盖安装需要应用 ID 相同、签名兼容且版本码（`versionCode`）不降低。不同电脑的调试证书可能不同。覆盖原 1.0.0 正式版需使用原签名密钥。卸载或清除数据会丢失本机记录，支持导出的版本可先[备份](GUIDE.md#备份与换机)。

Gradle 从构建进程读取以下环境变量。

| 变量 | 用途 |
| --- | --- |
| `CHAICIJI_KEYSTORE` | 签名密钥库路径，推荐使用工程目录外的绝对路径 |
| `CHAICIJI_STORE_PASSWORD` | 密钥库密码 |
| `CHAICIJI_KEY_ALIAS` | 密钥别名，默认 `chaiciji` |
| `CHAICIJI_KEY_PASSWORD` | 密钥密码，缺省时沿用密钥库密码 |

运行 `.\gradlew.bat :app:assembleRelease`。配置了有效的密钥库和密码时生成 `app/build/outputs/apk/release/app-release.apk`。缺少前两项中的任一项时，输出同目录下的 `app-release-unsigned.apk`，需完成签名后才能安装。

Windows 也可用[签名辅助脚本](../tools/build_release.ps1)，将示例路径换成本机的密钥库。脚本执行正式版构建和 JVM 测试，输出 APK 摘要。设置 Android SDK 环境变量时还会调用 `apksigner` 验签。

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

`--debug` 同时检查调试包 ID 和可调试标记，省略时校验正式包。`--cert` 后接预期的签名证书 SHA-256，可额外确认签名者。APK 文件摘要与证书摘要用途不同。下例仅适用于持有原交付目录的情况。

```powershell
python -B tools/verify_apk.py 'release/核心学习体验升级/拆词记-v1.7.0-调试版.apk' --debug --cert cea86d148a8078a52a5ca584188f3b95ec7932990ace6114a22003cc183f2446
python -B tools/verify_apk.py 'release/离线学习核心升级/拆词记-v1.6.0-调试版.apk' --debug --cert cea86d148a8078a52a5ca584188f3b95ec7932990ace6114a22003cc183f2446
python -B tools/verify_apk.py 'release/记忆与趣味学习升级/拆词记-v1.5.0-调试版.apk' --debug --cert cea86d148a8078a52a5ca584188f3b95ec7932990ace6114a22003cc183f2446
python -B tools/verify_apk.py 'release/词书与学习体验升级/拆词记-v1.4.0-调试版.apk' --debug --cert cea86d148a8078a52a5ca584188f3b95ec7932990ace6114a22003cc183f2446
python -B tools/verify_apk.py 'release/备考与成就升级/拆词记-v1.3.0-调试版.apk' --debug --cert cea86d148a8078a52a5ca584188f3b95ec7932990ace6114a22003cc183f2446
python -B tools/verify_apk.py 'release/拆词记-v1.0.0.apk' --cert c1e0abed274ba7f92bce414953ac84ec52680f6ba6063976214fc6aed391ea58
```

脚本检查签名、包名、版本、入口、SDK、权限、对齐及内置资源。各版本允许系统震动权限和 AndroidX 的应用私有权限。自 1.4.0 起另需 `POST_NOTIFICATIONS` 和 `RECEIVE_BOOT_COMPLETED`，用于用户主动开启的本地学习提醒。1.5.0 增加 `RECORD_AUDIO`，只在用户点跟读录音时请求，麦克风硬件为可选。未申请网络、精确闹钟和共享存储读写权限。选择备份和词书文件由系统文档选择器授权。

1.7.0 的词库、校验文件和许可说明与当前工程资源逐字节比对，较早版本使用各自的交付摘要。自 1.0.1 起校验两份 Creative Commons 法律正文，自 1.1.0 起还按[语音资源清单](../tools/speech_assets.txt)核对模型、声线、许可和 4 种 ABI 的原生库，检查 ELF 加载段对齐和模型压缩状态，并排查 MP3、WAV、OGG 文件。

## 源码归档

```powershell
python -B tools/package_source.py build/Chaiciji-source.zip
```

[归档脚本](../tools/package_source.py)读取工作区中的文件，按路径和后缀收集工程、Wrapper、源码、内置资产、工具及文档，按固定顺序和时间写入 `Chaiciji/`。归档包含符合规则的未跟踪文件。`app/src/androidTest/assets/` 中的 `history-v1.ccj`、`history-v2.ccj` 和 `history-v3.ccj` 仅供设备测试验证旧格式兼容性。

新归档不包含 `release/`、`.work/`、构建输出、密钥库、开发机配置或 `docs/` 下的 ZIP。用 `Get-FileHash -Algorithm SHA256 -LiteralPath build/Chaiciji-source.zip` 计算新包摘要。若收到配套的 `Chaiciji-source.zip.sha256`，可比对其中的首列。重新归档时脚本只生成 ZIP，需另行更新摘要文件。

若另有原交付文件，可按[验证范围](TESTS.md#验证范围)复核。更新文档后，新源码包的摘要会变化，原交付清单只适用于当时的文件。

## 学习库升级与回滚

1.7.0 更新了词库内容和摘要，沿用 1.6.0 的只读词库结构（版本 7，含 `extra_examples`）。`learning.db` 仍为版本 6，备份格式仍为 4。近七天的薄弱词由 [WeakWords](../app/src/main/java/com/chaiciji/app/WeakWords.java) 在后台按记录中的本地日期计算，排序只作用于已到期的复习项。首次引导状态和首次选择的词书保存在应用偏好设置中。[Store](../app/src/main/java/com/chaiciji/app/Store.java) 在应用私有目录安装并校验词库。学习记录按永久卡号关联，重排与上下架通过[词库母表](LEXICON.md)的 `display_order` 和 `active` 调整，保留原卡号与主词的映射。

- 从学习库版本 1 升级时，先验证原有 5,377 个卡号与主词，再建立 `library` 和 `catalog`。版本 2、3 在已有目录上补充词卡级别并同步。此后打开数据库时，词库摘要变化才触发重新同步。
- 版本 1、2 根据评分提交顺序补齐学习日、首次学习和连续自评信息，末尾连续两次「忘了」的词进入错词本。版本 3 保留已有的学习日、目标、打卡和测试记录。
- 版本 4 新增 `exam_plan`、`auto_packs`、`finishes`、`daily_rounds` 和 `daily_questions`。升级时按卡号回放自评，首次连续两次「记住了」解锁闪卡。升金只回放解锁时间之后的答题记录，旧日志中恰好同毫秒的答题不计入。
- 版本 5 新增 `early_reviews`、`books`、`book_terms`、`book_progress`、`book_reviews`、`book_answers` 和 `book_days`。预置四本备考词书，保留 1.3.0 的全部业务表。升级不会重放既往错题。新答错的题另记提前复习时间，下次自评后移除该安排。用户自建词书从编号 5 开始，其中的词条用本地负编号关联，可引用具体的内置读音。
- 版本 6 增加 `book_owned`、`book_finishes`、`book_packs`、`book_draws`、`priority`、`book_goal_days`、`play_rounds`、`play_questions` 和 `book_themes`。复用四六级旧表。重建 `book_answers` 保留原主键并允许新题型，重建 `schedule` 视图以同时考虑错题和手动优先安排。四本内置备考书从历史自评补发收藏和闪卡，从闪卡之后的首答记录补发金卡，同毫秒的旧答题按保守规则处理。按已有证据继承单书达标日。旧版同日多书只保存一次打卡，无法推算其余词书的达标情况。

迁移事务失败会回滚，保留原库及版本号。若发现卡号缺失、复用或历史记录引用未知卡号，先修复兼容性再重试。卸载应用会清除本地学习库，降级安装也无法撤销已提交的迁移。

[备份格式](../app/src/main/java/com/chaiciji/app/Backup.java)与数据库版本分开管理。格式 4 保存 32 张业务表及卡号和主词映射的摘要，兼容格式 1 的 11 张表、格式 2 的 16 张表与格式 3 的 23 张表。格式 3 恢复时也会补算四本备考书的收藏和奖励。恢复格式 1 时补算奖励，读取格式 1、2 时建立空进度的四本备考词书。备份用 GZIP 压缩并附 SHA-256 校验，内容未加密。预览时在临时库验证记录关系、卡面、小测、词书、词条、挑战和主题。确认恢复时重新校验文件，并保存和试读本机副本，再在同一事务中替换数据与撤销指针。撤销副本保存在应用私有目录。

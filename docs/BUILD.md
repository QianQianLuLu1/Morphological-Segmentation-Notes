# 构建、签名与校验

当前源码为 1.2.0（版本号 4），沿用第三版只读词库和离线英美语音模型。学习库升级到版本 3。执行下方 `assembleDebug` 可生成独立调试包。调试版包名带 `.debug`，与正式版的数据目录分开。同签名的新版调试包可覆盖已有调试包。

已交付的签名正式版是 1.0.0。1.0.1 和 1.1.0 调试版分别保留在 `release/功能补全/` 和 `release/离线发音/`。本次交付目录 `release/学习升级/` 包含 1.2.0 调试 APK、源码 ZIP、验证记录 ZIP 和 `SHA256.txt`，未签发新版正式包。

## 工具版本

| 组件 | 版本或配置 |
| --- | --- |
| Android | minSdk 31 · compileSdk 35 · targetSdk 35 |
| Java | 源码兼容级别 17；交付原版使用 JDK 17.0.2 x64 |
| Android SDK | Platform 35、Build Tools 35.0.1、Platform Tools |
| 构建工具 | Android Gradle Plugin 8.7.3、Gradle Wrapper 8.13 |
| 当前调试包 | `com.chaiciji.app.debug` · 1.2.0（4） |
| 已交付的正式包 | `com.chaiciji.app` · 1.0.0（1） |
| 运行依赖 | AndroidX Activity 1.10.1、RecyclerView 1.4.0、Concurrent Futures 1.2.0 |
| 离线语音 | ONNX Runtime Android 1.28.0、Kokoro-82M v1.0 INT8、bf_emma、af_heart |
| 测试依赖 | JUnit 4.13.2、AndroidX Test Runner 1.6.2、Test Ext JUnit 1.2.1 |

直接在解压目录或仓库根目录执行命令，使用仓库内的 Wrapper。Gradle 分发包地址与校验值在 [gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties)。构建 APK 不需要系统 Gradle、NDK、Python 或额外下载词库。首次准备开发机依赖会访问 Gradle 分发站点、Google Maven 和 Maven Central；手机运行完全离线。

配置好 JDK 和 SDK 后，让 `JAVA_HOME`、`ANDROID_HOME` 指向各自根目录，并确保 SDK Platform 35 和 Build Tools 35.0.1 已安装。使用 Android Studio 时把项目 JDK 设为 17。Windows 下可使用 PowerShell，路径尽量避免过长以减少外部工具识别问题。

```powershell
$env:JAVA_HOME = 'C:\Android\jdk-17'
$env:ANDROID_HOME = 'C:\Android\Sdk'
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\build-tools\35.0.1;$env:Path"
.\gradlew.bat --version
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

上面两个本机目录按实际安装位置替换。调试版输出到 `app/build/outputs/apk/debug/app-debug.apk`，自动使用开发机调试证书签名，包名为 `com.chaiciji.app.debug`，可安装到 Android 12 及以上设备，并与正式版并存。

## 签名正式版

原版成品已经签名，可直接安装，无需密钥。当前工程的 `assembleRelease` 会构建 1.2.0，复现旧版请使用对应历史源码归档。签名配置只读取构建进程的环境变量。私钥、密码和开发机本地配置不会进入源码 ZIP 或 APK。**要覆盖升级已安装的原交付版，需要原签名私钥和凭据。** 使用其他证书生成的同包名 APK 无法直接覆盖。建议在开发电脑之外另行备份密钥。

- `CHAICIJI_KEYSTORE` 指定密钥库绝对路径。
- `CHAICIJI_STORE_PASSWORD` 提供密钥库密码。
- `CHAICIJI_KEY_ALIAS` 默认 `chaiciji`。
- `CHAICIJI_KEY_PASSWORD` 缺省时使用密钥库密码。

Windows 可使用辅助脚本。它只为本次构建设置环境变量；未提供密码时交互读取，结束后恢复原值。若已用 `Export-Clixml` 保存 `PSCredential`，可通过可选参数 `-CredentialPath` 传入其位置。

```powershell
.\tools\build_release.ps1 -KeyStorePath 'C:\private\chaiciji-release.p12'
```

若要为独立分发创建新证书，可在私有目录中选择尚未使用的文件名，按提示设置密码并妥善保管：

```text
keytool -genkeypair -keystore my-chaiciji.p12 -storetype PKCS12 -alias chaiciji -keyalg RSA -keysize 3072 -validity 10000
```

在任意平台配置好变量后也可直接执行 Gradle。Windows 将下例的 `./gradlew` 换成 `.\gradlew.bat`。

```sh
./gradlew :app:assembleRelease
```

- 签名版输出到 `app/build/outputs/apk/release/app-release.apk`。
- 未提供签名文件和密码时，Gradle 仅输出未签名的 `app-release-unsigned.apk`。安装时请使用已签名正式版或调试版。
- 交付构建禁用 APK 内逐次生成的加密依赖元数据，并固定 Gradle 分发包的 SHA-256。使用同一套依赖、工具链、签名和工程文件时已复核逐字节一致性；不同证书、构建工具或重新生成的 SQLite 文件会改变摘要。

## 离线构建与测试

首次构建需要先准备好将要执行的变体、Lint 和测试依赖。缓存完整后，可在同一环境直接离线执行。设备测试使用独立调试包；部分测试会创建临时数据库或测试学习记录，建议在测试安装或模拟器上执行。

```powershell
.\gradlew.bat --offline clean assembleDebug assembleRelease testDebugUnitTest lintDebug
.\gradlew.bat --offline connectedDebugAndroidTest
```

`connectedDebugAndroidTest` 需要已连接的 Android 设备或模拟器。涉及真实抽卡和学习记录的测试默认跳过。运行全套用例时，在专用测试设备上收完未结束的卡包，开启系统动画并关闭应用内「减少动态效果」，再按[设备测试步骤](TESTS.md)传入 `motionProfile=true`。

## 校验 APK

校验脚本使用 Python 3.12 标准库和本机 Build Tools，检查签名、包名、系统版本、权限、16 KiB 对齐及 APK 内置资产。

### 原 1.0.0 签名正式版

原版证书 SHA-256 为 `c1e0abed274ba7f92bce414953ac84ec52680f6ba6063976214fc6aed391ea58`：

```powershell
$apk = 'release\拆词记-v1.0.0.apk'
python -B tools/verify_apk.py $apk --cert c1e0abed274ba7f92bce414953ac84ec52680f6ba6063976214fc6aed391ea58
apksigner.bat verify --verbose --print-certs $apk
aapt2.exe dump permissions $apk
zipalign.exe -c -P 16 4 $apk
```

若使用自己的新证书，去掉 `--cert` 及其后的值。原版交付包的 SHA-256、证书和权限摘要见[测试记录](TESTS.md)。

### 调试包

调试包使用本机调试证书，不应传入原正式证书哈希，并应加 `--debug`：

```powershell
python -B tools/verify_apk.py app\build\outputs\apk\debug\app-debug.apk --debug
```

校验本次交付包时可指定调试证书的 SHA-256。自行构建使用开发机本地调试签名，证书可能不同。

```powershell
python -B tools/verify_apk.py 'release/学习升级/拆词记-v1.2.0-调试版.apk' --debug --cert cea86d148a8078a52a5ca584188f3b95ec7932990ace6114a22003cc183f2446
```

脚本对 1.0.0、1.0.1 和 1.1.0 使用各自的历史词库、校验文件和许可文件摘要，1.2.0 比对当前工程资源。从 1.0.1 起还复核两份 Creative Commons 法律正文。从 1.1.0 起按 [speech_assets.txt](../tools/speech_assets.txt) 核对模型、声线、许可和 4 种 ABI 的 8 个原生库，检查 ELF 加载段对齐、模型未压缩及包内无预录音频。权限允许列表仍只有系统震动权限和 AndroidX 的应用私有权限。见[设备测试记录](TESTS.md)。

上一版拆袋过渡的调试 APK 与当时两台模拟器上的安装文件摘要相同。其源码归档解压到独立目录后可离线构建，6 项 JVM 测试及 Lint 均通过。全量重建的调试包摘要与交付包不同。逐项解包后，差异仅在 `classes3.dex` 中编译器为两个合成 Lambda 记录的校验值。57 个 Java 类文件均相同，`dexdump -a -d` 输出的指令和注解也一致。

不带 `--debug` 校验 APK 时，脚本按正式包名 `com.chaiciji.app` 和非调试标记检查；它不适用于带 `.debug` 后缀的调试包。

## 源码归档与词库维护

使用 `python -B tools/package_source.py build/Chaiciji-source.zip` 重新归档工程。脚本按允许列表收集源码、Wrapper、内置数据库、[发音数据及模型](SPEECH.md)和文档，固定文件顺序及归档时间。归档排除 `release/`、APK、视频、`.work/`、构建缓存、私钥和开发机配置。

词库已打包。只有改词或做额外比对时才需要使用[词库工具](LEXICON.md)。保留每一条原始主词行及 `id / page / row / raw / word`。调整显示顺序修改 `display_order`，下架将 `active` 改为 `0`，重新上架改回 `1`。不要删除原行、复用卡号或直接编辑已生成的 SQLite。

## 学习库升级与回滚

1.2.0 接受学习库版本 1 和 2。旧库先校验词卡身份，按自评提交顺序补齐本地日期、全局首次学习、模式首次学习和各卡的连续自评信息。历史记录末尾连续两次「忘了」的词会进入错词本。新增表只记录可验证的历史信息。原有五张业务表和未完成卡包的顺序不变。

备份格式 1 导出 11 张业务表的值及永久卡号与主词的对应摘要。文件使用 GZIP 压缩，并带有 SHA-256 完整性校验，未加密。导入只接受预定义字段，先写入临时数据库检查记录关系。确认时重新核对预览文件的摘要，生成本机副本并试读通过后，在同一事务中替换本机业务数据和撤销副本指针。撤销文件保存在应用私有目录。应用只使用系统文档选择器临时授予的文件访问权。

应用在私有目录安装经 SHA-256 校验的只读词库。`learning.db` 从版本 1 直接升级时先核对原卡号，再在同一事务内创建 `library` 和 `catalog`，记录当前词库摘要、卡号、主词与在架状态。版本 2 已有这两张表，升级时核对并同步。日后仅在词库摘要变化时重新同步。卡号重用、缺失、历史记录包含未知卡号或无效评分时中止升级，保留升级前的数据和数据库版本。排除问题后可重试。

回滚仅指失败的迁移事务。重新上架使用包含原编号和完整词条的兼容词库。不要用降级安装旧程序或卸载应用的方式恢复数据。调试版和正式版的应用 ID 不同，不会跨应用迁移。

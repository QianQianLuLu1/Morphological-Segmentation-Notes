# 离线英美发音

拆词记在手机上用 Kokoro 合成英文单词和例句。每条读法都可分别点读英音和美音。1.7.0 在每档语速下共有 **34,580 组发音**。与 1.6.0 相比，英文例句、音标、合成输入、语音模型和两套声线均未改变。统计口径见[词库说明](LEXICON.md#依据及数量)，操作见[听英音和美音](GUIDE.md#听英音和美音)。

| 内容 | 读法或句数 | 两种口音合计 |
| --- | ---: | ---: |
| 5,377 张四六级词卡的主词 | 5,515 | 11,030 |
| 四六级例句 | 5,377 | 10,754 |
| 四本备考词书新增的词条 | 5,845 | 11,690 |
| 多本备考词书共用的新增例句 | 553 | 1,106 |

多本书引用同一词条时共用读法。自建词书关联了内置词条时可用该条的读音。仅有用户自填内容的库外词、并列词形和相关词不单独合成。

## 模型、声线与许可

| 来源 | 在项目中的用途 | 许可 |
| --- | --- | --- |
| [hexgrad/Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) v1.0 和 [onnx-community 的固定版本](https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/tree/1939ad2a8e416c0acfeecc08a694d14ef25f2231) | 两种口音共用 `model_quantized.onnx`。英国女声 Emma 用 `bf_emma.bin`，美国女声 Heart 用 `af_heart.bin`。音素编号取自同版 `tokenizer.json` | Apache 2.0 |
| [Misaki 0.9.4](https://pypi.org/project/misaki/0.9.4/) | 参考英美词典选取音素，按卡号、词义、词性补订读法。手机端直接使用制库时编好的编号 | Apache 2.0 |
| [ipa-dict en_US](https://github.com/open-dict-data/ipa-dict/tree/972cd67dd5f96bc5660e28070cde26e3928abcd7)、[cmudict-ipa](https://github.com/lingz/cmudict) 与 [CMUdict](https://github.com/cmusphinx/cmudict) | 美式音标底稿与校订参考，原始数据摘要见[词库复核](LEXICON.md#可重复验证) | 前两项为 MIT，CMUdict 按 Carnegie Mellon University 的再分发条款使用 |
| [ONNX Runtime 1.28.0](https://github.com/microsoft/onnxruntime/tree/v1.28.0) | Android 依赖 `com.microsoft.onnxruntime:onnxruntime-android:1.28.0`，通过 CPU 推理 | MIT，另附第三方声明 |

许可与变更说明随应用保存在 [speech/notices.txt](../app/src/main/assets/speech/notices.txt) 和 [credits.txt](../app/src/main/assets/credits.txt)。在「我的 → 词库来源与开源许可 → 离线发音与许可」可以离线阅读。模型、声线、许可文件和原生库的 SHA-256 见 [speech_assets.txt](../tools/speech_assets.txt)。

## 如何维护读法

[pronunciation.tsv](../tools/pronunciation.tsv) 是 UTF-8 制表符分隔文件。每行对应同一个词义或用法的两种口音。词形相同也要按卡号查找，例如 `lead` 的 2778 和 2779 两张卡分别读英音 /liːd/ 和 /led/。

| 字段 | 约定 |
| --- | --- |
| `card`、`word`、`reading` | 匹配 [lexicon.tsv](../tools/lexicon.tsv) 的永久卡号 `id` 和主词 `word`。读法序号从 1 开始，依母表 `ipa` 用英文逗号和空格分隔后的顺序排列 |
| `label`、`is_primary` | 多读音卡的标签非空、互不重复。每卡恰有一条标为 `1`，供自动朗读和听音拼写使用，其余标为 `0` |
| `uk_ipa`、`us_ipa` | 卡面显示的宽式音标，不带两侧斜线。修改美音时同步修改母表的 `ipa` |
| `uk_phones`、`us_phones` | 分别对应上述音标的模型音素。按 Misaki 记号在元音前标重音，例如 `A` 代表 /eɪ/，英式 `Q` 代表 /əʊ/，美式 `O` 代表 /oʊ/ |

例如 3914 号卡 `record` 的两条读法如下。自动朗读默认选名词，点动词所在行则读第二音节重读的形式。

| 序号 | 标签 | 主读音 | 英式 IPA | 美式 IPA | 英式音素 | 美式音素 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 名词 | 1 | ˈrekɔːd | ˈrɛkərd | `ɹˈɛkɔːd` | `ɹˈɛkəɹd` |
| 2 | 动词 | 0 | rɪˈkɔːd | rɪˈkɔrd | `ɹɪkˈɔːd` | `ɹɪkˈɔɹd` |

[pronunciation.py](../tools/pronunciation.py) 展开音素记号、统一重音位置并核对 IPA。为减少单独朗读短词时出现的额外音节，`standalone()` 可以调整主重音标记或在末尾提示停顿，保留元音和辅音序列。卡面音标不含这些提示。

[制库脚本](../tools/build_lexicon.py) 将结果写入只读词库 `cet.sqlite`（`PRAGMA user_version = 7`）的 `pronunciation` 表。主键为 `(card, reading)`，`uk_tokens` 和 `us_tokens` 保存音素编号。学习记录按永久卡号关联。

[examples.tsv](../tools/examples.tsv) 对应 `examples` 表，[extra_examples.tsv](../tools/extra_examples.tsv) 对应 `extra_examples` 表。例句朗读在播放器和复核工具中使用读法编号 0。单词读法从 1 开始，切换例句和单词各取对应的音频。[books.tsv](../tools/books.tsv) 的扩展词读音写入 `extra` 表，编号从 100001 开始。

## 手机端合成与内存

- [PronunciationPanel](../app/src/main/java/com/chaiciji/app/PronunciationPanel.java) 默认等待点读。开启「自动朗读单词」后，词卡首次显示读音时播放主读音。挑战模式点「给我提示」或「查看答案」后才显示读音。手动点读会取消尚未执行的自动朗读。
- [PracticePages](../app/src/main/java/com/chaiciji/app/PracticePages.java) 在听音拼写新题出现时自动播放主读音，可以点「再听一次」。这个行为独立于卡面的自动朗读开关，两者共用口音和语速设置。默认美式、1.0×，也可选英式及 0.8×、1.2×。
- [Kokoro](../app/src/main/java/com/chaiciji/app/Kokoro.java) 在首次请求时从 APK 只读映射未压缩的模型（92,361,116 字节）和声线（每份 522,240 字节）。每份声线有 510 行，每行 256 个浮点数。长度为 `n` 的编号序列使用从零计数的第 `n-1` 行，两端各加一个 0 后连同声线和语速送入模型。
- [SpeechAudio](../app/src/main/java/com/chaiciji/app/SpeechAudio.java) 检查波形并裁短首尾静音，保留起音和尾音余量，转换为 24 kHz 单声道 16 位 PCM。单词波形最长 6 秒，例句最长 18 秒。Android 的 `AudioTrack` 直接播放内存中的样本。无需系统语音包、网络权限或预录音频。
- [SpeechPlayer](../app/src/main/java/com/chaiciji/app/SpeechPlayer.java) 用单独的工作线程串行合成，按卡号、读法、口音和语速缓存最近的 PCM。自建词条还核对音素编号，避免编辑后沿用旧读音。单词和例句分开存取，样本总量上限为 2 MiB。模型、推理中间结果和播放器另占内存。播放结束后前台空闲约 60 秒、页面所在 Activity 暂停后约 5 秒会安排释放模型。销毁时释放模型并清空缓存。再次加载可能需要短暂等待。
- 新点读会取消上一次请求。切换卡片、退到后台或收到耳机断开的系统通知会停止朗读。播放器在样本就绪时申请短暂音频焦点，失去焦点就结束播放。加载或播放失败时可再次点按重试。

## 跟读与录音

[ReadAlong](../app/src/main/java/com/chaiciji/app/ReadAlong.java) 对单词使用主读音，对有例句的词另提供整句跟读。先点「播放示范」并选择口音。示范播放后点「开始录音」才检查 `RECORD_AUDIO` 权限。用户授权后仍需主动点击开始，拒绝或设备无可用输入时可继续听示范。无自动评分。

录音使用 `AudioRecord` 读取 16 kHz 单声道 16 位 PCM。单词一次最多 8 秒，例句最多 20 秒。回放与示范共用播放控制。录音只保留在当前会话的内存中，重新录制、关闭弹窗或切到后台会停止并清除。录音不写入语音缓存、文件、学习库或 `.ccj`，也不会发往网络。切换设备时麦克风授权由新设备单独管理。

## 构建与复核

源码已包含模型、两套声线和词库。按[构建说明](BUILD.md)准备 JDK、Android SDK 和 Gradle 依赖即可打包。Python 用于数据维护和额外校验。

编辑发音表后，在项目根目录运行 `python -B tools/build_lexicon.py` 重建词库及摘要，再按[本地检查](TESTS.md#本地检查)验证词库、构建并校验调试 APK。只核对现有词库时可直接运行 `python -B tools/build_lexicon.py --verify`。

[APK 校验脚本](../tools/verify_apk.py)核对模型和声线的摘要与未压缩状态、四种 ABI 的原生库、16 KiB 对齐、权限及包内是否出现 MP3、WAV 或 OGG 文件。

如需逐条验证模型能否输出有效信号，在开发机的 Python 环境中准备 NumPy 和 ONNX Runtime CPU 版，然后运行 [check_speech.py](../tools/check_speech.py)。1.4.0 的全量检查使用主机 ONNX Runtime 1.31.1 和 1.0× 语速。1.6.0 用主机 ONNX Runtime 1.28.0 重新合成新增例句的三档语速。Android 应用依赖版本为 1.28.0。可按机器负载调整 `--jobs`。每次运行会覆盖指定的 CSV。

```powershell
python -m pip install numpy onnxruntime==1.28.0
python -B tools/check_speech.py build/speech/cet.csv --subset cet --jobs 2 --speed 1.0
python -B tools/check_speech.py build/speech/extra.csv --subset extra --jobs 2 --speed 1.0
python -B tools/verify_speech_metrics.py build/speech/cet.csv build/speech/extra.csv --apk app/build/outputs/apk/debug/app-debug.apk
```

两次合成均成功后，运行[复核脚本](../tools/verify_speech_metrics.py)逐条核对卡号、读法、单词、口音和完整输入编号，检查遗漏、重复和异常波形，并比对 APK 中的词库、模型和两套声线。1.6.0 的常速验证记录分为原四六级、原扩展词和新增例句三份 CSV，复核时可把三份一同传给最后一条命令。省略 `--subset` 可一次合成所有读音。若另测 0.8× 或 1.2×，请分别命名和核验。同一轮复核只传入同一语速的数据。

若只检查新增的 553 句，生成和复核都指定 `--subset shared`。可将下方的语速和输出文件名一起改为 `0.8` 或 `1.2`。

```powershell
python -B tools/check_speech.py build/speech/shared-1.0.csv --subset shared --jobs 2 --speed 1.0
python -B tools/verify_speech_metrics.py build/speech/shared-1.0.csv --subset shared --apk app/build/outputs/apk/debug/app-debug.apk
```

CSV 保留卡号、读法、口音、输入编号、波形时长、有效信号跨度、峰值、波形摘要和检查结果，不保存音频。脚本检查输出是否为有限数、总时长是否至少 150 毫秒且不超过相应上限、绝对峰值是否在 0.015 至 5 之间，以及绝对值超过 0.01 的样本是否至少有 200 个且首尾跨度达到 70 毫秒。

波形未通过检查时标为 `CHECK`，同一次运行中同一卡号的波形摘要重复时标为 `DUPLICATE`。出现任一异常或总数不符时脚本以失败状态退出。

这些检查能发现缺项、静音或异常波形。音素与 IPA 一致仍可能出现重音、音色或弱读偏差，尤其是单独朗读的短词。语速是模型输入参数，时长不一定等比例变化。实际听感需要在目标设备试听，建议对照 `tomato` 的两种口音、`record` 的重音、`bass` 的两种词义和 `a` 的强弱读。设备回归范围见[验证范围](TESTS.md#验证范围)。

# 离线英美发音

拆词记 1.15.0 开发版在手机上用 Kokoro 合成单词、例句和语境材料的示范朗读，用 Pronunciada 评估美式单词跟读。两套模型都随应用安装，可在断网时使用。每档语速有 **40,540 组朗读输入**，其中词库占 40,340 组，语境阅读占 200 组。这个数字按读法和口音统计，不能据此判断实际听感或评分准确性。操作见[听英音和美音](GUIDE.md#听英音和美音)及[跟读对比](GUIDE.md#跟读对比)。

| 内容 | 读法或句数 | 两种口音合计 |
| --- | ---: | ---: |
| 5,377 张四六级词卡的主词 | 5,515 | 11,030 |
| 四六级例句 | 5,377 | 10,754 |
| 四本备考词书的扩展词 | 5,845 | 11,690 |
| 扩展词例句（共用卡和精选四书各自的独有卡） | 3,433 | 6,866 |
| 语境阅读的对话和短文 | 100 | 200 |

多本书引用同一词条时共用读法。自建词书关联了内置词条时可用该条的读音。仅有用户自填内容的库外词、并列词形和相关词不单独合成。本轮新补的 491 条例句增加了 982 组朗读输入，沿用各目标词原有的英美读音。历史波形记录只能说明当时实际测过的输入。

## 模型、声线与许可

| 来源 | 在项目中的用途 | 许可 |
| --- | --- | --- |
| [hexgrad/Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) v1.0 和 [onnx-community 的固定版本](https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/tree/1939ad2a8e416c0acfeecc08a694d14ef25f2231) | 两种口音共用 `model_quantized.onnx`。英国女声 Emma 用 `bf_emma.bin`，美国女声 Heart 用 `af_heart.bin`。音素编号取自同版 `tokenizer.json` | Apache 2.0 |
| [Misaki 0.9.4](https://pypi.org/project/misaki/0.9.4/) | 参考英美词典选取音素，按卡号、词义、词性补订读法。手机端直接使用制库时编好的编号 | Apache 2.0 |
| [ipa-dict en_US](https://github.com/open-dict-data/ipa-dict/tree/972cd67dd5f96bc5660e28070cde26e3928abcd7)、[cmudict-ipa](https://github.com/lingz/cmudict) 与 [CMUdict](https://github.com/cmusphinx/cmudict) | 美式音标底稿与校订参考，原始数据摘要见[词库复核](LEXICON.md#可重复验证) | 前两项为 MIT，CMUdict 按 Carnegie Mellon University 的再分发条款使用 |
| [ONNX Runtime 1.28.0](https://github.com/microsoft/onnxruntime/tree/v1.28.0) | Android 依赖 `com.microsoft.onnxruntime:onnxruntime-android:1.28.0`，通过 CPU 推理 | MIT，另附第三方声明 |
| [Pronunciada 2.0.0](https://github.com/moglearn/pronunciada/tree/6825999bcb5e98ba801f8f95e4e052b99452a7f8) 与 [Ciada 0.2.0](https://github.com/moglearn/ciada) | 本地录音识别、对齐、美式英语单词和音素评估、重音提示 | 代码为 Apache 2.0。评分数据另附 ZIPA 等来源的 CC BY 4.0 署名，相关模型改编部分依 CC BY-SA 4.0 共享 |

许可与变更说明随应用保存在 [speech/notices.txt](../app/src/main/assets/speech/notices.txt)、[pronunciation/notices.txt](../app/src/main/assets/pronunciation/notices.txt) 和 [credits.txt](../app/src/main/assets/credits.txt)。在「我的 → 词库来源与开源许可 → 离线发音与许可」可以离线阅读。Kokoro、声线和 ONNX Runtime 原生库的 SHA-256 见 [speech_assets.txt](../tools/speech_assets.txt)。评分包的源码版本、模型来源及重建流程见[本地美音评分](../tools/pronunciada.md)。

| 1.15.0 评分资源 | 用途 | SHA-256 |
| --- | --- | --- |
| `pronunciada.onnx` | 合并的声学模型 | `786e5d482617a56f4d3f24496ae7ae7f65d08ed65377eeccba98ad23a9a2891a` |
| `pronunciada-en.bin` | 英语适配、评分与重音参数 | `77bae8fed94a99c8c41ed4b4cc4da1278b3aee807796904c3a513d7b883378be` |
| `targets.bin` | 词形与美式音标对应的评分目标 | `bb11b3efbbb48ef27c11c744b021f7ea9bcabd751185514ef0f74adc6d787408` |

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

[语境阅读](LEXICON.md#语境阅读)的句子存于 [scenes.tsv](../app/src/main/assets/scenes.tsv)。每个 `L` 行依次保存标记、句子编号、英文、译文和以 Base64 编码的两套音素编号，英音在前。播放器为语境单独使用 `scene/` 缓存前缀。复核工具使用 200001 至 200100 号、读法编号 0，`word` 字段保存英文整句。词库和语境资源的摘要见[词库复核表](LEXICON.md#对照大纲和例句原件)。

修订 [scenes.json](../tools/scenes.json) 的英文后，可在装有 Misaki 0.9.4 和英文依赖的环境运行 `python -B tools/build_scenes.py --voice`。该命令按 `G2P(version='2.0')` 重新生成全套语境英美音素并写回源数据和应用资源。要单独核对已保存的转写与资源，可运行 `python -B tools/build_scenes.py --check`，无需加载语音模型。

## 手机端合成与内存

- [PronunciationPanel](../app/src/main/java/com/chaiciji/app/PronunciationPanel.java) 默认等待点读。开启「自动朗读单词」后，词卡首次显示读音时播放主读音。挑战模式点「给我提示」或「查看答案」后才显示读音。手动点读会取消尚未执行的自动朗读。
- [PracticePages](../app/src/main/java/com/chaiciji/app/PracticePages.java) 在听音拼写新题出现时自动播放主读音，可以点「再听一次」。这个行为独立于卡面的自动朗读开关，两者共用口音和语速设置。默认美式、1.0×，也可选英式及 0.8×、1.2×。
- [Kokoro](../app/src/main/java/com/chaiciji/app/Kokoro.java) 在首次请求时从 APK 只读映射未压缩的模型（92,361,116 字节）和声线（每份 522,240 字节）。每份声线有 510 行，每行 256 个浮点数。长度为 `n` 的编号序列使用从零计数的第 `n-1` 行，两端各加一个 0 后连同声线和语速送入模型。
- [SpeechAudio](../app/src/main/java/com/chaiciji/app/SpeechAudio.java) 检查波形并裁短首尾静音，保留起音和尾音余量，转换为 24 kHz 单声道 16 位 PCM。单词波形最长 6 秒，例句最长 18 秒。Android 的 `AudioTrack` 直接播放内存中的样本。无需系统语音包、网络权限或预录音频。
- [SpeechPlayer](../app/src/main/java/com/chaiciji/app/SpeechPlayer.java) 用单独的工作线程串行合成，按卡号、读法、口音和语速缓存最近的 PCM。自建词条还核对音素编号，避免编辑后沿用旧读音。单词和例句分开存取，样本总量上限为 2 MiB。模型、推理中间结果和播放器另占内存。播放结束后前台空闲约 60 秒、页面所在 Activity 暂停后约 5 秒会安排释放模型。销毁时释放模型并清空缓存。再次加载可能需要短暂等待。
- 新点读会取消上一次请求。切换卡片、退到后台或收到耳机断开的系统通知会停止朗读。播放器在样本就绪时申请短暂音频焦点，失去焦点就结束播放。加载或播放失败时可再次点按重试。

## 跟读与录音

[ReadAlong](../app/src/main/java/com/chaiciji/app/ReadAlong.java) 默认选择主读音，多读音词可按词义或词性切换。先选「英式」或「美式」，再点「播放示范」。切换口音或读法后需重新听示范才能录音。点「开始录音」时才检查 `RECORD_AUDIO` 权限，首次授权后要再点一次「开始录音」。拒绝授权或设备无可用输入时仍可听示范。美式单词录音结束后自动在本机分析。英式单词和整句跟读只提供示范与回放对照。

录音使用 `AudioRecord` 读取 16 kHz 单声道 16 位 PCM。单词一次最多 8 秒，例句最多 20 秒。回放与示范共用播放控制。录音只保留在当前会话的内存中，重新录制、切换读法或口音、关闭弹窗、切到后台都会使旧结果失效并清除会话录音。已开始的原生推理结束后释放临时样本。录音和评分不进入语音缓存、学习库、备份或同步文件，也不会发往网络。新设备单独管理麦克风授权。

### 美式单词如何评分

1. [PronunciationCoach](../app/src/main/java/com/chaiciji/app/PronunciationCoach.java) 以 20 毫秒为一帧检查录音。过短、音量过小、破音、背景声较强或首尾疑似截断时，提示重新录制。建议开口前和读完后各留半秒。
2. [PronunciationEngine](../app/src/main/java/com/chaiciji/app/PronunciationEngine.java) 按小写词形和所选美式 IPA 查表。5,515 个四六级读法与 5,845 个扩展词读法去重后形成 11,298 个目标。引用这些读法的自建词也能评分。同形词的不同读音可分别练习。
3. [PronunciationAssessment](../app/src/main/java/com/chaiciji/app/PronunciationAssessment.java) 在串行工作线程调用原生引擎。目标词缺失、识别不完整或未能对齐时不显示分数。加载或推理失败时可回放录音，点「重试评分」再试。
4. 单词原始分为 0 至 10，界面乘以 10 后四舍五入。多词短语先取各词分数的算术平均。音素分保留 0 至 2 的量程。音素通过概率 `prob` 低于 0.5 时标 `*`，建议优先练习其中得分最低的音。点音素可看发音提示，有时间对齐的音还可回放对应片段。多音节词仅在模型给出重音判断时显示提示。

评分用于跟读练习，不改变自评、测试首答、复习间隔、奖励或掌握统计。环境、麦克风和口音都会影响结果。当前资源数量和校验范围不能证明模型在不同设备上的准确率、延迟或峰值内存，这些项目仍需用实际录音和真机确认。

## 构建与复核

源码已包含朗读和评分模型、两套声线、语境材料、词库和评分引擎源文件。按[构建说明](BUILD.md)准备 JDK、Android SDK、NDK、CMake 和 Gradle 依赖。Python 用于数据维护和额外校验。

编辑发音表后，在项目根目录运行 `python -B tools/build_lexicon.py` 重建词库及摘要。修改词形或美式 IPA 后，按[更新读音](../tools/pronunciada.md#更新读音)运行 `python -B tools/pronunciada_assets.py --targets-only`，并检查相关例句及语境材料。只核对现有词库时可运行 `python -B tools/build_lexicon.py --verify`。

[APK 校验脚本](../tools/verify_apk.py)核对模型和声线的内容与未压缩状态、语境数据、11,298 个评分目标与词库美音的对应关系、四种 ABI 的原生库及 JNI 入口、16 KiB 对齐、权限及包内是否出现 MP3、WAV 或 OGG 文件。核对打包内容不会执行录音或推理。

逐条合成耗时较长，仅在需要复核语音信号时单独运行。下面的示例使用开发机上的 NumPy 和 ONNX Runtime CPU 版，以及已构建的调试 APK。[合成脚本](../tools/check_speech.py) 会覆盖指定的 CSV，可按机器负载调整 `--jobs`。

```powershell
python -m pip install numpy onnxruntime==1.28.0
python -B tools/check_speech.py build/speech/cet.csv --subset cet --jobs 2 --speed 1.0
python -B tools/check_speech.py build/speech/extra.csv --subset extra --jobs 2 --speed 1.0
python -B tools/check_speech.py build/speech/scenes.csv --subset scenes --jobs 2 --speed 1.0
python -B tools/verify_speech_metrics.py build/speech/cet.csv build/speech/extra.csv build/speech/scenes.csv --apk app/build/outputs/apk/debug/app-debug.apk
```

三个子集均合成成功后，运行[复核脚本](../tools/verify_speech_metrics.py)逐条核对编号、读法、单词或整句、口音和完整输入编号，检查遗漏、重复和异常波形，并比对 APK 中的词库、语境材料、朗读模型和两套声线。省略 `--subset` 可一次合成所有读音。若另测 0.8× 或 1.2×，请分别命名和核验。同一轮复核只传入同一语速的数据。

| `--subset` | 包含内容 | 每档语速组数 |
| --- | --- | ---: |
| `cet` | 四六级单词与例句 | 21,784 |
| `extra` | 扩展词及其例句 | 18,556 |
| `shared` | 仅扩展词例句，包含各书独有卡 | 6,866 |
| `scenes` | 100 句语境材料 | 200 |
| `lexicon` | `cet` 和 `extra` | 40,340 |
| `all`（默认） | `lexicon` 和 `scenes` | 40,540 |

如果只检查 3,433 条扩展词例句，合成和复核都指定 `--subset shared`。这个参数名沿用早期版本。将 `shared` 和 `extra` 的 CSV 一起传入会导致重复输入错误。

```powershell
python -B tools/check_speech.py build/speech/shared-1.0.csv --subset shared --jobs 2 --speed 1.0
python -B tools/verify_speech_metrics.py build/speech/shared-1.0.csv --subset shared --apk app/build/outputs/apk/debug/app-debug.apk
```

CSV 保留卡号、读法、口音、输入编号、波形时长、有效信号跨度、峰值、波形摘要和检查结果，不保存音频。脚本检查输出是否为有限数、总时长是否至少 150 毫秒且不超过相应上限、绝对峰值是否在 0.015 至 5 之间，以及绝对值超过 0.01 的样本是否至少有 200 个且首尾跨度达到 70 毫秒。

波形未通过检查时标为 `CHECK`，同一次运行中同一卡号的波形摘要重复时标为 `DUPLICATE`。出现任一异常或总数不符时脚本以失败状态退出。

这些命令用于复现或补做合成信号检查。当前开发版尚无全量 40,540 组新输入的波形实测结论，也没有逐句人工听审记录。脚本可发现缺项、静音或异常波形。音素与 IPA 一致仍可能出现重音、音色或弱读偏差，尤其是单独朗读的短词。语速是模型输入参数，时长不一定等比例变化。实际听感需要在目标设备试听，建议对照 `tomato` 的两种口音、`record` 的重音、`bass` 的两种词义和 `a` 的强弱读。设备回归范围见[验证范围](TESTS.md#验证范围)。

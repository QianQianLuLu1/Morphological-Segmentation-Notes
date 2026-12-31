# 本地美音评分

Android 直接使用 [pronunciation 资源](../app/src/main/assets/pronunciation) 和 [原生库源文件](../app/src/main/cpp)。构建不需要 Python、GitHub 下载或额外的模型缓存。录音采样为每秒 16,000 个单声道有符号 16 位样本。调用方在工作线程上创建和关闭 `PronunciationEngine`，并负责在录音使用完毕后清除样本。JNI 在评分后释放输入引用并清零转换得到的浮点缓冲区。

保留 Pronunciada 英语适配器、默认严格度 0.5、单词和英语评分网络、词重音与语音特征评分。禁用可选的引导录音。JNI 返回原始 UTF-8 JSON，`words[].score` 的量程为 0–10，`words[].phones[].score` 的量程为 0–2。缺少目标读音、模型初始化失败或推理异常时返回错误。

## 更新读音

导出环境为 Python 3.12，需安装 `pronunciada==2.0.0`。仓库内有 `.work/pronunciada/python` 时，导出脚本优先从那里加载包。更新 [基础词库读音](pronunciation.tsv) 或 [扩展词库](books.tsv) 的美音后，在根目录运行以下命令。

```powershell
python -B tools/pronunciada_assets.py --targets-only
```

此命令不需要上游 Git 仓库。导出时将美音 IPA 的双元音、塞擦音、卷舌元音和英语近音转换为 ZIPA 音素，按原始美音重音标记生成音节。每个不同的词形和美音组合有独立目标，多词短语保留分词。运行时使用当前卡片的词形和当前读音查表。

`targets.bin` 中依次写入 4 字节 `CJT1`、大端 uint32 记录数 N、N+1 个大端 uint32 绝对偏移量和 N 条记录。偏移量的末项是文件大小。记录按 UTF-8 字节顺序排序，每条为小写词形、制表符、美音 IPA、零字节和 Pronunciada v1 目标 JSON。每次仅将所选记录读入 Java 堆。

## 重建评分包

常规构建和词库修订均可跳过此节。如需重建模型，可以在干净的 Python 3.12 环境中运行以下命令。已准备好上游仓库和依赖时，仅需最后一条。

```powershell
python -m pip install pronunciada==2.0.0 ciada==0.2.0 onnx==1.20.1 numpy==2.5.4 ml_dtypes==0.5.4
git clone --depth 1 --filter=blob:none --sparse --branch v2.0.0 https://github.com/moglearn/pronunciada.git .work/pronunciada/upstream
git -C .work/pronunciada/upstream sparse-checkout set scripts cpp/pronunciada
python -B tools/pronunciada_assets.py --models-only
```

省略 `--models-only` 会同时重建读音。上游脚本所在目录可通过 `--source` 指定。固定代码版本为 [6825999bcb5e98ba801f8f95e4e052b99452a7f8](https://github.com/moglearn/pronunciada/tree/6825999bcb5e98ba801f8f95e4e052b99452a7f8)。生成器使用上游 `export_model.join()` 连接声学模型，使用 `export_cpp_bundle.build("en")` 打包评分数据，省略 `add_carriers` 的真人录音。模型权重来自以下 PyPI 文件。

| 文件 | SHA-256 |
| --- | --- |
| pronunciada-2.0.0-py3-none-any.whl | `6bafca2fb3b5527d13169eb002c023b80e849b44279712bd7578495de81fa54e` |
| ciada-0.2.0-py3-none-any.whl | `bad819d8afd3eb753fd62ec766721cec525a69cb45d00a3ab9886cff5c8b0d85` |

## 原生源码来源

- [Pronunciada 2.0.0](https://github.com/moglearn/pronunciada/tree/v2.0.0/cpp/pronunciada/csrc) 的 `pronunciation-*.cc` 和头文件。省略命令行入口和 WAV 读取器。
- [kaldi-native-fbank 1.23.3](https://codeload.github.com/csukuangfj/kaldi-native-fbank/tar.gz/refs/tags/v1.23.3) 的在线滤波器组及其直接依赖。源归档 SHA-256 为 `1f14b426da8701b6e14acf6c72e7517f42710d7239dc2868e6610b8fc46ae4b0`。
- [KISS FFT febd4ca](https://codeload.github.com/mborgerding/kissfft/zip/febd4caeed32e33ad8b2e0bb5ea77542c40f18ec) 的实数及复数变换实现。源归档 SHA-256 为 `497103e664168ebe39580b757adbe616f6cf85a16572af581ca7bc42d0ab13fd`。
- ONNX Runtime 头文件从 `com.microsoft.onnxruntime:onnxruntime-android:1.28.0` 的 AAR 里提取，入口为 `headers/onnxruntime_cxx_api.h`。运行时从同一 AAR 的 `libonnxruntime.so` 获取函数表。若更新 Gradle 依赖，需要同步更新这些头文件。

开源许可、训练资料来源和额外署名见[随包声明](../app/src/main/assets/pronunciation/notices.txt)。英语包保留官方 PRNCBNDL v1 格式，可以依据[上游导出脚本](https://github.com/moglearn/pronunciada/blob/v2.0.0/scripts/export_cpp_bundle.py) 所记录的名称、偏移与长度读取各项权重。

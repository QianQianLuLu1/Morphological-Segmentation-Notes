# 词库覆盖与复核

当前应用使用[只读词库](../app/src/main/assets/cet.sqlite)（SQLite 版本标记 `user_version = 6`）。每一行大纲主词对应一个永久卡号，发音、拆词提示和学习记录都据此关联。本页列出计数口径、编辑规则和[复核命令](#可重复验证)。

## 依据及数量

本应用采用教育部考试中心发布的[《全国大学英语四、六级考试大纲》2016 年修订版](https://cet.neea.edu.cn/html1/folder/16113/1588-1.htm)中的词表。[PDF 原件](https://cet.neea.edu.cn/res/Home/1704/55b02330ac17274664f06d9d3db8249d.pdf)的印刷页 15 说明了星号、同形词、不同拼法和派生词的编排方式。大纲只提供词形，读音、释义、例句、稀有度由项目补充。

大纲说明及表尾标有 5,418 个词目、2,551 个派生词。按同一份 PDF 逐页定位，印刷页 16 至 143 各有 42 行，144 页有最后 1 行 zoom，128 × 42 + 1 = **5,377 个主词行**，其右侧有 2,519 个非空相关词单元格。项目按正文逐行制卡，表尾统计与正文行数的差异原因尚未确定。

| 统计口径 | 数量 |
| --- | ---: |
| 四级，无星号 | 4,114 |
| 六级新增，带 ★ | 1,263 |
| 正文主词行与独立卡牌 | 5,377 |
| 有两种独立读法的卡牌 | 138 |
| 按永久卡号和读法列出的条目 | 5,515 |
| 英美音标与发音组合 | 11,030 |
| 编号分列的主词行 | 154 |
| 主词标准化后不同拼写 | 5,296 |
| 有并列形式的卡牌 | 118 |
| 额外并列词形 | 120 |
| 包含相关词的主词行 | 1,914 |
| 相关词展开拼写后的关联数 | 2,615 |
| 单包内判重用的拼写组 | 5,288 |

「全部」是两个级别的并集。抽卡页的「六级」和备考计划的「六级新增」都只包含带 ★ 的新增词。每一行都保留自己的卡号，收藏、学习和历史按卡号区分。minute、lead、wind 等分列的同形词分别给出读音、释义和情境句。五连抽按拼写组去重，归组时忽略大小写和重音符号，并合并大纲明示的并列形式，例如 résumé 和 resume、tyre 和 tire。

母表 [lexicon.tsv](../tools/lexicon.tsv) 的 `page` / `row` 为印刷页和页内行号，`raw` / `related` 为规范化 Unicode 后的源栏文字。PDF 字体里的部分连字符提取为 G，撇号也有专用码点。[words.py](../tools/words.py) 按原表记法解析后缀替换、括号、数字标记及连字符，并为少数复合词还原空格。不同拼法、缩写、并列称谓和派生词只在对应卡内展示。对大纲中 Celsius、sober 后的非常用形式，卡面提示使用主拼写。

## 扩展词书

四六级保留原 5,377 个卡号。高考、考研、雅思、托福各按 [ECDICT](https://github.com/skywind3000/ECDICT/tree/39cfb9672c0906b63569e0453c2e6abfb9ab182a) 的考试标签选词，用于备考参考，不能据此判断官方大纲的收录范围。不同词书有重叠，学习进度互相独立。

| 词书 | 来源标签 | 不同拼写 | 应用内词条 |
| --- | --- | ---: | ---: |
| 高考 | `gk` | 3,677 | 3,741 |
| 考研 | `ky` | 4,801 | 4,844 |
| 雅思 | `ielts` | 5,040 | 5,094 |
| 托福 | `toefl` | 6,974 | 7,027 |

四本书合并去重得到 10,856 个拼写。同一拼写若已有多张四六级义项卡，按原卡号分别收录，因此四本书合计关联 20,706 次，共引用 10,936 个不同编号。新增 5,845 条扩展词，应用内置词典合计 11,222 条，五本图鉴按各自的收录量计算。每本书的收集、学习、卡面和成就各自独立。

[books.tsv](../tools/books.tsv) 用 `card` 对应编号，`books` 保存以英文逗号分隔的标签。复用原卡时沿用原释义和发音。新增词的编号为 100001 至 105845，单独保存中文释义和两套发音。制库写入 `extra` 和 `book_cards`。可用 `python -B tools/verify_books.py` 对照仓库 `docs/词库复核原件.zip` 中的 ECDICT 原始表，核验全部拼写及标签。

## 考试样本词频

[frequency.tsv](../tools/frequency.tsv) 的 1,483 个不同拼写来自两组独立样本。下列来源项目均列明 MIT 许可，应用内保留署名和许可。此表只包含命中词及频次，不收录题面。两个来源的年份、题型和词形统计口径不同，应用分别排序。

| 范围 | 复算规则 | 命中原词卡 |
| --- | --- | ---: |
| [四级阅读样本](https://github.com/a1393323447/CET4-WordCloud) | 1995 至 2019 年，含题干。筛选长度至少为二的英文词项，合并大小写后出现至少 12 次 | 643 |
| [六级考试样本](https://github.com/wangjiuyi543-ui/cet6-vocabulary) | 2020 至 2025 年，按来源提供的词元计数。总次数至少 4，至少跨两个考试月份和两个年份 | 1,314 |

同形词按拼写对应，命中的各义项会共享数值。门槛下的词和样本未覆盖的词在筛选表中都不标高频。六级样本也会命中四级基础词。单独筛选级别可能减少显示数。该结果仅反映样本中的出现情况。

[复算脚本](../tools/verify_frequency.py) 先核对两个 Git 文件对象编号，再逐行比对全部频次。可按以下 PowerShell 命令取得对应版本，联网仅用于开发机复核。应用和日常构建直接使用内置表。

```powershell
New-Item -ItemType Directory -Force build/lexicon-inputs | Out-Null
$four = Invoke-RestMethod 'https://api.github.com/repos/a1393323447/CET4-WordCloud/git/blobs/0ee543704f881ee775482853f6fe2d6a9bcf470e'
$six = Invoke-RestMethod 'https://api.github.com/repos/wangjiuyi543-ui/cet6-vocabulary/git/blobs/e6c336c990d8e0e2cc0487684f88979b61f415fa'
$dir = (Resolve-Path build/lexicon-inputs).Path
[IO.File]::WriteAllBytes((Join-Path $dir 'reading4.json'), [Convert]::FromBase64String($four.content))
[IO.File]::WriteAllBytes((Join-Path $dir 'lemmas6.csv'), [Convert]::FromBase64String($six.content))
python -B tools/verify_frequency.py build/lexicon-inputs/reading4.json build/lexicon-inputs/lemmas6.csv
```

## 读音、汉义和例句

- 每种读法均有英式和美式 IPA。音标采用宽式转写，例如美式 /i/ 与 /ɪ/ 表示不同元音。美式母表使用 [ipa-dict en_US](https://github.com/open-dict-data/ipa-dict/tree/972cd67dd5f96bc5660e28070cde26e3928abcd7) 和 [CMUdict](https://github.com/cmusphinx/cmudict)，并作归一化及补订。英式转写和合成音素参考 [Misaki](https://github.com/hexgrad/misaki) 0.9.4 的英美词典，按词性和义项选取，再补齐缺失词条。
- [pronunciation.tsv](../tools/pronunciation.tsv) 与母表一起维护。以永久卡号 `card` 加读法序号 `reading` 对应一组英美音标及合成音素。同卡的美式音标顺序须与母表 `ipa` 一致。每卡恰有一个主读音。多读音的 `label` 标明词性、强弱读或词义，查看答案前只显示序号。具体格式和例子见[发音数据说明](SPEECH.md)。
- 释义与频次底稿来自 [ECDICT](https://github.com/skywind3000/ECDICT/tree/39cfb9672c0906b63569e0453c2e6abfb9ab182a)。项目调整了词义顺序、同形词、旧式术语与部分词性，使进阶提示尽量符合例句。词卡给出常用义，不穷举专业义。
- 5,377 句英文例句互不重复，每句都出现完整的卡面单词。4,534 句由项目编写，其余 843 句来自 [Tatoeba 英语公开导出](https://downloads.tatoeba.org/exports/per_language/eng/)，包括 CC0 的 511 句和 CC BY 2.0 FR 的 332 句。保留的原句均已逐字核对文本、编号和作者，另核对了 CC0 子集的成员。来源、作者、许可保存在每行及应用数据库中。在显示例句的卡片下方点来源行可查看本地署名。
- [examples.tsv](../tools/examples.tsv) 以卡号和主词对应原句，每行保存中文译文、英式和美式朗读音素。5,377 句均有译文，按原英文例句保留来源和许可。译文由本地模型辅助完成并经过复查修订，尚未全部由独立语言专家逐句审定。
- 许可全文和数据来源在 [credits.txt](../app/src/main/assets/credits.txt) 以及应用「我的 → 词库来源与开源许可」。应用内置 [CC0 1.0 英文法律正文](https://creativecommons.org/publicdomain/zero/1.0/legalcode.en) 和 [CC BY 2.0 FR 法文法律正文](https://creativecommons.org/licenses/by/2.0/fr/legalcode.fr)。可用顶部按钮在出处与两份正文间跳转。网址用于标明出处，手机运行无需打开网页。

### 进阶模式如何提示

[提示逻辑](../app/src/main/java/com/chaiciji/app/Rules.java)优先使用 `clue` 中的中文语境。当前有 444 张卡填写了该字段，其余 4,933 张卡显示首义片段的前 1 至 2 个字。例如 `aluminum` 提示「常用于易拉罐的轻金属」，`medicine` 的例句讲大学专业，提示为「研究疾病与治疗方法的学科」。完整释义在点「查看答案」后出现。

### 永久卡号和上下架

| 母表字段 | 维护约定 |
| --- | --- |
| `id`、`page`、`row`、`raw`、`word` | 制库脚本按卡号排序，以这五列的联合摘要核对主词身份。即使主词拼写相同也保留不同编号，例如两张 `lead` 分别为 2778 和 2779。 |
| `display_order` | 唯一正整数。按此字段调整显示顺序，无须重编号。母表物理行序不影响结果。图鉴先显示已得组，组内按显示顺序排列。 |
| `active` | `1` 在架，`0` 下架。下架时保留整行，原包、历史、收藏和学习进度仍可按永久卡号定位。恢复为 `1` 后继续原来的进度。 |
| `clue` | 默认片段缺少汉字时，填写 3 至 24 个字符、含中文的语境提示。脚本会拒绝包含完整义项或直接摘录自释义的提示。 |

当前 5,377 张全部在架。制库时以全量词表计算难度和稀有度，临时下架不会改变其他词的分档。四级和六级各需保留至少 5 组可抽拼写。应用按在架集合统计图鉴和学习队列，累计抽取及历史保留全部已揭晓卡。已有卡包的预留结果不变，暂停期间揭晓的下架卡可收藏，不新增学习进度。具体迁移和回滚见[构建说明](BUILD.md#学习库升级与回滚)。

## 拆词记忆

只读词库的 `morphology` 表包含 1,612 张四六级拆词卡，其中四级 1,173 张、六级新增 439 张。两份高频样本合并后有 1,530 个卡号，437 个有拆解。`extra_parts` 为另 259 张扩展词卡提供提示，合计 **1,871 张不同卡**。

各书沿用同一卡号的内容。以下按词书成员分别统计，词书间有重叠。专题按「类型 + 片段拼写」去重，一张卡可进入多个专题。例句列只统计配有译文及英美朗读的内置例句。

| 词书 | 拆词卡 | 前缀组 | 词根组 | 后缀组 | 联想卡 | 例句 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 四六级 | 1,612 | 101 | 587 | 106 | 700 | 5,377 |
| 高考 | 792 | 72 | 282 | 75 | 699 | 2,818 |
| 考研 | 1,275 | 90 | 521 | 98 | 541 | 3,765 |
| 雅思 | 1,074 | 87 | 470 | 93 | 437 | 3,123 |
| 托福 | 1,185 | 92 | 508 | 89 | 374 | 2,929 |

[morphology.tsv](../tools/morphology.tsv) 与 [extra_parts.tsv](../tools/extra_parts.tsv) 使用相同的结构，编码为 UTF-8，列之间用制表符。示例取自 `impossible`。

| 列 | 示例 | 用途 |
| --- | --- | --- |
| `card` | `2492` | 永久卡号，每张卡至多一条 |
| `word` | `impossible` | 与该卡的主词逐字核对 |
| `parts` | `im-\|possible` | 按拼写顺序的 2 到 4 个片段 |
| `types` | `前缀\|基础词` | 可标为基础词、词干、词根、前缀、后缀、构词成分 |
| `meanings` | `不\|可能的` | 逐段中文释义，每段最多 16 个字符 |
| `hint` | 否定“有可能”，就是“不可能”。 | 针对当前义项写一句 6 到 80 个字符的中文提示 |

`parts`、`types`、`meanings` 用竖线分隔，三列段数相同。前缀放在首段，右侧加短横。后缀放在非首段，左侧加短横。去掉标注后依次拼接，应与主词完全一致。脚本会拒绝重复的卡号或提示、占位内容及错配的词形，并检查四六级至少 1,600 条、覆盖两个级别和至少 420 张高频卡，扩展词至少 200 条。调整覆盖范围时，同步核对图鉴筛选测试及应用内的来源说明。

拆词提示用于辅助记忆，部分采用现代拼写和中文联想。自动检查能发现格式、关联和来源不一致的问题，无法确认每个词义、读音或构词解释都准确。目前没有独立语言教师逐条审定的记录。

## 联想记忆

[associations.tsv](../tools/associations.tsv) 在 836 张不同卡上记录了 1,115 条提示。四六级有 700 张，扩展词有 136 张。近义词 348 条、反义词 342 条、易混词 126 条、同根词 100 条、常用搭配 199 条。两张卡互相引用时，正向和反向分别计数。相近或相反的意思只针对给出的语境。

`card` 与 `word` 指向当前词卡。关联词用 `other` 与 `related` 指明目标卡号和主词，搭配用 `other=0` 并填写 `example`。`note` 解释词义关系或用法。生成时核对主词、目标词、关系类型、重复记录和覆盖量。检查不能代替语义审校。

## 稀有度

按[制库脚本](../tools/build_lexicon.py)的确定性分数排序，以卡号处理同分，分位点为 60%、87%、97%。手动抽卡时先在所选范围内随机抽取未获得卡，同包可选的不同拼写组不足时再补入已获得卡。**稀有度描述整套词库的分布**，指定级别或收集一部分后，单次抽到各档的概率会变化。

| 档位 | 全部 | 四级 | 六级新增 | 六级占本档 | 综合分均值 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 普通 | 3,226 | 3,167 | 59 | 1.8% | 43.39 |
| 稀有 | 1,452 | 829 | 623 | 42.9% | 50.67 |
| 史诗 | 538 | 105 | 433 | 80.5% | 54.36 |
| 传说 | 161 | 13 | 148 | 91.9% | 57.80 |

上表按四六级卡号统计。四本备考词书中的同号卡沿用相同的稀有度。5,845 个扩展词用 [extra_rank.tsv](../tools/extra_rank.tsv) 中来自 ECDICT 的 BNC、FRQ、Oxford 和 Collins 标记，按同一算法单独分档，不加六级分或词族分。依次得到普通 3,507、稀有 1,578、史诗 585 和传说 175 张。

使用 BNC 和 FRQ 的词频排名。两者都有数据时取几何均值，上限为较小排名的两倍，降低异常值影响。单一来源设上限，缺失按级别回退。对常用短语、单位等有显式校正表。频率排名取对数后最高计 55 分，六级加 3 分，拼写长度最多 11 分，学习价值参考 Oxford 标记、Collins 星级和词族数量。这些分数仅用于应用内分档。

## 可重复验证

构建应用直接使用已有的 SQLite 文件。核对词库时，在工程根目录执行以下命令。已验证的开发环境为 Python 3.12.10 和 SQLite 3.49.1。

```text
python -B tools/build_lexicon.py --verify
python -B tools/test_build_lexicon.py
```

`--verify` 只读核对六份 TSV、SQLite 结构与逐字段内容、外键、例句、读音、拼写组、稀有度和 [SHA-256 摘要](../app/src/main/assets/cet.sha256)。测试脚本在临时目录模拟重排、下架和错误输入。

修改 TSV 后运行 `python -B tools/build_lexicon.py`，会写入 `app/src/main/assets/cet.sqlite` 和 `cet.sha256`。再运行上面的两条命令，确认新词库与母表一致。SQLite 版本差异可能改变数据库文件的二进制布局。

### 对照大纲和例句原件

Git 仓库中的 `docs/词库复核原件.zip` 含下表前六项。源码 ZIP 与 APK 均不包含这份压缩包。若持有原件，可用 PowerShell 解压到空目录后复核。PDF 对照需要 PyMuPDF，已验证的版本为 2.0，可用 `python -m pip install PyMuPDF==2.0` 安装。例句对照只用 Python 标准库。

```powershell
Expand-Archive -LiteralPath 'docs/词库复核原件.zip' -DestinationPath 'build/lexicon-inputs'
python -B tools/build_lexicon.py --verify --pdf build/lexicon-inputs/cet.pdf
python -B tools/verify_sentences.py build/lexicon-inputs/eng.bz2 build/lexicon-inputs/eng_cc0.bz2
```

[大纲解析脚本](../tools/read_syllabus.py)按 PDF 摘要识别版本，再逐行对照卡号、词形、相关词、级别和页内位置。[例句校验脚本](../tools/verify_sentences.py)按编号检查 843 条外部例句的文本、作者及 CC0 归属。ECDICT 和两份发音底稿用于追溯来源，这两条命令不会重新导入它们。

| 复核输入 | SHA-256 |
| --- | --- |
| `cet.pdf`（大纲） | `9166d3c03b7bc43abd9d9df91bd2ef8085b4419286f1e5ca100dea68f3cfd1f1` |
| `ecdict_full.csv`（ECDICT） | `d1ecbdf9ee2b920afb6f430ca6b6bb9f559588cf0dff86e04bd255f9390843cc` |
| `ipa.txt`（IPA en_US） | `2af6f154a5c363275f052d1f85acedef38ed185ca9745aa4314be77f6b70de67` |
| `cmu.txt`（CMUdict） | `81917843c7f44ce2b094ac63873c2c7a4cf802040792c455ba3ca406891c3d22` |
| `eng.bz2`（Tatoeba 英语详细语料） | `e6e5569bfd078aed816ad7670333e4241b59373014a39783a347d232e7b4d7f3` |
| `eng_cc0.bz2`（Tatoeba 英语 CC0 子集） | `5f618742ccf2485934b2f56573d6b4f61bc7a6ccc6e87e0c12ddb6a47f554cfa` |
| `cet.sqlite`（1.5.0 内置词库） | `dc81b9f61073fc8ac5b91b006b3c55211c22dd2ee40aa7b12f1a58c42eac34e2` |

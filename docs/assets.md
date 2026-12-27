# 随包资源

管辖代码：`contracts/assets.toml`、`contracts/dependencies.toml`

登记表是 [contracts/assets.toml](../contracts/assets.toml)：`app/src/main/assets/` 与 `app/src/main/res/font/` 下的每个文件一段，记 SHA256、来源、许可。`tools/check.py` 比对登记表和实际文件。

<!-- 不在本仓：stroke.dict.yaml -->

## 来源与许可

| 文件 | 来源依据 | 许可 |
|---|---|---|
| `assets/dict/emoji.tsv` | tools/build_dict.py 的 export_local_tables（从 MSIME-Windows 的 others.db 导出）；仓内没有记录该库的上游与许可 | unknown |
| `assets/dict/emoji_catalog.tsv` | tools/build_dict.py 的 export_local_tables（从 MSIME-Windows 的 others.db 导出）；仓内没有记录该库的上游与许可 | unknown |
| `assets/dict/chinese_gloss.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; tools/dictionary/chinese_gloss_words.tsv@a70b35334928, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/ecdict.csv@1a6947e04785, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/LICENSE@f8552dd246f6 | LGPL-2.1-or-later AND MIT |
| `assets/dict/english_gloss.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; tools/dictionary/english_gloss_words.tsv@60e7491af16c, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/ecdict.csv@1a6947e04785, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/LICENSE@f8552dd246f6, sources/english/scowl-words.txt@14abbd44db14, https://downloads.sourceforge.net/wordlist/scowl-2020.12.07.tar.gz@5587667caa20 | LGPL-2.1-or-later AND MIT AND SCOWL |
| `assets/dict/english_phonetics.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; https://raw.githubusercontent.com/cmusphinx/cmudict/74790861f652b15e4ac49015a90074ad62a27690/cmudict.dict@81917843c7f4, https://raw.githubusercontent.com/cmusphinx/cmudict/74790861f652b15e4ac49015a90074ad62a27690/LICENSE@bd4ce8e44170, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/ecdict.csv@1a6947e04785, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/LICENSE@f8552dd246f6, sources/english/scowl-words.txt@14abbd44db14, https://downloads.sourceforge.net/wordlist/scowl-2020.12.07.tar.gz@5587667caa20 | BSD-2-Clause AND MIT AND SCOWL |
| `assets/dict/english.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; custom/english.txt@ec33dd77fc82, sources/english/google-word-counts.txt@c71de38c5a4e, sources/english/rime-ice-en.txt@d8e063481a29, sources/english/rime-ice-en-supplement.txt@518b2cdb77ba, sources/english/scowl-words.txt@14abbd44db14 | unknown |
| `assets/dict/kaomoji.tsv` | tools/build_dict.py 的 export_local_tables（从 MSIME-Windows 的 others.db 导出）；仓内没有记录该库的上游与许可 | unknown |
| `assets/dict/letters.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; https://raw.githubusercontent.com/amzxyz/rime_wanxiang/0ea19e29e4d6db65727bb934376adb6ca90e7246/LICENSE@9e5f1b3c610b, https://raw.githubusercontent.com/amzxyz/rime_wanxiang/0ea19e29e4d6db65727bb934376adb6ca90e7246/dicts/mixed.dict.yaml@7ec2f90c4ee9 | CC-BY-4.0 |
| `assets/dict/pinyin.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; custom/words.txt@12a6e63380e7, sources/pinyin-next/base/1-chars.txt@774003cde83a, sources/pinyin-next/base/2-chars.txt@45f0b718a9a6, sources/pinyin-next/base/3-chars.txt@a22fafc70eab, sources/pinyin-next/base/4-chars.txt@f5dc63c71c1e, sources/pinyin-next/base/5-chars.txt@aac8bc0815f2, sources/pinyin-next/base/6-chars.txt@735cc0e38864, sources/pinyin-next/base/7-chars.txt@83e8bb1afb57, sources/pinyin-next/base/8plus-chars.txt@35d6c16902ec, https://raw.githubusercontent.com/metasequoiaime/msime-android/cf3cc602d5715ccea5546a4810f0d5a7d4aa359b/app/src/main/assets/dict/pinyin.dict@78265c055044 | unknown |
| `assets/dict/radical.tsv` | tools/build_mode_tables.py：kfcd/chaizi 的部件表、mozillazg/pinyin-data 的读音，字频取本仓拼音词库 | CC-BY-3.0 AND MIT |
| `assets/dict/sensitive_words.txt` | 本项目自写，只影响九宫格首页的排位（features/nine-key.md 4.10 第 7 步），不删词 | LGPL-2.1-or-later |
| `assets/dict/symbol_codes.tsv` | tools/build_mode_tables.py：msime-seed-dicts 的 sources/symbols/（万象符号表、typst/codex 符号名、symbol-names.tsv） | CC-BY-4.0 AND LGPL-3.0-only AND Apache-2.0 AND MPL-2.0 |
| `assets/dict/symbols.tsv` | tools/build_dict.py 的 export_local_tables（从 MSIME-Windows 的 others.db 导出）；仓内没有记录该库的上游与许可 | unknown |
| `assets/dict/syllable_frequency.tsv` | tools/dictionary：Unicode Unihan 16.0.0 的 kHanyuPinlu 读音频次 | Unicode-3.0 |
| `assets/dict/wubi86.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; sources/wubi/wubi86-jidian.txt@852e74d042b9, sources/wubi/wubi86-supplement.txt@c3bf7b99bfda | Apache-2.0 AND GPL-3.0 |
| `assets/dict/wubi98.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; sources/wubi/wubi98.txt@1b5a4c22edda, sources/wubi/wubi98-fcitx.txt@608fff32eb69, sources/wubi/wubi98-supplement.txt@3794dccc9d93 | GPL-3.0 AND GPL-3.0-or-later AND Unlicense |
| `assets/dict/wubixsj.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; sources/wubi/wubixsj-byujiang.txt@0c668f59b13b, sources/wubi/wubixsj-supplement.txt@af36fdfaebd2 | GPL-3.0 |
| `assets/dict/zhuyin.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; sources/zhuyin/mcbopomofo-supplement.txt@6f299a0bb4e5, sources/zhuyin/phrase.occ@dcd11597090b, sources/zhuyin/tsi.csv@c889a1ac3ae1, sources/zhuyin/word.csv@da55b8e599c1 | BSD AND LGPL-2.1-or-later AND MIT |
| `assets/helpcode/NOTICE-jiajia.md` | 随码表一起带入的说明文件；仓内没有记录这份文字本身的许可 | unknown |
| `assets/helpcode/NOTICE.md` | 随码表一起带入的说明文件；仓内没有记录这份文字本身的许可 | unknown |
| `assets/helpcode/jiajia.txt` | app/src/main/assets/helpcode/NOTICE-jiajia.md：部分条目来自商业软件安装包，未获再分发授权 | unknown |
| `assets/helpcode/lantian.txt` | app/src/main/assets/helpcode/NOTICE.md：没有任何一项拿到明确的再分发授权 | unknown |
| `assets/helpcode/shouyou2_0.txt` | app/src/main/assets/helpcode/NOTICE.md：没有任何一项拿到明确的再分发授权 | unknown |
| `assets/helpcode/shouyouplus.txt` | app/src/main/assets/helpcode/NOTICE.md：没有任何一项拿到明确的再分发授权 | unknown |
| `assets/helpcode/xiaohe.txt` | app/src/main/assets/helpcode/NOTICE.md：没有任何一项拿到明确的再分发授权 | unknown |
| `assets/helpcode/ziranma.txt` | app/src/main/assets/helpcode/NOTICE.md：没有任何一项拿到明确的再分发授权 | unknown |
| `assets/opencc/CJK_Compatibility_Ideographs.txt` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 data/dictionary/CJK_Compatibility_Ideographs.txt，原样收录 | Apache-2.0 |
| `assets/opencc/HKVariants.txt` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 data/dictionary/HKVariants.txt，原样收录 | Apache-2.0 |
| `assets/opencc/HKVariantsPhrases.txt` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 data/dictionary/HKVariantsPhrases.txt，原样收录 | Apache-2.0 |
| `assets/opencc/LICENSE` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 LICENSE，原样收录 | Apache-2.0 |
| `assets/opencc/STCharacters.txt` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 data/dictionary/STCharacters.txt，原样收录 | Apache-2.0 |
| `assets/opencc/STPhrases.txt` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 data/dictionary/STPhrases.txt，原样收录 | Apache-2.0 |
| `assets/opencc/STPhrases_GeneratedFromRegionalPhrases.txt` | tools/gen_opencc_tables.py 用 OpenCC 025f371dc76b598d77384fbdab90c937471844d8 的 HKPhrases.txt、TWPhrases.txt、TSPhrases.txt、TSCharacters.txt 生成 | Apache-2.0 |
| `assets/opencc/TSCharacters.txt` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 data/dictionary/TSCharacters.txt，原样收录 | Apache-2.0 |
| `assets/opencc/TWVariants.txt` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 data/dictionary/TWVariants.txt，原样收录 | Apache-2.0 |
| `assets/opencc/TWVariantsPhrases.txt` | https://github.com/BYVoid/OpenCC 提交 025f371dc76b598d77384fbdab90c937471844d8 的 data/dictionary/TWVariantsPhrases.txt，原样收录 | Apache-2.0 |
| `res/font/noto_sans_sc_medium.ttf` | NOTICE.md 与 tools/subset_font.py：Google Fonts 的 Noto Sans SC 子集 | OFL-1.1 |
| `res/font/noto_sans_sc_regular.ttf` | NOTICE.md 与 tools/subset_font.py：Google Fonts 的 Noto Sans SC 子集 | OFL-1.1 |

## 编进安装包的第三方源码

| 源码 | 来源与版本 | 许可 |
|---|---|---|
| `engine/src/handwriting/zinnia/` | https://github.com/taku910/zinnia 提交 `581faa8f6f15e4a7b21964be3a5ec36265c80e5b` 的识别部分，改动见同目录 `UPSTREAM.md` | BSD-3-Clause，全文在同目录 `COPYING` 与根目录 `NOTICE.md` |

手写模型不进安装包，来源与许可见 [手写识别](features/handwriting.md)。

`tools/dictionary/handwriting_latin/` 只在开发机上用，不进安装包：`futural.jhf` 来自 https://github.com/kamalmostafa/hershey-fonts 提交 `1356bf2f83d380fcef68c887e88675eb9d445d86`（SHA-256 `4958a1d06ea04709feb530deaab53d1efa1285d0d3e92a4a3edd74d279871ced`，条款见同目录 `HERSHEY.txt`），`upstream/` 是 Zinnia 的训练部分（BSD-3-Clause，见其中 `UPSTREAM.md`）。

## 许可不明的资源

`unknown` 表示仓库里查不到能确定许可的依据。`max_unknown` 是这类条目的上限，只许调低：新资源要先查清来源和许可。对外分发前要逐项确认或移除，辅助码表的限制见 [helpcode/NOTICE.md](../app/src/main/assets/helpcode/NOTICE.md)。

## 重建

| 资源 | 命令 |
|---|---|
| 词库（`.msd` 与 `syllable_frequency.tsv`） | `python3 tools/dictionary/fetch.py` 后 `python3 tools/dictionary/build.py --seed <msime-seed-dicts> --out <仓外目录>`，把随包的文件拷进 `app/src/main/assets/dict/`，再用 `python3 tools/dictionary/verify_bundled.py --out <仓外目录>` 比对；理由见[决策记录](../.agents/notes/implemented/data-config/词库由脚本从锁定来源生成.md) |
| 按需下载的专业词库（`pack-*.msd`） | `python3 tools/dictionary/packs.py --seed <msime-seed-dicts> --out <仓外目录>`。按目录分为 disciplines（专业类与高职专科）、works（影视书籍动漫）、places-brands（品牌与地理）、names（人名）四包；种子里的权重一律换成 10（种子权重取自没有许可记录的拼音基础词库）。不收：`人类/通用`、`其他`、`自媒体`（词或权重取自许可不明的来源）、`学校`（校名名单与网页抄录，没有许可声明） |
| `NOTICE.md` 的词库署名段 | `python3 tools/dictionary/notice.py`，从 `contracts/assets.toml` 的 `credits` 生成；关于页读同一份登记表 |
| 表情、颜文字、符号表 | `python3 tools/build_dict.py <MSIME-Windows/MetasequoiaImeDict/out> <临时目录>`，只取其中的 `.tsv` |
| 字体子集 | `pip install fonttools` 后 `python3 tools/subset_font.py`。GB2312 以外由系统字体回退，拆字表不进子集 |
| `assets/opencc/` 的简繁词表与许可证 | `python3 tools/gen_opencc_tables.py`：按脚本里固定的提交号下载，逐个核对 SHA256 |
| 辅助码表 | 仓内没有生成脚本 |
| 整句语言模型 `sc.lm`（不随包，由用户下载或导入） | `python3 tools/dictionary/build_language_model.py sc.lm`；需要 `cmake`、`tar`、`zstd`，源语料是 libime 的 `lm_sc.arpa`（LGPL-2.1-or-later），版本与 SHA256 写在脚本里 |

## 可选资源：整句语言模型

不随安装包，没装时整句按启发式打分。可在应用里下载，地址是 [chinese-ime-lm](https://github.com/metasequoiaime/chinese-ime-lm) 发布标签 `language-model-libime-20260629` 的附件 `sc.lm`；也可以从文件导入。

| 项 | 值 |
|---|---|
| 文件名 | `sc.lm` |
| 体积 | 34736327 字节 |
| SHA-256 | `3588b3942c8fd62e1a6bd3bae8c7cadc0faf928c175b245224ed475862218387` |
| 来源 | libime 发布的 `lm_sc.arpa-20260629.tar.zst`（SHA-256 `06808333b9173e5374cf2cb5afc12d08f5625bf9abb536489cac376fc05f2e7f`），经 KenLM `build_binary -s -a 22 -q 4 trie` 转换 |
| 许可 | LGPL-2.1-or-later |
| 生成命令 | `python3 tools/dictionary/build_language_model.py sc.lm` |

体积与 SHA-256 来自一次生成（Ubuntu x86_64），没有做过两次生成的逐字比对。

## 可选资源：键盘档神经模型

不随安装包，没装时没有神经整句行，也不按前文重排候选。可在应用里下载，地址是下表发布标签的附件；也可以从文件导入。

| 项 | 值 |
|---|---|
| 文件名 | `rerank-6x256.safetensors` |
| 体积 | 8420392 字节 |
| SHA-256 | `6582643f0aa6f28d07717d752b20adf09f92ae240c6813bc48e35c016df64dfe` |
| 来源 | [chinese-ime-lm](https://github.com/metasequoiaime/chinese-ime-lm) 提交 `8c01c255e6fd87fc3d65d9517248561bb4a831a1`，发布标签 `rerank-v2-safetensors` 的附件 |
| 许可 | Apache-2.0；训练语料署名在文件的 `attribution` 字段 |

代码分在各层自己的 `neural` 目录，整件拿掉的步骤见 `docs/architecture.md`〈神经模型〉。

`tests/neural/reference_scores.h` 是参考实现的输出：在固定提交的 `reference/` 里加一个只打印 `score` 结果的示例程序，对 `tests/neural/neural_model.h` 生成的浮点与 int8 两个合成模型打分，候选与前文写在 `tests/neural/scorer_test.cpp`，容差 2e-4。模型文件换格式或测试用的生成器改动后要照样重做。

## 改资源

换文件后把登记表里的 `sha256` 改成检查给出的值，同时核对来源和许可。新增文件先取得 issue 的批准，再登记。

## 按需下载的资源

不随包发布，清单在 `app/src/main/java/app/msime/android/resources/ResourceCatalog.kt`（名称、体积、地址、SHA256、许可与署名），由 `resources` 模块下载、导入、删除，装在应用的 `noBackupFilesDir/resources/`。日语词典、英文短语词库与英文手写模型从本仓的发布标签 `resources-v1` 下载，也可以从文件导入。英文短语词库由 `tools/dictionary/build.py` 生成（`english_phrases.msd`），导入后引擎在英文状态读它。四个专业词库包（`pack-*.msd`，学科专业、影视书籍动漫、品牌与地名、人名）由 `tools/dictionary/packs.py` 生成，没有托管地址、引擎还不读取，可选资源页也不列它们。

## 笔画数据

九宫格笔画筛选没有做（[features/nine-key.md](features/nine-key.md) 4.16）：没有许可明确的笔画数据，数据没有随包，也没有登记下载条目。需要的数据是每个字的笔顺，分横、竖、撇、点、折五类。

2026-12-25 核过候选来源 [rime-stroke](https://github.com/rime/rime-stroke)（提交 `f82e1d854e8bed022a743e6bbdeb798b6193ce07`），结论是来源有一部分说不清，不登记。

仓库的 `LICENSE` 是 GNU LGPL 第 3 版。`AUTHORS` 原文：

> 四季的風, 雪齋 <leoyoontsaw@gmail.com>, Kunki Chou <cokunhui@gmail.com> : (LGPL)
> redistributed under LGPL after the licensing statement of CNS11643 database:
> http://www.cns11643.gov.tw/AIDB/copyright.do
>
> 宋天 (http://soongsky.com/) : (LGPL)

`stroke.dict.yaml` 文件头原文：

> 主碼表源自行政院國家發展委員會，CNS11643中文標準交換碼全字庫網站，http://www.cns11643.gov.tw。
> 由 Kunki Chou 整理
>
> 附碼表源自北大中文論壇
> 由孙海峰, 徐孟罗, 唐捺之, 谢振斌諸君整理
>
> 超集擴充數據（至 Ext J）來自宋天

- 主码表来源清楚。[全字库的授权说明](https://www.cns11643.gov.tw/pageView.jsp?ID=59)写明资料按《政府資料開放授權條款-第1版》授权，原文「本網站以無償及非專屬授權方式授權使用者得不限時間及地域，重製、編輯、公開傳輸或為其他利用方式，開發各種產品或服務」，要求「應以適當方式註明字型、資料、元件或程式之來源出處」。[data.gov.tw 的数据集页](https://data.gov.tw/dataset/5961)列出的属性资料里有笔顺。
- 附码表来自论坛，仓库里没有这几位整理者的授权声明。

可走的路是只从全字库的官方资料生成笔顺表并署名「數位發展部，CNS11643中文標準交換碼全字庫網站」。这需要生成脚本和托管地址，地址等所有者定。

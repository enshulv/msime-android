# 随包资源

管辖代码：`contracts/assets.toml`、`contracts/dependencies.toml`

登记表是 [contracts/assets.toml](../contracts/assets.toml)：`app/src/main/assets/` 与 `app/src/main/res/font/` 下的每个文件一段，记 SHA256、来源、许可。`tools/check.py` 比对登记表和实际文件。

<!-- 不在本仓：stroke.dict.yaml -->

## 来源与许可

| 文件 | 来源依据 | 许可 |
|---|---|---|
| `assets/dict/emoji.tsv` | 中文关键词取自 rime-ice 的 others/emoji-map.txt，英文名称取自 Unicode emoji-test.txt 与 CLDR，读音取自 python-pinyin 与 pinyin-data；改动：整理成表情表后由 tools/build_dict.py 导出成按键查表情的 TSV。按内容核对，当年取用的确切上游提交没有记录 | GPL-3.0 AND Unicode-3.0 AND MIT |
| `assets/dict/emoji_catalog.tsv` | 表情码位来自 Unicode；改动：tools/build_dict.py 只导出表情、分类、次序。分类与次序的原始出处没有查到 | Unicode-3.0 |
| `assets/dict/chinese_gloss.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; tools/dictionary/chinese_gloss_words.tsv@97e5f219bef6, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/ecdict.csv@1a6947e04785, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/LICENSE@f8552dd246f6 | GPL-3.0-only AND MIT |
| `assets/dict/english_gloss.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; tools/dictionary/english_gloss_words.tsv@a163f678629d, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/ecdict.csv@1a6947e04785, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/LICENSE@f8552dd246f6, sources/english/scowl-words.txt@14abbd44db14, https://downloads.sourceforge.net/wordlist/scowl-2020.12.07.tar.gz@5587667caa20 | GPL-3.0-only AND MIT AND SCOWL |
| `assets/dict/english_phonetics.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; https://raw.githubusercontent.com/cmusphinx/cmudict/74790861f652b15e4ac49015a90074ad62a27690/cmudict.dict@81917843c7f4, https://raw.githubusercontent.com/cmusphinx/cmudict/74790861f652b15e4ac49015a90074ad62a27690/LICENSE@bd4ce8e44170, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/ecdict.csv@1a6947e04785, https://raw.githubusercontent.com/skywind3000/ECDICT/bc015ed2e24a7abef49fc6dbbb7fe32c1dadaf8b/LICENSE@f8552dd246f6, sources/english/scowl-words.txt@14abbd44db14, https://downloads.sourceforge.net/wordlist/scowl-2020.12.07.tar.gz@5587667caa20 | BSD-2-Clause AND MIT AND SCOWL |
| `assets/dict/english.msd` | rime-ice 英文词表、SCOWL 与 msime-dictionary 人工词条，经 tools/build_dict.py 与 tools/dictionary/convert.py 打包。词频数值取自 Google 1/3 million 词频表（norvig.com/ngrams），这份词频数据没有查到再分发授权 | GPL-3.0 AND SCOWL |
| `assets/dict/kaomoji.tsv` | aoguai/rime_kaomoji_dict 的颜文字表；改动：整理后由 tools/build_dict.py 导出成按键查颜文字的 TSV。按内容核对，当年取用的确切上游提交没有记录 | MIT |
| `assets/dict/letters.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; https://raw.githubusercontent.com/amzxyz/rime_wanxiang/0ea19e29e4d6db65727bb934376adb6ca90e7246/LICENSE@9e5f1b3c610b, https://raw.githubusercontent.com/amzxyz/rime_wanxiang/0ea19e29e4d6db65727bb934376adb6ca90e7246/dicts/mixed.dict.yaml@7ec2f90c4ee9 | CC-BY-4.0 |
| `assets/dict/pinyin.msd` | `tools/dictionary/` 从锁定来源生成（逐个来源与提交见 `contracts/assets.toml`）：msime-seed-dicts 的人工词条、万象与雾凇的词库；改动：读音去声调、ü 记作 v、合并、按权重截取。按以前发布的版本核对，有 1,586 条中文词在万象与雾凇的上游原件里查不到，来历没有查清 | CC-BY-4.0 AND GPL-3.0 |
| `assets/dict/radical.tsv` | tools/build_mode_tables.py：kfcd/chaizi 的部件表、mozillazg/pinyin-data 的读音，字频取本仓拼音词库 | CC-BY-3.0 AND MIT |
| `assets/dict/sensitive_words.txt` | 本项目自写，只影响九宫格首页的排位（features/nine-key.md 4.10 第 7 步），不删词 | GPL-3.0-only |
| `assets/dict/symbol_codes.tsv` | tools/build_mode_tables.py：msime-seed-dicts 的 sources/symbols/（万象符号表、typst/codex 符号名、symbol-names.tsv） | CC-BY-4.0 AND LGPL-3.0-only AND Apache-2.0 AND MPL-2.0 |
| `assets/dict/symbols.tsv` | amzxyz/rime-wanxiang v18.0.16（提交 7ab73ee）的 wanxiang_symbols.yaml，最初部分来自 rime/rime-prelude；改动：只取符号分组、剔除显示不出的字符、换成按拼音取键、加一行「￥」 | CC-BY-4.0 AND LGPL-3.0-only |
| `assets/dict/syllable_frequency.tsv` | tools/dictionary：Unicode Unihan 16.0.0 的 kHanyuPinlu 读音频次 | Unicode-3.0 |
| `assets/dict/wubi86.msd` | KyleBing/rime-wubi86-jidian（按内容核对到提交 28f19e3，取用时 Apache-2.0）与 msime-dictionary 生成的补充词组表；改动：msime-dictionary 修订了上游 6 处，再按编码截取、打包 | Apache-2.0 AND GPL-3.0 |
| `assets/dict/wubi98.msd` | yanhuacuo/98wubi-tables（按内容核对到提交 6b8b6fb）与 Unicode Unihan 16.0.0；改动：按编码截取、打包，并从同一份原表补进《通用规范汉字表》一级字缺的编码 | Unicode-3.0 AND Unlicense |
| `assets/dict/wubixsj.msd` | 单字编码取自 byujiang/wubi06_rime（提交 fc1cedb；仓库标 GPL-3.0，由转载者给出），词组由 msime-dictionary 生成；GPL-3.0 许可由转载者给出，没有查到单字编码原作者的许可声明 | GPL-3.0 |
| `assets/dict/zhuyin.msd` | tools/dictionary; msime-seed-dicts c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e; sources/zhuyin/mcbopomofo-supplement.txt@6f299a0bb4e5, sources/zhuyin/phrase.occ@dcd11597090b, sources/zhuyin/tsi.csv@c889a1ac3ae1, sources/zhuyin/word.csv@da55b8e599c1 | BSD AND LGPL-2.1-or-later AND MIT |
| `assets/helpcode/shouyou2_0.txt` | amzxyz/rime-wanxiang `5d9b3a973c` 的 `custom/aux_code.csv`「首右」列，经 `tools/dictionary/helpcode.py` 生成，作过修改（含裁去未收的字） | CC-BY-4.0 |
| `assets/helpcode/xiaohe.txt` | amzxyz/rime-wanxiang `5d9b3a973c` 的 `custom/aux_code.csv`「野鹤」列，经 `tools/dictionary/helpcode.py` 生成，作过修改（含裁去未收的字） | CC-BY-4.0 |
| `assets/helpcode/ziranma.txt` | amzxyz/rime-wanxiang `5d9b3a973c` 的 `custom/aux_code.csv`「自然码」列，经 `tools/dictionary/helpcode.py` 生成，作过修改（含裁去未收的字） | CC-BY-4.0 |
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
| `res/font/figtree_medium.ttf` | google/fonts 提交 979fa3c1cbe8271f2e435dc57a78d35e46944159 的 ofl/figtree/Figtree[wght].ttf（SHA256 26ad3db9b31ff7dde67a91ff515d022d2f495cd506590699cf264f0bfe6fb714），取 500 字重，只留 ASCII 与 Latin-1 | OFL-1.1 |
| `res/font/figtree_regular.ttf` | google/fonts 提交 979fa3c1cbe8271f2e435dc57a78d35e46944159 的 ofl/figtree/Figtree[wght].ttf（SHA256 26ad3db9b31ff7dde67a91ff515d022d2f495cd506590699cf264f0bfe6fb714），取 400 字重，只留 ASCII 与 Latin-1 | OFL-1.1 |
| `res/font/noto_sans_sc_medium.ttf` | NOTICE.md 与 tools/subset_font.py：Google Fonts 的 Noto Sans SC 子集 | OFL-1.1 |
| `res/font/noto_sans_sc_regular.ttf` | NOTICE.md 与 tools/subset_font.py：Google Fonts 的 Noto Sans SC 子集 | OFL-1.1 |

## 编进安装包的第三方源码

| 源码 | 来源与版本 | 许可 |
|---|---|---|
| `engine/src/handwriting/zinnia/` | https://github.com/taku910/zinnia 提交 `581faa8f6f15e4a7b21964be3a5ec36265c80e5b` 的识别部分，改动见同目录 `UPSTREAM.md` | BSD-3-Clause，全文在同目录 `COPYING` 与根目录 `NOTICE.md` |

手写模型不进安装包，来源与许可见 [手写识别](features/handwriting.md)。

`tools/dictionary/handwriting_latin/` 只在开发机上用，不进安装包：`futural.jhf` 来自 https://github.com/kamalmostafa/hershey-fonts 提交 `1356bf2f83d380fcef68c887e88675eb9d445d86`（SHA-256 `4958a1d06ea04709feb530deaab53d1efa1285d0d3e92a4a3edd74d279871ced`，条款见同目录 `HERSHEY.txt`），`upstream/` 是 Zinnia 的训练部分（BSD-3-Clause，见其中 `UPSTREAM.md`）。

## 许可不明的资源

`unknown` 表示仓库里查不到能确定许可的依据。`max_unknown` 是这类条目的上限，只许调低：新资源要先查清来源和许可。对外分发前要逐项确认或移除。

## 重建

| 资源 | 命令 |
|---|---|
| 词库（`.msd` 与 `syllable_frequency.tsv`） | `python3 tools/dictionary/fetch.py` 后 `python3 tools/dictionary/build.py --seed <msime-seed-dicts> --out <仓外目录>`，把随包的文件拷进 `app/src/main/assets/dict/`，再用 `python3 tools/dictionary/verify_bundled.py --out <仓外目录>` 比对；理由见[决策记录](../.agents/notes/implemented/data-config/词库由脚本从锁定来源生成.md)。英文、86 与新世纪五笔词库是旧版导出的文件，不由这条命令生成，拷贝时不要覆盖它们，比对时也不比它们；它们的内容由 `tools/dictionary/tests/test_content.py` 守住。`pinyin.msd` 由这条命令按全量生成；`wubi98.msd` 是旧版那份加上《通用规范汉字表》一级字缺的编码。 |
| 按需下载的专业词库（`pack-*.msd`） | `python3 tools/dictionary/packs.py --seed <msime-seed-dicts> --out <仓外目录>`。按目录分为 disciplines（专业类与高职专科）、works（影视书籍动漫）、places-brands（品牌与地理）、names（人名）四包；种子里的权重一律换成 10（种子权重取自没有许可记录的拼音基础词库）。不收：`人类/通用`、`其他`、`自媒体`（词或权重取自许可不明的来源）、`学校`（校名名单与网页抄录，没有许可声明） |
| `NOTICE.md` 的词库署名段 | `python3 tools/dictionary/notice.py`，从 `contracts/assets.toml` 的 `credits` 生成；关于页读同一份登记表 |
| 表情、颜文字、符号表 | `python3 tools/build_dict.py <MSIME-Windows/MetasequoiaImeDict/out> <临时目录>`，只取其中的 `.tsv` |
| 字体子集 | `pip install fonttools` 后 `python3 tools/subset_font.py`。GB2312 以外由系统字体回退，拆字表不进子集 |
| 按键字母字体（Figtree） | 从上表记录的提交下载 `Figtree[wght].ttf`，用 fontTools 的 `varLib.instancer` 取 400、500 两个字重，`subset` 只留 U+0020 到 U+007E 与 U+00A0 到 U+00FF（除 U+00B7） |
| `assets/opencc/` 的简繁词表与许可证 | `python3 tools/gen_opencc_tables.py`：按脚本里固定的提交号下载，逐个核对 SHA256 |
| 辅助码表 | 下载锁定提交的 `aux_code.csv` 后 `python3 tools/dictionary/helpcode.py <aux_code.csv>`，写入 `app/src/main/assets/helpcode/` |
| 随包语言模型的裁剪档（可换到 `assets/model/sc.lm`） | `python3 tools/dictionary/build_language_model.py --tier small\|medium <输出>`：源语料同下一行；只留随包 `pinyin.msd` 里有的词（单字全留），n 元组按丢掉后相对熵增加最少的顺序裁剪并重算回退权重。`small` 是二元、量化 5 位，约 5 MB；`medium` 是三元、量化 7 位，约 23 MB；各档的词数与条数写在脚本里。换了 `pinyin.msd` 要重新生成。换档时把生成的文件放成 `sc.lm`，更新 `sc.lm.sha256` 与登记表里的两个校验值 |
| 整句语言模型 `sc.lm`（随包在 `assets/model/`，另可下载或导入） | `python3 tools/dictionary/build_language_model.py sc.lm`；需要 `cmake`、`tar`、`zstd`，源语料是 libime 的 `lm_sc.arpa`（LGPL-2.1-or-later），版本与 SHA256 写在脚本里 |

## 可选资源：整句语言模型

安装包带一份（`assets/model/sc.lm`，旁边的 `sc.lm.sha256` 是它的校验值，换模型时两个文件一起换），键盘首次启动在后台解到 `noBackupFilesDir/shipped-model/`，解出前、解不出（空间不够、内容对不上）和不带模型文件的构建都按没有模型处理。用户下载或导入的模型优先于随包的。也可在应用里下载，地址是 [chinese-ime-lm](https://github.com/metasequoiaime/chinese-ime-lm) 发布标签 `language-model-libime-20260629` 的附件 `sc.lm`；也可以从文件导入。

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

## 安装包体积与启动耗时

安装包上限写在 `contracts/package.toml`，是设定时的调试包大小加约一成。CI 的 `android` 任务在打包后跑 `tools/apk_size.py`，超出时失败并列出包里最大的几项。确实需要变大时改上限，改动单独成一笔提交。

启动耗时不设闸门：共用的构建机器上快慢不稳，会误报。目标是冒烟用的模拟器上首页冷启动在 2 秒以内；量法是强行停止应用后执行 `am start -W`，读 `TotalTime`。冒烟脚本每次打印这一行。实测一次 1063 ms（合入 #94 时的冒烟，GitHub 共用机器上的模拟器）。

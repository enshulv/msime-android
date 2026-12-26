# 随包资源

管辖代码：`contracts/assets.toml`、`contracts/dependencies.toml`

登记表是 [contracts/assets.toml](../contracts/assets.toml)：`app/src/main/assets/` 与 `app/src/main/res/font/` 下的每个文件一段，记 SHA256、来源、许可。`tools/check.py` 比对登记表和实际文件。

## 来源与许可

| 文件 | 来源依据 | 许可 |
|---|---|---|
| `assets/dict/emoji.tsv` | tools/build_dict.py 的 export_local_tables（从 MSIME-Windows 的 others.db 导出）；仓内没有记录该库的上游与许可 | unknown |
| `assets/dict/emoji_catalog.tsv` | tools/build_dict.py 的 export_local_tables（从 MSIME-Windows 的 others.db 导出）；仓内没有记录该库的上游与许可 | unknown |
| `assets/dict/english.msd` | tools/build_dict.py（从 MSIME-Windows 的 SQLite 词库导出）；README.md 写明各上游词库保留各自许可，仓内没有记录本文件由哪些上游构成；再经 tools/dictionary/convert.py 换成打包格式，内容不变 | unknown |
| `assets/dict/kaomoji.tsv` | tools/build_dict.py 的 export_local_tables（从 MSIME-Windows 的 others.db 导出）；仓内没有记录该库的上游与许可 | unknown |
| `assets/dict/pinyin.msd` | tools/build_dict.py（从 MSIME-Windows 的 SQLite 词库导出）；README.md 写明各上游词库保留各自许可，仓内没有记录本文件由哪些上游构成；再经 tools/dictionary/convert.py 换成打包格式，内容不变 | unknown |
| `assets/dict/radical.tsv` | tools/build_mode_tables.py：kfcd/chaizi 的部件表、mozillazg/pinyin-data 的读音，字频取本仓 pinyin.msd | CC-BY-3.0 AND MIT |
| `assets/dict/symbol_codes.tsv` | tools/build_mode_tables.py：msime-seed-dicts 的 sources/symbols/（万象符号表、typst/codex 符号名、symbol-names.tsv） | CC-BY-4.0 AND LGPL-3.0-only AND Apache-2.0 AND MPL-2.0 |
| `assets/dict/symbols.tsv` | tools/build_dict.py 的 export_local_tables（从 MSIME-Windows 的 others.db 导出）；仓内没有记录该库的上游与许可 | unknown |
| `assets/dict/wubi86.msd` | tools/build_dict.py（从 MSIME-Windows 的 SQLite 词库导出）；README.md 写明各上游词库保留各自许可，仓内没有记录本文件由哪些上游构成；再经 tools/dictionary/convert.py 换成打包格式，内容不变 | unknown |
| `assets/dict/wubi98.msd` | tools/build_dict.py（从 MSIME-Windows 的 SQLite 词库导出）；README.md 写明各上游词库保留各自许可，仓内没有记录本文件由哪些上游构成；再经 tools/dictionary/convert.py 换成打包格式，内容不变 | unknown |
| `assets/dict/wubixsj.msd` | tools/build_dict.py（从 MSIME-Windows 的 SQLite 词库导出）；README.md 写明各上游词库保留各自许可，仓内没有记录本文件由哪些上游构成；再经 tools/dictionary/convert.py 换成打包格式，内容不变 | unknown |
| `assets/dict/zhuyin.msd` | tools/build_dict.py（从 MSIME-Windows 的 SQLite 词库导出）；README.md 写明各上游词库保留各自许可，仓内没有记录本文件由哪些上游构成；再经 tools/dictionary/convert.py 换成打包格式，内容不变 | unknown |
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

## 许可不明的资源

`unknown` 表示仓库里查不到能确定许可的依据。`max_unknown` 是这类条目的上限，只许调低：新资源要先查清来源和许可。对外分发前要逐项确认或移除，辅助码表的限制见 [helpcode/NOTICE.md](../app/src/main/assets/helpcode/NOTICE.md)。

## 重建

| 资源 | 命令 |
|---|---|
| 词库与表情、颜文字、符号表 | `python3 tools/build_dict.py <MSIME-Windows/MetasequoiaImeDict/out> app/src/main/assets/dict`，步骤见根目录 `README.md`〈构建〉 |
| 日语词典（按需下载，不随包） | `python3 tools/build_japanese.py fetch <缓存目录>` 后 `python3 tools/build_japanese.py build <缓存目录> japanese.dat --pinned`，上游固定在 Mozc 提交 `9fbd649`，逐个文件核对 SHA256 |
| 拆字表、符号编码表 | `python3 tools/build_mode_tables.py --cache <缓存目录>`，上游按固定提交下载并核对 SHA256 |
| 字体子集 | `pip install fonttools` 后 `python3 tools/subset_font.py` |
| `assets/opencc/` 的简繁词表与许可证 | `python3 tools/gen_opencc_tables.py`：按脚本里固定的提交号下载，逐个核对 SHA256 |
| 辅助码表 | 仓内没有生成脚本 |

## 改资源

换文件后把登记表里的 `sha256` 改成检查给出的值，同时核对来源和许可。新增文件先取得 issue 的批准，再登记。

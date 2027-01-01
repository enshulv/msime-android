# 开源协议与致谢 / Licenses & Acknowledgements

<!-- 不在本仓：data/theme/Theme.kt ThemePreset.kt ThemePrefs.kt data/InputFeedbacks.kt input/popup/PopupComponent.kt PopupEntryUi.kt PopupKeyboardUi.kt PopupMenuUi.kt -->
<!-- 不在本仓：PopupPreset.kt input/keyboard/KeyView.kt CustomGestureView.kt KeyDef.kt KeyDefPreset.kt SwipeSymbolDirection.kt input/candidates/horizontal/HorizontalCandidateComponent.kt CandidateItemUi.kt -->
<!-- 不在本仓：input/candidates/expanded/ExpandedCandidateLayout.kt GridPagingCandidateViewAdapter.kt window/GridExpandedCandidateWindow.kt input/picker/PickerLayout.kt PickerTabsUi.kt PickerPaginationUi.kt PickerPageUi.kt PickerWindow.kt -->
<!-- 不在本仓：input/clipboard/ClipboardUi.kt ClipboardEntryUi.kt ClipboardStateMachine.kt ui/main/settings/behavior/*.kt theme/ThemeSettingsFragment.kt ui/setup/SetupActivity.kt SetupFragment.kt ui/main/MainFragment.kt -->
<!-- 不在本仓：crates/client-core/src/clipboard.rs -->

水杉输入法（msime-android）整体以 **GNU General Public License v3.0（GPL-3.0-only）** 发布，
全文见仓库根目录的 `LICENSE`。第三方代码与数据按各自的许可，逐项见下。此前按 LGPL-2.1-or-later
发布的版本仍按当时的许可提供。

源文件头的 `SPDX-License-Identifier` 按两类写，没有文件头的按根目录 `LICENSE`：

- 本项目编写的文件：`GPL-3.0-only`。
- 改编自 fcitx5-android 的文件：`LGPL-2.1-or-later AND GPL-3.0-only`。上游部分的版权行、改编说明与
  LGPL-2.1-or-later 原样保留，本项目对这些文件的改动按 GPL-3.0-only 发布。整个应用按 GPL-3.0-only
  分发，依据是 LGPL-2.1 第 3 条。

## 上游致谢

### fcitx5-android

- 项目：https://github.com/fcitx5-android/fcitx5-android
- 协议：LGPL-2.1-or-later（`SPDX-License-Identifier: LGPL-2.1-or-later`）
- 版权：Copyright 2021-2026 Fcitx5 for Android Contributors
- 使用方式：**仅移植/改写其 Android 输入法壳层（UI 与交互）**，不包含其 C++/JNI 引擎、
  fcitx5 框架与词库算法。核心输入算法（音节切分、词库、整句、九宫格、双拼、五笔、注音、
  辅助码、模糊音、学习、标点策略等）均为本仓库自有 C++ 引擎实现（移植自 `../msime` 与 `../MSIME-Windows`，
  各自的许可见下）。

参考/改写的壳层模块（对应文件均带有 SPDX 版权头）：

| 本仓库文件 | fcitx5-android 参考源码 |
|---|---|
| `app/.../core/MsimeInputService.kt` | 壳层交互模型（见文件头） |
| `app/.../keyboard/KeyboardLayouts.kt` | `PopupPreset.kt` |
| `app/.../theme/ThemeManager.kt`、`app/.../skin/BuiltInTheme.kt` | `data/theme/Theme.kt`、`ThemePreset.kt`、`ThemePrefs.kt` |
| `app/.../input/InputFeedbacks.kt` | `data/InputFeedbacks.kt` |
| `app/.../keyboard/KeyPopup.kt` | `input/popup/PopupComponent.kt`、`PopupEntryUi.kt`、`PopupKeyboardUi.kt`、`PopupMenuUi.kt`、`PopupPreset.kt` |
| `app/.../keyboard/KeyboardView.kt` | `input/keyboard/KeyView.kt`、`CustomGestureView.kt`、`KeyDef.kt`、`KeyDefPreset.kt`、`SwipeSymbolDirection.kt` |
| `app/.../keyboard/CandidateView.kt` | `input/candidates/horizontal/HorizontalCandidateComponent.kt`、`CandidateItemUi.kt` |
| `app/.../keyboard/ExpandedCandidateView.kt` | `input/candidates/expanded/ExpandedCandidateLayout.kt`、`GridPagingCandidateViewAdapter.kt`、`window/GridExpandedCandidateWindow.kt` |
| `app/.../core/PanelView.kt`（选择器） | `input/picker/PickerLayout.kt`、`PickerTabsUi.kt`、`PickerPaginationUi.kt`、`PickerPageUi.kt`、`PickerWindow.kt` |
| `app/.../clipboard/ClipboardPanel.kt` | `input/clipboard/ClipboardUi.kt`、`ClipboardEntryUi.kt`、`ClipboardStateMachine.kt` |
| `app/.../settings/SettingsActivity.kt` | `ui/main/settings/behavior/*.kt`、`theme/ThemeSettingsFragment.kt` |
| `app/.../home/HomeActivity.kt` | `ui/setup/SetupActivity.kt`、`SetupFragment.kt`、`ui/main/MainFragment.kt` |

LGPL-2.1 许可证全文见 `licenses/LGPL-2.1.txt`。

### msime（自有上游项目）

- 路径：`../msime`（Rust 跨平台版，本项目作者自有）
- 许可：仓库整体 GPL-3.0-only；引擎目录 `crates/engine` 按 MPL-2.0 发布。引擎中移植自 msime 的部分来自该目录，
  该目录的许可文件没有附加 Exhibit B（「与次级许可不兼容」声明），依 MPL-2.0 第 3.3 节随本仓按 GPL-3.0 分发，
  这些部分同时仍可按 MPL-2.0 取得，全文见 `licenses/MPL-2.0.txt`。MSIME-Windows 按 GPL-3.0 发布。
- 使用方式：核心算法移植（C++ 重写），以及剪贴板历史规范化 / 固定 / 容量上限策略
  （`crates/client-core/src/clipboard.rs`）移植到 `ClipboardHistory.kt`。

### OpenCC 简繁数据

- 项目：https://github.com/BYVoid/OpenCC
- 协议：Apache-2.0，全文随包在 `app/src/main/assets/opencc/LICENSE`
- 使用方式：只带 `data/dictionary/` 的词表，不链接 OpenCC 库；固定的提交号见 `tools/gen_opencc_tables.py`。

### 快捷模式的数据表

由 `tools/build_mode_tables.py` 生成，固定的上游提交见脚本。生成时改过内容（换成拼音编码、合并、过滤、排序）。

- **拆字部件**：[kfcd/chaizi](https://github.com/kfcd/chaizi) 漢語拆字字典，© [開放詞典](http://www.kaifangcidian.com)，[CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)。
- **读音**：[mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data)，MIT，Copyright (c) 2016 mozillazg。
- **符号编码**：[amzxyz/rime-wanxiang](https://github.com/amzxyz/rime-wanxiang) 的符号表，[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)，其中源自 [rime/rime-prelude](https://github.com/rime/rime-prelude) 的部分为 LGPL-3.0；符号名来自 [typst/codex](https://github.com/typst/codex)（Apache-2.0）；中文名称表来自 [msime-seed-dicts](https://github.com/metasequoiaime/msime-seed-dicts)（MPL-2.0）。

LGPL-3.0（连同它补充的 GPL-3.0）、MPL-2.0 与 pinyin-data 的 MIT 许可全文在 `licenses/`，随安装包一起分发；Apache-2.0 全文同样在该目录。

### 词库来源与许可

下表由 `contracts/assets.toml` 生成（`python tools/dictionary/notice.py`），不要手改标记之间的内容。
各许可的版权行、授权条文与出处在随包的 `licenses/dictionary-data.txt`，GPL-3.0 全文在 `licenses/GPL-3.0.txt`，
LGPL-2.1 全文在 `licenses/LGPL-2.1.txt`，Apache-2.0 全文在 `licenses/Apache-2.0.txt`，LGPL-3.0 全文在 `licenses/LGPL-3.0.txt`。许可记为 unknown 的资源能否分发尚待仓库所有者确认。

<!-- dictionary-credits:begin -->
- CMUdict：cmusphinx/cmudict @7479086，BSD-2-Clause，Copyright (C) 1993-2015 Carnegie Mellon University
  用于：english_phonetics.msd
- ECDICT：skywind3000/ECDICT @bc015ed，MIT，Copyright (c) 2025 Linwei
  用于：chinese_gloss.msd、english_gloss.msd、english_phonetics.msd
- KyleBing/rime-wubi86-jidian（https://github.com/KyleBing/rime-wubi86-jidian），Apache-2.0；改动：修订 6 处、按编码截取
  用于：wubi86.msd
- SCOWL，Copyright 2000-2018 Kevin Atkinson。Permission to use, copy, modify, distribute, and sell any part of SCOWL, or word lists created from it, is hereby granted without fee, provided that the above copyright notice appears in all copies and that both the above copyright notice and this notice appear in supporting documentation. Kevin Atkinson makes no representations about the suitability of this database for any purpose. It is provided "as is" without express or implied warranty.
  用于：english_gloss.msd、english_phonetics.msd
- SCOWL，Copyright 2000-2026 Kevin Atkinson。Permission to use, copy, modify, distribute, and sell any part of SCOWL, or word lists created from it, is hereby granted without fee, provided that the above copyright notice appears in all copies and that both the above copyright notice and this notice appear in supporting documentation. Kevin Atkinson makes no representations about the suitability of this database for any purpose. It is provided "as is" without express or implied warranty.
  用于：english.msd、english_gloss.msd、english_phonetics.msd
- Unicode Unihan 16.0.0，Unicode License V3
  用于：syllable_frequency.tsv、wubi98.msd
- Unicode emoji-test 与 CLDR，Copyright © 1991-2026 Unicode, Inc.，Unicode License V3
  用于：emoji.tsv、emoji_catalog.tsv
- aoguai/rime_kaomoji_dict（https://github.com/aoguai/rime_kaomoji_dict），MIT，Copyright (c) 2023 aoguai
  用于：kaomoji.tsv
- iDvel/rime-ice（https://github.com/iDvel/rime-ice），GPL-3.0
  用于：emoji.tsv、english.msd
- libchewing-data @c44e81a，Copyright (c) 2025 libchewing Core Team，LGPL-2.1-or-later
  用于：zhuyin.msd
- mozillazg/python-pinyin（https://github.com/mozillazg/python-pinyin），MIT，Copyright (c) 2016 mozillazg, 闲耘
  用于：emoji.tsv
- openvanilla/McBopomofo @be6564a phrase.occ，MIT
  用于：zhuyin.msd
- openvanilla/McBopomofo @be6564a（多字词表源自 BSD 授权的 libtabe，含修改）
  用于：zhuyin.msd
- rime/rime-prelude（https://github.com/rime/rime-prelude），LGPL-3.0
  用于：symbols.tsv
- yanhuacuo/98wubi-tables（https://github.com/yanhuacuo/98wubi-tables）@6b8b6fb，Unlicense
  用于：wubi98.msd
- 万象小鹤辅助码：amzxyz/rime-wanxiang @5d9b3a9 custom/aux_code.csv（https://github.com/amzxyz/rime-wanxiang），作者 amzxyz，CC BY 4.0（https://creativecommons.org/licenses/by/4.0/）；作过修改：只保留编码，裁去未收的字。编码方案属于原作者，作者提出要求就移除
  用于：xiaohe.txt
- 万象拼音混合词库：amzxyz/rime_wanxiang @0ea19e2 dicts/mixed.dict.yaml，CC BY 4.0（https://creativecommons.org/licenses/by/4.0/）；改动：只取含字母与汉字的词，读音去声调并把字母拆开
  用于：letters.msd、pinyin.msd
- 万象拼音词库数据：amzxyz/rime-wanxiang-data @6b31773（https://github.com/amzxyz/rime-wanxiang-data），作者 amzxyz，CC BY 4.0（https://creativecommons.org/licenses/by/4.0/）；作过修改：读音去声调、ü 记作 v、合并、按权重截取
  用于：pinyin.msd
- 万象符号表：amzxyz/rime-wanxiang（https://github.com/amzxyz/rime-wanxiang），CC BY 4.0（https://creativecommons.org/licenses/by/4.0/）
  用于：symbols.tsv
- 万象自然码辅助码：amzxyz/rime-wanxiang @5d9b3a9 custom/aux_code.csv（https://github.com/amzxyz/rime-wanxiang），作者 amzxyz，CC BY 4.0（https://creativecommons.org/licenses/by/4.0/）；作过修改：只保留编码，裁去未收的字。编码方案属于原作者，作者提出要求就移除
  用于：ziranma.txt
- 万象首右 2.0 辅助码：amzxyz/rime-wanxiang @5d9b3a9 custom/aux_code.csv（https://github.com/amzxyz/rime-wanxiang），作者 amzxyz，CC BY 4.0（https://creativecommons.org/licenses/by/4.0/）；作过修改：只保留编码，裁去未收的字。编码方案属于原作者，作者提出要求就移除
  用于：shouyou2_0.txt
- 中文常用词的英文释义：本项目编写
  用于：chinese_gloss.msd
- 五笔补充词组表：metasequoiaime/msime-dictionary（https://github.com/metasequoiaime/msime-dictionary），GPL-3.0
  用于：wubi86.msd
- 人工词条 msime-seed-dicts custom/words.txt（https://github.com/metasequoiaime/msime-seed-dicts），GPL-3.0
  用于：pinyin.msd
- 新世纪五笔：单字编码取自 byujiang/wubi06_rime @fc1cedb（https://github.com/byujiang/wubi06_rime），仓库标 GPL-3.0；许可由转载者给出，没有查到原作者声明。词组由 msime-dictionary 生成，GPL-3.0
  用于：wubixsj.msd
- 英文常用词的中文释义：本项目编写
  用于：english_gloss.msd
- 雾凇拼音：iDvel/rime-ice @9e66b07、927e1cf（https://github.com/iDvel/rime-ice），作者 iDvel 与贡献者，GPL-3.0；作过修改：读音去声调、ü 记作 v、合并、按权重截取
  用于：pinyin.msd
- 雾凇自述的来源（照其词库文件头）：华宇野风系统词库、清华大学开源词库 THUOCL、现代汉语常用词表、腾讯词向量、通用规范汉字表拼音索引（维基词典）、25 亿字语料汉字字频表、简化字八股文 rime-essay-simp；参考《现代汉语词典》《通用规范汉字字典》《现代汉语规范词典》《同义词词林》《新华成语大词典》
  用于：pinyin.msd
<!-- dictionary-credits:end -->

### GPL 词库的对应源与没有查清的部分

`pinyin.msd`、`english.msd`、`wubi86.msd`、`wubixsj.msd`、`emoji.tsv` 含 GPL-3.0 来源的数据。

`pinyin.msd` 的对应源是 [metasequoiaime/msime-seed-dicts](https://github.com/metasequoiaime/msime-seed-dicts) 提交 `c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e` 的
`sources/pinyin-next/base/` 与 `custom/words.txt`，由本仓的 `tools/dictionary/build.py` 生成。其中的数据来自两家：
万象拼音词库数据（amzxyz，[rime-wanxiang-data](https://github.com/amzxyz/rime-wanxiang-data) 提交 `6b317736a8`，CC BY 4.0，全文在 `licenses/CC-BY-4.0.txt`）
与雾凇拼音（iDvel，[rime-ice](https://github.com/iDvel/rime-ice) 提交 `9e66b07`、`927e1cf`，GPL-3.0），两者都作过修改。
雾凇自述的各个来源列在下表与 `licenses/dictionary-data.txt`。
`wubi98.msd` 是以前发布版本的 90,000 条，另从 yanhuacuo/98wubi-tables 的原表补进《通用规范汉字表》一级字缺的编码。

`english.msd`、`wubi86.msd`、`wubixsj.msd` 对应的文本词表在
[metasequoiaime/msime-dictionary](https://github.com/metasequoiaime/msime-dictionary)（按内容核对所用的提交 `0c6b6be863cb47e1ab7410d6a27da691888dc015`），
文本词表要先建成 SQLite 词库（现行脚本在 MSIME-Windows 的 `scripts/dictionary_build`），之后的导出与打包脚本是本仓的 `tools/build_dict.py` 与 `tools/dictionary/convert.py`。当年打包用的确切提交没有记录，
上面的提交是按内容核对得到的，不保证逐字节重建出同一份。
`emoji.tsv` 的整理表在 [metasequoiaime/msime](https://github.com/metasequoiaime/msime) 的 `resources/dictionary-sources/emoji/`。

下面几项没有查到再分发授权或出处：

- `wubixsj.msd` 的单字编码：GPL-3.0 许可由转载者（byujiang/wubi06_rime）给出，没有查到原作者声明。
- `english.msd` 的词频数值（取自 Google 1/3 million 词频表）。
- `emoji_catalog.tsv` 的分类与次序。
- `pinyin.msd`：万象与雾凇的许可声明到汇编者这一层为止，底层语料没有逐项的授权记录。
- 按以前发布的版本核对，有 2,808 条词条（词加读音）在万象与雾凇的上游原件里查不到。其中中文 1,586 条在 `pinyin.msd` 里，含字母的 1,222 条里，`letters.msd` 没有的 29 条留在 `pinyin.msd`。

### 其他随包数据文件

- `radical.tsv`：拆字部件与读音，来源见上面「快捷模式的数据表」。
- `symbol_codes.tsv`：符号编码，来源见上面「快捷模式的数据表」。
- `sensitive_words.txt`：本项目编写。
- `noto_sans_sc_regular.ttf`、`noto_sans_sc_medium.ttf`：Noto Sans SC 子集，OFL-1.1（`licenses/OFL-1.1.txt`）。
- `figtree_regular.ttf`、`figtree_medium.ttf`：Figtree 的西文子集，OFL-1.1（`licenses/OFL-1.1.txt`）。
- `sc.lm` 与校验和 `sc.lm.sha256`：见下面「整句语言模型」。

### 日语词典数据

日语词典不随安装包分发。`tools/build_japanese.py` 从 [Mozc](https://github.com/google/mozc) 提交 `9fbd649bea4c5e99cd8ad5e487213b26a953a376` 的 `src/data/dictionary_oss/` 生成它：Mozc 按三条款 BSD 许可发布，词典数据另含 IPAdic、ICOT 与冲绳辞书的条款（该目录的 `README.txt`）。两份许可文本写进生成的 `japanese.dat`，随数据一起分发。

### Zinnia 手写识别

- 项目：https://github.com/taku910/zinnia
- 协议：BSD-3-Clause
- 使用方式：识别部分的源码编进安装包，版本与改动见 `engine/src/handwriting/zinnia/UPSTREAM.md`

```text
Copyright (c) 2005-2007, Taku Kudo
All rights reserved.

Redistribution and use in source and binary forms, with or without modification, are
permitted provided that the following conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * Neither the name of Taku Kudo nor the names of its contributors
   may be used to endorse or promote products derived from this software
   without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED
WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A
PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR
TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF
ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

### sherpa-onnx 与 ONNX Runtime（本地语音识别）

- 项目：https://github.com/k2-fsa/sherpa-onnx ，协议 Apache-2.0（全文见 `licenses/Apache-2.0.txt`）。
- ONNX Runtime：https://github.com/microsoft/onnxruntime ，MIT License，Copyright (c) Microsoft Corporation；静态链接在上面的库里。许可全文在 `licenses/MIT-onnxruntime.txt`，它自带的第三方声明在 `licenses/onnxruntime-third-party.txt`。
- 同一个原生库里还静态链接了 OpenFst、kaldifst、kaldi-decoder、kaldi-native-fbank、simple-sentencepiece、Eigen、KISS FFT、hclust-cpp、utf8proc、JSON for Modern C++ 等，版本、许可与条文在 `licenses/speech-libraries.txt`。
- 使用方式：上游发布的 `sherpa-onnx-static-link-onnxruntime-2.0.4.aar`（依赖坐标 `com.k2fsa.sherpa:sherpa-onnx-static-link-onnxruntime`），构建时下载并核对 SHA256，打进安装包；原生库只随 arm64-v8a 打包（调试包另含 x86_64），其他架构上本地语音识别不可用。
- 整包拿掉：删 `services/voice/local/SherpaRuntime.kt`、`app/build.gradle.kts` 的两行依赖与校验任务、`settings.gradle.kts` 的仓库块；应用按反射找运行库，其余语音功能照常。

### 整句语言模型（libime 语料）

- 项目：https://github.com/fcitx/libime
- 版权：© 2022-2026 CSSlayer；协议：LGPL-2.1-or-later（全文见 `licenses/LGPL-2.1.txt`，随安装包分发）
- 来源：上游发布的 `lm_sc.arpa-20260629.tar.zst`（SHA-256 `06808333b9173e5374cf2cb5afc12d08f5625bf9abb536489cac376fc05f2e7f`）
- 改动：安装包里的 `assets/model/sc.lm` 由其中的 ARPA 文本转成量化的 KenLM 二进制。体积较小的档另经裁剪：只保留随包拼音词库里有的词，按相对熵删去信息量最少的 n 元组并重算回退权重。生成脚本 `tools/dictionary/build_language_model.py`随源码提供，随包用的是哪一档见 `contracts/assets.toml` 里这个文件的来源说明

### KenLM

- 项目：https://github.com/kpu/kenlm
- 固定提交：`4cb443e60b7bf2c0ddf3c745378f76cb59e254e5`
- 协议：LGPL-2.1-or-later；上游的许可说明与 LGPL-3.0、GPL-3.0 原文留在 `engine/third_party/kenlm/` 目录下
- 使用方式：带入查询部分（`lm/`、`util/`），放在 `engine/third_party/kenlm/`，只为消除 UndefinedBehaviorSanitizer 报的对齐错误改了三个文件（2026-12-25、26）：`util/murmur_hash.cc` 读键在所有架构上都走 `memcpy`（哈希值不变），`util/bit_packing.hh` 的非对齐读写在所有架构上都走 `memcpy`，`lm/binary_format.cc` 写文件头里的计数走 `memcpy`；另带 `lm/build_binary_main.cc` 供模型生成脚本使用。
- 链接方式与替换：KenLM 从源码编译、静态链接进引擎原生库。完整源码在本仓，改动 `engine/third_party/kenlm/` 后用仓内的 Gradle 构建即可得到带自己版本 KenLM 的安装包。LGPL-2.1 全文见 `licenses/LGPL-2.1.txt`，随安装包分发。
- 其中按自身许可的部分：`util/double-conversion/`（BSD-3-Clause）、`util/integer_to_string.*`（MIT 与 BSD）、
  `util/string_piece.*`（BSD-3-Clause）、`util/murmur_hash.cc`（公有领域）；条文在 `licenses/kenlm-exceptions.txt`。

### Hershey 字形（英文手写模型的训练数据）

- 来源：https://github.com/kamalmostafa/hershey-fonts 提交 `1356bf2f83d380fcef68c887e88675eb9d445d86` 的 `hershey-fonts/futural.jhf`，只取字形数据，不用该仓库的 GPL 代码
- 使用方式：`tools/dictionary/handwriting_latin/build.py` 用字形笔画生成样本训练模型；字形与模型都不进安装包

```text
USE RESTRICTION:
	This distribution of the Hershey Fonts may be used by anyone for
	any purpose, commercial or otherwise, providing that:
		1. The following acknowledgements must be distributed with
			the font data:
			- The Hershey Fonts were originally created by Dr.
				A. V. Hershey while working at the U. S.
				National Bureau of Standards.
			- The format of the Font data in this distribution
				was originally created by
					James Hurt
					Cognition, Inc.
					900 Technology Park Drive
					Billerica, MA 01821
					(mit-eddie!ci-dandelion!hurt)
		2. The font data in this distribution may be converted into
			any other format *EXCEPT* the format distributed by
			the U.S. NTIS (which organization holds the rights
			to the distribution and use of the font data in that
			particular format). Not that anybody would really
			*want* to use their format... each point is described
			in eight bytes as "xxx yyy:", where xxx and yyy are
			the coordinate values as ASCII numbers.
```

### 打进安装包的依赖库

下列依赖随应用分发。除单独注明的以外，协议都是 Apache License 2.0，全文见 `licenses/Apache-2.0.txt`。
直接依赖登记在 `contracts/dependencies.toml`，其余是它们带进来的。

| 依赖 | 版权 |
|---|---|
| `androidx.appcompat:appcompat`，以及它和 Material Components 带进来的其他 `androidx.*` 库 | Copyright The Android Open Source Project |
| `com.google.android.material:material` | Copyright The Android Open Source Project、Google |
| `com.squareup.okhttp3:okhttp` | Copyright Square, Inc. |
| `com.squareup.okio:okio`、`com.squareup.okio:okio-jvm` | Copyright Square, Inc. |
| `org.jetbrains.kotlin:kotlin-stdlib` 及 `-common`、`-jdk7`、`-jdk8` | Copyright JetBrains s.r.o. 与 Kotlin 项目贡献者 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android`、`kotlinx-coroutines-core` | Copyright JetBrains s.r.o. 与贡献者 |
| `org.jetbrains:annotations` | Copyright JetBrains s.r.o. |
| `com.google.errorprone:error_prone_annotations` | Copyright The Error Prone Authors |
| `com.google.guava:listenablefuture` | Copyright The Guava Authors |

- OkHttp 安装包内的 `publicsuffixes.gz` 由公共后缀列表（https://publicsuffix.org/list/public_suffix_list.dat）生成，
  该列表按 Mozilla Public License 2.0（https://mozilla.org/MPL/2.0/）提供。
- C++ 标准库 libc++ 静态链接进原生库：LLVM 项目，Apache License 2.0 with LLVM Exceptions（https://llvm.org/LICENSE.txt）。

### 键盘档神经模型（chinese-ime-lm）

- 项目：https://github.com/metasequoiaime/chinese-ime-lm
- 固定提交：`8c01c255e6fd87fc3d65d9517248561bb4a831a1`
- 协议：`reference/` 参考实现与发布的权重是 Apache-2.0（全文 `licenses/Apache-2.0.txt`）。仓库其余部分是 GPL-3.0，本仓没有用。
- 使用方式：`engine/src/neural/` 里的 C++ 推理只依据 `reference/` 与发布附件的模型文件自写，没有链接上游代码。模型 `rerank-6x256.safetensors`（发布标签 `rerank-v2-safetensors`）不随安装包分发；它的训练语料署名写在文件里：C4、FineWeb-2（ODC-BY）、LCCC（MIT）与为该项目生成的 DeepSeek 合成对话。
- Apache-2.0 与 GPL-3.0 许可相容。

### Phonex（英文纠错的读音编码）

- 项目：https://github.com/Yomguithereal/talisman 的 `phonetics/phonex`，协议 MIT。
- 使用方式：改写成 C++，放在 `engine/src/lookup/phonex.cpp`，编进安装包。

```
The MIT License (MIT)

Copyright (c) 2016-2020 Guillaume Plique (Yomguithereal)

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
```

### 字体与图标

- **Noto Sans SC**：SIL Open Font License 1.1（Google / Adobe）。
- **Figtree**：SIL Open Font License 1.1，Copyright 2022 The Figtree Project Authors（https://github.com/erikdkennedy/figtree）。随包的是按键用的西文子集，不单独出售。来源 google/fonts 提交 `979fa3c1cbe8271f2e435dc57a78d35e46944159` 的 `ofl/figtree`。
- **Material Icons**：Apache License 2.0（Google）。界面图标在 `app/src/main/res/drawable/`，按路径坐标与上游图标比对后分三类。
  - 图形照原样（括号里是上游图标名）：`ic_clipboard`（content_paste）、`ic_close`、`ic_consent_needed`（error）、`ic_material_arrow_forward`、`ic_material_backspace`（Material Symbols 的 backspace 描边版）、`ic_material_shift`（Material Symbols 的 shift）、`ic_material_shift_on`（shift 实心版）、`ic_material_shift_lock`（shift_lock 实心版）、`ic_material_chevron_left`、`ic_material_chevron_right`、`ic_material_expand_more`（keyboard_arrow_down）、`ic_material_keyboard_return`、`ic_material_language`、`ic_material_mood`、`ic_material_search`、`ic_mic`、`ic_tool_dictionary`（menu_book）、`ic_tool_edit`、`ic_tool_handwriting`（brush）、`ic_tool_hide`（keyboard_hide）、`ic_tool_keyboard`、`ic_tool_one_handed`（pan_tool）、`ic_tool_one_handed_exit`（open_in_full）、`ic_tool_symbols`（emoji_symbols）。
  - 改过：`ic_tool_resize`（height 上下各加一条横线）、`ic_tool_one_handed_off`（pan_tool 改为描边轮廓并缩到九成）。
  - 设计稿新增：`ic_design_add`（add）、`ic_design_arrow_back`（arrow_back）、`ic_design_arrow_drop_down`（arrow_drop_down）、`ic_design_check`（check）、`ic_design_chevron_right`（chevron_right）、`ic_design_construction`（construction）、`ic_design_edit`（edit）、`ic_design_forum`（forum）、`ic_design_info`（info）、`ic_design_keyboard`（keyboard）、`ic_design_keyboard_alt`（keyboard_alt）、`ic_design_keyboard_command_key`（keyboard_command_key）、`ic_design_menu_book`（menu_book）、`ic_design_mic`（mic）、`ic_design_palette`（palette）、`ic_design_search`（search）、`ic_design_settings`（settings）、`ic_design_translate`（translate）、`ic_design_wand_stars`（wand_stars）、`ic_design_checkroom`（checkroom）、`ic_design_bottom_navigation`（bottom_navigation）、`ic_design_draw`（draw）、`ic_design_rate_review`（rate_review）、`ic_design_monitoring`（monitoring）、`ic_design_sync`（sync）、`ic_design_tune`（tune）、`ic_design_help`（help）、`ic_design_send`（send_fill）、`ic_design_tag`（tag）、`ic_design_drag_indicator`（drag_indicator）、`ic_design_download`（download）、`ic_design_upload`（upload）、`ic_design_close`（close）、`ic_design_refresh`（refresh）、`ic_design_check_circle_fill`（check_circle_fill）、`ic_design_more_horiz`（more_horiz）、`ic_design_network_wifi`（network_wifi），取自 Material Symbols Rounded（`../msime-design/android/src/app/icons.js`，viewBox `0 -960 960 960`）。`ic_design_logo` 是水杉应用标志，取自 `../msime-design/android/src/app/art.js`。
  - 自画或来源未查清（在比对过的上游图标里没有对上）：`ic_grid_4`、`ic_more_vertical`、`ic_tool_ai`、`ic_tool_phrases`、`ic_tool_punct`、`ic_tool_punct_latin`。
- **应用图标**（`ic_launcher`、`ic_launcher_foreground` 与对应的启动器图标、夜间版本）：不属于上述图标库，由 fanlusky 贡献到本仓（#122），按仓库贡献收录。
- **Material Color Utilities**：Apache License 2.0（Google，通过 Material Components 引入）。

### 按键音效样本

`app/src/main/assets/sounds/` 下五套按键音效（清脆键盘、打字机、气泡、8 位游戏机、木鱼）的 `.wav` 样本取自水杉输入法旧版内置的按键音效包，作者为水杉输入法，随包清单声明 CC0-1.0。

## 辅助码表

安装包带三套辅助码表，在 `app/src/main/assets/helpcode/`。三套都由 `tools/dictionary/helpcode.py` 从万象
[amzxyz/rime-wanxiang](https://github.com/amzxyz/rime-wanxiang)@`5d9b3a973c` 的 `custom/aux_code.csv` 生成，作者 amzxyz，
CC BY 4.0（全文在 `licenses/CC-BY-4.0.txt`），作过修改：只保留编码、去掉部件说明，一个字的几种编码并列，裁去未收的字（收字范围同本仓此前版本）。

| 文件 | 方案 | 取自的列 |
| --- | --- | --- |
| `ziranma.txt` | 自然码 | 「自然码」 |
| `xiaohe.txt` | 小鹤形码 | 「野鹤」 |
| `shouyou2_0.txt` | 首右 2.0 | 「首右」 |

编码方案属于各自的原作者；作者提出要求就移除对应的表。

## 测试依赖（不进安装包）

- **JUnit 4.13.2**：Eclipse Public License 1.0。
- **Robolectric 4.13**：MIT License。

## 源码获取

完整源码在 https://github.com/metasequoiaime/msime-android 。通过安装包（APK）取得本软件时，可按 GPL-3.0 第 6 节从该地址取得对应源码，
也可以向分发者索取。

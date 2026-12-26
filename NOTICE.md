# 开源协议与致谢 / Licenses & Acknowledgements

<!-- 不在本仓：data/theme/Theme.kt ThemePreset.kt ThemePrefs.kt data/InputFeedbacks.kt input/popup/PopupComponent.kt PopupEntryUi.kt PopupKeyboardUi.kt PopupMenuUi.kt -->
<!-- 不在本仓：PopupPreset.kt input/keyboard/KeyView.kt CustomGestureView.kt KeyDef.kt KeyDefPreset.kt SwipeSymbolDirection.kt input/candidates/horizontal/HorizontalCandidateComponent.kt CandidateItemUi.kt -->
<!-- 不在本仓：input/candidates/expanded/ExpandedCandidateLayout.kt GridPagingCandidateViewAdapter.kt window/GridExpandedCandidateWindow.kt input/picker/PickerLayout.kt PickerTabsUi.kt PickerPaginationUi.kt PickerPageUi.kt PickerWindow.kt -->
<!-- 不在本仓：input/clipboard/ClipboardUi.kt ClipboardEntryUi.kt ClipboardStateMachine.kt ui/main/settings/behavior/*.kt theme/ThemeSettingsFragment.kt ui/setup/SetupActivity.kt SetupFragment.kt ui/main/MainFragment.kt -->
<!-- 不在本仓：crates/client-core/src/clipboard.rs -->

水杉输入法（msime-android）整体以 **GNU Lesser General Public License v2.1 or later
（LGPL-2.1-or-later）** 发布，见仓库根目录的 `LICENSE`。

## 上游致谢

### fcitx5-android

- 项目：https://github.com/fcitx5-android/fcitx5-android
- 协议：LGPL-2.1-or-later（`SPDX-License-Identifier: LGPL-2.1-or-later`）
- 版权：Copyright 2021-2026 Fcitx5 for Android Contributors
- 使用方式：**仅移植/改写其 Android 输入法壳层（UI 与交互）**，不包含其 C++/JNI 引擎、
  fcitx5 框架与词库算法。核心输入算法（音节切分、词库、整句、九宫格、双拼、五笔、注音、
  辅助码、模糊音、学习、标点策略等）均为本仓库自有 C++ 引擎实现（移植自 `../msime` 与
  `../MSIME-Windows`）。

参考/改写的壳层模块（对应文件均带有 SPDX 版权头）：

| 本仓库文件 | fcitx5-android 参考源码 |
|---|---|
| `app/.../theme/ThemeManager.kt` | `data/theme/Theme.kt`、`ThemePreset.kt`、`ThemePrefs.kt` |
| `app/.../input/InputFeedbacks.kt` | `data/InputFeedbacks.kt` |
| `app/.../keyboard/KeyPopup.kt` | `input/popup/PopupComponent.kt`、`PopupEntryUi.kt`、`PopupKeyboardUi.kt`、`PopupMenuUi.kt`、`PopupPreset.kt` |
| `app/.../keyboard/KeyboardView.kt` | `input/keyboard/KeyView.kt`、`CustomGestureView.kt`、`KeyDef.kt`、`KeyDefPreset.kt`、`SwipeSymbolDirection.kt` |
| `app/.../keyboard/CandidateView.kt` | `input/candidates/horizontal/HorizontalCandidateComponent.kt`、`CandidateItemUi.kt` |
| `app/.../keyboard/ExpandedCandidateView.kt` | `input/candidates/expanded/ExpandedCandidateLayout.kt`、`GridPagingCandidateViewAdapter.kt`、`window/GridExpandedCandidateWindow.kt` |
| `app/.../core/PanelView.kt`（选择器） | `input/picker/PickerLayout.kt`、`PickerTabsUi.kt`、`PickerPaginationUi.kt`、`PickerPageUi.kt`、`PickerWindow.kt` |
| `app/.../clipboard/ClipboardPanel.kt` | `input/clipboard/ClipboardUi.kt`、`ClipboardEntryUi.kt`、`ClipboardStateMachine.kt` |
| `app/.../settings/SettingsActivity.kt` | `ui/main/settings/behavior/*.kt`、`theme/ThemeSettingsFragment.kt` |
| `app/.../home/HomeActivity.kt` | `ui/setup/SetupActivity.kt`、`SetupFragment.kt`、`ui/main/MainFragment.kt` |

LGPL-2.1 许可证全文见 `LICENSE-fcitx5-android-LGPL-2.1.txt`（与 `LICENSE` 内容一致）。

### msime（自有上游项目）

- 路径：`../msime`（Rust 跨平台版，本项目作者自有）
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

### 日语词典数据

日语词典不随安装包分发。`tools/build_japanese.py` 从 [Mozc](https://github.com/google/mozc) 提交 `9fbd649bea4c5e99cd8ad5e487213b26a953a376` 的 `src/data/dictionary_oss/` 生成它：Mozc 按三条款 BSD 许可发布，词典数据另含 IPAdic、ICOT 与冲绳辞书的条款（该目录的 `README.txt`）。两份许可文本写进生成的 `japanese.dat`，随数据一起分发。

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
- **Material Icons**：Apache License 2.0（Google）。
- **Material Color Utilities**：Apache License 2.0（Google，通过 Material Components 引入）。

### OkHttp 与 Okio

- 项目：https://github.com/square/okhttp 、https://github.com/square/okio
- 协议：Apache-2.0
- 版权：Copyright Square, Inc.
- 使用方式：`com.squareup.okhttp3:okhttp:4.12.1` 作为依赖打进安装包，Okio 随它引入；联网只经 `net` 包使用。
- 包内的 `okhttp3/internal/publicsuffix/publicsuffixes.gz` 由 [Public Suffix List](https://publicsuffix.org/list/public_suffix_list.dat) 编成，按 MPL-2.0 提供，许可全文见 <https://mozilla.org/MPL/2.0/>。

### 随包程序库

- **Kotlin 标准库**：Apache License 2.0（JetBrains），<https://github.com/JetBrains/kotlin>。
- **AndroidX**（AppCompat 等）：Apache License 2.0（Google），<https://developer.android.com/jetpack/androidx>。
- **Material Components for Android**：Apache License 2.0（Google），<https://github.com/material-components/material-components-android>。

## 测试依赖（不进安装包）

- **JUnit 4.13.2**：Eclipse Public License 1.0。
- **Robolectric 4.13**：MIT License。

## 源码获取

本项目为开源软件；若你通过二进制（APK）获得本软件，可向分发者索取对应源码，
或访问项目仓库获取完整源码以遵守 LGPL-2.1 第 6 条的要求。

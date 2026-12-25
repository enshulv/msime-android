# 从 MSIME-Windows 移植功能到 msime-android

写于立项时，现状以 [architecture.md](../architecture.md) 与各规格为准。

<!-- 仓外快照：MSIME-Windows@d82203581061 本文是移植前的对照记录，不做引用核对，不当现状读 -->

> 分析基线：
> - `MSIME-Windows`：`d82203581061`（2026-12-23）
> - `msime-android`：`e560ee0d98b1`（main）
>
> 状态图例：✅ 已有可用实现 · 🟡 有基础实现，缺选项/边界/数据 · ❌ 未实现 ·
> 🚫 不应直接移植（平台专属，应做 Android 等价物或直接跳过）

## 0. 语言与 UI 约定

- UI 风格：尽可能参考 **Gboard** 与 **fcitx5-android**，必须简洁优雅；不照搬 Windows 桌面端密集设置项，
  优先复用现有键盘/候选条/面板/设置组件；新增页面需保持 Material 3 + Gboard 紧凑列表风格。


- 引擎/核心算法：**C++17**（`engine/`，主机可测）
- Android 端：**Kotlin**
- Windows C++ 源码可移植/改写为 C++17；不得把 Win32 依赖带进来

## 1. 总体结论

Windows 版功能可以分成两层：

1. **可移植的算法与数据层**（`engine/` + `server/src/{ai,cloud,conversion,english,mixed,settings 中与平台无关的部分,statistics,voice-input}`）：
   纯 C++ 逻辑，能放进 `msime-android/engine` 并在主机端跑单元测试，是移植的主力。
2. **Windows 壳层**（TSF DLL、Win32/Direct2D 窗口、托盘、悬浮工具栏、屏幕键盘、手写板绘制、DR Dict
   联动、Inno 安装器、Watchdog、签名发布）：不能照搬，只能做 Android 等价物或明确放弃。

Android 仓当前已经把**输入法可用闭环**做出来了（全拼/双拼 9 套/五笔/注音/九宫格/辅助码/简拼/整句/模糊音/
前缀补全/日文罗马音基础/标点/剪繁/Emoji/符号/颜文字/快捷短语/日期时间/V 模式/剪贴板/统计/主题/M3 设置页）。
与 Windows 的差距主要在：**深度算法（纠错、语言模型、日文完整句子、英文完整模式、字母词）、
完整设置项与候选展示、网络服务（云候选/AI/翻译/语音）、数据管理（种子词库/批量导入导出/同步）、
以及若干本地快捷模式（U/S/J/Y/R 完整行为）**。

## 2. 功能分类清单与现状

### A. 输入方案与核心引擎

| 编号 | 功能 | Windows 源码位置 | Android 现状 | 备注 |
|---|---|---|---|---|
| A1 | 全拼 / 简拼 / 混拼 / 整句 Viterbi / 前缀补全 / 模糊音 11 条 | `engine/quanpin/`, `engine/core/` | ✅ 基础完整 | 缺 `prefix_completion_min_chars`、模型门控、整句加成开关 |
| A2 | 拼音自动纠错（换位/邻键/漏键/多键 + `*` 标记） | `engine/quanpin/autocorrect_table.h`, config `[quanpin]` | ❌ | 4 个开关 + marker |
| A3 | 双拼 9 套方案 | `engine/shuangpin/shuangpin_profile.cpp` | ✅ | Windows 还支持自定义双拼 profile（`shuangpin_custom_profile.cpp`）→ 缺自定义方案 |
| A4 | 五笔 86/98/新世纪 | `engine/shuangpin`/`providers/wubi_candidate_provider.cpp` | 🟡 | 缺：五笔混拼音、编码提示、Z 模式、四码自动上屏、第五码顶屏、分版本调频 |
| A5 | 注音（大千） | `engine/zhuyin/` | 🟡 | 有键位/音节/9 万词库；缺完整转换与词库管理细节（对照 `zhuyin_conversion.cpp`） |
| A6 | 辅助码（6 套方案 + 自定义导入） | `engine/helpcode/`, `engine/direct_helpcode/`, `server/src/settings` | 🟡 | 已有全拼末尾大写筛选；缺双拼辅助码全套开关（`[helpcode]` 约 20 项）、自定义方案导入、候选显示辅助码、分页键 |
| A7 | 字母词（T恤/卡拉OK/车牌） | `engine/quanpin/latin_words.cpp`, `shuangpin/shuangpin_latin_words.cpp` | ❌ | 含：混入候选的排位规则、组句、前缀补全、车牌限制、独立管理/导入导出 |
| A8 | 日文完整输入 | `engine/japanese/`, `engine/schemes/japanese_romaji_scheme.*` | 🟡 | 已有罗马音→假名；缺：JIS 假名键位、日语词库与候选、句子/词尾/片假名补全、形态/连接代价模型、假名预编辑样式、按假名编辑、调频、日语词库管理、标点规则 |
| A9 | 英文模式完整版 | `engine/english/`, `server/src/english/` | 🟡 | 已有 6 万词 + T9；缺：40 万短语（ECDICT）、跟随大小写细节、拼写纠错、自动补空格、音标/释义、上屏空格开关、Enter 学词、独立英文模式快捷键 |
| A10 | 整句语言模型（KenLM/octagram + 神经 int8 重排 + 搭配/上下文重排） | `engine/ngram/`, `engine/neural/`, `engine/quanpin/collocation_scoring.h`, `lattice_rerank.cpp` | ❌ | 最重的一块；模型文件体积与 ARM 推理需评估（AVX2 路径不能直接用，需要 NEON/标量 fallback） |
| A11 | 用户词库（学习/调频/置顶/删除/持久化） | `engine/user_dictionary/`, `include/metasequoia/personal_dictionary.h` | 🟡 | 已有 TSV 学习与置顶；缺：5 种调频模式 + 触发次数/步长、分方案（拼音/五笔/日文）调频、journal 持久化与恢复 |
| A12 | 词库管理（全拼/五笔/英文/字母词/日语） | `server/src/settings/` 词库管理 + `server/src/dictionary-build/` | 🟡 | Android 只有快捷短语+用户词导入导出；缺分页查询/新增/编辑/删除/批量勾选删除/纯汉字自动注音/TSV 批量导入导出 |
| A13 | 种子词库（Rime/LibIME 词库导入、启停、删除） | `server/src/settings/`, 数据目录 | ❌ | 独立来源管理、去重、与个人词库分开 |

### B. 候选、混输与本地快捷模式

| 编号 | 功能 | Windows 源码位置 | Android 现状 | 备注 |
|---|---|---|---|---|
| B1 | 候选混输总开关 + 分项 | `server/src/mixed/`, `config.default.toml [general]` | 🟡 | Android 有 emoji/颜文字/日期时间/短语，但缺：总开关、英文混输最少字符数、分项开关（符号/快捷短语/日期时间）、各候选精确排位规则 |
| B2 | Emoji / 颜文字 / 符号混输 | `engine/local_modes/{emoji,kaomoji,symbol}_query.cpp` | 🟡 | 数据 TSV 已导出；缺符号混输（分组码、typst 符号名、数字读音序号、标点读音）与候选置放规则 |
| B3 | 快捷短语（K 模式 + 混入候选 + 参与调频 + 多行/长度规则） | `engine/local_modes/quick_phrase_query.cpp` | 🟡 | 有增删与基础查询；缺：批量导入导出、`\n`/`\t` 转义、多行候选 `↵`、4096 上限、参与调频后退 |
| B4 | 日期时间（T 模式 + 混入候选 + `📅日期` 菜单 + 手写日期解析） | `engine/local_modes/date_time_query.cpp` | 🟡 | 已有关键词触发；缺 T 模式（`20241225`、`2024/12/25`、`//25`、`:30` 等）、ISO 周数、日期菜单 |
| B5 | U 模式（部件拆字反查） | `engine/radical/`, `local_modes/radical_query.cpp` | ❌ | `decomposition.txt` + 反查；全拼/双拼规则 |
| B6 | S 模式（符号查询） | `local_modes/symbol_query.cpp` | ❌ | 分组码 `xl/sx/szq/jt/dw/hb...` + typst 名 + 数字 1~10 各种写法 |
| B7 | E / M 模式（独立 Emoji/颜文字检索） | `local_modes/{emoji,kaomoji}_query.cpp` | 🟡 | 面板有分类插入；缺 `Shift+E/M` 独立模式与关键词全拼/简拼/双拼/英文检索 |
| B8 | J 模式（双拼超级简拼） | `local_modes/jianpin_query.cpp` | ❌ | |
| B9 | Y 模式（临时英文）、R 模式（临时日语） | `server/src/session/`, `engine/core/ime_session.cpp` | ❌ | Android 有中英切换但无“整段临时模式上屏后回落” |
| B10 | V 模式完整语义 | `local_modes/v_mode_query.cpp` | 🟡 | 已有算术；缺：数字转中文大写/金额/罗马数字、占位/选词键、回车提交、双拼/五笔大写限制 |
| B11 | 以词定字 `[` `]` | `engine/core/input_session*` | ❌ | |
| B12 | 二三候选键（`; '` / Shift / Ctrl，含冲突规则） | `engine/core/input_session*` | ❌ | Android 上 Shift/Ctrl 概念需映射为候选条/工具栏动作 |
| B13 | 智能标点（4 子项 + 同键撤回 + 数字/字母后直出） | `engine/core/punctuation_policy.cpp`, `contracts/punctuation/` | 🟡 | 已有“标点+空格转英文”；缺 4 开关、2 秒撤回、后直出、成对引号单独才转换 |
| B14 | 标点细节（顿号 `\`/`/`、间隔号、Shift+6 省略号等、`punctuation_lock`） | `punctuation_policy.cpp`, config `[input]` | 🟡 | 需按 Android 键盘布局映射实体键；成对补全已有 |
| B15 | 全角/半角、简繁转换（OpenCC s2t/t2tw，词级转换） | `server/src/conversion/`, `vendor/opencc` | 🟡 | Android 用常用字表；缺 OpenCC 词级/异体与设置项繁体显示 |
| B16 | 候选翻译（本地释义 + 在线补全 + 自定义 `custom_translations.txt`） | `server/src/cloud/*_translation.cpp`, `custom_translation.cpp` | ❌ | 与 D3 联动 |
| B17 | 候选显示：预编辑样式、横/竖排、单行、固定宽高、候选字号、首候选底色、文字颜色、来源徽标、AI 徽标 | `server/src/window/`, config `[appearance]` | 🟡 | Android 是 Gboard 风单行候选条；按 Android 交互选择性移植（预编辑显示 raw/pinyin/shuangpin、展开网格、候选注释） |
| B18 | 翻页与高亮导航（`- =`, `, .`, Tab, PgUp/PgDn, 滚轮） | `server/src/ipc/`, config `[general]` | 🟡 | Android 已支持空格左右滑翻页；可加实体/硬件键盘键位与设置 |
| B19 | 候选右键菜单（查词/置顶/删词等） | `server/src/window/` | 🟡 | Android 已有长按菜单置顶/删词/复制；缺查词（本地/DR Dict 等价物） |

### C. 数据、实用功能与同步

| 编号 | 功能 | Windows 源码位置 | Android 现状 | 备注 |
|---|---|---|---|---|
| C1 | 剪贴板历史（默认关、关闭即清空、文本校验、容量、置顶） | `server/src/clipboard/` | ✅ | Android 已实现面板/容量/置顶/删除；默认开（与 Windows 不同）；关掉记录时清空全部历史含置顶，有记录时先确认 |
| C2 | 输入统计（字符数/按键/时长、聚合、留存策略、查看清空） | `server/src/statistics/` | 🟡 | Android 有 3 个计数；缺聚合视图/保留策略/开关默认关 |
| C3 | 自定义翻译文件导入 | `custom_translation.cpp` | ❌ | Android 可用 SAF 选择 UTF-8 文件 |
| C4 | 数据同步（WebDAV/后端、快照保留、包含模型） | `server/src/settings/` `[sync]` | ❌ | 需 Android 存储/网络与冲突策略 |
| C5 | 快捷短语与词库批量导入导出（Tab 三列、勾选批删） | `settings/dictionary_manager.*` | 🟡 | Android 目前走剪贴板导入导出短语；缺文件 SAF、词库管理页 |
| C6 | 本机诊断日志开关 | `server/src/log/` | ❌ | 低优先级 |
| C7 | 应用内更新检查/下载 | `settings/native/native_settings_update_download.*` | ❌ | 需自建更新 API/签名校验；低优先级 |
| C8 | 配置导入导出/重置 | `server/src/config/` | 🟡 | Android SettingsStore SharedPreferences；可加备份恢复 |

### D. 网络服务

| 编号 | 功能 | Windows 源码位置 | Android 现状 | 备注 |
|---|---|---|---|---|
| D1 | 谷歌云候选（网络不可用不影响本地） | `server/src/cloud/cloud_ime.cpp` | ❌ | 需联网权限、超时/取消、候选去重与第 2 位插入 |
| D2 | AI 联想（OpenAI 兼容：DeepSeek/OpenAI/SiliconFlow/Groq/自定义…；提示词、位置、数量、思考、JSON、缓存） | `server/src/ai/` 1637 LOC + config `[ai_assistant]` | ❌ | 提供商标/地址/模型/Token 分存；密钥需 Android Keystore/EncryptedSharedPreferences；绝不能写日志 |
| D3 | 候选翻译在线服务（哔哩哔哩 Index-Translate 免费、腾讯 TMT、阿里云 MT、小牛、自建 DeepLX、复用 AI） | `server/src/cloud/` 2417 LOC + config | ❌ | 注意各服务合规与凭据保存；本地释义表优先 |
| D4 | 语音输入（豆包流式、OpenAI/SiliconFlow/Groq/智谱/MiniMax 等转写；润色；热词；静音其他应用） | `server/src/voice-input/` ~9580 LOC, `engine/voice/` | ❌ | Android 等价物：`RECORD_AUDIO` + 前台的录音服务/输入法内按键 + WebSocket/HTTP；润色复用 AI 提供商框架；“静音其他应用”Android 不可行，最多音频焦点 duck |
| D5 | 本地离线 ASR（sherpa-onnx 运行时 + 模型目录） | `server/src/voice-input/local_asr*`, `local_asr_catalog.h` | ❌ | Android 可接 sherpa-onnx Android AAR/JNI 或系统 `SpeechRecognizer`；模型体积需评估 |
| D6 | DR Dict 词典联动（外部词典进程/全局钩子） | `server/src/utils/dr_dict_*`, `[dr_dict]` | 🚫 | Windows 专属；Android 用应用内词典弹窗或系统分享替代，快捷键不可用 |

### E. 界面、设置与壳层

| 编号 | 功能 | Windows 源码位置 | Android 现状 | 备注 |
|---|---|---|---|---|
| E1 | 设置页完整分类（常规/外观/输入/辅助码/词库/AI/实用功能/快捷键/悬浮工具栏/语音/手写/屏幕键盘/统计/同步/关于/反馈/高级） | `server/src/settings/native/native_page_*.cpp` | 🟡 | Android 已有 10 个分区、Material 3；需按新功能持续加页，并保持 Gboard 紧凑列表风格 |
| E2 | 设置搜索、设置页繁体显示 | `native_settings_search.*`, `native_settings_traditional.*` | ❌ | 繁体显示依赖 OpenCC |
| E3 | 皮肤包（`skin.toml`、Fluent/微信绿/石墨/杨柳青/秋桂/微软等 + 候选窗分层/调色） | `skins/`, `server/src/skin/`, `server/src/window/candidate_skin_*` | 🚫/🟡 | Win32 绘制格式不能直接搬；Android 已有 M3 主题 + 8 套键盘配色，可增加中国风配色与外部主题包（JSON/zip） |
| E4 | 候选窗外观/主题逐一指定（candidate/ftb/menu/emoji/... 独立跟随或深浅） | config `[appearance]` | 🟡 | Android 主题已有跟随系统/手动预设；可加候选条/面板独立覆盖 |
| E5 | 悬浮工具栏（缩放/图标/阴影/位置/自动隐藏/可勾选组件） | `server/src/window/` | 🚫 | Android 无跨应用悬浮输入法工具栏的常规场景；可选 `SYSTEM_ALERT_WINDOW` 悬浮球（需用户授权、风险高，建议不做） |
| E6 | 手写识别 | `server/src/handwriting-panel/` | 🟡 | **功能保留**；不搬 Win32 面板绘制，Android 用 ML Kit Digital Ink 或可选离线 Zinnia，详见总纲第 11 节 |
| E7 | 屏幕键盘 | `server/src/keyboard-panel/` | 🚫 | Android 本身就是软键盘 |
| E8 | 输入法图标更换 | `server/src/resource/`, 设置高级页 | 🚫 | Android 桌面图标由 launcher 管理，曲高和寡，跳过 |
| E9 | 表情面板（Emoji/符号/颜文字/剪贴板分页） | `server/src/emoji-panel/` 4211 LOC | 🟡 | Android 有 Emoji 分类/符号面板/剪贴板；可合并为统一面板 + 颜文字页 + 最近使用 |
| E10 | 首页启用引导 / 关于 / 致谢 / 开源许可 | — | ✅ | Android 已有 |
| E11 | 中英文按应用记忆、Vim 模式 Esc 切英文、按应用默认模式 | config `[input]` `ime_mode_scope`, `vim_mode_apps` | ❌ | Android 可通过 `EditorInfo.packageName`/`imeOptions` 判断当前应用 |
| E12 | 密码框/敏感输入自动英文 | `windows/` TSF | ✅ | Android 已按 `IME_FLAG_NO_PERSONALIZED_LEARNING` 等处理，需核对补充 |
| E13 | 多语言（仅繁体显示） | `native_settings_traditional.*` | ❌ | Windows 明确无 i18n；Android 也保持中文即可 |
| E14 | TSF/托盘/多进程/管道 IPC/Watchdog/Inno 安装器/签名发布 | `windows/`, `server/src/watchdog/`, `installer/` | 🚫 | Android 由 InputMethodService + APK 取代；Watchdog 可换成 Service 生命周期/异常恢复 |

## 3. 词库数据来源（同 org）

- 词库源数据统一来自 [`metasequoiaime/msime-seed-dicts`](https://github.com/metasequoiaime/msime-seed-dicts)：
  `sources/pinyin-next/base/`、`sources/wubi/`、`sources/english/`、`sources/cn-en/`、`sources/symbols/`、
  `sources/japanese/`、`sources/zhuyin/` 与 `custom/`。
- 固定 seed-dicts commit + `upstream.lock.json`；不要把 `MSIME-Windows/MetasequoiaImeDict/out` 当作无来源数据，
  它是从 seed-dicts 构建的中间产物；`tools/build_dict.py` 负责最后导出 Android 紧凑词库。
- 保留 `msime-seed-dicts/NOTICE.md` 和上游许可/署名；词库仓本身没有统一许可，不能套用一个 LICENSE。
- `sources/pinyin-next/packs/` 是按需专业词库，不默认打进基础包。

## 4. 移植时必须的 Android 适配决策

1. **许可证**：MSIME-Windows 是 **GPL-3.0**，msime-android 目前是 **LGPL-2.1-or-later**（含 fcitx5-android 壳层代码）。
   直接移植 Windows 仓代码前必须做决定：
   - 若把 GPL-3.0 的一方代码搬进 Android，整个 APK 应按 GPL-3.0 分发（LGPL-2.1 可与 GPL-3.0 组合，但不再是纯 LGPL）；
   - 作为版权所有者可以重新授权自有代码，但需确认所有贡献者/第三方文件（`vendor/opencc`、`vendor/cpp-pinyin`、
     `googlepinyinime-rev`、`kenlm`、`miniaudio`、`sherpa-onnx` 头文件、字体、图标等）的许可证与 NOTICE 均已列出；
   - **在开始大搬运前先出一份许可证与 NOTICE 决策 issue，作为阻塞前置。**
2. **模型与词库体积**：Windows 的 `sc.lm`、神经 int8 模型、40 万英文短语、日语模型、手写/语音模型体积大。
   Android 侧要定“内置 vs 首次下载 vs 可选包”，并确认 APK/Asset 大小与首次启动拷贝时间。
3. **平台无法移植的交互**：Windows 全局快捷键、TSF preedit、鼠标悬停/右键、托盘、外部词典全局钩子、
   实体 Shift/Ctrl 单按、静音其他应用，均需定义 Android 等价交互（长按/工具栏/候选条手势/设置页按钮）。
4. **网络与隐私**：AI/翻译/云候选/语音涉及联网、账号凭据与用户文本出站。必须有：用户显式开启、
   密钥加密存储（Keystore/EncryptedSharedPreferences）、隐私说明更新、日志脱敏、超时/取消/失败静默降级本地。
5. **权限**：联网 `INTERNET`；语音 `RECORD_AUDIO` + 录音前台服务（Android 14 需 `foregroundServiceType="microphone"`）；
   文件导入导出用 SAF 不需要存储权限；不要引入悬浮窗权限除非明确要做悬浮工具栏。
6. **构建与验证**：Android 仓目前**没有 CI、没有 `.github`**。需要先补：
   - 主机端 C++ 测试（已有 `tests/run_tests.sh`，用 CMake 与 CTest，需要 Python 3.11 以上）；
   - APK 构建（`./gradlew assembleDebug`，需 Android SDK/NDK，GitHub Actions 或 devcontainer）；
   - Kotlin Android 插件接入与现有 Java 迁移计划（Android 端统一 Kotlin）；
   - 基础 lint/单元测试。否则外部 agent 改完无法自证，PR 质量难控。

## 4. Issue 拆分建议（给外部 Agent）

原则：**一个 issue = 一个可独立评审的 PR**，尽量落在“主机可测的 C++ 引擎 + 最小 UI 接线 + 测试”范围内；
跨模块大功能拆成引擎 issue 与 UI issue；所有 issue 引用固定的 Windows commit `d82203581061`
和具体源文件路径，避免上游漂移。

### 里程碑 0：基础设施与决策（必须最先做）

| Issue | 标题 | 范围 / 验收 |
|---|---|---|
| #0-1 | 许可证与 NOTICE 决策（阻塞后续所有移植） | 明确 Android 最终许可证；列清所有第三方文件；更新 LICENSE/NOTICE/README |
| #0-2 | 添加 CI：主机端引擎测试 + `assembleDebug` | push/PR 自动跑 `tests/run_tests.sh` 与 Gradle 构建；产出 apk artifact（可选） |
| #0-3 | 建立配置项规范与 SettingsStore 扩展约定 | 对齐 Windows `config.default.toml` 命名；给出新增配置项模板、默认值、迁移/重置策略 |
| #0-4 | 引擎测试基建：把主机测试扩展为按功能模块的测试清单 | `tests/` 支持多测试文件或参数化；CI 输出覆盖摘要 |

### 里程碑 1：引擎核心补齐（纯 C++，最易交给 Agent）

| Issue | 标题 | 依赖 | 关键验收 |
|---|---|---|---|
| #1-1 | 全拼自动纠错（4 种 + `*` 标记） | #0-3 | 对照 `engine/quanpin/autocorrect_table.h`；四开关生效；新增单测 |
| #1-2 | 字母词：混排、补全、组句、车牌规则 | — | 对照 `latin_words.cpp`；`txu`→T恤、`bic`→B超、`maiyijiantxu` 等用例 |
| #1-3 | 五笔补全选项：混拼音/编码提示/Z 模式/自动上屏/调频分离 | — | 配置项生效；单测覆盖 |
| #1-4 | 辅助码完整化：双拼触发方式、中句辅助码、直出、候选显示 | — | 对照 `[helpcode]`；大小写/分号/反引号规则 |
| #1-5 | V 模式完整语义（中文数字/大写金额/罗马数字/选词/回车） | — | 对照 `local_modes/v_mode_query.cpp`；新增单测 |
| #1-6 | U 模式（部件拆字反查） | — | 引入 `radical/decomposition.txt` + 查询；双拼规则；单测 |
| #1-7 | S 模式（分组码 + typst 名 + 数字写法） | — | 对照 `symbol_query.cpp`；单测 |
| #1-8 | J 模式（双拼超级简拼） | — | 单测 |
| #1-9 | Y 模式 / R 模式（临时英文 / 临时日语） | #2-1 | 状态机、上屏回退；单测 |
| #1-10 | 日期时间 T 模式与手写日期解析 | — | 对照 `date_time_query.cpp`；`20241225`、`//25`、`:30` 等 |
| #1-11 | 快捷短语混入/调频/多行显示/批量导入导出 | — | 4096 上限、`\n` 转义、后退规则 |
| #1-12 | 候选混输总开关与排位规则（英文/emoji/颜文字/符号/日期/短语） | #1-10 #1-11 | 对照 `mixed_candidates.cpp` 与 features.md 的精确排位 |
| #1-13 | 调频 5 模式 + 触发次数/步长 + 分方案 | — | 与 Windows `[frequency_adjustment]` 对齐 |
| #1-14 | 用户词库 journal/恢复/导入导出与词库查询管理 API | — | C API 扩展；主机测试 |
| #1-15 | 候选翻页/导航行为与实体键盘键位映射 | — | 可选但为硬件键盘用户需要 |

### 里程碑 2：日文、英文与模型

| Issue | 标题 | 依赖 | 关键验收 |
|---|---|---|---|
| #2-1 | 日语词库 + 候选 + 假名预编辑/按假名编辑 | #0-3 | 先移植 `japanese/romaji_converter` 已有，加词库/标点/编辑 |
| #2-2 | 日语整句/词尾/片假名补全（统计模型） | #2-1 | 模型数据体积与加载方案先评审；单测 |
| #2-3 | 英文完整模式：短语/纠错/自动空格/音标释义 | — | 词库数据来源与体积评审；单测 |
| #2-4 | 简繁转换升级为 OpenCC 词级（s2t/t2tw） | #0-1 | 表生成脚本 + 许可/NOTICE + 单测 |
| #2-5 | N-gram 语言模型（KenLM/octagram）移植与 Android 构建 | #0-1 | 交叉编译通过；加载/查询单测；模型包策略 |
| #2-6 | 神经重排模型移植（NEON/标量路径）或明确不做 | #2-5 | 性能与体积评估报告；可关闭 |
| #2-7 | 上下文/搭配重排 | #2-5 | 可开关；单测 |

### 里程碑 3：Shell / 设置 / 数据管理

| Issue | 标题 | 依赖 | 关键验收 |
|---|---|---|---|
| #3-1 | 候选条能力补齐：预编辑样式、分页/展开、候选注释、长按菜单扩展 | — | 真机/模拟器截图 + 交互测试 |
| #3-2 | 设置页扩展框架：搜索、分组、配置项绑定 | #0-3 | 新页可插件式加入；设置项单测 |
| #3-3 | 词库管理页：分页查询/增删改/批量勾选/TSV 导入导出 | #1-14 | SAF 文件读写；纯汉字自动注音；字母词页签 |
| #3-4 | 快捷短语管理完整化（文件导入导出/多行编辑/勾选批删） | #1-11 | |
| #3-5 | 输入统计完整化（开关默认关/聚合/保留/清空） | — | |
| #3-6 | 按应用模式记忆、Vim Esc 切英文、密码框英文 | — | 用 EditText 测试应用验证 |
| #3-7 | 统一面板：Emoji/颜文字/符号/剪贴板/最近使用 | — | 参照 `emoji-panel` 与现有面板 |
| #3-8 | 皮肤/主题包（中国风预设 + 可选外部主题包） | — | 不照搬 Win32 皮肤格式；输出设计方案 |

### 里程碑 4：网络服务（可并行，风险最高）

| Issue | 标题 | 依赖 | 关键验收 |
|---|---|---|---|
| #4-1 | 网络与凭据基础设施（Keystore 加密存储、超时/取消、隐私开关、脱敏日志） | #0-3 | 单测 + 人工安全检查；默认全部关闭 |
| #4-2 | AI 联想（OpenAI 兼容多提供商、提示词/位置/数量/缓存） | #4-1 | 异步不阻塞输入；失败降级；mock server 测试 |
| #4-3 | 谷歌云候选 | #4-1 | 可选开关；缓存与去重；mock 测试 |
| #4-4 | 候选翻译（本地释义 + 哔哩哔哩 + 腾讯/阿里/小牛/DeepLX/AI 复用） | #4-1 | 逐提供商独立开关；密钥分存 |
| #4-5 | 自定义翻译文件导入 | #0-3 | SAF 导入 UTF-8；优先级覆盖内置 |
| #4-6 | 语音输入：录音权限/前台服务/UI + 豆包/OpenAI 等 ASR | #4-1 | 权限申请、录音指示、取消、失败提示；真机验证 |
| #4-7 | 语音润色 + 本地 ASR（可选模型包） | #4-6 | 可关闭；体积/性能报告 |
| #4-8 | 数据同步（WebDAV/后端、快照、冲突策略） | #4-1 | 需单独设计评审，默认关闭 |

### 明确不做（在跟踪 issue 中写明非目标，避免 Agent 白干）

- TSF / Win32 窗口 / 托盘 / 管道 IPC / Watchdog / Inno 安装器 / 签名发布链路
- 屏幕键盘面板、悬浮工具栏（除非产品单独决定做 Android 悬浮球）
- DR Dict 外部进程联动与全局键盘钩子
- Windows 输入法图标替换
- Windows 皮肤文件格式的直接解析（可另做 Android 主题包格式）
- 「静音其他应用播放声音」类系统级能力

## 5. 可行性评估：让朋友的 Claude Agent 通过 Issue 来做

**结论：可行，但不是“把功能列表扔成 issue 就行”。需要先补 4 样东西，否则外部 Agent 会产出大量无法验证/不可合并的 PR。**

必要条件：

1. **CI 与可复现构建**：外部 Agent 必须有办法在本机或 CI 里跑主机测试、编译 APK、看失败原因。
   当前 Android 仓无 `.github`，这是第一优先。PR 门禁至少：`tests/run_tests.sh` + `assembleDebug`（可加 lint）。
2. **许可证决策**：GPL-3.0 → LGPL-2.1 的搬运不能默认发生；先定 LICENSE 与 NOTICE，避免后期返工或合规问题。
3. **Issue 质量与粒度**：每个 issue 必须包含：
   - 背景与来源（Windows 文件路径 + 固定 commit `d82203581061`）；
   - 明确的 Android 落点（`engine/src/...` / `app/src/main/java/...`）；
   - 精确行为规则与边界用例（从 `docs/features.md` 摘抄，别只链文档）；
   - 验收标准与必须新增的测试用例；
   - 配置项键名/默认值/设置 UI 位置；
   - 非目标（尤其平台专属交互如何映射或跳过）；
   - 禁止项：不写密钥、不加 AI 水印/Co-Authored-By、不改无关文件、不引入未批准依赖。
4. **依赖与里程碑**：用 tracking issue + 里程碑管理；先做 #0-*，再做引擎纯逻辑（#1-*、#2-*），
   再做 UI（#3-*），最后网络/语音（#4-*）。每个 PR 必须基于 `develop`（当前 Android 只有 main，
   建议先建 `develop` 分支与 PR 流程），CI 绿 + 人工 review 后合并。

现实预期与风险：

- **Agent 擅长**：边界清晰的引擎算法移植、配置项、单元测试、设置页接线、文档——因为都有明确对照源码与用例。
- **Agent 不擅长/需人把关**：Android 真机交互（候选条手势、键盘布局、权限弹窗）、性能与包体积、
  网络服务合规与密钥安全、模型选型、许可证判断。这些 issue 要缩到小步并附真机验收清单，必要时由你最终手测。
- **200 刀订阅的额度**不是瓶颈；瓶颈是**任务规格、依赖顺序、CI 反馈和 review 吞吐**。
  建议一次并发 2–4 个互不冲突的引擎 issue，避免多个 PR 改同一批文件（`session.cpp`、`capi.cpp`、`SettingsActivity.kt`）
  产生冲突。可把 `session.cpp`/`capi.h` 的扩展先由 #0-3 约定接口，或按功能拆新文件减少热点冲突。
- **信息安全**：#4-* 涉网功能让 Agent 只在 mock server 下开发/测试，真实 key 由你本地注入、不进仓库、不进 issue。

可以直接采用的最小启动步骤：

1. 在 `msime-android` 建 `develop` 分支 + `.github/workflows/ci.yml`（#0-2）。
2. 写 `docs/porting-from-windows.md`（本文件）和 `AGENTS.md`（构建、测试、提交规范、许可证/密钥红线）。
3. 按上面的表建 10–15 个 issue 起步：先 #0-*，然后 #1-1 ~ #1-12。
4. 每个 issue 用 `.github/ISSUE_TEMPLATE/port-feature.md` 模板填写，附 Windows commit 与验收用例。
5. 朋友 Agent 通过 fork/协作者权限提 PR；你只 review + 合并，定期跑真机 smoke test。

# [EPIC] Windows 功能 + msime 九宫格拼音算法对齐与移植总纲（→ msime-android）

写于立项时，现状以 [architecture.md](../architecture.md) 与各规格为准。

<!-- 仓外快照：MSIME-Windows@d82203581061 本文是移植前的对照记录，不做引用核对，不当现状读 -->

> 这是**总纲 / 跟踪 issue**，不是单个 PR 的任务。
> 实现者请按「交付方式」拆分并逐项提交小 PR，**不要**在一个 PR 里完成全部内容。
>
> 上游基线：
> - `MSIME-Windows @ d82203581061`（2026-12-23）
> - `msime @ 4d61487564`（2026-12-24，仅移植其 `crates/engine` 的**九宫格拼音**算法）
> - `msime-seed-dicts @ c8fbcc8`（同 org 词库种子仓，`github.com/metasequoiaime/msime-seed-dicts`）
> 详细对照：`docs/porting-from-windows.md`、`docs/porting-from-msime-engine.md`
> 配置真源：`MSIME-Windows/installer/default_config/config.default.toml`
> 功能文档：`MSIME-Windows/docs/features.md`
> 词库源数据：`metasequoiaime/msime-seed-dicts`（`sources/`、`custom/`；固定 commit 与 `upstream.lock.json`）

## 背景与目标

把 `MSIME-Windows` 已验证的输入能力、设置体系与数据管理能力，以及 `msime` 仓库引擎的**九宫格拼音算法**（仅此一项，不含其他语言方案），按 Android 形态移植到
`msime-android`。目标是**功能行为对齐**（配置语义、输入输出、数据兼容），不是照搬 Windows 壳层实现；
同时保留现有 Gboard 风格键盘与 Material 3 界面，不回归已有功能。

## 范围总览

要做：中文/日文/英文输入方案与引擎、辅助码、语言模型、本地快捷模式、候选混输、标点、
词库与统计、完整设置项、候选条能力、网络服务（云候选/AI/翻译/语音，默认关闭）、数据同步。
明确不做：见「非目标」。

## 语言要求（强制）

- **引擎 / 核心算法：C++**（`engine/` 与 `app/src/main/cpp/` 使用 C++17，纯主机可编译测试；不引入 Rust）
- **Android 端：Kotlin**（`app/src/main/java` 现有 Java 代码逐步迁移为 Kotlin；新增/修改的 Service、Activity、
  面板、设置页、JNI 封装、工具类一律用 Kotlin；Gradle 增加 Kotlin Android 插件；资源/XML 不变）
- 参考实现仅作行为对照：`MSIME-Windows` 的 C++ 可移植为 C++17；`msime` 的 Rust 引擎需**重写为 C++17**，
  不得把 Rust 代码或运行时留在工程里；Android 端不得新写 Java（除确需保留的既有文件外）
- 每个涉及 Java→Kotlin 迁移的 PR 不得改变现有行为，需构建通过并跑真机 smoke

## UI 与交互规范（强制）

- **风格基准：尽可能参考 Gboard 与 fcitx5-android**。键盘、候选条、展开候选、面板（表情/符号/剪贴板/选择器）、
  设置页、引导页等已有交互保持一致的设计语言；新增功能优先复用现有组件与交互模型，不另造一套。
- **必须简洁优雅**：信息层级清楚、操作路径短、视觉克制；不堆砌设置项/开关/按钮，不抄袭 Windows 桌面端密集控件，
  不做多余弹窗或悬浮层；能用一行紧凑卡片/一个入口解决的不要拆成多个页面。
- 遵循现有 Material 3 主题、Material You 取色、Noto Sans SC 字体、圆角/间距/图标规范（Material Icons）。
- 新增 UI 需说明复用/参考的 Gboard 或 fcitx5-android 交互；涉及交互/布局的 PR 需附截图或真机/模拟器验证步骤。
- 任何功能新增都不能让键盘更乱、更慢或遮挡内容；默认关闭/低频的增强能力不得占据主界面空间。

## 完整功能清单

> 阅读方式：每项后面括号是 Windows 配置键或来源模块。状态供排期参考：
> ✅ Android 已有 · 🟡 部分已有 · ❌ 未实现 · 🚫 不做/需 Android 等价物。
> 实际排期以 Owner 确认后的子 issue 为准。

### 1. 中文输入方案与引擎

#### 1.1 全拼
- [ ] 全拼 26 键输入、完整音节切分、ü 归一（`schema=quanpin`）✅
- [ ] 简拼直接输入声母（含 `zh/ch/sh`），简拼与全拼混输，按词频同层排序 ✅
- [ ] 整句输入：音节图 + 词格 Viterbi（`sentence_wordlattice`）🟡
- [ ] 整句候选来源：词格 / Google / 桌面神经 / 键盘神经 / 源标记 / 重复显示下一句
      （`sentence_google`、`sentence_neural_desktop`、`sentence_neural_keyboard`、
      `sentence_show_next_on_duplicate`、`sentence_source_badge`）❌
- [ ] 长词前缀补全（`prefix_completion`、`prefix_completion_min_chars`、模型门控、补全词可调频/删除）🟡
- [ ] 模糊音 11 条（`fuzzy_pinyin` + `fuzzy_z_zh/c_ch/s_sh/n_l/f_h/r_l/an_ang/en_eng/in_ing/ian_iang/uan_uang`）✅
- [ ] 全拼自动纠错 4 类（换位/邻键/漏键/多键，`autocorrect_transposition/neighbor/deletion/insertion`）+ `autocorrect_marker` ❌
- [ ] 大写字母开头原样候选（大小写保留、辅助码位置顺延规则）🟡
- [ ] 以词定字：`[` 上屏首字、`]` 上屏末字（`word_to_character`、`word_to_character_keys`）❌
- [ ] 二三候选键：`;` `'`、左右 Shift、左右 Ctrl、触发超时、冲突规则（`second_third_semicolon_quote/shift/ctrl`、`quanpin_quote_selects_third`）❌
- [ ] 全拼隔音符 `'`（`xi'an`）及与三候选的互斥 🟡

#### 1.2 双拼
- [ ] 9 套内置方案：小鹤/自然码/首道/微软/搜狗/紫光/智能ABC/国标/拼音加加 ✅
- [ ] 自定义双拼方案（`shuangpin_custom_profile`；编辑/导入导出/删除/校验）❌
- [ ] 双拼预编辑转换为全拼显示（`shuangpin_preedit_mode`、`candidate_window_preedit_shuangpin_quanpin`）🟡
- [ ] 双拼字母词（`txu`→T恤、`bic`→B超）❌
- [ ] 双拼辅助码全套规则（见 1.5）🟡
- [ ] 双拼超级简拼 J 模式（见 1.7 / 4.8）❌

#### 1.3 五笔
- [ ] 86 / 98 / 新世纪五笔码表与切换（`wubi_schema`）✅
- [ ] 五笔混拼音（`wubi_mixed_pinyin`）❌
- [ ] 五笔编码提示（`wubi_code_hint`）❌
- [ ] 五笔 Z 模式（`wubi_z_mode`）❌
- [ ] 四码自动上屏（`wubi_four_code_auto_commit`）❌
- [ ] 第五码顶屏（`wubi_fifth_code_top_commit`）❌
- [ ] 五笔独立调频与用户词（`wubi_mode`、按码表版本分开）❌
- [ ] 五笔不参与候选混输规则 🟡

#### 1.4 注音
- [ ] 大千注音键盘、声母/介音/韵母/声调键、音节解析 ✅
- [ ] 注音词库（9 万条）与候选查询 ✅
- [ ] 注音转换细节/方案完整行为（`engine/zhuyin/zhuyin_conversion.*`）🟡

#### 1.5 辅助码
- [ ] 6 套内置方案：自然码/小鹤/蓝天小雨点/首右 2.0/首右 Plus/拼音加加 ✅
- [ ] 自定义辅助码方案导入/导出/删除（`helpcodes/custom`，`# name` 格式；`*.txt/*.yaml/*.yml`）❌
- [ ] 全拼单码辅助（末尾大写，优先不筛）/ 双码辅助（`aEK` 严格筛选）🟡
- [ ] 双拼单码/双码辅助大小写规则与反转顺序（见 features.md 表）❌
- [ ] 双拼辅助码触发：反引号 / 分号 / 大写字母（`shuangpin_helpcode_trigger_*`）❌
- [ ] 双拼直接辅助码 / 斜杠 / 大写 / 尾部触发（`shuangpin_direct_helpcode*`）❌
- [ ] 句中辅助码（反引号/分号/大写，`shuangpin_mid_sentence_helpcode*`）❌
- [ ] 候选窗显示辅助码（`show_sp_helpcode_in_candidate_window`、`show_qp_helpcode_in_candidate_window`）❌
- [ ] 辅助码模式分页键独立配置（`paging_helpcode_*`）❌
- [ ] 全拼/双拼辅助码分别开关与选方案（`quanpin_helpcode*`、`shuangpin_helpcode*`）🟡

#### 1.6 字母词（Latin words）
- [ ] 字母词数据（万象来源，过滤数字/符号、车牌规则）❌
- [ ] 全拼/双拼混入候选、精确排位、多词连续排列、第二页规则 ❌
- [ ] 字母词前缀补全（3 键起，`txu`→T恤衫、`nabla`→Nabla算子）❌
- [ ] 字母词参与整句（`maiyijiantxu`→买一件T恤），不参与调频/不入用户词库 ❌
- [ ] 纯字母词单独输入（U盘、车牌仅整串匹配）❌
- [ ] 用户字母词管理：添加/查询/导入导出（`词语<Tab>读音<Tab>权重`、Rime/万象读音兼容、纯汉字自动注音）❌

#### 1.7 日文输入
- [ ] 罗马音输入 → 平假名/片假名、长音/促音/拗音/拨音、读音别名 ✅部分
- [ ] JIS 假名直输键位（数字行假名、浊点/半浊点、标点键）❌
- [ ] 中文状态临时日语 R 模式（见 4.7）❌
- [ ] 日语词库候选与排序 ❌
- [ ] 日语句子解码/词尾补全/片假名补全（活用、助动词、词性连接代价）❌
- [ ] 假名预编辑样式（`japanese_inline_style`、`japanese_candidate_style`：原始/分词/假名）❌
- [ ] 按假名单位移动/删除（`japanese_edit_by_kana`）❌
- [ ] 日语标点规则与翻页（`、。？！「」『』；：・（）〜` 等）❌
- [ ] 日语调频模式（`japanese_mode`）❌
- [ ] 日语用户词库管理/假名与罗马字查询/导入导出（假名、读音、权重）❌

#### 1.8 英文输入
- [ ] 英文词库 6 万词（现有）🟡
- [ ] 英文短语词库（ECDICT 约 40 万，空格/连字符/撇号连打、排除 `-able` 词缀、短语排序）❌
- [ ] 大小写跟随输入（`Tes`→`Test`、`NA`→`NASA`、全小写保留词库写法）❌
- [ ] 拼写纠错（三处以内、`*` 标记、Windows 拼写检查等价物）❌
- [ ] 自动补空格规则（空格/数字/鼠标上屏补空格；回车/标点/数字开头/撇号结尾不补；`english_commit_with_space`）❌
- [ ] 音标与中文释义（CMUdict 音标 + 释义；中文释义/英译中）❌
- [ ] 候选翻译/英文候选翻译开关与 POS/单义/音标显示（见 5.4）❌
- [ ] 独立英文候选模式（`Ctrl+Shift+E` 等价交互，`toggle_english_candidates`）❌
- [ ] 回车学习英文词（`enter_learns_english_word`）❌
- [ ] 九宫格英文 T9 输入 ✅
- [ ] 英文混输最少字符数/首页数量（`cn_en_mixed_input*`）🟡

#### 1.9 中文与英文间距 / 简繁 / 标点（总）
- [ ] 中文后接英文自动空格（`chinese_ascii_spacing`、`chinese_ascii_spacing_within_word`）❌
- [ ] 简体/繁体输出：常用字表（现有）🟡 → OpenCC 词级 `s2t`/`t2tw`（`character_set`）❌
- [ ] 全角/半角输出（字母/数字/符号；汉字假名标点不受影响；`toggle_full_width`）🟡
- [ ] 中文标点：`，。？！；：（）【】、·￥……——`、`“”‘’`、`《》〈〉` ✅/🟡
- [ ] 成对标点自动补全（括号/引号/书名号；关闭或右半符号行为）✅
- [ ] 智能标点总开关 + 4 子项：空格转英文、数字后直出、字母后直出、同键 2 秒转回（`smart_punctuation*`）🟡
- [ ] 顿号自定义：`\`、`/` 单独开关，至少保留一个（`enumeration_comma_backslash/slash`）❌
- [ ] 间隔号反引号、`Shift+6` 省略号、`Shift+-` 破折号、`Shift+,/.` 书名号（`punctuation_lock` 相关）❌
- [ ] `punctuation_lock` 标点锁定（跟随中英文状态/固定）❌
- [ ] 外部标点/ASCII 直出规则与输入框失去焦点丢弃拼写（`discard_spelling_on_blur`）❌

### 1.10 msime Rust 引擎：九宫格拼音（仅此项）

> 范围说明：**只移植 `msime/crates/engine` 的九宫格拼音算法**，不移植其他语言方案
> （注音/粤语/韩文/越南文/藏文/笔画/日文假名九键/九键双拼/多语言连续输入），
> 也不移植无关的 `/` `@` `C` 本地模式和通用学习同步；手写识别另见第 11 节。
> 现状：`msime-android/engine` 约 5.3k 行 C++，九宫格目前只是简化基础版（357 行 `nine_key.cpp`），
> 对照来源 `msime/crates/engine/src/nine_key.rs`（10k+ 行）及 `src/nine_key/*`。

#### 1.10.1 九宫格网格与切分
- [ ] 全拼九键 T9 网格（2–9 字母分组、`KEYPAD`/`DIGIT_LETTERS` 映射）✅/🟡
- [ ] 14 键 / 18 键全拼网格分组（`FOURTEEN_KEY_GROUPS`、`EIGHTEEN_KEY_GROUPS`、组码编解码）🟡
- [ ] 完整音节拼写表：每个音节的每个前缀按组码归类、完整/未完成标记、最长码长索引 🟡
- [ ] 音节频度先验（`nine_key/syllable_frequency.tsv`，424 个音节总权重）❌
- [ ] 多路径切分束搜索：`PATH_LIMIT=48`、`DIGIT_LIMIT=48`、`QUERY_PATH_LIMIT=24`、候选上限 `CANDIDATE_LIMIT=128` 🟡
- [ ] 种子路径保留与刷新：`SENTENCE_SEED_LIMIT`、`SEED_RETAIN_LIMIT`、`SEED_TAIL_LIMIT`、
      `SEEDED_TRUNCATE_DIGITS`、`SEEDED_PATH_LIMIT` ❌
- [ ] 候选缓存与重排缓存：`RERANK_CACHE_ENTRIES`、缓存命中一致性、英文前缀缓存 `ENGLISH_CACHED_PREFIX_ROWS` ❌
- [ ] 空/半截音节补全、部分选词消耗前缀并保留剩余数字继续组字 🟡
- [ ] 九键上限处理：达到 `DIGIT_LIMIT=48` 时先选首选再继续（`grid_limit_pick_ready`）❌

#### 1.10.2 九键简拼、英文 T9 与候选混入
- [ ] 九键简拼/首字母编码：`INITIALS_CODE_LIMIT=1024`、`INITIALS_ROW_LIMIT=64`、`INITIALS_SCAN_LIMIT=512`、
      `query_jianpin_codes_per_table` 分首字母表查询、权重去重、用户学过的简拼保底 ❌
- [ ] 音节行与简拼行交错规则（`SYLLABLE_ROWS_BEFORE_INITIALS`、`discount_completions_on_first_page`）❌
- [ ] 九键英文 T9：前缀索引、权重排序、`append_keypad_ranked`、`seat_nine_key_english`、
      `ENGLISH_LIMIT`/`ENGLISH_PREFIX_BUDGET`、无英文结果时降级 🟡
- [ ] 九键混入 Emoji / 颜文字 / 符号 / 日期时间 / 快捷短语，
      按 `EXPRESSIVE_READING_LIMIT=8` 种最可能读法查询、首屏排位规则 🟡
- [ ] 九键候选整句与重排：路径种子、26 键共享模型、按候选顺序缓存 ❌
- [ ] 九键单字/笔画筛选：`nine_key_single_character`、`nine_key_strokes`、`set_nine_key_filter` ❌
- [ ] 九键读音选择与锁定拼写：`nine_key_spellings`、`choose_nine_key_spelling`、
      `locked` 重写数字区间、选读音后继续输入与退格行为 ❌

#### 1.10.3 九键容错、纠错与辅助码
- [ ] 九键读数容错切分（`nine_key/lenient_reading.rs`）：切不成音节时单键成段、读音永不含数字、
      不改变候选、不纳入双拼网格 ❌
- [ ] 九键错键前缀候选（`nine_key/typo_prefix.rs`）：切不开时退到最远完整音节前缀、
      不跨过错键、前缀候选与正常输入一致 ❌
- [ ] 九键精确拼写模式（`nine_key/precise.rs`、`precise_nine_key`）：大写精确字母对齐数字、
      短词/长句补全边界 ❌
- [ ] 网格精确字母手势（`nine_key/grid_exact.rs`）：大写字母表示组内精确字母、
      插入/删除/切分/锁定/恢复保持精确约束 ❌
- [ ] 网格辅助码（`nine_key/grid_helpcode.rs`）：14/18 键组码后分隔符 + 最多两槽辅助码筛排、
      整串解释选择与锁定、精确字母手势 ❌
- [ ] 网格直接辅助码 / 斜杠（`nine_key/grid_direct.rs`、`grid_direct_slash`，
      适用于 14/18 键全拼）❌
- [ ] 九键辅助码与普通候选保留/严格筛选/排序规则（对照 `grid_helpcode.rs`）❌

#### 1.10.4 九键学习与持久化
- [ ] 九键选词学习、调频、置顶、删除、固定位置持久化（`PERSONAL_PICK_TIMES=2`、
      `user_dictionary/ranking`、`positions`、`removal`、`picks`）🟡
- [ ] 九键学习整句音节上限（`MAX_LEARNED_SENTENCE_SYLLABLES=7`）与含字母词整句不入库 ❌
- [ ] 九键个人上下文模型/上下文调频（仅九键所需部分，不移植通用学习同步）❌
- [ ] 九键代码与行为测试：对照 `msime/crates/engine/src/nine_key/*_tests.rs` 的用例抽取，
      在主机端 `tests/` 中固定核心排序与边界行为 ❌

#### 1.10.5 明确不移植（msime 其余部分）
- 其他语言方案：注音、粤语、韩文、越南文、藏文、笔画、日文假名九键、九键双拼/14·18 键双拼、多语言连续输入
- 离线手写识别引擎本身不属于 msime 九宫格范围（手写识别作为独立 Android 功能实现，见第 11 节；是否移植 Zinnia 另行评审）
- 触屏按键落点纠错、滑行输入、光标编辑、输入联想
- `/` 命令模式、`@` 提及、`C` 拆字、`S` 符号、URL、单位换算、剪贴板命令
- 通用学习日志 v4/回放/重置/学习同步、词库代次/资源锁等非九键模块
- msime 平台的账号/社区/离线释义/词书/OCR/自动填充等

### 2. 语言模型与候选排序

- [ ] N-gram 语言模型（KenLM `sc.lm` / octagram 万象模型加载、查询、整句评分）❌
- [ ] 神经整句重排模型（键盘 int8 / 桌面模型；Android 需 NEON/标量路径与体积评估）❌
- [ ] Google Pinyin 矩阵整句（`googlepinyinime-rev`）❌
- [ ] 上下文候选重排（`context_candidate_rerank`）❌
- [ ] 搭配模型（`sentence_collocation_*`：模型路径、权重、长度、流畅/不流畅/弱/后置惩罚）❌
- [ ] 整句开关/模型路径/模型下载与自定义模型管理（`[association]`、设置页「整句与云候选」）❌
- [ ] 词格整句开关与云/神经来源切换 ❌
- [ ] 候选项调频 5 模式：关闭/一次置顶/折半/线性/一次置前，触发次数 1–6、线性步长 1–6
      （`[frequency_adjustment]`，中文/五笔/日文分别配置）❌
- [ ] 用户词库学习、置顶、删除、持久化/journal 恢复（`personal_dictionary`、`user_dictionary_journal`）🟡
- [ ] 用户词库管理 API 与 C API 扩展（供设置/词库页）🟡

### 3. 本地快捷模式与实用功能

- [ ] **快捷短语 K 模式**：编码仅英文字母、正文最长 4096、多行/`\n`/`\t`、候选只显首行与 `↵`、>199 字显示前 32 字、增删查询、批量导入导出、文件转义 ❌/🟡
- [ ] **快捷短语混入候选**：编码精确匹配排固定候选后首位，五笔不支持；参与调频可后退至首页末位（`quick_phrase_candidates`、`quick_phrase_frequency`）🟡
- [ ] **日期时间关键词**：`rq/riqi/date`、`sj/shijian/time`、`xq/xingqi/week/day`、`rqsj/sjrq/riqishijian/shijianriqi/datetime`；ISO 周数附加候选 ✅/🟡
- [ ] **日期时间 T 模式手写解析**：`20241225`、`2024/12/25`、`2024/12`、`12/25`、`9:05`、`14:30:00`、`2024122514:30`、空段规则（`//25`、`/12`、`:30`、`2024122514::05`）；双拼换算；关闭时 `/ :` 仍为标点 ❌
- [ ] **日期时间混入候选**（`date_time_candidates`）🟡
- [ ] **日期菜单**：混入候选第三位放 `📅日期` 入口，展开全部日期格式（`date_time_menu`）❌
- [ ] **U 模式（Shift+U）**：部件拆字反查、`decomposition.txt`、全拼/双拼部件码、末键声母前缀、全拼结果排双拼后、空格上屏首选（`radical_mode`）❌
- [ ] **Emoji 模式（E）**：全拼/简拼/双拼/英文关键词检索 emoji（`emoji_mode`）❌
- [ ] **颜文字模式（M）**：全拼/简拼/双拼/英文关键词检索颜文字（`kaomoji_mode`）❌
- [ ] **符号模式（S）**：分组码 `xl/xld/sx/szq/szh/lmd/jt/dw/hb/yi~shi`、typst 符号名（`alpha/infinity/arrowr`）、数字 1–10 多种写法、双拼换算与原样编码顺序、剔除 Windows 缺字/Dingbats 过滤（`symbol_mode`）❌
- [ ] **超级简拼 J 模式**：仅双拼、每个字母按简拼、双拼码转声母（`jianpin_mode`）❌
- [ ] **临时英文 Y 模式**：字母按英文、空格上屏、数字选词、上屏回中文（`y_mode`）❌
- [ ] **临时日语 R 模式**：字母按罗马字、上屏回中文（`r_mode`；同时对应 `toggle_japanese_ctrl_shift_r` 的 Android 等价键）❌
- [ ] **V 模式**：数字转中文/大写金额/小数/壹贰叁元角分/罗马数字/算式 `+ - * / % ^` 与括号/链式幂歧义/字母选词/`￥`/回车；全拼大小写，双拼五笔仅大写（`v_mode`）🟡
- [ ] **候选混输总开关与分项**（`mixed_candidates`、`[general]`）：英文（最少字符/首页数量）、emoji、颜文字、符号、快捷短语、日期时间；精确排位（字母词/emoji/符号/AI/短语/固定位置）/重复去除/同线程异步刷新 ❌/🟡
- [ ] **E/M/S 等模式的候选面板与传统表情/符号面板一致性**（统一面板）❌
- [ ] **快捷短语设置页**：开关、批量导入导出、勾选批删、确认剩余 ❌/🟡

### 4. 候选翻译、云候选与 AI 联想

- [ ] **本地候选翻译**：内置中英互译词库；词性、单义、音标显示开关（`candidate_translations`、`candidate_translation_*`、`english_candidate_translation_*`、`english_candidate_phonetics`）❌
- [ ] **在线候选翻译 Providers**：哔哩哔哩 Index-Translate（免费，2B/9B/35B-A3B 模型）、腾讯云 TMT（SecretId/Key/Region/目标语言）、阿里云机器翻译（AccessKey）、小牛翻译（App ID/Key）、自建 DeepLX 兼容（endpoint/api_key）、复用当前 AI 服务商（`[translation]`、`[tencent_tmt]`、`[aliyun_mt]`、`[niutrans]`、`[custom_translation]`、`[bilibili_translate]`）❌
- [ ] **自定义候选翻译文件**：数据目录 `custom_translations.txt`，Tab 分隔源词/译文，`#` 注释，UTF-8（BOM 可），同源词后写覆盖，优先于内置，重启生效 ❌
- [ ] **Google 云候选**：默认开关、去重、首页第二位插入、失败不影响本地（`cloud_candidates`）❌
- [ ] **AI 联想**：OpenAI 兼容 Chat Completions；提供商 DeepSeek/OpenAI/SiliconFlow/Groq/自定义/MiniMax/Moonshot/智谱/DashScope/火山/OpenRouter/jev/Ollama 等；每提供商独立 token/endpoint/model；候选数量 1–10、候选位置（首页末位/首选后）、思考强度、强制 JSON、生成提供商、提示词槽位 + 3 套自定义提示词、缓存、异步不阻塞、失败降级（`[ai_assistant]`）❌

### 5. 语音输入

- [ ] 语音输入总开关与录音 UI/触发方式（Android：键盘麦克风键 + 权限流程 + 前台服务；Windows 全局快捷键 RAlt/Ctrl+F9/Ctrl+Win/RCtrl+RAlt 映射为 Android 交互）❌
- [ ] ASR 提供商：豆包流式（鉴权模式/app key/token/endpoint/resource_id/ITN/标点/DDC/非流式/热词表）、OpenAI、SiliconFlow、Groq、智谱、MiniMax、自定义（`[voice_input]` ASR 字段）❌
- [ ] 本地离线 ASR（`local_asr_model`、模型管理/可选模型包）❌
- [ ] 语音润色：提供商 + 独立 token（SiliconFlow/OpenAI/DeepSeek/Groq/MiniMax/Moonshot/智谱/DashScope/火山/OpenRouter/自定义）、endpoint/model、思考强度、预设提示词（cleanup 等）与 3 套自定义提示词、语言 ❌
- [ ] 录音行为：开始/结束提示音、流式 inline 预编辑、上屏方式、锁定录音（Windows 空格锁定 → Android 触屏等价）、取消、静音其他应用（🚫 Android 不可行，明确不做）❌
- [ ] 语音输入相关隐私：权限声明、录音指示、默认关闭、密钥加密存储 ❌

### 6. 词库与数据管理

- [ ] **词库源统一**：使用同组织仓库 `metasequoiaime/msime-seed-dicts` 的 `sources/` + `custom/` 构建词库，
      不再把旧词库/本地 `MetasequoiaImeDict/out` 当作无来源的生成物；固定 seed-dicts commit 与 `upstream.lock.json`
- [ ] **词库构建链路**：从 `msime-seed-dicts` 产出 SQLite（`MSIME-Windows/scripts/build-dictionary.py --dictionary ../msime-seed-dicts`
      或 Android 直接接入同源构建器），再经 `tools/build_dict.py` 生成 `app/src/main/assets/dict/*.dict/tsv`；
      记录源数据 commit、构建脚本版本与产物 SHA256
- [ ] **种子词库范围**：拼音基础词库 `sources/pinyin-next/base/`、五笔 86/98/新世纪、英文/短语/音标、中文释义、
      符号/Emoji 源、日文、注音按需使用；`packs/` 专业词库默认不进基础包，按需下载/导入
- [ ] **词库许可与署名**：保留 `msime-seed-dicts/NOTICE.md` 与各上游署名/许可（rime-ice GPL-3.0、万象 CC BY 4.0、
      SCOWL、ECDICT MIT、libchewing LGPL、McBopomofo BSD/MIT 等）；不得给整个词库仓统一挂一份许可；
      APK 内附词库来源与许可见 `NOTICE`/设置页致谢
- [ ] **可复现构建**：CI 或脚本可按固定 seed-dicts commit 重建词库资产，并校验产物/体积/条目数
- [ ] 词库分类页签：全拼 / 五笔（86/98/新世纪）/ 英文 / 字母词 / 日语 / 种子词库 ❌/🟡
- [ ] 词库查询、分页、新增、编辑、删除 ❌
- [ ] 批量导入：Tab 三列（词语/编码/权重）、纯汉字自动注音、字母词读音格式、失败逐条原因、多文件 ❌
- [ ] 批量导出：拼音/五笔/英文/日语/字母词各自导出 ❌
- [ ] 勾选多条删除：全选/单行勾选、一次确认、删不完提示剩余与第一条原因 ❌
- [ ] 用户词库调频/置顶/删除与输出导入导出（现有部分）🟡
- [ ] **种子词库**：Rime/LibIME 词库导入为独立词库、自定义名称、分页查看、临时停用/启用、整体删除、跳过已有词条、含英文词条同源归类、停用保留/删除同步规则 ❌
- [ ] 字母词用户管理（见 1.6）❌
- [ ] 快捷短语管理/导入导出（见 3）🟡
- [ ] 自定义翻译文件导入/管理（SAF 文件，对应 4）❌
- [ ] 配置备份/导入导出（ZIP）与重置/恢复默认 ❌
- [ ] 词库构建/导出脚本与 Android asset 生成（`tools/build_dict.py` 扩展）🟡

### 7. 输入统计与日志

- [ ] 输入统计开关（默认关闭，仅本机）、字符数/按键数/输入时长 ✅/🟡
- [ ] 今日输入量、输入速度（字/分）、今日时段分布、候选选词次数、累计分钟/天等聚合视图 ❌
- [ ] 数据保留策略：30/90/180/365 天（`retention`）、清空记录 ❌
- [ ] 日志/诊断开关：Server 日志、TSF 日志、候选窗日志（`diagnostic_log` 等；Android 等价：本地调试日志开关，默认关、脱敏）❌
- [ ] 快捷短语/词库/统计页的导入导出与批量操作 UI ❌

### 8. 数据同步与更新

- [ ] 配置/词库/统计/模型同步：后端 `off`/WebDAV/S3（endpoint/region/bucket/path_style/prefix/access_key/secret_key/url/username/password）、自动上传周期、快照保留数、是否包含模型（`[sync]`）❌
- [ ] 冲突/覆盖策略、失败重试、凭据加密存储、默认关闭 ❌
- [ ] 应用内检查更新、下载、SHA256 校验、自动下载开关（`auto_download_update`）❌（需自建 Android 分发渠道后决定）
- [ ] 设置搜索、设置页繁体显示（`settings_traditional`，OpenCC 转换不改字符串）❌
- [ ] 帮助/使用文档/FAQ/反馈与交流/关于/开源许可/致谢 ✅/🟡

### 9. 设置与交互（Android 形态映射）

- [ ] 完整设置分区：常规/外观/输入/辅助码/整句与云候选/词库/AI/实用功能/快捷键/语音/统计/同步/高级/关于/反馈（参考 `server/src/settings/native/native_page_*.cpp`）🟡
- [ ] 语言与模式：默认语言中文/日文、中文方案（全拼/双拼/五笔/注音）、日文方案、简繁、全半角、中英标点、标点锁定 🟡
- [ ] 按应用记忆中英文状态（`ime_mode_scope`）、按应用默认语言、Vim 模式 Esc 自动切英文（`vim_mode_apps`）❌
- [ ] 密码/敏感输入自动英文（Android 可用 `IME_FLAG_NO_PERSONALIZED_LEARNING` 等，保持现有并核对）✅/🟡
- [ ] 快捷键体系 Android 化：切换语言、切换英文候选模式、切换全半角、切换标点、切换简繁、切换日文、提交拼音（Windows `[keybindings]`/`[language_bar]`/`[general]` 的触屏/外接键盘映射）❌
- [ ] 翻页/导航键配置：`- =`、`, .`、`[ ]`、Tab/Shift+Tab、PageUp/PageDown、滚轮、方向键/高亮导航（Android：外接键盘 + 候选条手势开关）🟡
- [ ] 候选条/键盘外观：候选字号、预编辑样式（原始/拼音分词/双拼转全拼/不显示）、候选窗横竖排/单行/固定宽高比/跟随光标、候选皮肤、候选文字色/首候选色/首候选底色、AI 徽标样式、来源徽标（`[appearance]`）🟡/❌
- [ ] 主题模式/深浅跟随/按组件主题（设置、候选、工具栏、菜单、emoji、键盘、语音等；`theme_*`）🟡
- [ ] 字体：中文字体、英文字体、默认/回退字体、字号（Android：内置 Noto Sans SC + 可选字体包，需版权/体积约束）🟡
- [ ] 皮肤：Windows 内置 Fluent/微信绿/石墨/杨柳青/秋桂/微软 + 外部 `skin.toml` 🚫 ✅→ Android 已有 M3 + 8 套键盘主题；可另做 Android 主题包（设计待定）
- [ ] 候选长按/右键菜单扩展：置顶、从用户词库删除、复制、查词典（Android 用应用内词典弹窗替代 DR Dict）、AI/翻译/朗读等 🟡
- [ ] 候选高亮/鼠标悬停等等桌面交互 → Android 触屏等价（长按/双击/拖动）🚫/映射

### 10. 已有 Android 能力（不得回归）

- [ ] 全拼/双拼 9 方案/九宫格/14 键/18 键/五笔/注音/辅助码基础/简拼混拼/整句/模糊音/日文罗马音/英文候选
- [ ] Gboard 风格键盘 1:1 布局、候选条与展开候选网格、按键气泡、长按替代键、角标滑动、空格滑动翻页/移动光标、退格手势
- [ ] Material 3 界面、Material You 取色、8 套键盘主题、深色模式、Noto Sans SC 字体
- [ ] 表情分类面板、符号面板、剪贴板历史面板、快捷短语管理基础、用户词库导入导出、输入统计基础
- [ ] 按键音效/震动反馈、密码框自动英文、回车动作图标、输入法启用引导页
- [ ] 现有 C API / JNI 稳定接口与主机端测试（`bash tests/run_tests.sh`）

### 11. 手写识别（保留功能）

- [ ] 手写候选板：键盘内手写面板，触控/手写笔书写后实时显示候选汉字/词，点选上屏；支持清空、退格、删除一笔、
      候选翻页/展开、手写面板收起回到键盘；与拼音组字互斥切换，不打断现有输入状态
- [ ] 识别引擎路线评审：Android ML Kit Digital Ink（端侧、需中文模型下载）或移植 msime 离线 Zinnia
      （`msime/crates/engine/src/handwriting/*`）；比较识别率、延迟、模型体积、离线/隐私、许可证后再定
- [ ] 识别候选策略：对齐 `order_handwriting_candidates`（候选去重/过滤/排序/无结果提示），不直接搬 Win32 面板绘制
- [ ] 支持语言与模型管理：中文（简/繁）、英文等按需启用；模型首次下载/离线包/删除，设置页可查看状态
- [ ] 手写笔支持：触控笔事件、笔迹绘制、防误触；普通触摸也可书写
- [ ] 隐私与权限：优先端侧离线识别；不上传笔迹；模型下载需用户确认；无网络权限也可使用已下载模型
- [ ] 设置页：手写开关、识别语言、手写面板入口、模型下载/删除、笔迹显示设置
- [ ] 测试：识别提供者可替换（mock），JVM/主机测试候选策略与状态机；真机 smoke 验证手写上屏与切换
- [ ] 备用：无 ML Kit/模型不可用时，给出提示并可回退系统手写输入法，不崩溃、不影响键盘输入

## 明确不做（非目标）

- TSF DLL、Win32/Direct2D 窗口、托盘、管道 IPC、Watchdog、Inno 安装器、代码签名发布链路
- 悬浮工具栏（除非 Android 单独批准做悬浮球并承担 `SYSTEM_ALERT_WINDOW` 风险）
- 屏幕键盘面板（Android IME 本身就是软键盘）
- Win32 皮肤 `skin.toml` / `skin.toml` 候选窗分层渲染格式的直接解析
- DR Dict 外部进程联动、`Ctrl+Shift+Enter`/`Ctrl+Alt+Enter` 全局钩子（用应用内查词替代）
- Windows 输入法图标替换（Win+Space 列表图标）
- 「静音其他应用播放声音」等 Android 系统不允许的能力
- 多语言 i18n 框架（保持简体中文界面，仅保留繁体显示）
- 未评审的第三方依赖、模型或超大资源包

## Owner 先决条件（未完成前不得搬运 Windows 源码）

- [ ] **许可证与 NOTICE 决策**：Windows 为 GPL-3.0；msime 仓库为 GPL-3.0-only、其 `crates/engine` 为 MPL-2.0
      （九宫格相关内嵌数据还含其各自许可）；Android 为 LGPL-2.1-or-later（含 fcitx5-android 壳层）。
      先确认最终许可证、可移植/可重写的代码与数据清单、第三方文件清单与 NOTICE 更新方式。
- [ ] **模型/词库分发策略**：内置 asset / 首次下载 / 可选包；体积与启动耗时上限（含手写识别模型）。
- [ ] **网络功能边界**：云候选/AI/翻译/语音/同步哪些内置、默认全关、隐私说明、密钥存储要求。
- [ ] **Android 交互映射确认**：实体键盘快捷键、按应用模式、候选条长按/手势、权限与前台服务。

## 仓库与协作约定

- 分支：从 `develop` 切分支，PR 合回 `develop`（若尚无 `develop`，由 Phase 0 建立）
- 提交信息：`type(scope): 摘要`，不加 `Co-Authored-By` 或任何 AI 生成标记
- 一个 PR 只做一个可独立评审的改动；跨引擎/UI 拆成引擎 PR + UI PR
- 新增配置项：在 `SettingsStore` 给出键名、默认值、迁移/重置行为，并同步设置页与测试
- 禁止提交 API Key / Token / 真实用户数据；网络能力必须可离线降级
- 不引入未在 issue 中批准的第三方依赖；新增依赖需评估许可证与体积
- UI 规范：尽可能参考 Gboard 与 fcitx5-android，简洁优雅，复用现有组件与交互（见「UI 与交互规范」）
- 必须保持 `bash tests/run_tests.sh` 通过；涉及 Android 端时 `./gradlew assembleDebug` 通过
- 引擎/C++ 代码遵守 C++17；Android 端新增/修改代码使用 Kotlin，禁止新增 Java 文件（除非 issue 明确说明）

## 交付方式（给实现者）

1. 按 `docs/porting-from-windows.md` 的里程碑，**先只做 Phase 0**；Owner 未确认许可证前不要复制 Windows 源码。
2. 语言硬规则：**引擎用 C++17；Android 端用 Kotlin**；msime 的 Rust 仅作算法参考，需用 C++ 重写。
3. 领取子任务时一次只做一个 issue / 一个 PR；在 PR 描述中写清测试命令与结果。
4. 发现规格不清或需要 Owner 决策时，在 issue 中列出选项与影响，不要自行拍板。
5. 每个 PR 完成需满足：
   - [ ] 主机端测试通过，且新增/修改行为有对应用例
   - [ ] 涉及 Android 端时 APK 构建通过，并附真机/模拟器验证步骤；新增/修改文件符合 Kotlin 要求
   - [ ] 设置项默认值、关闭行为与 Windows 语义一致（差异需说明）
   - [ ] 不修改无关文件，不提交密钥

## 里程碑（按子 issue 推进）

### Phase 0：基线与可验证工程（先做）
- [ ] 建立 `develop` 分支与 PR 流程
- [ ] Android 端 Java→Kotlin 迁移基线：Gradle Kotlin 插件、目录/风格约定、迁移 issue 清单
- [ ] CI：主机端 C++ 测试 + `./gradlew assembleDebug`
- [ ] 测试基建：按模块组织的主机测试与用例清单
- [ ] 配置项规范：键名/默认值/迁移/重置约定 + 设置页绑定模式
- [ ] 工程语言基线：接入 Kotlin Android 插件、制定现有 Java 迁移计划/规则（Android 端 Kotlin）
- [ ] 许可证与第三方依赖清单审计报告（提案，Owner 决策）
- [ ] 词库基线：锁定 `msime-seed-dicts` commit、接入可复现构建链路与 NOTICE 署名
- [ ] 项目 `AGENTS.md`（构建、测试、提交、许可证/密钥红线）

### Phase 1：本地引擎补齐（纯 C++，主机可测）
- [ ] msime 九宫格拼音完整化：频度先验/束搜索/种子缓存/简拼/英文 T9/混入/读音容错/错键前缀/精确拼写/网格辅助码/14·18 键/选读音锁定
- [ ] 全拼自动纠错（4 开关 + `*` 标记）
- [ ] 字母词（混排/补全/组句/车牌/管理）
- [ ] 五笔选项（混拼音/编码提示/Z 模式/自动上屏/分版本调频）
- [ ] 辅助码完整化（双拼全套开关、自定义方案）
- [ ] 本地快捷模式：V 完整语义、U、S、J、Y、R、T 手写日期解析、以词定字、二三候选
- [ ] 快捷短语完整化（混入/调频/多行/批量导入导出）
- [ ] 候选混输总开关与精确排位规则
- [ ] 调频 5 模式 + 触发次数/步长 + 分方案
- [ ] 用户词库持久化/恢复/导入导出与词库管理 API

### Phase 2：日文、英文与模型
- [ ] 九宫格/整句 N-gram、Octagram、神经重排、个人上下文重排、敏感词置放（仅整句/排序，不涉及其他语言方案）
- [ ] 日语词典/候选/假名编辑/预编辑样式/JIS 键位/标点/日语词库管理
- [ ] 日语整句/词尾补全/片假名统计模型
- [ ] 英文完整模式（短语/纠错/自动空格/音标释义/独立模式）
- [ ] 简繁转换升级 OpenCC
- [ ] N-gram 语言模型移植与模型包策略
- [ ] 神经重排（NEON/标量）评估与可选启用
- [ ] 搭配/上下文重排、Google 矩阵整句（评估）

### Phase 3：应用层与数据管理
- [ ] 手写识别：手写面板 + 识别引擎（ML Kit/离线 Zinnia 待评审）+ 模型管理 + 真机测试
- [ ] 候选条能力补齐（预编辑样式/分页/注释/长按菜单）
- [ ] 设置页扩展框架与搜索/繁体显示/配置备份恢复
- [ ] 词库管理页（分页/增删改/批量删除/TSV 导入导出/字母词/种子词库）
- [ ] 快捷短语管理、输入统计完整化
- [ ] 统一面板（Emoji/颜文字/符号/剪贴板/最近使用）
- [ ] 按应用模式记忆、Vim Esc 切英文、密码框英文、外接键盘快捷键映射
- [ ] 主题扩展（中国风预设/外部主题包方案）
- [ ] UI 一致性巡检：所有新增页面/面板按 Gboard + fcitx5-android 风格与简洁优雅标准验收

### Phase 4：网络与语音（默认关闭、需 Owner 确认后启动）
- [ ] 凭据加密存储、网络超时/取消、脱敏日志、隐私开关、代理设置
- [ ] AI 联想（OpenAI 兼容、多提供商、提示词/位置/缓存）
- [ ] 谷歌云候选
- [ ] 候选翻译（本地 + 在线多提供商 + 自定义翻译文件）
- [ ] 语音输入（权限/前台服务/多 ASR 提供商/润色/本地 ASR）
- [ ] 数据同步（WebDAV/S3、快照、冲突策略，需单独设计评审）
- [ ] 应用内更新（视 Android 分发方案决定）

## 相关文档
- `docs/porting-from-windows.md`
- `.github/ISSUE_TEMPLATE/port-feature.md`
- `MSIME-Windows/docs/features.md`
- `MSIME-Windows/installer/default_config/config.default.toml`
- `MSIME-Windows/docs/project-structure.md`
- `msime-seed-dicts` README / NOTICE / `upstream.lock.json`
- `docs/porting-from-msime-engine.md`
- `msime/crates/engine` @ `4d61487564`

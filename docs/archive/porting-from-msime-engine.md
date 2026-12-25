# 从 msime（Rust）引擎移植九宫格拼音算法

写于立项时，现状以 [architecture.md](../architecture.md) 与各规格为准。

<!-- 仓外快照：msime@4d61487564 本文是移植前的对照记录，不做引用核对，不当现状读 -->

> 基线：`msime @ 4d61487564`（2026-12-24）
> 范围：**只移植 `msime/crates/engine` 的九宫格拼音算法**（9/14/18 键全拼网格）。
> 明确不移植：注音、粤语、韩文、越南文、藏文、笔画、日文假名九键、九键双拼/14·18 键双拼、
> 多语言连续输入、触屏/滑行/光标编辑/联想、`/` `@` `C` `S` URL 等本地模式、
> 通用学习日志 v4/同步/词库代次等非九键模块。
>
> 许可证：`msime` 仓库整体 GPL-3.0-only，`crates/engine` 为 MPL-2.0（不附 Exhibit B），
> 内置数据含 CC-BY/BSD/Unicode/OpenCC 等许可（见 `msime/crates/engine/README.md`）。
> 移植前必须纳入 Owner 许可证决策（见总纲 issue）。

## 1. 现状对比

当前 `msime-android/engine` 约 5.3k 行 C++，其中九宫格实现 `engine/src/nine_key.cpp` 仅 357 行，
只做了基础分组/束搜索/简单补全/英文 T9。

`msime/crates/engine/src/nine_key.rs` 约 10k 行，加上 `src/nine_key/*` 6 个模块
（`grid_direct`、`grid_exact`、`grid_helpcode`、`lenient_reading`、`precise`、`typo_prefix`）
和音节频度表，才构成完整九宫格拼音算法。
其中 `grid_direct` 不移植，原因见[九宫格规格](../features/nine-key.md)的〈范围〉。

## 2. 九宫格拼音模块对照

| 能力 | msime Rust | msime-android 现状 | 优先级 |
|---|---|---|---|
| 9 键 T9 分组 | `nine_key.rs` (`KEYPAD`/`DIGIT_LETTERS`) | 已有基础 | 对齐 |
| 14/18 键全拼网格 | `FOURTEEN_KEY_GROUPS`、`EIGHTEEN_KEY_GROUPS` | 已有基础 | 对齐 |
| 完整音节拼写表 | `SpellingTable`（组码前缀、完整/未完成） | 有基础 | 高 |
| 音节频度先验 424 条 | `nine_key/syllable_frequency.tsv` | 简单权重 | 高 |
| 路径束搜索/上限 | `PATH_LIMIT=48`、`DIGIT_LIMIT=48`、`QUERY_PATH_LIMIT=24`、`CANDIDATE_LIMIT=128` | 简化 | 高 |
| 种子路径保留与刷新 | `SEED_*`、`SEEDED_*` | 无 | 高 |
| 九键简拼/首字母编码 | `INITIALS_*`、`query_jianpin_codes_per_table` | 基础 | 高 |
| 音节行与简拼行交错 | `SYLLABLE_ROWS_BEFORE_INITIALS` | 无 | 高 |
| 九键英文 T9 | 前缀索引、`append_keypad_ranked`、`seat_nine_key_english` | 基础线性匹配 | 中 |
| 九键混入 emoji/颜文字/符号/日期/短语 | `EXPRESSIVE_READING_LIMIT=8` 等 | 部分 | 高 |
| 九键整句/重排缓存 | `RERANK_CACHE_ENTRIES`、共享模型 | 基础 | 高 |
| 读音选择/锁定拼写 | `nine_key_spellings`、`choose_nine_key_spelling`、`locked` | 无 | 高 |
| 读音容错切分 | `nine_key/lenient_reading.rs` | 无 | 高 |
| 错键前缀候选 | `nine_key/typo_prefix.rs` | 无 | 高 |
| 精确拼写模式 | `nine_key/precise.rs`、`precise_nine_key` | 无 | 中 |
| 网格精确字母手势 | `nine_key/grid_exact.rs` | 无 | 中 |
| 网格辅助码 | `nine_key/grid_helpcode.rs` | 无 | 高 |
| 网格直接辅助码/斜杠 | `nine_key/grid_direct.rs` | 无 | 不做 |
| 单字/笔画筛选 | `nine_key_single_character`、`nine_key_strokes` | 无 | 中 |
| 长度上限先选首选 | `grid_limit_pick_ready` | 无 | 中 |
| 九键学习/调频/置顶/删除 | `user_dictionary/*` 中九键相关部分 | 简单 TSV | 高 |
| 候选混入排位与测试 | `nine_key/*_tests.rs` | 无对应 | 高 |

## 3. 推荐移植顺序

1. **网格基础与排序**：音节拼写表、频度先验、路径束搜索、种子/缓存、简拼/首字母、
   行交错、候选上限 → 先保证 `64426 → 你好`、长句、前缀等基础回归。
2. **候选行为**：读音选择/锁定、单字/笔画筛选、英文 T9、混入 emoji/颜文字/符号/日期/短语。
3. **容错与辅助**：`lenient_reading`、`typo_prefix`、`precise`、`grid_exact`、`grid_helpcode`。
4. **九键学习**：选词学习/调频/置顶/删除持久化、整句学习上限。
5. **整句/重排**：与全拼/双拼共享的 N-gram、神经重排、个人上下文（只做九键所需的接口）。

## 4. 实现约束

- 全部逻辑保持纯 C++17，能在主机端 `tests/run_tests.sh` 测试；不引入 Android 依赖；Rust 仅作参考，重写为 C++17。
- Android 侧（JNI 封装、键盘/设置/面板）使用 Kotlin，不新增 Java。
- 每个子 issue 必须从 `msime/crates/engine/src/nine_key/*_tests.rs` 或 `tests/ninekey_*.rs`
  抽具体输入/输出用例，固定排序与边界行为。
- 数据文件（如 `syllable_frequency.tsv`）单独列出来源与许可证，别静默复制。
- 词库/符号等资源统一取同组织 `metasequoiaime/msime-seed-dicts`（保留 NOTICE 与上游许可，固定 commit）。
- 先确认许可证结论再决定「移植/改写」；不得把未确认许可的代码或数据直接复制进仓库。
- 手写识别不属于九宫格拼音范围；Android 手写识别作为独立功能另行实现（ML Kit Digital Ink / 可选离线 Zinnia 评审）。

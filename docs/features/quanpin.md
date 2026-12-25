# 全拼与整句

管辖代码：`engine/src/schemes/quanpin.cpp`、`engine/src/lookup/fuzzy.cpp`、`engine/src/lookup/lattice.cpp`

<!-- 不在本仓：sentence_show_next_on_duplicate sentence_source_badge context_candidate_rerank prefix_completion_min_chars autocorrect_transposition autocorrect_neighbor autocorrect_deletion autocorrect_insertion -->
<!-- 不在本仓：autocorrect_marker NiDa minus_equal quanpin_quote_selects_third quote_selects_third association.sentence_neural_keyboard association.sentence_show_next_on_duplicate association.sentence_source_badge -->
<!-- 不在本仓：association.context_candidate_rerank association.prefix_completion_min_chars input.word_to_character input.word_to_character_keys input.second_third_semicolon_quote input.second_third_shift input.second_third_ctrl input.quanpin_quote_selects_third -->
<!-- 不在本仓：sentence_google sentence_neural_desktop input.fuzzy_pinyin input.fuzzy_z_zh input.fuzzy_c_ch input.fuzzy_s_sh input.fuzzy_n_l input.fuzzy_f_h -->
<!-- 不在本仓：input.fuzzy_r_l input.fuzzy_an_ang input.fuzzy_en_eng input.fuzzy_in_ing input.fuzzy_ian_iang input.fuzzy_uan_uang build_binary docs/format.md -->

本文规定全拼的整句、长词补全、自动纠错、大写原样、以词定字、二三候选键、隔音符的行为，以及整句所用语言模型的取舍。字母词另见 [latin-words.md](latin-words.md)。

例子默认条件：安卓随包词库 `pinyin.dict`，没有用户词，没有语言模型，设置取默认值。标「待核」的例子没有实际运行过。

## 范围

对应 issue #1 的 1.1 与第 2 节。

| 清单项 | 安卓现状 |
|---|---|
| 整句输入（音节图加词格） | 部分：有启发式词格，没有语言模型 |
| 整句来源：词格、Google、神经（桌面档、键盘档）、来源标记、重复显示下一句 | 部分：只有词格 |
| 长词前缀补全 | 部分：3 个音节起补，最多 2 条，没有残片过滤 |
| 全拼自动纠错 4 类与标记 | 没有 |
| 大写字母开头原样候选 | 已有 |
| 以词定字 | 没有 |
| 二三候选键 | 没有 |
| 全拼隔音符 | 部分：引擎认 `'`；软键盘与三候选键的关系没有 |
| N-gram 语言模型 | 没有 |
| 神经整句重排、上下文候选重排 | 没有 |
| 搭配模型、Google 矩阵整句 | 没有，见「语言模型」的取舍 |
| 整句开关与模型管理 | 部分：只有整句总开关 |

## 候选顺序

以下是 `arrangement` 对全拼中文候选的排法，从前到后：

| 次序 | 内容 |
|---|---|
| 1 | 大写原样候选（有的话固定占首位） |
| 2 | 覆盖整串输入的词库词（精确、用户词、简拼、模糊音，相对次序不变）；纠错候选按「自动纠错」一节插入 |
| 3 | 整句候选 |
| 4 | 只覆盖输入前一部分的词 |

再按以下规则调整位置：

- 长词补全放在第 2 位。
- 字母词占首页最后一个普通候选的位置，见 [latin-words.md](latin-words.md)。
- 固定位置的候选停在指定位置。有大写原样候选时，固定在第 N 位的显示在第 N+1 位。
- 同一文字只出现一次，保留靠前的那条。

## 整句

### 行为

- 输入切得出 2 个及以上完整音节时，给出整句候选。切分里有声母简拼或半截音节时不出整句。
- 每个整句来源最多出 1 条。整句只覆盖整串输入，不为前缀另外造句。
- 整句排在「整键命中的词库词」之后，不压过词库里真有的词。
- 整句与列表里已有候选的文字相同时，默认这一来源不出行。`sentence_show_next_on_duplicate` 开启时，改出该来源下一条文字不同的句子。
- 手动隔音符是切分边界，整句遵守它。
- 选中整句，整串输入一次上屏。
- 有语言模型时，句子按模型概率排序。词库权重只在模型分不出高下时起作用。
- 生僻读音不参与凑句：某个读音在该拼音的全部权重里占比极小时，含它的句子降分。

| 输入 | 条件 | 结果 |
|---|---|---|
| 两个及以上音节、词库没有整词 | 整句开 | 列表里有一条覆盖整串的整句 |
| 同上 | 整句关 | 没有整句行，其余候选的相对顺序不变 |
| `zhongguo` | 整句开 | 首选「中国」；整句与它相同时不重复出现 |
| `zhg` | 整句开 | 只有简拼候选，没有整句 |
| `gunqi` | 装了语言模型 | 整句不是「卷七」（「卷」读 gun 是生僻读音），待核 |

### 来源

| 来源 | 显示标记 | 安卓 |
|---|---|---|
| 词格（有语言模型时按三元模型打分，没有时按启发式） | `〔Trigram〕` | 做 |
| 神经键盘档：从词格的前 12 条整句里挑一条 | `〔神经K〕` | 做，排在 N-gram 之后 |
| 神经桌面档 | `〔神经D〕` | 手机上不做 |
| Google 解码器 | `〔Unigram〕` | 不做 |
| 搭配模型 | `〔万象〕`等 | 暂不做 |

- 标记由 `sentence_source_badge` 控制，默认关。安卓显示在候选的注释位置。
- 只开神经来源时，词格仍在内部生成备选，只显示神经选中的那一条。
- 两个来源选中同一句时合并成一行。
- 同时有神经行和词格行时，神经行在前。两者选中同一句时，这一行保留词格的位置并排到最前。
- 神经结果晚于按键返回。组合版本号变了就丢弃。用户正高亮的候选不因它到达而换掉。
- 神经模型把已上屏的前文（最近 64 个字符）当作上下文。密码框与不要个性化学习的输入框不给前文。

### 上下文候选重排

`context_candidate_rerank` 开启、有前文、且键盘档模型可用时，按前文重排「完整读音的词库候选」中排在最前的至多 32 个（单字与词组都算）。

- 只有这些候选彼此交换位置。整句、前缀、模糊音、纠错候选位置不动。
- 不改词库权重，不影响调频。
- 结果晚到时按外部候选处理（见 [规格](../spec.md)）。

## 长词补全

首选已经是一个覆盖整串输入的长词时，在第 2 位给出以它开头的更长的词。

触发条件（全部满足）：

- 开关开启，没有正在用辅助码。
- 首选是词库词或整句，覆盖整串输入，音节全部完整。
- 首选字数不少于 `prefix_completion_min_chars`（默认 4），且字数等于音节数。
- 首选不是字母词。

找哪些词：

| 首选类型 | 找法 | 过滤 |
|---|---|---|
| 词库词 | 读音以它开头，且文字也以它开头 | 要过滤 |
| 整句（前几个字是猜的） | 只按读音找 | 不过滤 |

词库词首选的过滤，一条补全满足任一项才能显示：

- 词库权重高于长词的出厂底值（当前词库是 10），或用户选过它；
- 以首选开头的更长词只有这一个；
- 比首选多 2 个字及以上，且语言模型认可这几个字接在首选后面。

没有语言模型时第三项不成立。

只出 1 条。排序：能显示的里面先看模型分，再看词库权重，再取字数少的。补全的词已经在列表里时，把它移到第 2 位。

选中补全词，整串输入一起上屏。补全词按它自己的读音调频，可以删除，不能置顶或固定位置。

| 输入 | 条件 | 结果 |
|---|---|---|
| `zhonghuarenmin` | 默认 | 第 2 位「中华人民共和国」 |
| `makesizhu` | 默认 | 第 2 位「马克思主义」 |
| `chuangqianmingyue` | 默认 | 第 2 位「床前明月光」 |
| `aganzhengzhuan` | 默认 | 首选「阿甘正传」，第 2 位「阿甘正传电影」（唯一的更长词） |
| `rengongzhineng` | 默认，没有模型 | 首选「人工智能」，不补（更长的词很多且都是底值权重） |
| `zhongguo` | 默认 | 不补（首选不足 4 字） |
| `zhonghuarenmin` | 开关关 | 没有补全行 |

表中结果是否成立取决于首选是哪一类，待核。

## 自动纠错

只用于全拼。4 个开关各管一类手误，互不联动。

| 开关 | 手误 | 例子 |
|---|---|---|
| 换位 `autocorrect_transposition` | 相邻两个字母顺序颠倒 | `sahng` 当作 `shang` |
| 邻键 `autocorrect_neighbor` | 按成 QWERTY 上相邻的键 | `shabg` 当作 `shang` |
| 漏键 `autocorrect_deletion` | 少敲一个字母 | `shng` 当作 `shang`、`sheng` |
| 多键 `autocorrect_insertion` | 多敲一个字母，且它与前后某个字母在键盘上相邻 | `sjhang` 当作 `shang` |

### 什么时候纠

输入切不成合法拼音时才纠。下列输入视为有意这样打，不纠：

| 形状 | 例子 |
|---|---|
| 全部是完整音节 | `fangan` |
| 一个声母加完整音节（混合简拼） | `ywen`、`sshang` |
| 完整音节加末尾一个辅音字母 | `zheg` |
| 含隔音符 | `xi'an` |

末尾单个元音不算简拼：`gau` 要纠。全是辅音的串照样纠，但词库里有对应的简拼词时，简拼词排在纠错结果前面。

每个音节最多纠一处，整串最多纠 3 处。只纠 3 个字母及以上的错拼。

邻键开关另有一个最后手段：按上面几类都解释不了时，允许把任意一个字母替换成别的字母，排在最后。

### 排位

1. 能按原样字母拼出的词库整词排在纠错结果前面。
2. 纠错读法之间，纠的处数少的在前。
3. 处数相同时，代价从低到高：换位、漏键、多键、邻键。
4. 代价相同的读法按词频混排。
5. 代价高的读法不靠词频越过代价低的读法。

### 标记、上屏与学习

- `autocorrect_marker` 开启时，纠错来的候选在显示文字末尾加 `*`。上屏、复制、学习用的文字不带 `*`。
- 只给读音覆盖整个纠错读法的候选加标记，前缀单字不加。
- 选中纠错候选，消耗它实际盖住的按键数，多敲或漏敲的字母不残留。
- 按纠正后的读音学习。
- 预编辑显示用户敲的原字母，分隔位置按纠正后的音节放。
- 换位或邻键开启时，`nue`、`lue` 这类 ü 的别写也算纠错并带标记。两个都关时行为与现在一致。

| 输入 | 打开的开关 | 结果 |
|---|---|---|
| `sahng` | 换位 | 首选「上*」，上屏「上」 |
| `shabg` | 邻键 | 首选「上*」 |
| `shng` | 漏键 | 首选「上*」，列表里有「生*」 |
| `sjhang` | 多键 | 首选「上*」 |
| `zhognguo` | 换位 | 首选「中国*」 |
| `zhngguo` | 漏键 | 首选「中国*」；选中后组合为空 |
| `nihoa` | 换位 | 首选「你好*」 |
| `gau` | 换位、邻键 | 「挂*」（换位）排在 `gai`（邻键）的字前面，待核 |
| `bqng` | 邻键 | 首选「并且能够」（简拼，无标记），「帮*」排在后面，待核 |
| `zheg` | 全开 | 与全关时相同 |
| `sahng` | 全关 | 与没有纠错功能时相同 |

### 依赖语言模型的两项扩展

装了语言模型时另做下面两项，没有模型时不做：

- **合法输入上的纠错**：输入本身能切成合法音节，但换位、漏键或多键读法的整句概率明显更高时，它排首位或第 2 位。邻键不参与。
  例：`jiuzheeyang` 把「就这样」给在前两位，待核。
- **长句容错**：超过 4 个音节、纠错处数超出上限的长句，用模型在纠错读法与简拼展开之间选整句，待核。

## 大写原样候选

输入首字母大写、且整串只有字母时，首位给原样文字，中文候选顺延。

- 选中原样候选不进用户词库，不调频。
- 末尾大写字母触发辅助码时，原样候选照样在首位，其后是辅助码筛过的中文候选。
- 只用于全拼与双拼。

| 输入 | 结果 |
|---|---|
| `NiDa` | 首选「NiDa」，第 2 位起是 `nida` 的中文候选 |
| `nida` | 没有原样候选 |
| `Ni'hao` | 没有原样候选（含非字母） |

软键盘上点一次 Shift 再点字母键即输入大写。

## 以词定字

开启时，按键取当前高亮候选的首个或末个汉字上屏。

- `word_to_character_keys = brackets`：`[` 取首字，`]` 取末字。`minus_equal`：`-` 取首字，`=` 取末字。
- 同一组键设为翻页键时，翻页优先，以词定字对这组键不生效，设置页把该选项置灰。
- 只上屏那一个汉字。候选只覆盖输入前一部分时，剩下的按键继续组字。
- 候选里没有汉字，或没有组合时，按键按原样处理。
- 字母和符号不算汉字：「T恤」的首字与末字都是「恤」。
- 不为这个单字学习新词。

| 输入 | 按键 | 结果 |
|---|---|---|
| `zhongguo` | `[` | 上屏「中」 |
| `zhongguo` | `]` | 上屏「国」 |
| 空 | `[` | 应用收到 `[`（中文标点下按标点规则） |

触屏做法：长按候选的菜单里加「上屏首字」「上屏末字」两项（与现有置顶、删词菜单同一处），只在候选有 2 个及以上汉字时出现。外接键盘用上面的按键。

## 二三候选键

有候选时，按键直接上屏第 2 或第 3 个候选。三组键各有开关，默认全关。

| 组 | 第 2 个 | 第 3 个 |
|---|---|---|
| 分号与单引号 | `;` | `'` |
| Shift | 左 Shift | 右 Shift |
| Ctrl | 左 Ctrl | 右 Ctrl |

- Shift 与 Ctrl 要单按并在 0.5 秒内松开，中间没有别的键。组字时它们不再切换中英文；没有组合时照旧。
- 全拼下 `'` 默认是隔音符，只有 `;` 生效。`quanpin_quote_selects_third` 开启后 `'` 才选第 3 个。
- `;` 是当前双拼方案的韵母键或辅助码引导键时保持原用途。开启本组会撤掉分号引导键；把分号设为引导键会关掉本组。
- 日语模式、注音方案、英文候选模式不生效。
- 候选不足时，按键按没开这个功能处理。

| 输入 | 条件 | 结果 |
|---|---|---|
| `nihao` 后按 `;` | 本组开 | 上屏列表第 2 个候选 |
| `xi` 后按 `'` | 本组开，`quote_selects_third` 关 | 组合变成 `xi'` |
| `xi` 后按 `'` | 两个开关都开 | 上屏第 3 个候选 |

只用于外接键盘。软键盘上直接点候选，不提供等价按键。前提是输入法服务接收外接键盘的字母、标点与修饰键。

## 隔音符

- 组合非空时，`'` 进入组合，作为强制音节边界。组合为空时 `'` 按标点处理。
- 含 `'` 的输入不纠错，不混入英文候选。
- 选词只消耗一部分时，紧跟的 `'` 一起消耗。
- 只用于全拼。双拼下 `'` 不进组合。

| 输入 | 结果 |
|---|---|
| `xian` | 首选「先」 |
| `xi'an` | 首选「西安」，没有「先」 |
| `fang'an` | 首选「方案」 |
| `fan'gan` | 首选「反感」 |

触屏做法：全拼组字时软键盘提供可点的 `'` 键位（复用现有键盘的空位或长按项，与 Gboard 中文拼音的分词键一致）。外接键盘直接按 `'`。

## 设置项

键照 Windows 的 `节.键`。

| 键 | 类型 | 默认 | 范围 | 关闭时的行为 |
|---|---|---|---|---|
| `association.sentence_wordlattice` | 布尔 | 安卓开（现有整句开关 `opt_sentence`）；Windows 关 | | 没有词格整句行 |
| `association.sentence_neural_keyboard` | 布尔 | 没单独设过时跟随 `association.sentence_wordlattice` | | 没有神经整句行；没有模型时开着也无效果 |
| `association.sentence_show_next_on_duplicate` | 布尔 | 关 | | 重复时该来源不出行 |
| `association.sentence_source_badge` | 布尔 | 关 | | 不显示来源标记 |
| `association.context_candidate_rerank` | 布尔 | 关 | | 候选按词频排 |
| `association.prefix_completion` | 布尔 | 开（现有 `opt_prefix_completion`） | | 没有补全行 |
| `association.prefix_completion_min_chars` | 整数 | 4 | 3 到 8 | 不进设置页 |
| `quanpin.autocorrect_transposition` | 布尔 | 关 | | 不纠换位 |
| `quanpin.autocorrect_neighbor` | 布尔 | 关 | | 不纠邻键 |
| `quanpin.autocorrect_deletion` | 布尔 | 关 | | 不纠漏键 |
| `quanpin.autocorrect_insertion` | 布尔 | 关 | | 不纠多键 |
| `quanpin.autocorrect_marker` | 布尔 | 开 | | 纠错候选不加 `*` |
| `input.word_to_character` | 布尔 | 开 | | 按键按原样处理，长按菜单没有两项 |
| `input.word_to_character_keys` | 枚举 | `brackets` | `brackets`、`minus_equal` | |
| `input.second_third_semicolon_quote` | 布尔 | 关 | | `;` `'` 保持原用途 |
| `input.second_third_shift` | 布尔 | 关 | | Shift 保持原用途 |
| `input.second_third_ctrl` | 布尔 | 关 | | Ctrl 保持原用途 |
| `input.quanpin_quote_selects_third` | 布尔 | 关 | | 全拼的 `'` 是隔音符 |

大写原样沿用安卓现有的开关 `android.uppercase_literal`（存储键 `opt_uppercase_literal`，默认开），Windows 没有对应开关。

神经整句：用户没有单独设过 `association.sentence_neural_keyboard` 时，它取 `association.sentence_wordlattice` 的值，关掉整句输入的用户看不到神经整句行。设过之后按它自己的值。

Windows 的 `sentence_google`、`sentence_neural_desktop`、`sentence_collocation_*` 在安卓不提供。

### 模糊音

| 键 | 类型 | 默认 | 范围 | 关闭时的行为 |
|---|---|---|---|---|
| `android.fuzzy_rules` | 整数（位集） | 0 | 0–2047 | 某位为 0 时不做那一项模糊匹配 |

存储键是已发布的 `fuzzy_rules`。位从低到高与 Windows 的 11 个开关一一对应。Windows 另有总开关 `input.fuzzy_pinyin`，互通时这样换算：

- 导入：总开关关时取 0；开时按位转换。
- 导出：不为 0 时总开关写开，11 项按位写出；为 0 时只写总开关关，不写那 11 项，对方原有的选择保留。

| 位 | 模糊音 | Windows 键 |
|---|---|---|
| 0 | z / zh | `input.fuzzy_z_zh` |
| 1 | c / ch | `input.fuzzy_c_ch` |
| 2 | s / sh | `input.fuzzy_s_sh` |
| 3 | n / l | `input.fuzzy_n_l` |
| 4 | f / h | `input.fuzzy_f_h` |
| 5 | r / l | `input.fuzzy_r_l` |
| 6 | an / ang | `input.fuzzy_an_ang` |
| 7 | en / eng | `input.fuzzy_en_eng` |
| 8 | in / ing | `input.fuzzy_in_ing` |
| 9 | ian / iang | `input.fuzzy_ian_iang` |
| 10 | uan / uang | `input.fuzzy_uan_uang` |

## 语言模型

### 结论

| 模型 | 建议 | 体积 | 许可 |
|---|---|---|---|
| 三元语言模型 `sc.lm`（KenLM 读取） | 做，可选下载或导入 | 34.7 MB | 读取库与模型都是 LGPL-2.1-or-later |
| 键盘档神经模型 | 第二步，可选下载 | 约 8.4 MB | Apache-2.0 |
| 桌面档神经模型 | 不做 | 约 25.7 MB | Apache-2.0 |
| 搭配模型（`.gram`） | 暂不做 | 万象约 384 MB，小包数 MB 到数十 MB | 万象为 CC BY 4.0 |
| Google 矩阵整句 | 不做 | 词典约 1 MB | Apache-2.0 |

### 三元模型

- **读取库**：上游 [kpu/kenlm](https://github.com/kpu/kenlm) 的查询部分，固定提交，登记进 `NOTICE.md`。不从 Windows 仓复制。
- **数据源**：libime 发布的 `lm_sc.arpa`（下载包 77.7 MB；一元 27 万、二元 479 万、三元 219 万条）。
- **生成**：脚本下载固定版本的源文件，校验 SHA256，用 KenLM 的 `build_binary` 转成量化 trie（阶数 3，概率与回退权重量化），产物约 34.7 MB。构建可复现，产物也校验 SHA256。
- **分发**：不进 APK。随包资源现在约 29 MB，放进去体积超过翻倍。用户在设置页点下载（发布附件，校验 SHA256），或从文件导入。下载只由用户发起。
- **加载**：后台线程 `mmap` 并预读，完成前按没有模型处理。

换掉它的前提条件：所有者不接受引入 KenLM 时，改用本仓自定格式的量化 trie 和自写读取代码，数据源与生成方式不变。裁掉三元、只留高频二元可以压到约 10 MB，准确率影响没有测过。

### 神经模型

- 模型与格式说明来自 [chinese-ime-lm](https://github.com/metasequoiaime/chinese-ime-lm)。仓库根许可是 GPL-3.0，`reference/` 参考实现与发布的权重标为 Apache-2.0。推理只依据 `reference/` 自写 C++，带 NEON 与标量两条路径。格式文档 `docs/format.md` 在 `reference/` 之外，能否据以实现由仓库所有者确认。
- 只在后台线程跑，结果按外部候选送回。
- Apache-2.0 的代码并入 LGPL-2.1-or-later 的作品时，分发需按 LGPL-3 行使「或更高版本」。引入前由仓库所有者确认。

### 耗时预算

下列是设计目标，没有实测；实现时在 arm64 中端机上量并写进测试。

| 环节 | 目标（P95） |
|---|---|
| 单键总耗时（含整句与纠错） | 16 ms 以内 |
| 词格整句（12 音节以内，复用上一键的结果） | 8 ms 以内 |
| 纠错切分 | 4 ms 以内 |
| 模型打开与预读 | 后台 1 秒以内 |
| 神经重排一次 | 后台 150 ms 以内 |

超出单键预算时先减小词格束宽；仍超出时，长于 20 个音节的输入不出整句。

### 降级

| 情况 | 行为 |
|---|---|
| 没有三元模型 | 整句按现有启发式打分；依赖模型的纠错扩展不做 |
| 模型文件损坏或校验失败 | 同上，设置页标「不可用」 |
| 模型正在加载 | 同「没有模型」 |
| 没有神经模型 | 没有神经行，不做上下文重排 |
| 删除模型 | 下一次按键起回到没有模型的行为 |

关闭或缺失模型时，候选与从没装过模型时逐字一致。

## 边界

| 情况 | 行为 |
|---|---|
| 空组合 | 上述按键全部按原样处理 |
| 输入超长 | 纠错与整句超出上限后不再生效，简拼与前缀候选照常 |
| 切换方案或中英文 | 清空组合；纠错、隔音符只在全拼恢复生效 |
| 词库缺失 | 只剩原样候选，不崩溃 |
| 密码框 | 不学习，不给神经模型前文 |

## 数据

| 资源 | 体积 | 来源 | 分发 |
|---|---|---|---|
| 纠错对照表 | 约 1.7 万条 | 由合法音节表和 QWERTY 相邻关系按上文四类规则生成 | 构建时或首次使用时生成，不引用外部表 |
| `sc.lm` | 34.7 MB | libime 语料模型 | 按需下载或用户导入 |
| 键盘档神经模型 | 约 8.4 MB | chinese-ime-lm 发布附件 | 按需下载或用户导入 |

## 拆分顺序

每步可独立评审。引擎部分都有主机端测试。

| 步 | 内容 | 模块 | 依赖 |
|---|---|---|---|
| 1 | 长词补全改为本规格 | `lookup`、`arrangement` | 无 |
| 2 | 以词定字（引擎取字） | `session`、`output` | 无 |
| 3 | 以词定字的长按菜单与设置项 | `candidates`、`contracts` | 2 |
| 4 | 隔音符键位与部分选词时的消耗 | `keyboard`、`composition` | 无 |
| 5 | 纠错：生成对照表、切分、排位、标记、消耗对齐 | `lookup`、`arrangement`、`composition` | 无 |
| 6 | 纠错设置项与设置页 | `contracts`、`settings` | 5 |
| 7 | 外接键盘按键接入 | `ime` | 无 |
| 8 | 二三候选键与以词定字的按键 | `ime`、`session` | 7、2 |
| 9 | 整句来源接口（来源标记、去重补位） | `lookup`、`arrangement` | 无 |
| 10 | KenLM 引入与模型生成脚本 | `resources`、`tools/` | 所有者批准 |
| 11 | 词格接模型打分，缺模型降级 | `lookup` | 9、10 |
| 12 | 模型下载、导入、删除与设置页 | `resources`、`settings`、`net` | 10 |
| 13 | 合法输入纠错与长句容错 | `lookup` | 5、11 |
| 14 | 神经推理与异步重排、上下文重排 | `lookup`、`session` | 11、所有者批准 |

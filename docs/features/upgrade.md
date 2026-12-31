# 从已发布版升级

管辖代码：`app/src/main/java/app/msime/android/upgrade/`、`app/src/main/java/app/msime/android/ime/ReleasedDataActivity.kt`、`engine/src/learning/user_import.cpp`

<!-- 不在本仓：zhuyin_simplified_output unixepoch() -->
<!-- 不在本仓：pinned_candidates pinned_candidate_state learning_sync_clock quick_parases expanded_category files/shuangpin/custom/upgraded.toml -->
<!-- 不在本仓：quanpin.autocorrect_missing quanpin.autocorrect_extra helpcode.shuangpin_helpcode_trigger_ helpcode.shuangpin_mid_sentence_helpcode_ helpcode.shuangpin_direct_helpcode_ ai_assistant.token -->
<!-- 不在本仓：categoryId -->
<!-- 不在本仓：otherLetter created_at input.learning input.frequency_mode input.chinese_punctuation -->
<!-- 不在本仓：general.app_theme plugin.toml voice_input.asr_tokens app_theme_seed_light app_theme_seed_dark wubi_phrase_placement -->

已发布版指包名同为 `app.msime.android` 的 0.11.0 及更早版本。本页写清旧版把用户数据存在哪、什么格式，每一项怎样进到本仓。写代码只看本页，不看旧版源码：旧版是另一种许可。

用词：

| 词 | 意思 |
|---|---|
| 旧版、本应用 | 已发布版；本仓构建的应用 |
| 导入模块 | 唯一认识旧版格式的模块。它读旧文件，词、短语、剪贴板、统计经本仓各模块的导入接口写入；设置和几个用户文件（辅助码表、自定义双拼、翻译表）直接写 |
| 旧日志库 | 旧版记用户词和学习记录的 SQLite 库 `msime_user.db` |
| 旧工作词库 | 旧版从内置词库复制出来、写入了学习结果的那一份词库 |

下文路径都相对应用私有目录 `files/`。`<状态>` 指 `bootstrap/state/`。

## 总规则

- 旧文件一律只读。迁移成功也不删。
- SQLite 库连同 `-wal` 复制到 `cache/` 下的临时目录，打开副本。`-shm` 不用复制。
- 导入在后台线程做。键盘不等它：迁移没完成时照常打字。
- 导入直接写进键盘正在用的用户数据，词和短语当场生效，不重新载入引擎。
- 每一类数据各记一个完成标记（本应用自己的偏好项）。一类失败不影响其他类。没完成的类每次启动都重试，直到完成；页面写明失败、已试几次，并留着「再试一次」。有标记的类不再读旧文件，所以用户升级后删掉、清掉的内容不会回来。
- 完成标记只在这一类的数据确实落盘之后写：引擎日志、偏好项、复制过去的文件（辅助码、翻译表、自定义布局）和凭据文件都要先同步到磁盘。等落盘和写标记在后台线程做。落盘失败按这一类失败处理。
- 进程在搬迁途中被杀不算失败，下次启动接着做。正在处理哪一小批记在 `files/upgrade-in-flight`，写而不同步到磁盘：它只需要活过进程崩溃，逐批同步会让五万词的搬迁慢一倍以上。同一小批在处理时连续让进程中断 3 次，跳过这一批继续搬其余的，页面写明跳过的条数，「再试一次」会重做它。某一类的整体读取阶段中断 3 次（这一步分不了批），暂停这一类的自动导入，页面写明原因，留「再试一次」。应用升级到新版本时中断次数清零，跳过和暂停的部分自动再试一次。
- 写入在打字线程上一步一步做，每一步占打字线程的 CPU 时间不超过 20 毫秒。引擎在第一批写入前，按全部待写条数一次把词表扩够；让词表边写边扩容，五万词时会有一步超出这个预算。
- 日志只写类别、条数、错误类型，不写词条和正文。
- 检测有没有旧数据：`runtime-options.json` 或 `<状态>` 目录存在。两者都没有时，按全新安装处理，并记下「无旧数据」。

顺序有两处硬约束：

1. 隐私开关（剪贴板历史、学习）必须在键盘第一次读设置、开始监听剪贴板之前写好。设置很小，在启动时同步做。
2. 用户词按〈用户词〉先导次数行，再合并快照。

## 默认输入法与组件名

覆盖安装 0.11.0 时默认输入法必须保持：系统按组件名记默认输入法，所以应用编号 `app.msime.android` 与服务类名 `app.msime.android.MSIMEInputService` 与 0.11.0 逐字相同。现在没有签名相同的 0.11.0 包可以覆盖安装实测，代替它的是静态检查（`UpgradeIdentityTest`）：应用编号或组件名一改就失败。

发布过的安卓包从 0.2.0-beta 起（0.1.x 没有发布过安装包）。抽查 0.2.0-beta、0.2.0、0.2.1、0.5.0、0.11.0 完整版、0.2.0 拼音版、0.10.0 注音版：签名证书的 SHA-256 都是 `3a889e438445635b3d5cccc32738b8751fe6199bb32ca9256762f9b93d8e4132`；抽到的完整版应用编号都是 `app.msime.android`，输入法服务都是 `app.msime.android.MSIMEInputService`。0.2.0 的附件名是 `msime-client*.apk`，应用编号与后来的版本相同。只有用同一把密钥签名的包能覆盖安装它们；签名不同时系统拒绝安装，用户卸载旧版就丢掉全部数据。各版最低系统都是 API 28，`versionCode` 是 主×1000000+次×1000+修订（0.11.0 为 11000），本应用的算法给出的值更大。经 Google Play 分发的包用什么密钥签名没有核过。

本仓早先的构建用过 `app.msime.android.core.MsimeInputService`。从这样的包升上来，系统会清掉默认输入法；本仓从没公开发过安装包，接受这一次。升级检查只认这一种改名，其他情况默认输入法变了照样算失败。

## 旧版数据在哪

| 文件 | 内容 | 格式 |
|---|---|---|
| `runtime-options.json` | 运行配置，含当前词库目录 | UTF-8 JSON 对象 |
| `<状态>/user/msime_user.db` | 用户词、调频、删词、固定位置、置顶、快捷短语 | SQLite |
| `<状态>/user/dictionaries/<代次>/msime-pinyin.db`、`msime-english.db` | 旧工作词库 | SQLite |
| `<状态>/preferences.json` | 大部分设置 | UTF-8 JSON |
| `<状态>/android-settings.json` | 只有安卓用的设置 | UTF-8 JSON |
| `<状态>/keyboard-feedback.json` | 按键音与振动 | UTF-8 JSON |
| `<状态>/CommonPhrases.json` | 常用语 | UTF-8 JSON |

其余文件见〈剪贴板与其他数据〉和〈接不过来的〉。

旧版没有对任何一份数据加密。账号凭据另外存放，本页不读。0.11.0 发布包的清单里 `allowBackup` 为 false，没有备份规则文件，所以它不向云端备份任何东西，不会有从云备份恢复出来的旧文件。更早各版的清单源码里 `allowBackup` 也是 false（读源码，没逐包核）。

旧版没有系统云备份，剩下只有换机直传一条路。Android 12 的系统文档写明：针对 API 31 以上的应用，部分厂商设备上 `allowBackup=false` 只关云备份，不关设备间直传（[行为变更](https://developer.android.com/about/versions/12/behavior-changes-12#backup-restore)）；旧版目标 API 36，所以旧数据可能随直传到新手机。以下是推断，没有在设备上试过：恢复时套用新机上所装版本的白名单。所以本应用的直传名单（`data_extraction_rules.xml` 的 `device-transfer`，以及 `backup_rules.xml` 里只限直传的条目）收下 `runtime-options.json`、`<状态>`、`files/MSIME/`、两个最近使用和按应用记忆的偏好项，以及本应用记完成标记的偏好项（没有它，换机后会把删掉的内容再导一次）。云备份名单不收这些。`<状态>/preferences.json` 里有明文密钥：它只随换机直传走，从不进云备份。账号凭据的偏好项不在名单里。直传是否真的带走旧版文件没有在设备上试过。

`runtime-options.json` 里用到的键是 `dictionaries`：当前代次目录的绝对路径。只取最后一段目录名，拼到 `<状态>/user/dictionaries/` 下。读不到时，取该目录下唯一一个不以 `.incoming`、`.removing` 结尾的子目录；不止一个时取修改时间最新的。

## 用户词

覆盖自造词、调频、删词、置顶、固定位置。

### 旧日志库的结构

库通常是 WAL 模式（旁边有 `msime_user.db-wal`），个别设备可能留在回滚日志模式。两种都要能读。`PRAGMA user_version` 是 3 或 4，只是说明，不能拿来判断有哪些表和列，读之前查 `sqlite_master` 和 `PRAGMA table_info`。

导入要读的表：

```sql
CREATE TABLE user_dictionary_operations(
  dictionary TEXT NOT NULL,
  key TEXT NOT NULL,
  value TEXT NOT NULL,
  operation TEXT NOT NULL CHECK(operation IN ('upsert','delete')),
  weight INTEGER NOT NULL DEFAULT 0,
  display TEXT NOT NULL DEFAULT '',
  user_inserted INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL DEFAULT(unixepoch()),
  PRIMARY KEY(dictionary,key,value));

CREATE TABLE fixed_candidate_positions(
  context_key TEXT NOT NULL, entry_key TEXT NOT NULL, value TEXT NOT NULL,
  position INTEGER NOT NULL CHECK(position BETWEEN 1 AND 5),
  PRIMARY KEY(context_key,entry_key,value), UNIQUE(context_key,position));

CREATE TABLE fixed_candidate_position_state(
  context_key TEXT NOT NULL, entry_key TEXT NOT NULL, value TEXT NOT NULL,
  position INTEGER NOT NULL CHECK(position BETWEEN 1 AND 5),
  updated_at INTEGER NOT NULL CHECK(updated_at BETWEEN 1 AND 1099511627776),
  PRIMARY KEY(context_key,entry_key,value));
```

`user_dictionary_operations` 的字段：

| 字段 | 取值 |
|---|---|
| `dictionary` | `pinyin`、`wubi`（86 版）、`wubi98`、`wubixsj`、`quick`（快捷短语）、`english`、`cantonese`。不认识的值跳过并计数 |
| `key` | 拼音是 `'` 分隔的全拼（`ni'hao`）；五笔是 1 到 4 个字母；快捷短语是编码；英文是小写单词 |
| `value` | 文字；英文是显示写法 |
| `operation` | `upsert` 是有记录；`delete` 是用户删掉了 |
| `weight` | `upsert` 时是旧词库单位的权重，1 到 100000000；`delete` 时是 0。拼音里小于 1 的 `upsert` 是残留行，忽略 |
| `display` | 只有英文用，可以是空串 |
| `user_inserted` | 1 是用户加的或造出来的词，0 是只调过频的内置词 |
| `updated_at` | Unix 秒 |

库里还有 `candidate_selection_state`、`pinned_candidates`、`pinned_candidate_state`、`pinyin_typo_counts`、`shuangpin_typo_counts`、`pinyin_autocorrect_suppressions`、`shuangpin_autocorrect_suppressions`、`pick_transitions`、`personal_bigram`、`personal_trigram`、`quick_phrase_slots`、`learning_sync_clock`、`personal_dictionary_receipts`。这些不导入。置顶已经体现在权重里。

### 更早版本留下的形状

从 0.2.0 起，日志库里就有主表的全部八列（含 `user_inserted`）和 `candidate_selection_state`、`fixed_candidate_positions`、`pinned_candidates`、`pick_transitions`、`personal_bigram`、`personal_trigram`、`pinyin_typo_counts`、`pinyin_autocorrect_suppressions`、`personal_dictionary_receipts`。之后只增加表和词库种类：

| 起始版本 | 增加 |
|---|---|
| 0.5.1 | 表 `quick_phrase_slots` |
| 0.7.1 | 表 `shuangpin_typo_counts`、`shuangpin_autocorrect_suppressions`；`dictionary` 取值多 `cantonese`、`wubixsj` |
| 0.9.0 | 表 `fixed_candidate_position_state`、`pinned_candidate_state`、`learning_sync_clock` |

没有 `fixed_candidate_position_state` 时固定位置从 `fixed_candidate_positions` 读；两张表都在时读带 `_state` 的那张。按表和列是否存在来读，不依赖版本。`user_inserted` 列缺了按 0 读（发布版里没有这种库）。

旧版打开时发现日志库损坏，会把它改名为 `msime_user.db.corrupt-<秒>`。这些文件不导入。导入时打开报「不是数据库」或「已损坏」的，用户词这一类记失败，原文件不动。

### 旧工作词库的结构

还原旧版里看到的候选顺序要读它。

| 库 | 表 | 列 |
|---|---|---|
| `msime-pinyin.db` | `tbl_<音节数>_<首字母>`，超过 7 个音节是 `tbl_others_<首字母>` | `key`、`jp`（简拼）、`value`、`weight` |
| `msime-pinyin.db` | `wubi86`、`wubi98`、`wubixsj`（可能不全） | `key`、`value`、`weight` |
| `msime-pinyin.db` | `quick_parases` | `key`、`value`、`weight` |
| `msime-english.db` | `english_words` | `word`、`display`、`weight` |

同一 `key` 下按 `weight` 从高到低就是旧版的顺序。

### 为什么按顺序迁、不按权重值迁

两边词库的权重不是同一套数。把旧权重原样搬过去，学过的词可能沉底或压过一切。本应用导入旧格式次数行的接口（`UserImport`，格式见 [learning.md](learning.md) 的〈从现有格式迁移〉）支持「置顶」：次数不小于 10000000 的行排到该读音的最前，多行之间次数大的在前。用它就能复现顺序，不需要换算权重。引擎处理旧版自己的 `user_dict.tsv` 时多个置顶之间按词库权重排（见 learning.md），这条搬迁路径例外：同一读音的置顶按次数排，否则记下的名次会丢；不同读音之间仍按词库频次。

本应用的权重换算公式（词库权重 × 100 × (次数+1)^2.5）不能用在旧数据上：旧版没有记可比的选中次数。

### 第一步：生成 `user_dict.tsv`

每行 `key<Tab>文字<Tab>次数`，UTF-8，`\n` 换行。分批写成 `cache/` 下的临时 `.tsv`，经用户数据导入接口（`UserImport`）当场导入，不写 `files/user_dict.tsv`。

只处理 `dictionary` 为 `pinyin` 的行，以及 `dictionary` 为五笔且 `user_inserted=0` 的行。对其中有 `upsert` 行的每个 `key`：

1. 从旧工作词库取该 `key` 的全部行，按 `weight` 从高到低，去掉有 `delete` 行的。
2. 只看前 20 名。找出这 20 名里最靠后的「有 `upsert` 行的词」，记它的名次为 p。
3. 第 1 到第 p 名都写进文件，次数为 `10000000 + (p - 名次)`。没动过的词也要写，否则它们会掉到学过的词后面。

20 是本页定的上限：名次更靠后的调频记录丢弃，不算「常选」。

20 名以外的 `user_inserted=1` 的词不能丢，放进第二步的快照。五笔的 `user_inserted=1` 的词全部走第二步，因为旧格式导入靠查码表认版本，码表里没有的词认不出来。

没有旧工作词库时：按 `key` 把 `upsert` 行按 `weight` 从高到低排，同样编次数。这样学过的词之间顺序对，会排在该读音没学过的词前面。

例子。旧工作词库 `gong'shi` 前六名是 公式、共识、公示、攻势、公事、工时，日志里只有 `('pinyin',"gong'shi",'公示','upsert',…,user_inserted=0)`，且公示排第 2（顺序为 公式、公示、共识…）：

| 输入 | 期望结果 |
|---|---|
| 上述旧数据 | 文件里两行：`gong'shi<Tab>公式<Tab>10000001`、`gong'shi<Tab>公示<Tab>10000000` |
| 导入后本应用输入 `gongshi` | 前两名依次是公式、公示 |
| 日志里另有 `delete` 行（`ni'hao`，泥蒿） | 文件里没有泥蒿 |
| `('pinyin',"shui'shan",'水杉','upsert',10000,'',1)`，该读音只有这一个词 | `shui'shan<Tab>水杉<Tab>10000000`；导入后 `shuishan` 首选水杉；词库页是否列出见〈现在已是内置词的自造词〉 |

### 第二步：生成快照并合并

接口是 `UserImport` 的 stage 与 commit；commit 返回其中现在已是内置词的个数，-1 为失败。它只增补：本应用里已有的记录，只有时间更晚的传入记录才能盖掉。快照分批放在 `cache/` 下。

快照是 [learning.md](learning.md)〈行格式〉的快照文件：首行 `H`、`msime-userdata`、`2`、`snapshot`、`0`，每条记录一行，末行 `E`、记录条数；每行带 CRC32。任何一行校验不过，整份拒收。

| 旧数据 | 写成的记录 |
|---|---|
| `delete`，`dictionary` 为拼音、五笔、英文 | `delete`：种类、`key`、`value`、`updated_at` |
| `upsert`、`user_inserted=1`，拼音 20 名以外的词 | `entry`：`pinyin`、`key`、`value`、有效权重 10000000000、词库权重 0、`added`、0 |
| `upsert`、`user_inserted=1`，五笔 | `entry`：对应版本、`key`、`value`、有效权重 10000000000、词库权重 0、`added`、0 |
| `upsert`、`user_inserted=1`，英文 | `entry`：`english`、`key`、`value`、有效权重 10000000000、词库权重 0、`added`、0 |
| `quick` | 见〈快捷短语与常用语〉 |
| 固定位置 | `fix`：种类、读音、`entry_key`、`value`、`position` |

有效权重的单位是词库权重的百万分之一，10000000000 即本应用给新增词的 10000。

拼音和英文的 `user_inserted=1` 行不论名次都写进快照，前 20 名的同时也在次数文件里：快照那条在已有记录时不改权重。

### 现在已是内置词的自造词

旧版自造的词，本应用词库里可能已经有了。这时它按内置词记下学过的次序，词库页默认不列。旧库的 `user_inserted=1` 把「词库页手动添加」和「打字时造出来」记在一起，能认定手动添加的只有两处：

- `msime_user.db` 的 `personal_dictionary_receipts(request_id, payload)`：`request_id` 是带连字符的 36 字符 UUID 的回执来自词库页。`payload` 是可选的 `already_present;`、旧项、新项依次拼接；每项是 `none;` 或 `<种类序号>;<权重>;<key 字节数>:<key><value 字节数>:<value>`，序号 0 起依次是 `pinyin`、`wubi`、`quick`、`english`、`wubi98`、`cantonese`、`wubixsj`。取新项。
- `DictionaryCollections/index.json` 里 `source.type` 为 `user` 的词库，它的 `<id>.json` 里的 `entries`。

认定手动添加的词照样列进词库页（记录来源写 `edited`，权重保留学过的次序），能删能改。其余的不列，结果页写「其中 N 个词现在已是内置词，学过的次序保留」。旧版应用过词库快照后回执会丢失，那些词按认不出处理。

| 旧数据 | 期望结果 |
|---|---|
| `user_inserted=1` 的「水杉」，有 UUID 回执 | 词库页列出水杉，`shuishan` 首选它 |
| `user_inserted=1` 的「中国」，没有回执 | 词库页不列，结果页写 1 个词现在已是内置词 |

词库种类对照：`pinyin`→`pinyin`，`wubi`→`wubi`，`wubi98`→`wubi98`，`wubixsj`→`wubixsj`，`english`→`english`。

固定位置的表没有词库种类列，按这个顺序判断：

1. `context_key` 以 `english:` 开头：种类 `english`，读音取冒号后面的部分。
2. 当前五笔版本的码表里有（`entry_key`，`value`），且 `entry_key` 与 `context_key` 同以字母组成、不含 `'`：种类是当前版本，读音为 `context_key`。
3. 其余：`pinyin`，读音为 `context_key` 去掉 `'`。

本应用当前用按键原串作固定位置的读音，所以第 3 条去掉分隔符。

旧 `preferences.json` 读不出时不知道当前是哪个五笔版本，第 2 条改为：三种五笔码表里凡有这个（`entry_key`，`value`）的版本都记一条；拼音词库里同时有这个读音和正文时，拼音那条也记。

#### 双拼用户的固定位置

旧版按归一后的全拼存拼音的 `context_key`（音节间 `'`，只敲一个键时是原串），双拼用户也一样。本应用认的是双拼按键。旧方案是双拼（`scheme` 为 `shuangpin`，或 `last_chinese_scheme` 是它）时，除了上面的全拼记录，再写一条读音为双拼按键的记录：

1. 按 `'` 切开。
2. 完整音节按旧的双拼方案（内置或自定义）编成两键：零声母音节查零声母表，其余是声母键加韵母键。`zh`、`ch`、`sh` 用方案里的键，单字母声母默认就是自己。引擎里的 `shuangpin_encode_syllable` 做的就是这件事。
3. 只有声母的一段（简拼）取声母键。
4. 依次拼接，不加分隔符。有一段既不是音节也不是声母时，这条不写，计入没搬。

`context_key` 长度为 1 时本来就是按键原串，不换算。`entry_key` 不变。只换算拼音记录，五笔和英文不动。

旧 `preferences.json` 读不出时不知道双拼方案，不猜：用户词照常搬完记完成，另记「双拼置顶待补」并在结果页说明。之后某次启动读得出这份文件时，只补上面这些双拼读音的记录；合并时本机已有的置顶和删除优先。在本应用里置顶后又取消，不留记录，补的时候会重新置顶。补到一半设置又读不出时保持待补；期间为跳过的批次重开用户词（重试或应用更新）时整类重搬。

| 旧记录（小鹤） | 期望多出的 `fix` 读音（与全拼读音相同时不另写） |
|---|---|
| `gong'shi` | `gsui` |
| `zhong'guo` | `vsgo` |
| `ni'h` | 不多出 |
| `an` | 不多出 |

| 旧数据 | 期望结果 |
|---|---|
| `('pinyin',"ni'hao",'泥蒿','delete',0,'',0,1760000000)` | `nihao` 不再出现泥蒿 |
| `('english','msime','Msime','upsert',100,'Msime',1,…)` | 敲 `msi` 能候选出 `Msime` |
| 固定位置 `("gong'shi","gong'shi",'工时',2)` | `gongshi` 下工时在第 2 位 |
| 固定位置 `('ggtt','ggtt','五',1)`，当前版本 86 | 86 版敲 `ggtt`，该词在第 1 位 |

### 还没进日志库的词

应用里新增、编辑、删除的词先排队，键盘空闲时才写进日志库。升级时没写完的部分只在下面两处。

`<状态>/PersonalDictionary/sync.json`，键名是驼峰式：

```json
{"version": 1, "requests": [{"id": "…", "previous": null,
  "replacement": {"kind": "pinyin", "key": "ni'hao", "value": "泥嚎", "weight": 10},
  "status": "pending", "createdAt": "…"}], "entries": []}
```

只处理 `status` 为 `pending` 的请求；`applied` 已经在日志库里，`failed` 旧版已经告诉过用户。`entries` 是界面缓存，不读。`kind` 取值 `pinyin`、`wubi`、`wubi98`、`wubixsj`、`quickPhrase`、`english`、`cantonese`。

`<状态>/DictionaryCollections/outbox.json`：`{"operations":[{"op":"add"或"remove","collection":UUID,"word":{kind,key,value,weight}}]}`，全部是还没应用的。

转成快照记录。时间取旧日志库里最大的 `updated_at` 加 1：比日志库的同名行新，又早于升级后在本应用里做的任何操作。

| 请求 | 记录 |
|---|---|
| 只有 `replacement`，或 `op:"add"` | `entry`（`added`，有效权重 10000000000）；`quickPhrase` 写 `phrase` |
| 只有 `previous`，或 `op:"remove"` | `delete`；`quickPhrase` 写 `phrase-remove` |
| 两者都有 | 先删 `previous`，再加 `replacement`；两者是同一词条时只写后者 |

这些记录单独成一类、单独一份快照，在用户词之后合并；这一批之内同一词条只留最后一条。

| 旧数据 | 期望结果 |
|---|---|
| 上面那个 `pending` 请求 | `nihao` 能打出泥嚎 |
| 同一请求 `status` 为 `applied` | 不从这里导入 |

### 停用的词库

用户导入或安装过的命名词库在 `<状态>/DictionaryCollections/`：`index.json` 是 `{"version":…,"collections":[{"id","name","kind","source","enabled","entry_count"}]}`，词条在 `<id>.json`：`{"id","kind","entries":[{kind,key,value,weight}]}`。`source.type` 是 `user`、`import` 或 `community`。

启用的词库，词已经在日志库里，按前面的步骤导入，不再另读。停用的词库只有这里有：`kind` 为 `pinyin` 的，每个走种子词库的导入（`词语<Tab>全拼<Tab>权重`，见 [dictionary-management.md](dictionary-management.md)），名称照旧版，导入后立即停用，不自动启用。随包已有的词和用户词照种子导入的规则跳过，所以条数可能少于旧版；整个词库都被跳过时不建来源。词库文件逐条读，超过 48 MiB 的算读不出；读不出或格式不认的在清单里写明名称和原因。其他种类的停用词库不导入，列进〈接不过来的〉。

旧版停用词库时给里面的词写了 `delete`（日志库和还没应用的删除请求）。属于任一停用拼音词库的词（按去掉 `'` 与空格的读音加词语比对），这些 `delete` 不导入：它们不是用户删词，导入会把随包或搬来的同一个词盖住。用户另外手动删过的同一个词分不清，宁可让它出来。比对只拿日志库里的删除行去各词库里找，某个词库读不出（含内存不足）时它的词不过滤，词与待删请求的搬迁照常进行。已经用早先开发版升级过的设备，写进去的删除记录分不出来源，不清理（已知限制：在扩展词库或用户词里手动添加该词即可撤销）。

| 旧数据 | 期望结果 |
|---|---|
| 一个 `enabled:false` 的拼音词库，含「水杉 shui'shan」 | 种子词库页出现该名称、停用状态；启用后 `shuishan` 出水杉 |

### 重复执行与冲突

| 情况 | 结果 |
|---|---|
| 升级后用户先打了字、学了新词，导入才跑 | 本应用已有记录或删除记录的词条，导入跳过 |
| 同一份旧数据导两次 | 第二次没有变化。次数行里本应用已有记录或删除记录的词条跳过；快照里同一记录时间不更晚，不写入 |
| 导入中被杀 | 下次启动从没打完成标记的步骤重做；反复在同一处中断见〈总规则〉 |
| 标记已打 | 不再读旧日志库。用户之后清除学习数据，旧词不回来 |
| 升级后在本应用删掉旧自造词「泥蒿」，重启手机，再装一个更新的版本 | 「泥蒿」仍然不在词库里，`nihao` 打不出它 |

## 快捷短语与常用语

### 快捷短语

在旧日志库里，`dictionary='quick'`：`key` 是编码，`value` 是正文（单行），`weight` 是权重。写进上面的快照：

| 旧行 | 记录 |
|---|---|
| `upsert` | `phrase`：编码、正文、`weight`、`updated_at` |
| `delete` | `phrase-remove`：编码、正文、`updated_at` |

旧内置词库的 `quick_parases` 表里另有 8 条出厂示例（示例地址、示例电话一类）。本应用没有内置短语，用户没改过的示例不导入；用户改过的在日志库里有行，照上表导。

| 旧数据 | 期望结果 |
|---|---|
| `('quick','dz','示例路 2 号','upsert',10)` | 词库页的快捷短语页签有 `dz`；输入 `Kdz` 出这条正文 |
| 同一行导两次 | 仍只有一条 |

### 常用语

`<状态>/CommonPhrases.json`：

| 键 | 类型 | 含义 |
|---|---|---|
| `phrases` | 数组 | 元素为 `id`（UUID）、`text`（非空，最多 1000 个 UTF-16 码元，可换行）、`note`（可缺）、`category`（分类 UUID，可缺或 null）、`pack`（所属短语包 UUID，自己写的为 null） |
| `packs` | 数组 | `id`、`name`、`revision` |
| `categories` | 数组，可缺 | 分类 |
| `expanded_category` | 字符串，可缺 | 界面状态，不导入 |

自己写的最多 200 条，短语包最多 16 个、每包最多 200 条。

本应用没有无编码的常用语。每条写成一条 `phrase` 记录，编码统一用 `cyy`，权重 10，时间 0。多行正文保留，输入 `Kcy` 能列出全部常用语。备注和分类丢掉，丢掉的条数要写进应用里那份清单（见〈接不过来的〉）。

文件解析失败时这一类记失败，不影响快捷短语。

0.2.0 起，旧版第一次读到空的常用语列表时写入 8 条出厂示例。原样没动过的示例不导入；改过哪怕一个字的就是用户的，照常导入。

判断：短语正文与下面某一条逐字相同（标点含在内），并且 `<状态>/CommonPhrases.seeded` 列着它（UTF-8，一行一条），或者这个文件不存在。文件在、却没列着这条，说明用户自己添加过或改成过这句话（旧版当时把它从记录里去掉），照常导入。这个文件本身不是用户数据。

```
好的，收到
我在开会，稍后回复你
马上到
辛苦了，谢谢！
稍等，我马上回来
方便的时候回个电话
周末一起吃饭吗？
已处理，请查收
```

0.2.0 到 0.11.0 各版的这 8 条原文一字不差。旧版自己的配置备份和云同步也不带没动过的示例。

| 文件内容 | 期望结果 |
|---|---|
| `{"phrases":[{"id":"…","text":"收到，稍后回复","pack":null}],"packs":[]}` | `Kcy` 能选到「收到，稍后回复」 |
| 正文含换行 | 上屏两行 |

### 插件里的短语表

旧版界面上用户自己做「快捷短语」走的是「插件 → 新建插件 → 短语表」，0.7.1 起才有这个界面，内容不进日志库。必须导入。

**在哪里**：`<状态>/plugins/phrase_table/<包标识>/plugin.toml`，每个包一个目录。枚举这一层下的子目录即可，跳过以 `.` 开头的（安装残留）。目录名与清单里的 `id` 相同。编辑器新建的包标识是 `my-` 加 8 位十六进制；导入 `.zip` 和从社区安装的是别的名字，三种在磁盘上没有别的区别，一律按用户内容导入。随安装包带的官方短语表 `latex-symbols` 不在这个目录里，不导入。

**格式**：TOML，UTF-8。要用完整的 TOML 解析器读：编辑器写出的字符串可能是带反斜杠转义的双引号串，也可能是单引号串，导入的包还可能是手写的任意合法写法。

```toml
schema_version = 1
kind = "phrase_table"
id = "my-0a1b2c3d"
name = "我的短语表"
version = "1.0.0"
license = "NOASSERTION"

[[phrases]]
key = "dz"
text = "示例路 2 号"
position = 2
```

| 字段 | 规则 |
|---|---|
| `schema_version` | 1 |
| `kind` | `phrase_table`，与类别目录名相同 |
| `name`、`version`、`license`、`author`、`description`、`permissions` | 包的说明信息，不导入 |
| `phrases[].key` | 1 到 32 个小写 ASCII 字母 |
| `phrases[].text` | 非空白，最多 199 个 UTF-16 码元，不含任何控制字符，所以没有换行和制表符 |
| `phrases[].position` | 可缺；0.9.0 起，1 到 100，表示普通组字时排在第几位 |

一包最多 2000 行。同一编码可以对应多段正文，同一对编码和正文不重复。单个清单最大 256 KiB。不合这些规则的包旧版整包不载入。

**启用与次序**：`preferences.json` 的 `plugins.phrase_tables` 是启用的包标识数组，按优先级排列，最多 16 个；为空时没有这个键。不在数组里的包是停用的，内容还在磁盘上。新装的默认停用。

**旧版显示谁**：短语表只在 K 模式（快捷短语）开着时生效。同一编码下，日志库和内置词库的行在前（按权重从高到低），短语表的行接在后面：先按数组里包的次序，同一包里按文件里的次序。正文与前面已经出现过的相同就跳过，所以和日志库的短语重名时显示日志库那条。带 `position` 的行在普通组字里挪到指定名次。

**本应用**：短语表整包搬进「我的插件」，启用状态和先后照旧，停用的包在那里开启。短语不写进用户短语，效果见〈[插件包](plugin-packs.md)〉。带来的条数计入「带过来几条快捷短语」，只数启用包里日志库没有的行。清单读不出的包记一条没搬。

旧 `preferences.json` 读不出时不知道哪些包开着：包照样搬，符号集、短语表、指令表全部不启用，不选按键音效，结果页写明搬过来几个没启用的包；之后设置读得出也不替用户开启。

装过把短语表并进用户短语的开发版的设备，那些短语留在用户短语里，短语包搬过来后不启用，避免同一条生效两份。

| 旧数据 | 期望结果 |
|---|---|
| 一个启用的包含 `dz`、`示例路 2 号` | `Kdz` 出这条正文 |
| 日志库也有 `('quick','dz','示例路 2 号')` | 只有一条 |
| 正文含引号、反斜杠 | 原样出现 |
| 清单解析失败 | 这一包计入没搬，其他包照常 |
| 一个停用的包含 `tz`、`示例路 3 号` | 升级后 `Ktz` 出不来这条；在「我的插件」里启用后 `Ktz` 出这条正文 |

这些包只能靠覆盖安装带过来：旧版的配置备份里没有任何插件内容。

### 插件包

旧版装在 `<状态>/plugins/<种类>/<标识>/` 下的每一个目录原样复制到 `files/packs/<种类>/<标识>/`，不管本应用现在用不用得上、清单读不读得出。格式与启用规则见〈[插件包](plugin-packs.md)〉。

| 旧数据 | 本应用 |
|---|---|
| `plugins.phrase_tables`、`plugins.command_tables` | 启用的包，先后照旧；指向不存在的包的条目不带 |
| `plugins.key_sound.pack`，缺省或为空是 `default` | 选用的按键音效。只要是从旧版升级就记下，有没有插件目录、有没有这个键都一样；`default` 是内置的「清脆键盘」，升级后听感不变。本应用里已经选过音效或系统按键音的不覆盖 |
| `plugins.key_sound.volume`（0 到 100），缺省 100 | 按键音量；0 记为 1，因为本应用的 0 表示系统默认 |
| `plugins.plugin_order` | 「我的插件」的列表次序 |
| 符号集（旧版没有开关） | 全部启用 |

插件包搬失败和别的类别一样：清理入口不出现，可以重试，或对「插件包」点「不要了」后放行；认不出种类的插件目录不受「不要了」影响，仍挡着清理。

搬迁可以重复跑：已经搬过、或用户在本应用里装过、删过、改过启用状态的包，不再覆盖。旧文件不动。`@` 名单 `plugins/mentions.json` 本应用没有，列入没搬。

| 旧数据 | 期望结果 |
|---|---|
| 一个启用的短语表、一个停用的短语表、一个符号集 | 三个都在「我的插件」里；启用状态照旧 |
| 一个音乐包 | 不逐个列出，末尾写「另有 1 个这里用不上」 |
| 搬到一半应用被杀，再次启动 | 没有重复的包，启用状态补齐 |
| 没装过插件、没改过按键音的旧用户 | 按键音效是「清脆键盘」，音量 100 |
| 全新安装 | 不记任何按键音效，用系统按键音 |

## 设置

### 旧文件格式

`<状态>/preferences.json`：

```json
{"format_version": 1, "revision": 7, "preferences": {"scheme": "quanpin", "learning": true}}
```

`format_version` 不是 1 时整份不用。`preferences` 里缺键是正常的：旧版不写一部分默认值，早期版本写下的文件也没有后来加的键。缺键按下表「旧默认」一列处理。不认识的取值按缺键处理。文件里有某个键不代表用户改过它：大多数键取默认值也照样写出，例如 `global_theme` 为 `"system"`、`custom_theme` 为 `{}`。

`<状态>/android-settings.json`：`{"version":1,"settings":{"platform.android.…": 值}}`，只含用户改过的项，缺键即默认。

`<状态>/keyboard-feedback.json`：`{"soundEnabled":true,"hapticsEnabled":false,"hapticStrength":"medium"}`；缺省是声音开、振动关。

### 写入规则

- 目标是偏好文件 `msime_settings`。表里「存储键」即 [SettingsStore](../../app/src/main/java/app/msime/android/settings/SettingsStore.kt) 读的键名。
- 两边默认值常常不同，所以旧版有值的、以及按旧默认推出的值，都要显式写入。
- 本应用里已经有这个键的（用户升级后改过），不覆盖。例外见下面的隐私开关。
- 整数枚举按所列顺序从 0 编号。
- 旧 `preferences.json` 不存在时，整张表按旧默认写；文件存在但解析失败时，设置这一类记失败，并且写 `utility.clipboard_history=false`、`opt_learning=false`；清理前的清单照常生成，靠这份文件才能清点的项合成一条「旧设置文件读不出」。

### 隐私开关

只能收紧。

| 条件 | 写入 |
|---|---|
| `clipboard_history` 为 false 或缺键（旧默认关） | `utility.clipboard_history=false` |
| `clipboard_history` 为 true | `utility.clipboard_history=true` |
| `learning` 为 false | `opt_learning=false` |
| `learning` 为 true 或缺键 | `opt_learning=true` |
| `android-settings.json` 的 `platform.android.incognito` 为 true | `utility.clipboard_history=false`、`opt_learning=false`。本应用没有无痕模式 |

### 出厂值不同的设置

旧版里没存过的项，按旧版安卓的出厂值写进来，升级后手感不变；存过的值照写。只在认出旧版数据的首次导入里做，本应用里已经有值的键不覆盖。导入失败后重试时，用户在这期间自己改过的隐私开关保持用户的值。代码里这张表是 `ReleasedDefaults`。依据是读 0.11.0（android-v0.11.0）的代码，没有装机实测。

| 设置 | 写入的存储键 | 旧版出厂值 | 依据 |
|---|---|---|---|
| 表情混输、颜文字混输 | `mixed_emoji`、`general.kaomoji_mixed_input` | 关 | 旧版偏好默认值的安卓取值；缺整段或缺键都是关 |
| 剪贴板历史 | `utility.clipboard_history` | 关 | 旧版剪贴板默认值 |
| 中英记忆范围 | `input.ime_mode_scope` | 按应用 | 旧版偏好默认值 |
| 字母键滑动方向 | `swipe_symbol_direction` | 上滑 | 旧版安卓本地设置默认值 |
| 震动 | `haptic_mode` | 关 | 旧版按键反馈默认值 |
| 按键声 | `sound_mode` | 开 | 旧版按键反馈默认值 |
| 全拼辅助码 | `helpcode.quanpin_helpcode`、`helpcode.quanpin_helpcode_schema`、`helpcode.show_qp_helpcode_in_candidate_window` | 开、自然码、候选里不显示 | 旧版偏好默认值。引擎只在拼音后面跟大写字母（或用翻页键取码）时用辅助码，全小写输入不受影响；词库里权重最高的 500 个拼音串，开着与关着首选完全相同（实测） |

### 默认值改开的设置换了存储键

下面七项的默认值从关改成开。已发布设置的默认值不能原地改，所以各换一个存储键；设置的键（设置导入导出用的名字）不变。打开设置存储时，旧存储键里存过的值（开、关都算）原样搬到新键并删掉旧键，之后用户再改只写新键；没存过的走新默认。旧版升级播种写的也是新键。

| 旧存储键 | 新存储键 |
|---|---|
| `input.smart_punctuation_direct_digit` | `direct_digit_punctuation` |
| `input.smart_punctuation_repeat_to_chinese` | `repeat_punctuation_to_chinese` |
| `general.emoji_mixed_input`（更早是 `opt_mixed_emoji`） | `mixed_emoji` |
| `quanpin.autocorrect_insertion` | `extra_letter_correction` |
| `input.wubi_mixed_pinyin` | `wubi_pinyin_mix` |
| `input.wubi_code_hint` | `wubi_hint_code` |
| `android.handwriting_enabled` | `handwriting_menu` |

### 会向外发送内容的开关

升级不替用户打开联网。下面各节要写的一项，如果设置目录给它标了「不发送的值」（`offline`），本应用里还没存过、而旧值不等于它，就不写，清单里按这一项的名称写明「没有跟着打开，需要的话到设置里打开」。现在落到这条的是语音输入、同步后端、AI 联想和两个候选译文开关；识别服务商和文本润色只在语音输入已经打开时才扣下。

都按写完之后的实际去处判，什么都发不出去就照搬：

- 识别服务商、文本润色：语音输入开关没有打开时照写（开关关着什么都不发），旧版选的在线服务、改过的地址和密钥因此原样带过来。本应用里语音输入已经打开的不写。

- 语音输入：清单写明旧版用的是哪家识别服务。识别服务商和文本润色两项都已经存下、且 `NetworkNotices.destinations(VOICE)` 为空（本地识别、不润色）。任一项没存下按会往外发处理。照搬之后用户改成在线识别，仍要先过联网确认。
- 同步后端：同步总开关没有打开时照搬，设置页直接显示网盘那组字段；升级不写总开关。

整份设置经 `NetworkNotices.rewrite` 写入：去处变了的功能清掉原来的确认记录，下次使用重新问。升级本身不写任何确认记录。

### 方案与键盘

| 旧键（旧默认） | 存储键 | 换算 |
|---|---|---|
| `scheme`（`quanpin`） | `chinese_scheme` | `quanpin`、`shuangpin`、`wubi`、`zhuyin` 依次 0 到 3。`japanese` 写 `japanese_mode=true`。其他（`korean`、`cantonese`、`vietnamese`、`tibetan`、`stroke`）本应用没有：取 `last_chinese_scheme` 里能对上的，对不上取 0，并在结果里列出 |
| `shuangpin_profile`（`xiaohe`） | `shuangpin_scheme` | `xiaohe` 0、`ziranma` 1、`shoudao` 2、`microsoft` 3、`sogou` 4、`ziguang` 5、`smart_abc` 6、`guobiao` 7、`jiajia` 8。`custom` 见下 |
| `shuangpin_custom_profile` | `shuangpin/custom/` 下的方案文件 | 见〈自定义双拼方案〉 |
| `touch_keyboard_layout`（`twenty_six_key`） | `keyboard_type` | `twenty_six_key` 0、`nine_key` 1、`fourteen_key` 2、`eighteen_key` 3。`nine_key_shuangpin`、`handwriting` 取 0 并列出 |
| `wubi_profile`（`wubi86`） | `wubi_version` | `wubi86` 0、`wubi98` 1、`wubixsj` 2 |
| `wubi_code_hint`（true） | `wubi_hint_code` | 原值 |
| `wubi_auto_commit_unique`（true） | `input.wubi_four_code_auto_commit` | 原值 |
| `wubi_fifth_code_top_commit`（true） | `input.wubi_fifth_code_top_commit` | 原值 |
| `wubi_mixed_pinyin`（false） | `wubi_pinyin_mix` | 原值 |
| `wubi_z_wildcard`（false） | `input.wubi_z_mode` | true 为 `wildcard`，false 为 `off` |
| `default_ime_mode`（`chinese`） | `input.default_ime_mode` | 字符串原值 |
| `ime_mode_scope`（`app`） | `input.ime_mode_scope` | 字符串原值 |

### 自定义双拼方案

旧格式在 `preferences.json`：

```json
"shuangpin_custom_profile": {"initials": {"zh": "v", "ch": "i", "sh": "u"},
  "finals": {"a": "a", "ing": "k"}, "zero_initials": {"a": "aa", "er": "er"}}
```

`initials` 是 `zh`、`ch`、`sh` 三项；`finals` 是 33 个韵母，值是一个字母或 `;`；`zero_initials` 是 12 个零声母音节，值是两键。三部分都空表示没建过。只要非空就搬，不管当前选没选它。

写成 `files/shuangpin/custom/upgraded.toml`（格式见 [shuangpin.md](shuangpin.md)〈方案文件〉）：

| toml | 来自 |
|---|---|
| `name` | `"旧版自定义双拼"` |
| `zero_initial_rule` | `"full_pinyin"`。下面的表给全了 12 项，这个规则不会起作用 |
| `[initials]`、`[finals]`、`[zero_initials]` | 旧的同名部分逐项照抄 |

同名文件已在时不覆盖。`shuangpin_profile` 为 `custom` 时，再写 `android.shuangpin_custom="custom/upgraded"`（本应用没设过才写）。本应用的校验比旧版多查了零声母互异和音节回读，通不过时文件照样写下，方案页会显示错在哪，清单里写明「自定义双拼需要修改后才能用」。

`nine_key_shuangpin_custom_profile`（九键双拼的自定义表）本应用没有对应功能，非空时列入没搬。

| 旧数据 | 期望结果 |
|---|---|
| 非空方案，当前选着小鹤 | 方案页列出「旧版自定义双拼」，当前方案仍是小鹤 |
| 非空方案，`shuangpin_profile:"custom"` | 当前方案就是它 |
| 三部分都空 | 不写文件 |

### 拼音

| 旧键（旧默认） | 存储键 | 换算 |
|---|---|---|
| `fuzzy_pinyin.enabled`（false）、`.rules` | `fuzzy_rules` | 关时写 0。开时按位相加：`z-zh` 1、`c-ch` 2、`s-sh` 4、`n-l` 8、`f-h` 16、`r-l` 32、`an-ang` 64、`en-eng` 128、`in-ing` 256、`ian-iang` 512、`uan-uang` 1024。`un-ong` 本应用没有，列出 |
| `quanpin.autocorrect_transposition`（true） | `quanpin.autocorrect_transposition` | 原值 |
| `quanpin.autocorrect_neighbor`（true） | `quanpin.autocorrect_neighbor` | 原值 |
| `quanpin.autocorrect_missing`（见下） | `quanpin.autocorrect_deletion` | 原值 |
| `quanpin.autocorrect_extra`（见下） | `extra_letter_correction` | 原值 |

这两个键缺失时，旧版取「`autocorrect_transposition` 或 `autocorrect_neighbor` 为 true」。两个都是默认值时，缺键就是开。

`autocorrect_missing` 与 `deletion`、`extra` 与 `insertion` 的对应是按字面推的（待核）。

### 调频与混输

| 旧键（旧默认） | 存储键 | 换算 |
|---|---|---|
| `frequency.mode`（`promote`） | `frequency_mode`、`frequency_wubi_mode`、`frequency_japanese_mode` | `disabled`、`pin`、`halve`、`linear`、`promote` 依次 0 到 4。旧版一个模式管全部，三个键写同一个值 |
| `frequency.trigger_count`（1） | `frequency_trigger_count` | 原值，夹到 1 到 10 |
| `frequency.linear_step`（1） | `frequency_linear_step` | 同上 |
| `enter_learns_english_word`（true） | `input.enter_learns_english_word` | 原值 |
| `mixed_input.enabled`（true） | `utility.mixed_candidates` | 原值 |
| `mixed_input.english`（true） | `opt_english_mix` | 原值 |
| `mixed_input.minimum_prefix`（5） | `general.cn_en_mixed_input_min_chars` | 原值，夹到 1 到 8 |
| `mixed_input.first_page_count`（1） | `general.cn_en_mixed_input_first_page_count` | 原值，夹到 1 到 3 |
| `mixed_input.emoji`（false） | `mixed_emoji` | 原值 |
| `mixed_input.kaomoji`（false） | `general.kaomoji_mixed_input` | 原值 |
| `mixed_input.symbols`（true） | `general.symbol_mixed_input` | 原值 |
| `mixed_input.quick_phrase` | 不写 | 见〈快捷短语混入候选与其他旧默认〉 |
| `local_modes.quick_phrase`（true） | `utility.quick_phrase` | 原值 |
| `local_modes.date_time`（true） | `utility.date_time_mode` | 原值 |
| `local_modes.emoji`（true） | `utility.emoji_mode` | 原值 |
| `local_modes.kaomoji`（true） | `utility.kaomoji_mode` | 原值 |
| `local_modes.super_jianpin`（true） | `utility.jianpin_mode` | 原值 |
| `local_modes.temporary_english`（true） | `utility.y_mode` | 原值 |
| `local_modes.temporary_japanese`（true） | `utility.r_mode` | 原值 |
| `local_modes.command`（false） | `utility.command` | 只有 `true` 才带过来；旧版保存偏好时总会写这个键，`false` 不代表用户动过 |
| `local_modes.unicode`（true）、`.symbol`（true） | 见下 | `symbol`→`utility.symbol_mode`；`unicode` 本应用没有 |

### 快捷短语混入候选与其他旧默认

旧版不论用户碰没碰过开关，都把默认值写进 `preferences.json`，所以读到的旧值分不出是不是用户的选择。

规则（覆盖升级与导入备份一致）：

- 旧值为开：不写，本应用默认开。
- 旧值为关，带过来过自带编码的短语（日志库或启用的短语表）：不写，混入打开。旧默认是关，那时短语靠 K 模式打出。
- 旧值为关，只有常用语：写关。常用语混入会把该编码上的常用字词挤下去。
- 旧值为关，没有短语可带：不写。
- 用户在本应用里改过这个开关的不覆盖，重复导入不反复打开。
- 开关是升级因为「只有常用语」写的关，之后导入带自编编码短语的备份时，按同一规则重新判一次：值仍是关就打开，带来的条数一并更新。用户在本应用里打开过又关掉的分不出来，这种情况也会重新打开。
- 旧版可以直接打大写 `K` 进快捷短语。本应用默认「大写开头原样输入」，不替用户改这个开关；带来过短语、该开关开着且当前方案能打 K 模式时，卡片与〈旧版数据〉页多写一句从菜单进。

K 模式本应用也有：功能菜单 → 快捷模式 → 快捷短语，与混入开关无关；全拼、双拼可用，五笔、注音下 K 模式与混入都打不出。提示卡片与〈旧版数据〉页写明带来几条（只数仍在的，删掉的不算；「有没有自带编码的短语」用同一个数）、从哪里进去打编码列出；当前方案是五笔或注音时写「切到拼音可用」；带来过自带编码的短语且混入打开时，写在哪里关，〈旧版数据〉页给按钮。

常用语编码是 `cyy`：`cy` 是小鹤双拼的「存」、全拼简拼的「采用」，混入后会排到它们前面。`cyy` 不是任何完整读音；K 模式里打 `cy` 按前缀仍能列出。词库页快捷短语栏可见。

其余旧默认与本应用默认不同、又总被旧版写下的项，照旧值写：它们是旧版里实际生效的行为，不依赖本应用没有的入口，用户可以在设置里改。

| 项 | 旧默认 → 本应用默认 | 取 |
|---|---|---|
| 全拼纠错：漏敲一个字母 | 开 → 关 | 旧值 |
| 中英状态范围 `ime_mode_scope` | 按应用 → 全局 | 旧值 |
| 五笔调频方式 | promote → 关 | 旧值 |
| 颜文字、临时日语模式 | 开 → 关 | 旧值 |
| 全拼辅助码 | 开 → 关 | 旧值 |
| 智能标点的字母后直出 | 开 → 关 | 旧值 |
| 五笔混打拼音 | 关 → 开 | 旧值 |
| 下滑符号方向 | 上 → 下 | 旧值 |
| 按键声、震动 | 开、关 → 跟随系统 | 旧值 |
| 语音输入 | 开 → 关 | 旧值，仍经联网开关的既有判断 |

### 辅助码

| 旧键（旧默认） | 存储键 |
|---|---|
| `quanpin_helpcode.enabled`（true） | `helpcode.quanpin_helpcode` |
| `quanpin_helpcode.schema`（`ziranma`） | `helpcode.quanpin_helpcode_schema` |
| `quanpin_helpcode.show_in_candidate_window`（false） | `helpcode.show_qp_helpcode_in_candidate_window` |
| `quanpin_helpcode.strict_filter`（false） | `opt_quanpin_helpcode_strict` |
| `shuangpin_helpcode.enabled`（false） | `helpcode.shuangpin_helpcode` |
| `shuangpin_helpcode.schema`（蓝天小雨点，本应用不随包） | `helpcode.shuangpin_helpcode_schema` |
| `shuangpin_helpcode.show_in_candidate_window`（true） | `helpcode.show_sp_helpcode_in_candidate_window` |
| `shuangpin_helpcode.modes.direct`（true） | `helpcode.shuangpin_helpcode_direct` |
| `…modes.trigger_backtick`（false）、`trigger_semicolon`（true）、`trigger_uppercase`（false） | `helpcode.shuangpin_helpcode_trigger_` 加同名后缀 |
| `…modes.mid_sentence`（false） | `helpcode.shuangpin_mid_sentence_helpcode` |
| `…modes.mid_sentence_backtick`（true）、`_semicolon`（false）、`_uppercase`（false） | `helpcode.shuangpin_mid_sentence_helpcode_` 加同名后缀 |
| `…modes.direct_helpcode`（false） | `helpcode.shuangpin_direct_helpcode` |
| `…modes.direct_helpcode_slash`（true）、`_uppercase`（false） | `helpcode.shuangpin_direct_helpcode_` 加同名后缀 |

码表名两边同名：`ziranma`、`xiaohe`、`lantian`、`shouyou2_0`、`shouyouplus`、`jiajia`、`custom/<文件名>`。旧值 `wubi86` 本应用没有，不写并列出。`lantian`、`shouyouplus`、`jiajia` 照原名写入，这三套码表不随包，行为见 [helpcode](helpcode.md) 的「不再随包的码表」。

不要写 `helpcode_scheme`：本应用会用它覆盖上面这些键。

自定义码表在 `<状态>/helpcodes/custom/*.txt` 和 `bootstrap/resources/helpcodes/custom/*.txt`，同名时前者优先。复制到 `files/helpcode/custom/`，目标已有同名文件时不覆盖。两边的表内容格式是否一致没核过（待核）。

0.4.0 起手机上导入的码表不在上面两个目录里，而是装成插件包：`<状态>/plugins/helpcode/<标识>/`，数据文件名写在清单的 `[helpcode].table`（手机导入的是 `table.txt`）。当前用哪个包记在 `preferences.json` 的 `plugins.helpcode_pack_quanpin`、`plugins.helpcode_pack_shuangpin`（包标识；为空时没有这个键，用 `schema`）。数据文件是 UTF-8，每行一个 `字=码`（码为 1 到 2 个小写字母），`#` 开头是注释，最大 1 MiB。

辅助码包和别的插件包一样整包搬进「我的插件」（见〈[插件包](#插件包)〉）。升级时先把每个包的数据文件复制为 `files/helpcode/custom/<标识>.txt`，目标已有时不覆盖；清单里写着 `[helpcode].table` 就复制，没有表的计数列出。多余的副本之后删掉，让表只在包里存一份：等设置、辅助码表、插件包三类都搬成以后只做一次，只删同时满足这几条的副本：「我的插件」里装着同标识的包、内容逐字节相同、没有方案选着它、旧版里选着的不是它、旧版自定义码表目录里没有同名表。旧版数据还在而偏好读不出时不删。包没搬进去、本应用里同标识的包内容不同的，副本因此留着。选了包的，`helpcode.quanpin_helpcode_schema` 或 `helpcode.shuangpin_helpcode_schema` 写 `custom/<标识>`，代替旧的 `schema` 值。

### 标点与输出

| 旧键（旧默认） | 存储键 | 换算 |
|---|---|---|
| `chinese_punctuation`（true） | `opt_chinese_punctuation` | 原值 |
| `paired_punctuation`（true） | `opt_paired_punctuation` | 原值 |
| `character_width`（`halfwidth`） | `opt_full_width` | `fullwidth` 为 true |
| `punctuation_lock`（`follow`） | `input.punctuation_lock` | 字符串原值 |
| `smart_punctuation`（true） | `input.smart_punctuation` | 原值 |
| `smart_punctuation_repeat`（true） | `repeat_punctuation_to_chinese` | 原值 |
| `smart_punctuation_space_convert`（false） | `input.smart_punctuation_space_convert` | 原值 |
| `smart_punctuation_direct_digit`（true）、`_letter`（true） | 同名加 `input.` 前缀 | 原值 |
| `traditional_chinese_output`（false） | `opt_traditional` | 布尔原值 |

### 外观与手感

| 旧来源（旧默认） | 存储键 | 换算 |
|---|---|---|
| `theme`（`system`） | `appearance.theme_mode` | `system`、`light`、`dark` 原值 |
| `keyboard-feedback.json` 的 `soundEnabled`（true） | `sound_mode` | true 为 1（开），false 为 2（关） |
| `hapticsEnabled`（false） | `haptic_mode` | true 为 1，false 为 2 |
| `platform.android.key_popup`（true） | `popup_on_key_press` | 原值 |
| `platform.android.space_cursor`（true） | `space_swipe_cursor` | 原值 |
| `platform.android.swipe_down_symbols`（true）和 `swipe_symbols_direction`（`up`；0.5.0 及更早是 `down`） | `swipe_symbol_direction` | 开关关：0；开且 `down`：1；开且 `up`：2 |
| `platform.android.one_handed`（`off`） | `android.one_handed` | 字符串原值 |

`swipe_symbols_direction` 没存过时的取值看数据来自哪一版：备份包按 `manifest.json` 的 `app_version`，低于 0.5.1 写 `down`。覆盖安装读到的旧文件认不出版本，按 `up`。

旧默认是向上滑输入符号，本应用默认向下，按上表写入。旧版的振动强度、键盘高度（单位是 dp，本应用是屏幕百分比）不换算。

| 旧数据 | 期望结果 |
|---|---|
| `preferences` 只有 `{"scheme":"shuangpin","shuangpin_profile":"ziranma"}` | `chinese_scheme=1`、`shuangpin_scheme=1`、`utility.clipboard_history=false`、`opt_learning=true`、`frequency_mode=4` |
| `clipboard_history:false` | 复制文字后本应用的剪贴板历史为空 |
| `learning:false` | 选词后候选顺序不变 |
| `platform.android.incognito:true`、`clipboard_history:true` | `utility.clipboard_history=false`、`opt_learning=false` |
| `fuzzy_pinyin:{"enabled":true,"rules":["z-zh","an-ang"]}` | `fuzzy_rules=65` |
| `fuzzy_pinyin:{"enabled":false,"rules":["z-zh"]}` | `fuzzy_rules=0` |
| 文件截断成半个 JSON | 设置一类记失败；剪贴板历史和学习都关 |

行内预编辑样式是上面规则的例外：出厂值不写，跟本应用的默认走。旧出厂样式带分词符号，切到别的输入框时会把它留在原处；旧安卓版也没有让用户选样式的地方，偏好里存着的样式值它并不读。

用户在旧版把拼写改成只显示在候选栏的（`touch_spelling_position` 为 `candidate_bar`，或 `touch_spelling_editor_above_keyboard` 与 `touch_spelling_editor` 都开着，两者效果相同），写成行内样式「不显示」（`appearance.field_preedit_style=empty`），同时把键盘上方的拼音标签写成显示（`appearance.candidate_window_preedit_style=pinyin`），保证打的拼音看得到。双拼的两个预编辑开关不映射到样式：`shuangpin_preedit_uses_raw` 存为 false 的写 `appearance.tsf_preedit_shuangpin_quanpin=true`；键盘上方是否显示全拼照这个开关写（没存按 true，即显示原始按键）；「原始按键按音节分隔」那个开关本应用没有对应项，不搬（见〈接不过来的〉）。

### 升级后的提示卡片

从旧版升上来、有开关没跟着打开、有数据没带成，或带过来了快捷短语、自定义翻译时，应用主界面顶部出现一张卡片，用短名点名最多三样，超过时写「等 N 项」，点它进〈旧版数据〉页，可以关掉。关掉或进过那一页后不再出现。没有这类情况的用户和全新安装看不到。搬迁还在进行时卡片等它完成再出现。不弹窗、不发通知、不在键盘里放东西。

主界面只向应用对象要短名（`ReleasedGapSource`），不读搬迁记录。

语音输入关着时语音键不显示，硬件语音快捷键也不起作用，所以没有「点关着的语音键」时的提示。

### 同时打开

键盘和设置页在同一个进程里，迁移在进程启动时发起；〈旧版数据〉页发现没搬完时也会发起。同一时刻只跑一个。同时发起的两次迁移，每一类只落一次，互不删对方的临时文件。

## 触屏皮肤与主题

旧版的触屏外观分两处存。皮肤设计的字段、缺省与读法见 [skins.md](skins.md)。

| 旧内容 | 位置 |
|---|---|
| 皮肤库 | `<状态>/CustomSkins/library.json`：数组 `{id,name,design,updated_at}` |
| 当前主题与当前设计 | `preferences.json` 的 `global_theme`（缺省 `system`）、`custom_theme.keyboard`（一套设计）、`custom_theme.base` |
| 浅色、深色各自的选择（0.7.1 起） | `preferences.json` 的 `android_keyboard_skin_light`、`_dark`：`theme:<主题id>` 或 `design:<皮肤库id>` |
| 键盘固定明暗 | `preferences.json` 的 `screen_keyboard_theme` |

### 皮肤库

按导入皮肤文件的规则并入本应用的皮肤库（见 [skins.md](skins.md)），`id`、名字、次序、`updated_at` 和照片原样保留。缺 `id`、名字不合格或 `design` 不是对象的项不搬，结果页写明个数。

文件超过 9000000 字节或不是 JSON 数组时，结果页写明旧版皮肤库读不出来，原文件不动；其余的外观设置照搬。

`custom_theme.keyboard` 非空，而且与库里任何一套画出来都不一样时（`soundPack`、`pressAnimation` 不参与比较），另存为「旧版当前皮肤」。

旧版的 `preferences.json` 读不出时，皮肤库照常搬。当前设计与两个选择单独记为一类，设置读得出时再补。

### 浅色、深色各用哪套

两种明暗各判一次，结果写到 `android.keyboard_skin_light`、`android.keyboard_skin_dark`：

1. 读该明暗的选择。`theme:` 后面是 `system`、`shuishan`、`light`、`paper`、`night`、`ink`、`custom` 之一时用它；`design:` 指向库里有的皮肤时用那一套。
2. 其余情况（缺键、写法不认识、库里没有这个 id）按 `global_theme`。
3. 水杉、夜青、墨只用在深色，浅色、纸白只用在浅色；与明暗不合时按跟随系统。
4. 主题是 `custom` 时用 `custom_theme.keyboard`；没有设计时用 `custom_theme.base` 指的配色。
5. 结果是跟随系统时不写，键盘按「键盘主题」画。

`screen_keyboard_theme` 是 `dark` 或 `light` 时，旧版键盘始终画那一种明暗，两个选择都按它来判。

本应用里已经选过「键盘主题」时两项都不写；某一项已经有值时那一项不写。

| 旧数据 | 期望结果 |
|---|---|
| `global_theme:"custom"`，带一套设计，没有皮肤库 | 皮肤库里有「旧版当前皮肤」，浅色和深色都用它 |
| `global_theme:"ink"` | 深色用墨，浅色跟随系统 |
| 浅色选 `theme:paper`，深色选 `design:s2` | 照旧 |
| 导入后删掉一套皮肤，应用升级 | 删掉的不回来 |

## 剪贴板与其他数据

### 剪贴板历史

`files/MSIME/clipboard_history.json`，UTF-8 JSON 数组，新的在前。两种形状：

```json
[{"text": "示例", "timestampMs": 1760000000000, "pinned": true, "categoryId": "…"}]
```

或字符串数组 `["新","旧"]`（早期版本留下、之后没再改过的文件）。字符串数组按顺序给递减的时间戳：第 i 条（从 0 起）取「总条数 − i」毫秒。

单条最长 10000 个字（码点），与旧版一致；更长的截不进去，计入没搬。分类名在旁边的 `clipboard_history.json.categories.json`，本应用没有分类，不导入。`files/clipboard-visitor/MSIME/` 是访客模式的隔离历史，不导入：它本来就不该出现在主历史里。

导到本应用的剪贴板历史。经 `ClipboardHistory.adopt` 批量导入：保留时间戳和置顶，正文相同的只留一条，本应用已有的那条优先。容量先按下表写好再导，否则按默认 50 条裁掉。

| 旧键（旧默认） | 存储键 |
|---|---|
| `clipboard_history_limit`（50） | `clipboard_limit`，取值 50、100、200、500、1000 |

旧版开关关着时，历史文件即使存在也不导入。

| 旧数据 | 期望结果 |
|---|---|
| 上面的单条，开关开 | 剪贴板面板有「示例」，置顶 |
| `["b","a"]` | 两条，b 在前 |
| 开关关 | 历史为空，旧文件还在 |
| 同一文件导两次 | 条数不变 |

### 最近使用与按应用记忆

| 旧来源（`SharedPreferences`） | 格式 | 去向 |
|---|---|---|
| `android-emoji-recents` 的 `items` | JSON 字符串数组的字符串，新的在前 | `msime_recent` 的 `emoji`，用 U+001F 连接，最多 48 个 |
| `android-symbol-recents` 的 `items` | 同上 | `msime_recent` 的 `symbol` |
| `android-input-modes` | 布尔值，键 `app:<包名>`，true 是英文；另有 `global` | `app:` 键写进 `noBackupFiles/app-modes`，经按应用记忆模块写入，已有的应用不覆盖；旧版 `ime_mode_scope` 是 `global` 时，`global` 键写进 `english_mode` 并记 `language_choice_adopted`（这一项本应用里已有值时不覆盖），是 `app` 时不导入。没单独记过的应用两版都按 `default_ime_mode` |

例子：`items` 为 `["😀","👍"]` 时，最近使用里依次是 😀、👍。`app:com.example.a=true` 时，在该应用里弹出键盘是英文。

### 自定义翻译文件

`<状态>/user/custom_translations.txt` 复制到 `files/custom_translations.txt`，目标已存在时不复制。旧版的行格式是否与本应用的「源词<Tab>译文」完全一致没核过（待核）。

### 语音、润色、AI、翻译的服务配置

旧版把这些服务的配置和密钥都以明文存在 `preferences.json` 里，没有经过系统密钥库，覆盖安装后直接读得到。

原则：用户自己填过地址和密钥、并且在旧版开着的服务，本应用里是同一家、同一地址的，服务、地址和密钥原样带过来；会向外发送内容的语音输入开关不替用户打开，见〈会向外发送内容的开关〉。旧版内置的云服务（云候选、水杉账号的翻译和联想）不替用户打开。旧版关着的一律保持关。

#### 语音识别与润色

先写设置，再存密钥：凭据模块把密钥和当时设置里的服务地址绑在一起，地址不同就不发送。

| 旧键（`voice_input.` 下） | 存储键 | 换算 |
|---|---|---|
| `enabled`（true） | `voice_input.voice_input` | 原值 |
| `asr_provider`（`local`） | `voice_input.asr_provider` | `doubao`、`openai`、`siliconflow`、`groq`、`zhipu`、`minimax`、`custom`、`local` 原值。`everyapi`、`mistral`、`bailian`、`gemini`、`system` 本应用没有：不写，列出 |
| `asr_endpoint`、`asr_model`、`asr_resource_id`、`doubao_auth_mode`、`language` | 同名加 `voice_input.` 前缀 | 非空时原值；服务没能对上时不写 |
| `polish_enabled`（false）、`polish_text`（false） | `voice_input.polish_text` | 两者任一为 true 则 true。旧版就是按「任一」决定是否润色 |
| `polish_provider` | `voice_input.polish_provider` | `deepseek`、`siliconflow`、`openai`、`groq`、`minimax`、`zhipu`、`volcengine`、`openrouter`、`custom` 原值；`kimi`→`moonshot`、`qwen`→`dashscope`，仅当旧地址为空或主机与本应用该服务默认地址相同；`doubao` 和对不上的列出 |
| `polish_endpoint`、`polish_model`、`polish_thinking`、`polish_prompt_id`、`polish_prompt_custom_1` 到 `_3` | 同名加 `voice_input.` 前缀 | 非空时原值 |

0.7.1 起旧版读设置时在内存里把火山方舟下线的模型名换掉，磁盘上可能还是旧名。`polish_provider` 为 `volcengine`，且 `polish_endpoint` 为空或主机是 `volces.com` 及其子域时，搬的时候照样换：`doubao-seed-1.6-flash` 换成 `doubao-seed-2-0-mini-260428`，`doubao-seed-1.6` 换成 `doubao-seed-2-0-lite-260428`。

旧的 `asr_endpoint` 只有一个，属于当前服务。它是另一家服务的默认地址时（例如当前是 `openai`，地址还是豆包的出厂值），不写，让本应用用该服务的默认地址。旧版这种情况实际发到哪里待核。

密钥经凭据模块保存（`CredentialEditor.saveSecret`）：

| 旧值 | 凭据编号 |
|---|---|
| 当前识别服务：`asr_token` 非空取它，否则取 `asr_tokens[当前服务]` | `voice_input.asr_token_<服务>` |
| `asr_tokens` 里的其他服务 | 同上 |
| 当前润色服务：`polish_token` 非空取它，否则取 `polish_tokens[当前服务]` | `voice_input.polish_token_<服务>` |
| `polish_tokens` 里的其他服务 | 同上 |
| `asr_app_key` | `voice_input.asr_app_key` |

不是当前服务的 `custom` 槽没有对应地址，存不了，列为「需要重新填写」。地址解析不出主机的也这样列。凭据模块写入失败不算「存不了」：按〈总规则〉算服务密钥这一类失败，不打完成标记，下次启动再试，清单里同时列出这个密钥需要重新填写，存进去之后这一条撤掉。连续 3 次启动都写不进就暂停自动再试，页面留「再试一次」；应用升级到新版本时也再试。旧文件不动。本应用里该编号已经填过的不覆盖。

当前识别服务是 `local` 时，选择照搬，模型文件不迁。`local` 是旧版默认值，只凭它不提示；`files/voice-models/` 下有子目录时（不看当前识别服务），列出「需要重新下载本地语音模型」。

#### 翻译与 AI 辅助

本应用有翻译服务的开关、设置页和密钥凭据编号；AI 辅助对应本应用的 AI 联想。

| 旧值 | 凭据编号 |
|---|---|
| `tencent_tmt.secret_id`、`.secret_key` | 同名 |
| `aliyun_translation.access_key_id`、`.access_key_secret` | `aliyun_mt.secret_id`、`aliyun_mt.secret_key` |
| `niutrans.app_id`、`.apikey` | 同名 |
| `custom_translation.api_key` | 没有对应编号，不搬 |

旧版配过翻译服务的，清单里写明本应用没有替用户选服务、到「联网与翻译」页打开译文后选服务，没带过来的密钥另行列出。AI 辅助按下面〈AI 辅助〉搬。

#### AI 辅助

旧版的 `ai_assistant` 段总是整段写进偏好文件。备份文件里没有 AI 配置，只有覆盖升级能带过来。

| 旧值 | 本应用 |
|---|---|
| `provider` 与 `endpoints`、`models`、`tokens` 里的 `deepseek`、`openai`、`siliconflow`、`groq`、`minimax`、`zhipu`、`volcengine`、`openrouter`、`ollama`、`custom` | 同名服务商 |
| `kimi`、`qwen` | `moonshot`、`dashscope` |
| `everyapi`、`anthropic`、`gemini` | 本应用没有：服务商、地址、模型不写，旧文件保留，清单按服务列出；提示词、思考强度、条数与服务商无关，照搬 |
| 当前服务商的 `endpoint`、`model`，其余服务商的 `endpoints`、`models` | `ai_assistant.endpoint_<服务商>`、`model_<服务商>`；地址与默认相同的不写。豆包下线的模型名照语音润色的规则换 |
| `thinking`、`candidate_limit`、`prompt_id`、`prompt_custom_1` 到 `_3` | 同名 `ai_assistant.` 键；与默认相同的不写 |
| 密钥 | `ai_assistant.token_<服务商>`，绑在旧版实际使用的地址上 |
| `enabled` | 不直接打开，经〈会向外发送内容的开关〉列出 |

密钥的取法与旧版一致：`tokens` 按接口地址的来源（协议、主机、端口）查，查到空串表示已清除；地址是服务商内置域名时再看按服务商名存的一项；`token` 这个单一旧槽只在 DeepSeek 的实际地址是官方来源时归给它；地址改成了中转站或归属说不清时不绑、不发，旧文件保留，清单写明要重新填写（旧版有些路径会把它发给中转站，不照做）。密钥绑定之后，本应用里换了地址也不会发到新地址。自定义服务商没有地址时密钥没处可绑，列为需要重新填写。密钥存进去之后清单写「密钥已带过来，要用请到设置里打开」。顶层的 `translation_ai`（用 AI 做候选翻译）不搬：译文来源不替用户选。旧值为开时清单单列一行，写明没带过来、旧文件还在、到哪里重新设；没开过的不显示。

#### 候选译文开关

旧版的两个开关是 `candidate_translations`（联网与自定义服务走它）和 `candidate_english_gloss`（离线释义，中英两个方向）。本应用的两个开关按方向分：`general.candidate_translations`（中文候选）和 `general.english_candidate_translations`（英文候选），各自同时管离线释义、自定义翻译文件和服务。

| 旧值 | 本应用 |
|---|---|
| `candidate_english_gloss` 开（出厂关） | 两个开关都开 |
| `candidate_translations` 开（缺键按开），且有自定义翻译文件 | 两个开关都开 |
| `candidate_translations` 开，没有文件 | 不写：0.2.0 到 0.4.0 出厂就是开，分不出是不是用户选的 |
| 两个都关 | 不写 |

译文来源不替用户选。本应用里已经选了服务的那个方向，开关不打开（不管以前是否同意过另一个方向联网），按〈会向外发送内容的开关〉列出。覆盖升级与导入备份写设置走同一个入口，其他会联网的开关也经这一处判断。带来了自定义翻译文件的，卡片与〈旧版数据〉页写明几条、在哪里开关。

#### 密钥的处理

明文只在内存里经过：不写临时文件，不进日志、异常信息和清单，清单里只写服务名。旧文件本身含明文，保持原样；清理旧数据时一并删掉。

| 旧数据 | 期望结果 |
|---|---|
| `asr_provider:"openai"`、`asr_token:"sk-示例1234"`、`enabled:true`，端点为空 | 语音关着，服务是 OpenAI，密钥页显示已填写、末四位 `1234`；用户打开语音并同意联网后不用重填即可识别 |
| 同上但 `enabled:false` | 语音关着，密钥仍已保存 |
| `asr_provider:"gemini"` | 识别服务保持本应用默认，清单列出 Gemini；不向任何地址发送旧密钥 |
| `polish_enabled:false`、`polish_text:false` | `voice_input.polish_text=false` |
| 任意一项导入之后查日志和 `cache/` | 找不到密钥串 |

### WebDAV 同步配置

旧版有三组，都在 `preferences.json`，形状相同 `{"url","username","password"}`，密码是明文：`dictionary_sync_webdav`（词库同步）、`settings_sync_webdav`（设置同步）、`cloud_clipboard_webdav`（云剪贴板）。`url` 为空表示没配。

本应用只有一组。按上面的顺序取第一组配过的：

| 写到 | 来自 |
|---|---|
| `sync.webdav_url`、`sync.webdav_username` | `url`、`username` |
| 凭据 `sync.webdav_password` | `password`。先写地址再存密码 |
| `sync.backend` | `webdav`，让设置页直接显示这组字段 |
| `sync.enabled` | 不写，保持默认的关。联网要用户自己开 |

本应用已经填过地址时，这一组整个不动。其余两组与取用的那组不同时，列入没搬。

本应用的远端布局是 `msime-android/`，读不了旧版安卓在网盘上写的 `msime-clipboard/`、`msime-dictionary/`、`msime-settings/`。清单里写明：「网盘连接已填好，同步没有打开；旧版同步到网盘的内容本应用读不了。」

| 旧数据 | 期望结果 |
|---|---|
| 只配了词库同步 | 同步页地址、账号已填，密码显示已填写，开关关着，没有任何请求 |
| 三组地址各不相同 | 取词库同步那组，另两组在清单里 |
| 密码存不进凭据模块 | 地址、账号照写，清单写「需要重新填写密码」 |

### 打字统计

旧文件 `<状态>/typing-statistics.json`，键名是驼峰式。用到的字段：

| 字段 | 内容 |
|---|---|
| `enabled` | 是否记录 |
| `retention` | `forever`、`30d`、`90d`、`180d`、`365d` |
| `total` | 累计字符数 |
| `days` | 日期（`YYYY-MM-DD`）到当天字符数 |
| `dailyDetails` | 日期到 `{characters:{类别:数}, sources:{…}}`，类别为 `han`、`latin`、`number`、`punctuation`、`symbol`、`emoji`、`otherLetter` |
| `dailyActiveMs` | 日期到当天活跃毫秒 |
| `dailyHours` | 日期到 24 个整数（每小时字符数） |
| `dailyKeys` | 日期到 `{键名:次数}` |

换到本应用的 `statistics.db`：

| 本应用 | 来自 |
|---|---|
| `day.chinese`、`latin`、`digit`、`punctuation` | `han`、`latin`、`number`、`punctuation` |
| `day.other` | 当天总数减去上面四项 |
| `day.active_ms` | `dailyActiveMs`，缺则 0 |
| `day.key_presses` | 当天 `dailyKeys` 各键之和 |
| `day.first_choices`、`selections` | 0。旧版只有累计值，没有按天 |
| `hour.chars` | `dailyHours`；`hour.active_ms` 为 0 |
| `carried_over.chars` | `total` 减各天之和，大于 0 时写 |
| 设置 `statistics.enabled`、`statistics.retention` | 原值，先于数据写入 |

首选率、按来源和按单个字符的分布、连续输入记录、徽章、语音时长从零开始，写进清单。

升级后本应用可能已经记了当天的数，导入必须相加，不能用 `StatisticsStore.replace`（它清掉现有数据）。经 `StatisticsStore.mergeImported` 追加，整个导入在一个事务里，只做一次。本应用已有 `carried_over` 记录时也是相加。这一类排在最后做。

| 旧数据 | 期望结果 |
|---|---|
| `days:{"2026-10-01":100}`，`han` 80、`punctuation` 20 | 该日汉字 80、标点 20、其他 0 |
| `total:500`，`days` 合计 100 | 累计显示 500 |
| 当天本应用已记 10 字，旧数据当天 100 | 当天 110；再启动一次仍是 110 |

## 旧版能导出什么

只有签名一致才能覆盖安装、直接读到旧文件。签名不同或并存安装时读不到旧目录，只能让用户先在旧版里导出。旧版一旦卸载，数据就没了，界面和发布说明要写「先导出，再卸载」。

### 配置备份（最全）

旧版「备份与恢复」页的「导出备份」，文件名 `…-配置备份-<版本>-<时间>.zip`，不加密。

| 条目 | 内容 |
|---|---|
| `manifest.json` | `format` 为 `msime-android-backup`，`version` 为 1，`app_version`、`edition`、`created_at`、`contents`；`checksums` 是其余条目的 SHA-256（早期版本的包没有） |
| `preferences.json`（0.11.0 起才有） | `{"format":…,"version":…,"preferences":{…}}`，内层与〈设置〉一节同名同义。不含语音、AI、翻译、同步的整组配置，**不含剪贴板历史开关** |
| `android-local.json` | 安卓本地设置的键值对象（`platform.android.*`） |
| `dictionary.ndjson` | 个人词库与学习记录，见下 |
| `phrases.json` | `{"phrases":[正文…],"notes":{…},"organization":{…}}`；0.3.x、0.4.x 只有 `phrases` |
| `settings.json` | `{"settings":{键:值}}`，值是布尔、数或字符串。有 `preferences.json` 时只多取按键声和震动两项（`platform.android.sound_enabled`、`haptics_enabled`，0.11.0 的包把它们放在这里）；没有时设置从这里取，见下 |
| `skins.json` | 按导入皮肤文件的规则并入皮肤库；`preferences.json` 里的当前设计与浅深选择按〈触屏皮肤与主题〉处理，不覆盖本应用里已有的选择。结果页写明搬过来几套、没带过来几套；旧版导出的 `skins.json` 不带照片，也分不出哪套原来有照片，所以搬过来过皮肤时统一写明备份不含皮肤照片。直接覆盖升级保留照片，不提示 |
| `habits.ndjson` | 本应用不读 |

`dictionary.ndjson` 每行一个 JSON：

| `type` | 内容 |
|---|---|
| `header`（首行） | `format` 为 `msime-dictionary-snapshot`，`version` 1 |
| `entry` | `data`：`id`、`kind`、`code`、`word`、`weight`、`revision`、`updated_at` |
| `overlay` | 外层多一个 `deleted`；`data` 同上，另有 `user_inserted` |
| `position` | `data`：`context`、`code`、`word`、`position` |
| `selection` | `data`：`context`、`code`、`word`、`count` |
| `footer`（末行） | `records` 是它前面的行数，`sha256` 是它前面全部字节（含换行）的 SHA-256 |

`kind` 取 `pinyin`、`wubi`、`wubi98`、`wubixsj`、`quick`、`english`。`code` 对应日志库的 `key`，`word` 对应 `value`。导入时以 `overlay` 行为准：`deleted` 写 `delete`，`user_inserted` 为 true 的写 `entry`（`added`），`position` 照固定位置处理：包里没有旧工作词库，「码表里有」查本应用随包的当前五笔版本与这份备份里未删除的用户词；双拼按键读音同样多写一条。0.10.0 及更早的备份没写明五笔版本或双拼方案时不按默认值补：五笔照「读不出 `preferences.json`」那一条处理，双拼读音不写并计入「固定位置没能换成双拼读音」。`selection` 不导。包里没有旧工作词库，复现不了调过频的内置词顺序：`user_inserted` 为 false 的行，按同一 `code` 内权重从高到低排，照〈第一步〉编次数。带换行或 Tab 的快捷短语旧版没有写进这份文件。

#### 没有 `preferences.json` 的备份

0.10.0 及更早导出的包只有 `settings.json` 和 `android-local.json`。按下表取，**表里没有的键和包里缺的键都不写**：这里没有「缺键取旧默认」一说，写默认值会盖掉本应用里的现有设置。

| `settings.json` 的键 | 相当于〈设置〉里的 |
|---|---|
| `input.schema`（`quanpin`、`shuangpin`、`wubi`、`japanese`、`korean`） | `scheme` |
| `input.shuangpin_schema`（只会是 `xiaohe`、`ziranma`、`shoudao`、`microsoft`） | `shuangpin_profile` |
| `input.wubi_schema`（`wubi86`、`wubi98`） | `wubi_profile` |
| `input.learning` | `learning` |
| `input.frequency_mode`、`_trigger_count`、`_linear_step` | `frequency.mode`、`.trigger_count`、`.linear_step` |
| `input.character_set`（`traditional`、`simplified`） | `traditional_chinese_output` |
| `input.chinese_punctuation`、`smart_punctuation`、`paired_punctuation` | 同名 |
| `input.wubi_code_hint`、`wubi_auto_commit_unique`、`wubi_fifth_code_top_commit` | 同名 |
| `platform.android.theme` | `theme` |
| `platform.android.keyboard_layout` | `touch_keyboard_layout` |
| `platform.android.sound_enabled`、`haptics_enabled` | `keyboard-feedback.json` 的两项 |
| `platform.android.key_popup`、`space_cursor`、`swipe_down_symbols`、`swipe_symbols_direction`、`one_handed` | 同名 |

另外，`platform.android.incognito` 为 true 时学习写关。

模糊音、辅助码、标点锁定等不在这些包里，导入结果要写明「设置只带过来一部分」。

#### 包里没有什么

账号、语音与 AI 与翻译的整组配置和密钥、剪贴板历史和它的开关、打字统计、自定义辅助码表、自定义翻译文件、命名词库的分组（词本身在 `dictionary.ndjson`）、皮肤照片。

从备份导入时，剪贴板历史开关按只能收紧处理：包里没有这一项，本应用里用户没设过时写 `utility.clipboard_history=false`。

校验和或行数对不上时整个包拒收，本应用不改任何东西。

| 输入 | 期望结果 |
|---|---|
| 含一个 `user_inserted:true` 拼音词的备份 | 该词能打出，词库页列出 |
| 改掉 `dictionary.ndjson` 一个字节 | 拒收，提示「文件不完整，没有改动任何数据，请重新下载或重新导出」 |
| `manifest.format` 是别的值 | 提示不是本输入法的备份 |

### 词库文本

旧版内置拼音词库详情页的「导出词库」，默认名 `拼音词库.txt`，每行 `词语<Tab>全拼<Tab>权重`，0.2.0 起一直是这个格式。拼音的导出含用户自己的词和学过权重的内置词，不含单字。列序与 [dictionary-management.md](dictionary-management.md) 的全拼导入一致。本应用现有的剪贴板导入按「读音<Tab>词语」读两列，认不了这个顺序，导入端要识别。

例子：`水杉<Tab>shui'shan<Tab>10000` 导入后 `shuishan` 出水杉。

### 剪贴板文本

旧版剪贴板的「导出」，UTF-8 文本：

```
水杉剪贴板历史，共 2 条
官网：…
项目：…

========== 1 · 已置顶 ==========
记录时间：2026年10月1日 星期四 08:30
来源 App：系统未提供
包名：系统未提供
正文：
示例
```

记录时间按本机时区，精确到分钟，也可能是「时间未知」。正文是「正文：」之后到下一个分隔行之前的全部内容，去掉末尾的空行。

上面是 0.7.1 起的格式。0.5.0 到 0.6.0 导出的文件没有「官网」「项目」两行，也没有「记录时间」到「正文：」四行，分隔行之后直接是正文：

```
水杉剪贴板历史，共 2 条

========== 1 · 已置顶 ==========
示例
```

按分隔行之后是否紧跟「记录时间：」区分两种。0.4.2 及更早没有剪贴板导出。

## 接不过来的

这些文件原样保留，本应用不读。

| 内容 | 旧位置 | 用户看到什么 |
|---|---|---|
| 账号、账号云同步、云剪贴板中继、同步密钥 | 账号偏好项与密钥文件 | 需要重新配置；本应用没有账号。WebDAV 连接见〈WebDAV 同步配置〉 |
| 应用配色、候选窗配色、图标以外的外观 | `android-settings.json` 的 `general.app_theme`，`preferences.json` 的 `custom_theme.candidate_skin`、`candidate_skin_dark`、`candidate_colors` | 跟随系统时用本应用自己的取色，候选窗随键盘配色 |
| 粤语学习词；粤语、韩语、越南语、藏文、笔画方案 | 日志库 `cantonese` 行 | 没有这些方案 |
| 整句联想习惯、连续选词、个人 n 元、拼写与纠错学习、选词次数（`candidate_selection_state`）、快捷短语组位置（`quick_phrase_slots`） | 日志库其余表 | 整句和联想要重新适应 |
| 英文词调过的顺序 | 日志库 `english` 且 `user_inserted=0` | 英文词按默认顺序 |
| 第 20 名以后的调频记录 | 日志库 | 那些词按默认顺序 |
| 剪贴板分类、访客剪贴板 | 见上 | 历史不分类 |
| 常用语的备注与分类 | `CommonPhrases.json` | 只剩正文，用 `Kcy` 列出；清单写明丢了几条备注、几个分类 |
| 打字统计里的首选率、来源分布、连续输入、徽章、语音时长 | `<状态>/typing-statistics.json` | 这几项从零开始，每天字数和累计字数保留 |
| 本应用没有的语音或润色服务 | `preferences.json` | 清单按服务名列出；需要换服务或等功能补上 |
| 翻译开关 | `preferences.json` | 清单说明到哪里重新打开 |
| 本应用没有的 AI 服务商 | `preferences.json` | 清单说明，原配置仍在旧文件里 |
| 背单词进度与自建词书 | `<状态>` 下的词书目录和进度文件 | 没有这项功能 |
| 防止截屏、剪贴板删除需认证、无痕模式 | `android-settings.json` | 这些开关没有了；无痕按隐私开关处理 |
| 下载或导入过的语音模型 | `files/voice-models/` | 需要重新下载或导入 |
| 双拼「原始按键按音节分隔」开关 | `preferences.json` 里的同名开关 | 原始按键不分隔；本应用没有这一项 |
| 表里没有列出的设置 | | 是本应用默认值 |

应用里要有一处列出本次实际碰到的项目和条数，写明原文件还在，并给一个用户主动点的清理入口。只列这台设备上真有数据的项。

某一类导入失败时，同一处显示那一类「没有导入（已试 N 次），下次启动再试」。

## 清理前的清单

「旧版数据已接过来」只在三个条件同时满足时显示：每一类都有完成标记；没有失败；下面〈没搬〉一项也没数到。否则逐项列出。还有类别在跑、没有结果时不给清理入口。有失败的类时先重试：清理入口不出现，清理本身也拒绝执行，页面对每个失败的类给一个「不要了」按钮，逐项点完才给清理入口。点「不要了」先弹确认框，写明这一类没搬成几条（数不出写「未知」，停用的词库固定写「未知」，不在打字线程上读大文件）、之后不再重试；点了只是不再列出、放行清理入口，旧文件不动，直到用户另外确认清理。清理确认框仍写明清掉后导不回来，并列出不要了的类。清理确认框要列出同一份清单。

下面任一项还在设备上时不给清理入口，清理本身也拒绝执行，页面说明这些内容以后的版本会接过来、现在先留着：应用配色或候选窗配色不是默认值、有读不出或放不下的皮肤、旧版皮肤库读不出、皮肤这两类没有搬成、导入的候选窗皮肤、`plugins/` 下还没搬进本应用的插件包（认不出种类的也算；搬过来之后在本应用里删掉的不算）、读不了的短语表包、停用的非拼音词库、自建词书、背单词进度。读不出来时按「有」算。旧版插件包里有内容在本应用里找不到逐字节相同的一份时（同一标识在本应用里已是别的内容，或在这里删过，或这一类搬不成、用户点了「不要了」），清单写明有几个、旧数据还留着；辅助码包的码表原样存在自定义码表里的不算；比较时点开头的文件、链接和空目录不算差别，与备份判断同一个包用同一套规则，一个可见文件都没有的旧包目录不算。旧数据清理之后，页面照样列没带过来的条目，但不再说旧数据、旧文件还在。这一项不挡清理，清不清由用户决定。清单里存着本应用认不出的记录时同样不给清理入口，页面写「有一项旧数据没有带过来，旧数据还留着」，不猜它是什么。这种记录没有「不要了」，也没有别的出口。所以发布过的提示名字（`upgrade/NoteKind.kt` 里的存储名）不能从表里删，不再用的只能改成不单独显示、不挡清理。没带过来的皮肤不论出在旧版皮肤库还是当前应用的那套，合成一条、写合计数。社区收藏的回复不挡清理：清理时整份改名留着（见下表）。某一类能搬过来以后，从名单里去掉它。`@` 名单与联系人、世界时钟城市不在名单里：本应用没有对应功能、也没有排期，列进去有这些内容的用户就永远清不了；它们列在清理确认框里，由用户决定。

清理只删下面列到的旧目录、旧文件和旧偏好项。`files/` 根目录是两个应用版本共用的，根下没列到的名字不碰。旧目录（`bootstrap/`、`MSIME/`、`clipboard-visitor/`、`voice-models/`）内部认不出的文件，一律算没搬，列为「其他文件 N 个」。`noBackupFilesDir` 不在清理范围。

以下 `<状态>/` 是 `bootstrap/state/`。

### 已搬

| 路径 | 见 |
|---|---|
| `<状态>/user/msime_user.db`（连同 `-wal`、`-journal`） | 〈用户词〉〈快捷短语〉；没搬的部分按下一节数 |
| `<状态>/PersonalDictionary/sync.json`、`<状态>/DictionaryCollections/` | 〈还没进日志库的词〉〈停用的词库〉 |
| `<状态>/CommonPhrases.json` | 〈常用语〉 |
| `<状态>/preferences.json`、`android-settings.json`、`keyboard-feedback.json` | 〈设置〉及服务配置 |
| `<状态>/typing-statistics.json` | 〈打字统计〉 |
| `<状态>/helpcodes/custom/`、`bootstrap/resources/helpcodes/custom/` | 〈辅助码〉 |
| `<状态>/plugins/<种类>/` | 〈插件包〉〈插件里的短语表〉〈辅助码〉 |
| `<状态>/user/custom_translations.txt` | 〈自定义翻译文件〉 |
| `MSIME/clipboard_history.json` | 〈剪贴板历史〉 |
| `<状态>/CustomSkins/library.json` | 〈触屏皮肤与主题〉 |
| 偏好项 `android-emoji-recents`、`android-symbol-recents`、`android-input-modes` | 〈最近使用与按应用记忆〉 |

### 没搬

数出来大于 0 才列。文件读不出来时照样列，条数写「未知」。

| 页面上叫什么 | 在哪、什么结构 | 怎么数 |
|---|---|---|
| 自建词书 | `<状态>/vocabulary-wordbooks/`：`index.json` 和每本书一个 `<id>.json` | 除 `index.json`、锁文件外的 `.json` 个数 |
| 背单词进度 | `<状态>/vocabulary-progress.json`：`{"cards":{书:{单词:…}},"daily":…,"settings":…}` | `cards` 各书单词数之和 |
| 读不出或放不下的皮肤 | `<状态>/CustomSkins/library.json` | 不合格的项数；整个文件读不出时单独一条 |
| 导入的候选窗皮肤 | `<状态>/skins/<标识>/` | 子目录数 |
| 社区收藏的回复 | `files/CommunityLibrary.json`：数组 `{id,kind,name,content}`。清理时改名为 `files/community_replies.json` 留着，现在没有用处 | `kind` 为 `reply` 的个数 |
| 其他插件 | `<状态>/plugins/` 下认不出种类的子目录 | 含 `plugin.toml` 的目录数 |
| `@` 名单与联系人 | `<状态>/plugins/mentions.json`：`{"format_version","entries":[{text,key,…}]}` | `entries` 长度 |
| 世界时钟城市 | `<状态>/WorldClock.json` | 有则 1 |
| 整句联想习惯 | 日志库 `pick_transitions`、`personal_bigram`、`personal_trigram` | 三表行数之和 |
| 靠后的调频记录 | 日志库 | 〈第一步〉里排在 20 名以外、被丢弃的内置词记录数 |
| 自定义九键左侧符号 | `android-settings.json` 的 `platform.android.nine_key_symbols`、`nine_key_digit_symbols`（0.3.0 到 0.6.0，空格分隔的字符串）；`preferences.json` 的 `touch_nine_key_sidebar_symbols`、`touch_nine_key_digit_sidebar_symbols`（0.7.1 起，数组） | `android-settings.json` 的两项与出厂表不同的、加上 0.7.1 起非空的数组，各算一张表 |
| 选词次数记录 | 日志库 `candidate_selection_state` | 行数 |
| 快捷短语位置 | 日志库 `quick_phrase_slots` | 行数 |
| 拼写与纠错习惯 | 日志库两张 typo 表、两张 suppressions 表 | 行数之和 |
| 粤语学习词、英文调过的顺序 | 日志库 | 见〈接不过来的〉 |
| 常用语备注、分类；停用的非拼音词库 | 见前文 | 有备注的条数、分类数、词库数 |
| 自定义翻译接口密钥 | `preferences.json` 的 `custom_translation.api_key` | 非空则 1 |
| 本应用没有的服务的密钥 | `voice_input.asr_tokens`、`polish_tokens`、`asr_token`、`polish_token`；`ai_assistant.token`、`tokens`；`cloud_candidate_provider` 里填过的凭据 | 非空且没有存进任何凭据编号的个数，只列服务名 |
| 其余的网盘连接 | 三组 `*_webdav` | 没取用且与取用组不同的组数 |
| 九键双拼自定义表 | `nine_key_shuangpin_custom_profile` | 非空则 1 |
| 应用配色与候选窗配色 | `preferences.json` 的 `custom_theme.candidate_skin`、`candidate_skin_dark`、`candidate_colors`；`android-settings.json` 的 `general.app_theme` | 任一项有值且不是默认值则 1。`general.app_theme` 的默认值是 `"siji"`（缺键同默认） |
| 打字统计里清零的项 | `selections`、`detail.sources`、`longestRun`、`achievements`、`dailyVoiceMs`、`skinsTried`、`efficiency`、`dailyKeyLanguages`、`dailyKeys` 的逐键次数 | 非空的项数，列项名 |
| 访客剪贴板 | `clipboard-visitor/MSIME/clipboard_history.json` | 条数 |
| 剪贴板分类 | `MSIME/clipboard_history.json.categories.json` | 数组长度 |
| 访客模式开关、查看统计需认证 | 偏好项 `android-clipboard-mode` 的 `visitor`、`statistics-authentication` 的 `enabled` | 为 true 则 1 |
| 语音模型 | `voice-models/<模型>/` | 子目录数；不看 `asr_provider` 的取值 |
| 账号与账号同步 | 偏好项 `msime_account_session_v2`、`v1`、`msime_sync_v1`、`learning-keystore`；`files/cloud-clipboard-keystore` | 登录过（`msime_account_session_v2` 里存有会话）则 1；没登录时该偏好项不存在或没有键；匿名身份不算 |
| 还没应用的恢复与合并 | `<状态>/pending-learning-merge*.ndjson`、`pending-habits-merge.ndjson`；`<状态>/dictionary-snapshots/` 里有排队的请求 | 待合并文件按个数；`dictionary-snapshots/` 非空计 1 |
| 损坏或重置前的旧库备份 | `<状态>/user/msime_user.db.corrupt-*`、`.msime_user.db.backup.*`、`.reset.*`；`<状态>/preferences.json.corrupt-*` | 主文件个数 |
| 其他文件 | 旧目录里上下两张表和本表都没提到的文件 | 文件数 |

### 缓存与可重建

删了不丢用户数据，不列给用户。

| 路径 | 理由 |
|---|---|
| `runtime-options.json`、`bootstrap.lock` | 启动时生成 |
| `<状态>/CommonPhrases.seeded` | 出厂示例的记录，见〈常用语〉 |
| `bootstrap/offline-glosses/`、`language-dictionaries/`、`wordbooks/`、`resources/`（`helpcodes/custom/` 除外） | 从安装包解出 |
| `sound-packs/` | 安装包里的内置音效；用户装的在 `<状态>/plugins/` |
| `diagnostics/`、`telemetry/`、`debug/`、`notices/`、`voice-handoff/`、`keyboard-skin-hint.json` | 日志、公告缓存、临时交接 |
| `<状态>/user/dictionaries/` | 工作词库，由内置词库和日志库重建；顺序已按〈用户词〉迁走 |
| `<状态>/dictionary-updates/`、`resource-packs/`、`dictionary-snapshot-staging/` | 可重新下载 |
| `<状态>/community-skins.json`、`notices.json`、`update-check.json`、`telemetry*.json`、`telemetry-crashes/`、`typing-statistics-upload.json`、`KeyboardSkinTrial.json` | 缓存和上传记录 |
| `<状态>/cloud-sync/`、`dictionary-sync-state`、`settings-sync-state`、`settings-sync-schedule`、`settings-sync-pending`、`cloud-clipboard-*-state` | 同步进度，内容本身在别处 |
| `<状态>/user/user-words-state.json`、`translation-glosses.db` | 镜像状态、在线释义缓存 |
| 任何目录下的 `*.lock`、`.msime-*`、`*.tmp`、`*.pending`、`*.incoming`、`*.staging`、`*.removing`、`-shm` | 锁和半成品 |
| 偏好项 `android-clipboard-capture`、`keyboard-layout-hint`、`msime_onboarding_v1`、`msime_install_notice_v1`、`msime_ai_skin`、`msime_auth_pending`、`msime_anonymous_session_v1`、`msime_anonymous_account_v1` | 提示记录和自动生成的匿名身份 |

打字统计默认关闭，没开过的用户「打字统计里清零的项」为空。开过的用户正常打字就会有其中几项，清单照常列出。偏好项 `msime_home_v1` 里的 `app_mode`、`app_theme_season`、`app_theme_seed_light`、`app_theme_seed_dark` 是旧版自动写的缓存，不是用户的选择，不据此列出。

剪贴板图片和表情贴纸只在系统缓存目录里有临时副本（贴纸原图在安装包里，剪贴板历史只存文字），不是用户数据，清单里不列。

| 旧数据 | 期望结果 |
|---|---|
| 只有默认设置和几个自造词，全部导入成功 | 显示「旧版数据已接过来」，清理可点 |
| 另有一个搬不过来的皮肤或一个没搬成的插件包 | 没有清理入口，页面说明为什么 |
| 另有一本自建词书 | 不显示那句话，列出「自建词书 1」 |
| 用户词还在导 | 没有清理入口 |
| `bootstrap/state/` 下放一个没见过的文件 | 列出「其他文件 1 个」 |
| 只有上表的缓存文件 | 不出现在清单里 |

## 各语言单独的安装包

除完整版（`app.msime.android`）外，旧版还有六个单独版本：

| 版本号 `edition` | 应用编号 | 旧版里的方案 | 本应用里设成 | 发布情况 |
|---|---|---|---|---|
| `pinyin` | `app.msime.android.pinyin` | 全拼、双拼 | 按设置里的方案，缺则全拼 | 0.2.0-beta 起 |
| `wubi` | `app.msime.android.wubi` | 五笔（默认开拼音混输） | 五笔 | 0.2.0-beta 起 |
| `japanese` | `app.msime.android.japanese` | 日文 | 日文模式 | 0.2.0-beta 起 |
| `zhuyin` | `app.msime.android.zhuyin` | 注音 | 注音 | 0.10.0 起 |
| `vietnamese` | `app.msime.android.vietnamese` | 越南文 | 本应用没有 | 0.2.0-beta 起 |
| `tibetan` | `app.msime.android.tibetan` | 藏文 | 本应用没有 | 0.2.0-beta 起 |

它们和本应用是不同的应用：

- 安装本应用不会覆盖它们，两个并存。
- 本应用读不到它们的私有目录，〈总规则〉到〈打字统计〉里的直接读取一概不适用。
- 默认输入法还是原来那个，用户要自己启用并切换到本应用。

只能走「旧版导出、本应用导入」。

### 单独版本能导出什么

单独版本和完整版是同一套代码，导出功能按版本号出现，不分版本种类：

| 旧版版本号 | 能导出什么 |
|---|---|
| 0.2.x | 只有〈词库文本〉 |
| 0.3.0 到 0.4.2 | 加上配置备份；0.4.0 起备份里有 `habits.ndjson` |
| 0.5.0 到 0.10.0 | 加上剪贴板文本（0.7.1 起换成带记录时间的格式）；备份里没有 `preferences.json` |
| 0.11.0 | 备份里有 `preferences.json` |

`manifest.json` 从 0.3.0 起就写 `edition`。备份包内各文件跨版本的差别：`dictionary.ndjson` 的记录形状 0.3.0 到 0.11.0 一致；`habits.ndjson` 0.4.0 起记录种类没变；`android-local.json` 只写用户存过的项；`phrases.json` 0.5.1 起多 `notes`、`organization`。`settings.json` 的键名从 0.3.0 到 0.11.0 只增不减（按各版源码里的键名比对，值的类型没有逐项比对），读备份时缺的键不写。`settings.json` 只带账号同步认识的那部分设置，完整的设置在 0.11.0 起才有的 `preferences.json` 里。停在 0.2.x 的单独版本用户，日文、注音、越南文、藏文版实际上没有可带走的内容。

没有拼音词库的日文、注音、越南文、藏文版，配置备份的导出不依赖这个词库，可以成功（读 0.3.0 与 0.11.0 源码）。这几版的快照词条只有英文词（0.11.0 另含粤语词），拼音、五笔词和快捷短语在这几版里本来就存不下。

以下判断来自源码，单独版本的安装包没有实际导出过（见〈待核〉）。

| 内容 | 五笔、拼音 | 日文、注音、越南文、藏文 |
|---|---|---|
| 自己加的中文词、五笔词、英文词、删词记录 | 带得出 | 词条只有英文词（0.11.0 另含粤语词） |
| 学过的日文、注音、越南文、藏文内容 | 不适用 | **带不出**：快照的 `kind` 只有拼音、三种五笔、快捷短语、英文 |
| 快捷短语 | 带得出（多行的除外） | 这几版存不下快捷短语 |
| 常用语 | 带得出，备注与分类不导入 | 同左 |
| 设置 | 0.11.0 带得出大部分；更早只带一部分 | 同左；方案按版本定 |
| 剪贴板历史 | 另一个文本文件，历史开关开着才有 | 同左 |
| 打字统计、插件（短语表、码表等）、自定义码表、语音与 AI 配置、密钥 | 带不出 | 带不出 |

日文版和注音版用户带得过来的主要是常用语和设置。引导文案和导入结果不能暗示「学过的词会过来」。

### 导入时认版本

读 `manifest.json` 的 `edition`：取值即上表第一列，完整版是 `full`。

| `edition` | 方案 |
|---|---|
| `wubi` | 中文方案设为五笔；五笔版本取 `wubi_profile` 或 `input.wubi_schema`，缺则 86 |
| `japanese` | 日文模式打开 |
| `zhuyin` | 中文方案设为注音 |
| `pinyin`、`full` | 按包里的设置 |
| `vietnamese`、`tibetan` | 方案不动。其他内容照常导入，结果里写明本应用没有这种语言 |
| 缺失或不认识 | 按 `full` 处理，不因此拒收 |

单一方案版本的 `settings.json` 里没有 `input.schema`，只能靠 `edition`。

方案是否覆盖本应用现有值：这台设备上没有覆盖安装迁来过设置时，按版本覆盖；迁来过时不动（完整版的选择优先）。见〈待拍板〉。

词条按 `dictionary.ndjson` 里各行的 `kind` 进对应词库，与 `edition` 无关。认不出的 `kind` 跳过并计数，整份不失败。

词库文本和剪贴板文本里没有版本标识，按内容处理，不设方案。

| 输入 | 期望结果 |
|---|---|
| `edition:"wubi"`，没有 `preferences.json`，含一个 `kind:"wubi"` 的自造词 | 方案变五笔，86 版能打出该词 |
| `edition:"japanese"`，含两条常用语 | 日文模式打开，`Kcy` 有这两条 |
| `edition:"tibetan"` | 方案不变，常用语和快捷短语导入，提示藏文没有支持 |
| 没有 `edition` 键 | 正常导入，方案不按版本改 |
| 一行 `kind` 是没见过的值 | 其他行照常，结果里「跳过 1 条」 |

### 首次打开时的引导

本应用的清单用 `<queries>` 逐个声明上面六个应用编号，不申请查询全部应用的权限。单独版本只靠这六条；清单另有一条启动器查询供别处用。

出现条件（同时满足）：打开应用主界面时查到六个里至少装着一个；这条引导没被关掉过。只出现在应用界面，不在键盘里，不发通知，不自动读任何东西。首页只多一行「导入旧版数据」，下面的文案和两个按钮在点开这一行后的对话框里。「试一试」页也有这一行，两处关掉状态是同一份。

文案要点：

1. 认出装着哪个版本（用它的名字）。
2. 本应用读不到它的数据，需要到那个应用里「我的 → 备份与恢复 → 导出备份」，再回来「导入」。
3. 先导出，再卸载。
4. 日文、注音版本：学过的词带不过来。越南文、藏文版本：本应用没有这种语言，可以继续用原来的。

两个按钮：去导入、知道了。用户关掉之后不再出现；从该版本的备份导入成功后也不再出现。卸掉旧应用后自然不出现。

## 从更早版本升上来

覆盖安装时读的是旧文件，导入时读的是旧版导出的文件。两条路各版本的差异：

| 差异 | 0.7.2 | 0.9.0 | 处理 |
|---|---|---|---|
| 日志库没有 `learning_sync_clock`、`pinned_candidate_state` 表 | 是 | 否 | 这两张表不导入，无影响 |
| 日志库没有 `fixed_candidate_position_state` | 是 | 否 | 读 `fixed_candidate_positions` |
| `preferences.json` 缺 0.11.0 新增的键（`wubi_phrase_placement`、`zhuyin_simplified_output` 等） | 是 | 大多是 | 这些键本页都不导入；导入的键缺了按〈设置〉的旧默认 |
| 备份包没有 `preferences.json` | 是 | 是 | 见〈没有 `preferences.json` 的备份〉；0.10.0 同样 |
| 备份里的词库快照、常用语、剪贴板文本、词库文本的格式 | 与 0.11.0 相同 | 与 0.11.0 相同 | 同一套解析 |

备份包从 0.3.0 起才有，0.3.0 的 `manifest.json` 没有 `checksums`。各版能导出什么见〈单独版本能导出什么〉，完整版相同。词库快照 `dictionary.ndjson` 的记录形状从 0.3.0 到 0.11.0 一致。

直接从 0.11.0 之前的版本覆盖安装时，旧文件是那个版本写下的。数据的位置从 0.2.0 起没变：状态目录 `bootstrap/state/`，剪贴板 `MSIME/clipboard_history.json`，工作词库 `msime-pinyin.db`、`msime-english.db`。各类数据出现的版本：

| 数据 | 起始版本 | 之后的变化 |
|---|---|---|
| 日志库、工作词库、快捷短语、`preferences.json`、`keyboard-feedback.json` | 0.2.0 | 日志库见〈更早版本留下的形状〉；`preferences.json` 只增加键 |
| `android-settings.json` | 0.2.0 | 只存改过的项 |
| `CommonPhrases.json` | 0.2.0 | 0.5.1 起多 `category`、`note` 和分类 |
| 剪贴板历史 | 0.2.0 | 0.5.1 起条目多 `categoryId`，另有分类文件 |
| `typing-statistics.json` | 0.2.0 | 0.7.1 起多 `generation`，0.8.3 起多 `dailyKeyLanguages`，原有字段没变 |
| `android-emoji-recents`、`android-input-modes` | 0.2.0 | 无 |
| `android-symbol-recents` | 0.3.0 | 无 |
| 自定义双拼 `shuangpin_custom_profile` | 0.4.0 | 无 |
| 词库同步、云剪贴板的网盘配置 | 0.7.1 | 设置同步那一组 0.8.0 起 |
| 访客剪贴板 | 0.7.1 | 无 |

`preferences.json` 缺后来加的键时按〈设置〉的旧默认。保存过的文件带齐当时的全部键，所以默认值的变化只影响缺键；`android-settings.json` 只存改过的项，默认值变化直接改变没改过的用户看到的行为，目前只有一项和搬迁有关：`platform.android.swipe_symbols_direction` 的默认 0.5.1 起由 `down` 改为 `up`（见〈待拍板〉）。

以上读各版标签的源码得出，没有用那些版本的安装包造数据实测过。

## 已知限制

- 中断计数在读取成功后不清零：三次中断之间每次都成功读取过，第三次照样暂停。页面的「再试一次」可以解开。
- 本应用里语音输入已经打开时不写旧版的识别服务，自定义或中转地址的识别密钥因此存不进去，列为需要重新填写。
- 某一批曾被跳过、用户随后清空了用户数据的，应用升级到新版本时这一类会整类重搬，清掉的旧词回来。单独删掉的词不受影响。

## 设置读不全时

- `android-settings.json` 或 `keyboard-feedback.json` 读不出来（不是合法 JSON）时按空处理，其余设置照搬，清单写明是哪个文件，原文件不动。
- `android-settings.json` 读不出来时看不到旧版的无痕开关：学习与剪贴板历史两项写关，用户在本应用里自己开着的不动，清单写明。已有的学习记录与短语照搬。
- 服务密钥绑在设置里的服务地址上，设置这一类没完成之前不导入密钥、不打完成标记，页面写明在等设置，下次启动接着试。

## 待拍板

| 事项 | 本页暂定 |
|---|---|
| `custom_translation.api_key` 没有凭据编号 | 不搬，旧文件保留到用户清理；清理前清单要提示 |
| 旧版三组网盘连接，本应用只有一组 | 依次取词库同步、设置同步、云剪贴板 |
| 导入单独版本的备份时，方案是否覆盖本应用现有值 | 没有覆盖安装迁来过设置才覆盖 |

## 待核

| 事项 | 怎么核 |
|---|---|
| 旧日志库在支持的最低安卓版本上能不能打开（表定义用了 `unixepoch()`） | 在最低版本模拟器上用本应用打开 0.11.0 包生成的库，读全部导入表 |
| 覆盖安装后各步结果 | 用 0.11.0 包造数据，两边用同一把测试密钥重签后覆盖安装，逐项对照本页的例子 |
| 固定位置的读音形状，尤其双拼 | 在旧版双拼下固定一个词，读 `context_key`；在本应用同样操作，看快照里 `fix` 记录 |
| 自定义双拼方案、自定义辅助码表、自定义翻译文件的文本格式两边是否一致 | 旧版各造一份，导进本应用看结果 |
| `autocorrect_missing`、`autocorrect_extra` 与删字、多字纠错的对应 | 旧版只开一项，看哪种错拼被纠正 |
| 旧版当前识别服务与 `asr_endpoint` 不匹配时实际发到哪里 | 旧版选 OpenAI、不改端点，看请求地址 |
| 单独版本实际能不能导出备份，尤其没有拼音词库的日文、注音、越南文、藏文版 | 读源码可以成功；装 0.11.0 对应版本的包，造数据后导出，看包里的条目 |
| 0.7.2、0.9.0 的备份能否原样解析 | 用这两版的包各导出一份，导进本应用 |
| 几万条词时导入耗时与内存 | 造 5 万条旧版用户词在最低支持机型上计时 |
| 前 20 名的复现在本应用里的实际顺序（本应用的候选还混有其他来源） | 覆盖安装实测时逐词比对 |

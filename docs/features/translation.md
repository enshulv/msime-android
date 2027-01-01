# 翻译

管辖代码：`app/src/main/java/app/msime/android/services/translation/`、`app/src/main/java/app/msime/android/ime/TranslationFeature.kt`、`app/src/main/java/app/msime/android/ime/TranslationCommit.kt`、`app/src/main/java/app/msime/android/ime/TranslateBox.kt`、`app/src/main/java/app/msime/android/panels/TranslateBoxView.kt`、`app/src/main/java/app/msime/android/ime/ShippedGlosses.kt`、`app/src/main/java/app/msime/android/data/CustomTranslations.kt`、`app/src/main/java/app/msime/android/home/TranslationFileActivity.kt`、`engine/src/capi/gloss.cpp`

<!-- 不在本仓：show_pos single_sense -->
<!-- 不在本仓：Response.TargetTextList -->

在候选旁显示中文与外语互译：先查本机词库，查不到时可交给在线服务。
整句翻译在工具栏的「翻译」里，边打边译，见第 16 节〈翻译框〉。
超时、取消、代理、凭据、日志、敏感输入框见 [network.md](network.md)。
自定义翻译文件的导入与管理见 [dictionary-management.md](dictionary-management.md)。

## 1. 范围

对应 issue #1 第 4 节的「本地候选翻译」「在线候选翻译 Providers」「自定义候选翻译文件」。

| 清单项 | 安卓现状 |
|---|---|
| 内置中英互译词库 | 有 |
| 词性、单义、音标显示 | 有。内置释义大多不带词性 |
| 哔哩哔哩、腾讯云、阿里云、小牛、DeepLX、复用 AI | 有 |
| 自定义翻译文件 | 有 |
| 上屏译文 | 有 |

## 2. 哪些候选有译文

| 候选 | 方向 | 查询键 |
|---|---|---|
| 含汉字的候选 | 中译外 | 简体底词 |
| 英文词库候选 | 英译外 | 词库里的小写词 |
| 其他全由字母、空格、`-`、`'` 组成的候选 | 英译外 | 转小写 |
| emoji、颜文字、符号、日期时间 | 无 | |
| 日文方案的全部候选 | 无 | |

- 中文候选由 `general.candidate_translations` 控制，英文候选由 `general.english_candidate_translations` 控制，互不影响。
- 繁体输出时仍按简体底词查。注音候选先转简体再查。
- 只处理屏幕上可见的候选。

| 输入 | 条件 | 结果 |
|---|---|---|
| `nihao` | 中文翻译开，夹具 `你好→hello` | 你好 旁显示 hello |
| `nihao` | 中文翻译关 | 没有译文 |
| `apple` | 只开英文翻译，夹具 `apple→苹果` | 英文候选 apple 旁显示 苹果，中文候选没有 |
| `riqi` | 中文翻译开 | 日期格式候选没有译文 |

## 3. 查找顺序

1. 自定义翻译文件。
2. 内置词库。只有目标语言是英语（中译外）或中文（英译外）时查第 1、2 步。
3. 在线译文的缓存。
4. 在线请求，服务为 `none` 时跳过。

先到的先显示，本地结果随按键出现，在线结果晚到时只补注释。注释到达不改变候选和顺序。

| 条件 | 结果 |
|---|---|
| 自定义 `你好→hi`，内置 `hello` | hi |
| 目标是日语，自定义 `你好→hi` | 不用自定义和内置，走在线 |
| 本地有释义 | 不发请求 |
| 本地没有，服务 `none` | 没有译文 |

## 4. 显示

存下的释义是一个字符串。义项之间用 `;` 或 `；` 分开，义项开头可有词性标记，如 `n. `、`adj. `、`proper n. `。

| 设置 | 效果 |
|---|---|
| `show_pos` 关 | 去掉各义项开头的词性标记，分隔符保留 |
| `single_sense` 开 | 只留第一义项 |
| `single_sense` 开且来自本地词库或自定义文件 | 再截到第一个括号外的英文逗号 |

中文候选用 `general.candidate_translation_*`，英文候选用 `general.english_candidate_translation_*`。

两个 `show_pos` 开关只影响带词性的译文，如自定义翻译、在线翻译。内置的英文候选释义不带词性；内置的中文候选释义只有本项目编写的部分带词性。

| 存的释义 | 设置 | 显示 |
|---|---|---|
| `n. apple; n. fellow` | 默认 | `n. apple; n. fellow` |
| `n. apple; n. fellow` | `show_pos` 关 | `apple; fellow` |
| `v. teach, instruct; n. lesson` | `single_sense` 开，本地 | `v. teach` |
| `Well, I see` | `single_sense` 开，在线 | `Well, I see` |

内置词库生成时每词保留至多两个义项；机器翻译来源的词条义项可能更多，按存下的内容显示。

### 音标

| 开关 | 标给谁 | 条件 |
|---|---|---|
| `general.candidate_translation_phonetics` | 中文候选的英文译文 | 中文目标语言是 `en` |
| `general.english_candidate_phonetics` | 英文候选本身 | 不要求开英文翻译 |

- 中文候选标音标时取第一义项，去掉词性和括号里的说明，截到第一个逗号。
- 结果只能含字母、空格、`-`、`'`，且不超过 3 个词，否则不标。
- 词组没有整条音标时逐词拼接；任一词缺就不标。

| 释义 | 取来查音标的词 |
|---|---|
| `n. Apple (fruit); n. x` | `apple` |
| `ice cream, gelato` | `ice cream` |
| `a moment ago` | 4 个词，不标 |

## 5. 上屏译文

| 操作 | 结果 |
|---|---|
| 外接键盘 `Ctrl+Enter` | 上屏高亮候选的译文 |
| 外接键盘 `Ctrl+1`–`9` | 上屏第 N 个候选的译文 |

- 上屏的文字去掉词性标记，不受显示设置影响。
- 只有一个义项时直接上屏，结束组合。
- 多个义项时候选条换成义项列表。选一个上屏；按其他键或点返回，恢复原来的候选，该键照常处理。
- 没有译文时什么都不做，按键不交给应用。
- 两个翻译开关都关时，`Ctrl+Enter` 和 `Ctrl+数字` 交给应用。

| 释义 | 操作 | 结果 |
|---|---|---|
| `n. silver medal` | `Ctrl+Enter` | 上屏 `silver medal` |
| `n. a; n. b` | `Ctrl+Enter` | 列出 `a`、`b` |
| 同上，列表打开 | 退格 | 回到原候选列表，退格照常删一个键 |


两个翻译开关和两个音标开关都关着时，随包的三张表不打开、不读。只有括号说明的义项（虚词的功能说明）不作为译文上屏，候选旁照常显示。

## 6. 在线请求的公共规则

- 中文候选的服务是 `translation.provider`，英文候选的是 `translation.english_provider`。凭据两边共用。
- 中文候选的目标语言是 `tencent_tmt.target_language`（键名照 Windows，对所有服务生效）。英文候选的是 `translation.english_target_language`。
- 可见候选停止变化 500 ms 后请求，只送没有本地释义、没有缓存、不在退避中的词。
- 超过 40 个字符的词不送。
- 中译外只送含汉字且不含 emoji 的词。英译外只送由英文字母、空格、`-`、`'` 组成且有字母的词。
- 整批时间预算用完时，没发出的词不算失败。
- 译文把换行和连续空白压成一个空格。空串或非法 UTF-8 算失败。

缓存：

- 内存里最多 4096 条，满了整个清掉。键含服务、目标语言、方向和原词。
- 服务的区分项：哔哩哔哩按模型；AI 按服务商、地址、模型；阿里云按 AccessKey ID；小牛按 App ID；自建按地址；腾讯云不细分。
- 目标语言是 `en`（中译英）或 `zh`（英译中）、译文不超过 32 个字符且与原词不同（不分大小写）时，另存进本机的译文缓存文件，重启后仍在。这个文件不是内置词库。
- 失败的词退避：15 s、30 s、1 min、2 min、4 min，之后固定 8 min。成功后清零。

| 情况 | 结果 |
|---|---|
| 同一个词再次出现 | 用缓存，不发请求 |
| 切换目标语言 | 旧缓存不命中 |
| 请求失败后 5 秒内再打 | 不重发 |

## 7. 服务

`none` 表示只查本机。表里的地址都是 POST。

| 取值 | 名称 | 每次请求 | 单次超时 | 整批预算 |
|---|---|---|---|---|
| `bilibili` | 哔哩哔哩 Index-Translate | 一个词 | 5 s | 6 s |
| `tencent` | 腾讯云 TMT | 一批词 | 2 s | 一次请求 |
| `aliyun` | 阿里云机器翻译通用版 | 最多 50 个词 | 2.5 s | 6 s |
| `niutrans` | 小牛翻译 | 一个词 | 2.5 s | 6 s |
| `custom` | 自建 DeepLX 兼容服务 | 一个词 | 2.5 s | 6 s |
| `ai` | 复用 AI 服务商 | 一批词 | 8 s；推理模型 30 s | 一次请求 |

语种代码：`zh`、`en`、`fr`、`ja`、`es`、`ru`、`de`、`ko`、`th`、`vi`、`it`。

### 7.1 哔哩哔哩

- 地址 `https://index-translate.bilibili.com/v1/chat/completions`，不需要凭据，不发鉴权头。
- OpenAI 兼容请求体：`model`、一条 `user` 消息、`temperature` 0、`max_tokens` 128（原文超过 40 个字符时取字符数的 4 倍，至多 2048）、`stream` false、`chat_template_kwargs = {"enable_thinking": false}`。
- 消息内容是一句中文指令，写明源语言和目标语言的中文名、要求只输出译文，空一行后接原词。
- 模型 `Index-Translate-2B`、`Index-Translate-9B`、`Index-Translate-35B-A3B`；不认识的值按 2B。
- 译文是 `choices[0].message.content` 去首尾空白。

### 7.2 腾讯云 TMT

- 地址 `https://tmt.tencentcloudapi.com`。需要 SecretId、SecretKey；Region 默认 `ap-guangzhou`。
- 接口 `TextTranslateBatch`，版本 `2018-03-21`。
- 头：`X-TC-Action`、`X-TC-Version`、`X-TC-Timestamp`（Unix 秒）、`X-TC-Region`、`Content-Type: application/json; charset=utf-8`、`Authorization`。
- 体：`Source`、`Target`、`ProjectId` 0、`SourceTextList`。
- 签名按腾讯云 API 3.0 公开文档的签名方法 v3（`TC3-HMAC-SHA256`）：
  - 规范请求：方法 `POST`、路径 `/`、空查询串、参与签名的头 `content-type`、`host`、`x-tc-action`（动作名转小写）、请求体的 SHA-256。
  - 凭证范围：UTC 日期、服务名 `tmt`、`tc3_request`。
- 译文是 `Response.TargetTextList`，按下标对应。

### 7.3 阿里云

- 地址 `https://mt.aliyuncs.com`，表单体（`application/x-www-form-urlencoded`）。需要 AccessKey ID 和 Secret。
- 参数：`Action=GetBatchTranslate`、`Version=2018-10-12`、`Format=JSON`、`ApiType=translate_standard`、`Scene=general`、`FormatType=text`、`SourceLanguage`、`TargetLanguage`、`SourceText`（对象，键是 `"0"` 起的序号，值是原词）。
- 公共参数：`AccessKeyId`、`SignatureMethod=HMAC-SHA1`、`SignatureVersion=1.0`、每次随机的 `SignatureNonce`、UTC ISO 8601 的 `Timestamp`、`Signature`。
- 签名按阿里云 RPC 风格公开文档的签名版本 1.0：除 `Signature` 外的全部参数按名排序、RFC 3986 百分号编码后拼接，连同 `POST` 和路径 `/` 签名。
- 顶层 `Code` 非 200 时整批作废。`TranslatedList` 每项按 `index` 对位，取 `translated`；项内 `code` 非 200 的丢弃。
- 某一批请求失败时不再发后面的批。

### 7.4 小牛翻译

- 地址 `https://api.niutrans.com/v2/text/translate`，表单体。需要 App ID 和 API Key。
- 参数：`from`、`to`、`appId`、`timestamp`（毫秒）、`srcText`、`authStr`。
- 签名按小牛翻译公开文档的 `authStr`：把 `apikey`、`appId`、`from`、`srcText`、`timestamp`、`to` 按名排序，用原始值（不做网址编码）拼成 `名=值&…`，取 MD5 的小写十六进制。API Key 本身不发送。
- 译文是 `tgtText`。

### 7.5 自建 DeepLX 兼容服务

- 地址由用户填完整 POST 地址，`http` 或 `https`，不超过 2048 字符，不含换行。API Key 可空；非空时发 `Authorization: Bearer`。
- 体：`text`、`source_lang`、`target_lang`，语种代码大写。
- 回应有 `code` 且不是 200 时失败。否则依次找 `data`、`translation`、`result`：是字符串就用；是对象取其 `text`、`translation`、`data`；是数组取第一个元素按同样规则。都没有时取 `translations` 的第一个。

| 回应 | 结果 |
|---|---|
| `{"code":200,"data":"hello"}` | `hello` |
| `{"translations":[{"text":"hello"}]}` | `hello` |
| `{"code":429,"data":"x"}` | 失败 |

### 7.6 复用 AI 服务商

- 用 [cloud-and-ai.md](cloud-and-ai.md) 当前服务商的地址、Token、模型，不要求开 AI 联想。当前是 `jev` 时用 `generate_provider`。
- 一批一次请求。`system` 要求把输入的 JSON 数组逐条翻译，只输出 `{"translations":[…]}`，长度和顺序一致，翻不了的给空串，译文简短。`user` 是原词的 JSON 数组。
- `temperature` 0；OpenAI 推理模型改带 `reasoning_effort` `low`。DeepSeek 主机带 `thinking` 关闭。不带输出上限。`json_mode` 规则同 AI 联想。
- 回应解析：
  1. 去掉外层代码块标记。
  2. 是 JSON 时，接受数组，或对象的 `translations`、`translation`、`results`、`data` 数组；长度必须等于请求数。只请求一个词时也接受 `translation`、`text`、`result` 字符串。
  3. 不是 JSON、不以 `{` 或 `[` 开头、行数等于请求数时，逐行对应。
  4. 其余情况整批没有结果。

| 请求 2 个词的回应 | 结果 |
|---|---|
| `{"translations":["a","b"]}` | a、b |
| `{"translations":["a"]}` | 全部无结果 |
| 两行纯文本 | 按行 |
| `{"translations":["a","b"` | 全部无结果 |

## 8. 自定义翻译文件

文件名 `custom_translations.txt`，格式、覆盖顺序和导入见 [dictionary-management.md](dictionary-management.md) 的「自定义翻译文件」。导入后立即生效（Windows 要重启）。

匹配规则：

- 源词和查询键逐字相同才命中。
- 英文查询键是小写，所以英文源词要写小写。写成 `Apple` 的行匹配不到。
- 只在目标语言是英语（中文源词）或中文（英文源词）时生效。
- 译文按第 4 节处理，`;`、`；` 分义项。

| 行 | 结果 |
|---|---|
| `你好<Tab>hi; hello` | 你好 显示两个义项 |
| `apple<Tab>苹果` | 英文候选 apple 显示 苹果 |
| `# 注释` | 忽略 |

## 9. 与其他功能同时出现时

- 译文是注释，不新增候选、不改顺序、不参与去重和学习。见 [mixed-candidates.md](mixed-candidates.md)。
- 五笔编码提示与译文都要占注释位时，编码在前，译文在后。辅码与译文也这样排；候选条上两样放不下时只写译文，辅码在展开的候选里看。
- 义项列表打开时不插入云和 AI 候选。

## 10. 设置项

| 键 | 类型 | 默认 | 范围 | 关闭时的行为 |
|---|---|---|---|---|
| `general.candidate_translations` | 布尔 | 关 | | 中文候选无译文 |
| `general.english_candidate_translations` | 布尔 | 关 | | 英文候选无译文 |
| `general.candidate_translation_show_pos` | 布尔 | 开 | | 不显示词性 |
| `general.candidate_translation_single_sense` | 布尔 | 关 | | 显示全部存下的义项 |
| `general.candidate_translation_phonetics` | 布尔 | 关 | | 中文候选不标音标 |
| `general.english_candidate_translation_show_pos` | 布尔 | 开 | | |
| `general.english_candidate_translation_single_sense` | 布尔 | 关 | | |
| `general.english_candidate_phonetics` | 布尔 | 关 | | 英文候选不标音标 |
| `translation.provider` | 枚举 | `none`（Windows `bilibili`） | `none` 与第 7 节 | 只查本机 |
| `translation.english_provider` | 枚举 | `none`（Windows `bilibili`） | 同上 | 只查本机 |
| `translation.english_target_language` | 枚举 | `zh` | 除 `en` 外的语种代码 | |
| `tencent_tmt.target_language` | 枚举 | `en` | 除 `zh` 外的语种代码 | |
| `tencent_tmt.secret_id`、`secret_key` | 机密 | 空 | | 腾讯云不发请求 |
| `tencent_tmt.region` | 文本 | `ap-guangzhou` | | |
| `aliyun_mt.secret_id`、`secret_key` | 机密 | 空 | | 阿里云不发请求 |
| `niutrans.app_id`、`apikey` | 机密 | 空 | | 小牛不发请求 |
| `custom_translation.endpoint` | 文本 | 空 | | 自建不发请求 |
| `custom_translation.api_key` | 机密 | 空 | | 不发鉴权头 |
| `android.translate_box` | 布尔 | 关 | | 点「翻译」先显示说明，什么都不发 |
| `android.translate_box_provider` | 枚举 | `bilibili` | 第 7 节各服务，没有 `none` | |
| `android.translate_box_source` | 枚举 | `auto` | `auto` 与第 7 节语种代码 | |
| `android.translate_box_target` | 枚举 | `en` | 第 7 节语种代码 | |
| `bilibili_translate.model` | 枚举 | `Index-Translate-2B` | 第 7.1 节三项 | |

默认服务改为 `none`：翻译开关本身是本机功能，打开它不应带出联网。Windows 的默认值让打开翻译即向哔哩哔哩发送候选词。

Windows 各服务段里的 `enabled` 布尔是旧配置兼容项，安卓不设。

## 11. 安卓形态

- 设置页一个「候选翻译」分组：两个开关、两个服务选择、目标语言；凭据和显示项收在下一级。
- 译文显示在候选文字的注释位置，沿用现有候选注释样式。过长时截断加 `…`，不撑高候选条。
- 义项列表用候选条原位显示，左端一个返回箭头，交互照 Gboard 的候选条子列表。
- 触屏没有上屏译文的入口，不加常驻按钮。

## 12. 边界与失败

| 情况 | 结果 |
|---|---|
| 内置词库缺失 | 本地无释义；自定义和在线照常 |
| 没有音标表 | 不标音标 |
| 离开输入框 | 查过的词从内存缓存里清掉 |
| 凭据缺失 | 该服务不发请求 |
| 在线失败 | 无译文，按第 6 节退避 |
| 组合变化时批次在途 | 结果只进缓存，不套到新候选上错位 |
| 空组合 | 无请求 |

## 13. 数据

| 资源 | 用途 | 来源与许可 | 方式 |
|---|---|---|---|
| 英译中释义 | 英文候选 | [ECDICT](https://github.com/skywind3000/ECDICT)，MIT；收 SCOWL 词表（70 级以内）和 ECDICT 自己标了词频或考试范围的词 | 随包 |
| 英译中释义（常用词改写） | ECDICT 首义不是常用义的高频词 | 本项目编写，`tools/dictionary/english_gloss_words.tsv`，整条替换 | 随包 |
| 中译英释义（基础） | 中文候选 | 从 ECDICT 反推：只认每行释义打头的那个中文词；英文词要在词频前 20000，缩写、屈折形式、单字母、外来语和俚语不算；每个中文词至多两个，义项靠前者优先、同位置取更常用者 | 随包 |
| 中译英释义（常用词补充） | 常用词里反推不到或反推得不对的 | 本项目编写，`tools/dictionary/chinese_gloss_words.tsv`，整条替换反推结果，每词至多两个带词性的义项 | 随包 |
| 中译英释义（扩充） | 覆盖更多中文词 | `msime-seed-dicts` 的 `sources/cn-en/`，GPL-3.0；约 91 万行、32 MB 原文 | 不带；许可与本仓相容，是否收录另定 |
| 音标 | 音标显示 | 从 [CMUdict](https://github.com/cmusphinx/cmudict)（BSD-2-Clause）自行转成 IPA；收词范围同英译中释义 | 随包 |

- `msime-seed-dicts` 现成的音标文件是 GPL-3.0，不直接用。
- 取键只用来源清楚的数据：闸门不允许新增许可记为 unknown 的资源，而英文单词表的词频和拼音词库的一部分词来历没有查清。代价是 SCOWL 和 ECDICT 词频标记都没有的词没有释义和音标；随包英文词库按词频前 1000 个词里，释义至少覆盖 98%、音标至少 95%，`tools/tests/test_gloss_coverage.py` 守住；中文释义表多收拼音词库打不出的词，查法不受影响。中译英方面，拼音词库权重前 1000 个词至少覆盖 97%（`tools/tests/test_gloss_coverage.py` 守住）；前 5000 覆盖约 54%、前 10000 约 38%：反推规则宁缺毋滥，不常用的词、以及少数日常词可能没有释义，候选上什么都不显示，是已知限制。反推义项仍有少量生僻或偏门的英文词（如 体 出 corpus）。拼音权重 1001–5000 随机抽样，中译英明显错约 2%、连可争议约 12%；英译中同一段明显错约 5%。
- 三张表合计约 5.4 MB，随包；两张英文表合计不超过 6 MB。
- 资源登记进 `contracts/assets.toml`，固定上游提交号。
- 没有扩充数据时功能照常，只是中文词的命中少。

测试用夹具词库，不依赖随包数据的内容。

同一个拼写有几种读音时音标表只留一种，可能和显示的释义对不上（例如 wind 的释义是「风」，音标是动词的读法）。英文候选按小写查，US 与 us、May 与 may 显示同一条。

## 14. 测试与验证

本地部分用夹具词库。在线部分用本机模拟服务器：断言请求头和请求体，签名用固定时间和随机串，对照按公开文档算出的期望值。

没有真实密钥验证不了的：

- 腾讯云、阿里云、小牛是否接受算出的签名。
- 各服务实际支持哪些语种组合。
- 错误响应的真实格式、配额和限流行为。
- 哔哩哔哩接口和三个模型名是否仍然有效、限速多少（不要密钥，但要访问真实服务）。
- 译文质量。

## 15. 怎么拆着做

| 步 | 内容 | 模块 | 依赖 |
|---|---|---|---|
| 1 | 生成释义与音标资源并登记 | `tools`、`contracts/assets.toml` | 无 |
| 2 | 本地查询、显示格式、设置项 | `services/translation`、`candidates`、`settings` | 1 |
| 3 | 自定义翻译文件接入查询 | `services/translation` | 2，导入见词库管理 |
| 4 | 上屏译文与义项列表、长按项 | `ime`、`candidates` | 2 |
| 5 | 在线公共部分：批次、缓存、退避 | `services/translation` | 2，network |
| 6 | 各服务适配，一家一个改动 | `services/translation` | 5；AI 一项依赖 AI 设置 |

## 16. 翻译框

点工具栏的「翻译」，顶行上方展开翻译框；字打进翻译框，译文写进应用的输入框。交互照 Gboard 的「翻译」：选两种语言、打字、边打边看到译文、确认。

### 打开与关闭

1. 普通文字输入框里，点「翻译」展开两行：第一行是返回箭头、源语言、互换、目标语言；第二行是翻译框。候选条、工具栏和按键照旧在下面。横屏并成一行。
2. 密码框、不留个性化记录的输入框、数字电话日期框、直接收按键的应用里点「翻译」，只提示「这个输入框里不能翻译」，不展开。
3. 再点一次「翻译」、点返回箭头、按系统返回键，都是关闭。已经写进应用的译文留下，还没译的原文丢弃。
4. 收起键盘、换到别的输入框也关闭，译文同样留下，等待中的请求取消。应用重新开始同一个输入框的输入、旋转屏幕时不关，原文还在。
   - 网页常让几个输入框共用一个编号，所以重新开始时还要核对：输入框的编号、名字、提示语没变，光标前仍是已写的译文；还没写过译文时，光标前后的文字与先前一样。有一样对不上就关闭。
   - 应用把消息发出去、清空了输入框，还没确认的原文不带进下一条。翻译框本来就空着时不关，可以接着打下一句。
   - 打开、关闭翻译框时没说完的语音按换了输入框处理，识别结果不会写到另一边。
5. 打开时应用里正在组的字先照切换输入法的规则收尾，再开始往翻译框里打。

### 第一次用

`android.translate_box` 关着，或没有当前去处的确认记录时，展开的不是翻译框，是一段说明：打的字会发给哪家服务、哪个地址，下面三个按钮「不用了」「换一家」「开启」。这时打字照旧进应用，不发任何请求。

- 「开启」同时打开开关、记下确认，说明原地换成翻译框。
- 「换一家」打开设置的翻译页。
- 说明显示期间去处变了，按新去处重新显示，不记确认。确认记录与候选翻译分开：同意发候选词，不等于同意发整句。
- 服务缺密钥、缺地址时，说明换成「还没填好」，只有「不用了」「去设置」。

### 打字

1. 翻译框开着时，键盘写的一切都进翻译框：候选上屏、标点、表情、粘贴、语音、删除、空格移光标、滑动删除。拼音直接显示在翻译框里，不另出预编辑标签。
2. 只译已经上屏的字，正在组的拼音不译。英文状态下正在打的词一起译。
3. 停下 400 毫秒后送出整段原文。译文带下划线写进应用，新译文整段换掉旧的；原文删空，译文也清空。一次回来的结果若已经不对应当前原文，丢弃。
4. 点翻译框里的字可以移动光标。右端的叉清空原文和还没确认的译文。
5. 回车键在翻译框有字时写「完成」：译文去掉下划线留在应用里，翻译框清空，接着打下一句。译文还没回来时按下，等它回来再确认；这时又打了字，确认作废。
6. 翻译框不参加系统的拼写检查。空着时，回车和退格交给应用，与没开翻译时一样。
7. 用户在应用里点到别处时，当前译文就地确认，翻译框清空，下一句从新位置写起。

| 翻译框里 | 目标 | 应用里 |
|---|---|---|
| 打 `nihao`，还没选词 | 英语 | 没有变化 |
| 选「你好」，停 400 毫秒 | 英语 | `Hello`，带下划线 |
| 接着打「世界」 | 英语 | 整段换成 `Hello world` |
| 按「完成」 | 英语 | `Hello world`，下划线去掉，翻译框空 |

### 语言

- 语种与第 7 节相同。点语言名，键盘区换成语种列表，当前的一项用主题色；返回回到按键。源语言多一项「自动检测」，是默认值。
- 自动检测在本机按文字判断：有假名是日语，谚文是韩语，泰文是泰语，西里尔字母是俄语，汉字是中文，带越南语专用字母是越南语，其余拉丁字母算英语。认出来后写成「中文 · 自动」。法语、德语、西班牙语、意大利语与英语分不开，要自己选。
- 原文语言与目标相同，或整段没有文字（只有数字、标点、表情）时，原样写进应用，不发请求；手选了源语言也一样。
- 选的语言与另一边相同时，两边互换。
- 互换：源语言是自动检测的，用认出的那种；还没认出时，目标是中文就用英语，否则用中文。已有译文时，译文换进翻译框当新的原文。
- 两种语言记住，下次打开还是它们。

### 失败

- 请求期间翻译框右端转圈，应用里旧译文不动。
- 失败、超时、断网时右端换成「重试」，点它或继续打字会再送一次。原文、已写进应用的译文和本地输入都不受影响。
- 译文只在内存里记最近 32 段，关闭翻译框即清掉；不进译文缓存文件，不进日志。

### 已知限制

- 哔哩哔哩等服务没有流式返回，译文一次整段换。
- 翻译框一段最多 1000 个字，超出的打不进去。
- 有的应用收到文字会立刻改写自己的内容，译文下划线会消失；下一次写入前核对光标前的字，对得上就整段换掉，对不上就从光标处接着写，不删应用的字。
- 两个都空着、编号与提示语也相同的输入框分不出来，在译文写出来之前从一个跳到另一个，译文会写进后一个。

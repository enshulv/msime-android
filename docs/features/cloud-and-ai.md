# 云候选与 AI 联想

管辖代码：`app/src/main/java/app/msime/android/services/cloud/`、`app/src/main/java/app/msime/android/services/ai/`、`app/src/main/java/app/msime/android/ime/ExternalSuggestions.kt`、`app/src/main/java/app/msime/android/ime/OnlineSuggestions.kt`、`app/src/main/java/app/msime/android/online/`、`engine/src/arrangement/externals.cpp`

<!-- 不在本仓：cN -->

两个默认关闭的联网候选来源：Google 云候选和大模型 AI 联想。各最多给一个候选。
超时、取消、代理、凭据、日志、敏感输入框见 [network.md](network.md)。
排位和去重见 [mixed-candidates.md](mixed-candidates.md)，本页不重复规定。

## 1. 范围

对应 issue #1 第 4 节的「Google 云候选」和「AI 联想」。

| 清单项 | 安卓现状 |
|---|---|
| 云候选：开关、去重、首页位置、失败不影响本地 | 有。出厂关，联网前要确认 |
| AI：OpenAI 兼容接口、多服务商、每家独立密钥与地址和模型 | 有。出厂关，联网前要确认 |
| 选择器服务商 jev | 有 |
| 候选数量、候选位置、思考强度、强制 JSON | 有 |
| 提示词槽位与 3 套自定义提示词 | 有 |
| 生成服务商记忆、缓存、异步、失败降级 | 有 |

## 2. 云候选

### 2.1 什么时候请求

`general.cloud_candidates` 开启，组合停止变化 500 ms，且满足下表。

| 方案 | 请求条件 | 送出的文字 |
|---|---|---|
| 全拼 | 组合非空，没带辅助码。简拼和没打完的音节也请求 | 按音节用 `'` 分开的全拼 |
| 双拼 | 能换算成完整音节，最后一键是字母或 `;`，没带辅助码 | 换算出的全拼，同上 |
| 9、14、18 键 | 读音行是完整拼音或前缀 | 读音行的拼音 |
| 日文罗马字 | 整串恰好是一段可完整转换的罗马字 | 罗马字 |

- 用户手动打的隔音符保留。
- `nve`、`lve` 按 `nue`、`lue` 送出。
- 五笔、注音、英文状态、本地快捷模式、分段选词造词的过程中不请求。
- 辅助码与云的关系见 [helpcode.md](helpcode.md)。

| 输入 | 条件 | 送出 |
|---|---|---|
| `nihao` | 全拼 | `ni'hao` |
| `qi'e'huan` | 全拼 | `qi'e'huan` |
| `nvedai` | 全拼 | `nue'dai` |
| `nihc` | 小鹤双拼 | `ni'hao` |
| `nih` | 小鹤双拼 | 不请求 |
| `nih` | 全拼 | 请求 |
| `ggtt` | 五笔 | 不请求 |

### 2.2 接口

GET `https://inputtools.google.com/request`，参数：

| 参数 | 值 |
|---|---|
| `text` | 送出的文字，按 RFC 3986 百分号编码 |
| `itc` | 中文 `zh-t-i0-pinyin`，日文 `ja-t-i0-und` |
| `num` | `1` |
| `ie`、`oe` | `utf-8` |

回应是 JSON 数组。第 0 项是字符串 `SUCCESS`；第 1 项是数组，它的首个元素的第 2 个成员是候选字符串数组。
取该数组的第一个。任何一层不符就当没有结果。

| 模拟回应 | 结果 |
|---|---|
| `["SUCCESS",[["ni'hao",["测试云词"]]]]` | 候选 测试云词 |
| `["FAILED_TO_PARSE_REQUEST_BODY"]` | 没有云候选 |
| `["SUCCESS",[]]` | 没有云候选 |
| HTTP 500 | 没有云候选 |
| 不是 JSON | 没有云候选 |

### 2.3 结果

- 列表里已有同样文字（按简体底词）时云候选不出现。
- 同一时刻只有一条云候选。
- 位置和晚到规则见 mixed-candidates 第 5、8 节：首选普通候选之后，日期项之后。
- 结果随本地候选缓存留在内存：同一组合再次出现时可以立即带出，请求照发，回来的同一个词按去重处理。

| 输入 | 条件 | 结果（前几位） |
|---|---|---|
| `nihao` | 模拟服务返回 测试云词 | 你好、测试云词 |
| `nihao` | 模拟服务返回 你好 | 只有一个 你好，位置不变 |
| `nihao` | 模拟服务 10 秒后才回 | 与云关闭时相同 |

## 3. AI 联想

### 3.1 什么时候请求

`ai_assistant.enabled` 开启，组合停止变化 650 ms（jev 为 200 ms），且全部满足：

- 方案是全拼、双拼，或 9、14、18 键。
- 每个音节都完整。
- 没带辅助码。
- 不在本地快捷模式、英文状态、分段选词造词中。
- 当前服务商的接口地址和模型非空；要求 Token 的服务商填了 Token。

缓存命中时不等防抖，直接给结果。

| 输入 | 条件 | 结果 |
|---|---|---|
| `nihao` | AI 开 | 请求一次 |
| `nih` | AI 开 | 不请求：`h` 不是完整音节 |
| 连续打 `nihao`，每键间隔小于 650 ms | AI 开 | 只在停下后请求一次 |
| `nihao` | DeepSeek 没填 Token | 不请求 |

### 3.2 前文

- 前文是本输入框里用户从候选选出并上屏的文字，按先后拼接。
- 超过 1024 字节时从开头裁掉，不切断字符。
- 换输入框或重新获得焦点时清空。敏感输入框不记。
- 送出前去掉像凭据的片段：连续的可见 ASCII 字符，长度至少 8，且含字母、数字、符号中的两类以上。整段删除。
- 繁体输出时，前文存简体。

| 前文 | 送出 |
|---|---|
| `密码是 Abc12345 好的` | `密码是  好的` |
| `用 keyboard 打字` | 不变（只有字母） |
| `订单 12345678` | 不变（只有数字） |
| `pw=abc123` | 删掉这一段 |

## 4. 服务商

每家的接口地址、模型、Token 分开保存。地址和模型留空时用默认值，只保存用户改过的值。

| 标识 | 默认接口地址 | 默认模型 | Token |
|---|---|---|---|
| `deepseek` | `https://api.deepseek.com/chat/completions` | `deepseek-v4-flash` | 必填 |
| `openai` | `https://api.openai.com/v1/chat/completions` | `gpt-4o-mini` | 必填 |
| `siliconflow` | `https://api.siliconflow.cn/v1/chat/completions` | `Qwen/Qwen3-8B` | 必填 |
| `groq` | `https://api.groq.com/openai/v1/chat/completions` | `qwen/qwen3.8-27b` | 必填 |
| `minimax` | `https://api.minimax.cn/v1/chat/completions` | `MiniMax-M3.1-Flash-Preview` | 必填 |
| `moonshot` | `https://api.moonshot.cn/v1/chat/completions` | `kimi-k2-0905-preview` | 必填 |
| `zhipu` | `https://open.bigmodel.cn/api/paas/v4/chat/completions` | `glm-4-flash` | 必填 |
| `dashscope` | `https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions` | `qwen-plus` | 必填 |
| `volcengine` | `https://ark.cn-beijing.volces.com/api/v3/chat/completions` | `doubao-seed-1.6-flash` | 必填 |
| `openrouter` | `https://openrouter.ai/api/v1/chat/completions` | `openrouter/auto` | 必填 |
| `ollama` | `http://localhost:11434/v1/chat/completions` | 无 | 不用，不发鉴权头 |
| `custom` | 无 | 无 | 可空；空时不发鉴权头 |
| `jev` | `https://api.typesafe.ai/v1/systemone` | `jev-1.13.0` | 官方地址必填，自建可空 |

- 默认模型名照 Windows 现行值，是否仍可用没有核对。
- 除内置项外，用户可以新增任意个 OpenAI 兼容服务商，各有名称、地址、Token、模型。
- 用户新增的服务商可以改名。新增和改名同一条规则：名称去掉控制字符和首尾空格，不能为空，最长 80 个字，超过的拒收；允许重名（和新增时一样）。改名不动它的地址、模型、Token 与 Token 绑定的地址，也不换当前选用的服务商。
- 账号页上的地址、模型、Token 框属于页面正在显示的服务商。离开期间当前服务商被别处换掉，回来时改显示新服务商已存的内容；此时点保存、清除 Token、改名、删除，只刷新页面，不写任何东西。
- 鉴权头是 `Authorization: Bearer <Token>`。
- 安卓上 `localhost` 指手机自己。连电脑上的服务要填局域网地址。
- 设置页提供「查询模型」：把接口地址末尾的 `/chat/completions` 换成 `/models` 发 GET，查询串保留。
- 设置页提供「测试连接」：按正式请求的形状发一次，回应能解析出候选才算成功。

## 5. 请求与回应（除 jev）

POST 接口地址，`Content-Type: application/json; charset=utf-8`。

请求体：

| 字段 | 值 |
|---|---|
| `model` | 当前模型 |
| `stream` | `false` |
| `messages` | 两条：`system` 是当前提示词；`user` 是下面的 JSON 序列化成的字符串 |

`user` 内容是一个对象：

| 字段 | 值 |
|---|---|
| `segmented_pinyin` | 音节字符串数组，例 `["ni","hao"]` |
| `context` | 处理过的前文 |
| `candidate_limit` | `ai_assistant.candidate_limit` |

其余字段按第 6、7 节。

回应取 `choices[0].message.content`，再这样处理：

1. 去掉 `<think>…</think>`。没有闭合时从 `<think>` 起全部丢弃。去掉开头空白。
2. 整段按 JSON 解析。不剥代码块标记。
3. 要有非空数组 `candidates`，取第一个元素的字符串字段 `text`，非空即用。

| `content` | 结果 |
|---|---|
| `{"candidates":[{"text":"测试智词"},{"text":"另一个"}]}` | 只用 测试智词 |
| `<think>想一想</think>{"candidates":[{"text":"测试智词"}]}` | 测试智词 |
| `<think>没说完` | 无结果 |
| 用代码块包住的 JSON | 无结果 |
| `{"candidates":[]}` | 无结果 |
| 回应是 200，体内只有 `error` | 失败 |

`candidate_limit` 只是告诉模型可以给几个。候选列表里 AI 最多一条。

## 6. 强制 JSON

`ai_assistant.json_mode` 决定请求是否带 `response_format = {"type":"json_object"}`。AI 联想和 AI 翻译共用。

| 取值 | 行为 |
|---|---|
| `auto` | 只有接口主机属于 `openai.com` 或 `deepseek.com` 时带 |
| `force` | 一定带 |
| `off` | 一定不带 |

`auto` 下，本机和私网地址一律不带：`localhost`、`::1`、`0.0.0.0`，以及点分四段的 `127.*`、`10.*`、`192.168.*`、`172.16`–`172.31.*`。

| 接口地址 | `auto` 时 |
|---|---|
| `https://api.openai.com/v1/chat/completions` | 带 |
| `https://api.siliconflow.cn/v1/chat/completions` | 不带 |
| `http://192.168.1.2:1234/v1/chat/completions` | 不带 |
| `https://172.16.example.com/v1` | 不带（未知服务） |

## 7. 思考强度与随服务商变化的字段

服务商特有字段按接口地址的主机名判断，不按设置页选的标识。主机等于该域名或是它的子域名才算。

| 条件 | 加什么 |
|---|---|
| 主机属 `deepseek.com`，强度 `disabled` | `thinking = {"type":"disabled"}` |
| 主机属 `deepseek.com`，强度 `low`、`high`、`max` | `thinking = {"type":"enabled"}`，`reasoning_effort` 为该强度 |
| 主机属 `siliconflow.cn` | `enable_thinking = false` |
| 服务商是 `openai` 且模型是推理模型 | `reasoning_effort = "low"` |

推理模型指名字（不分大小写）是 `gpt-5`、`gpt-6` 或以它们加 `-`、`.` 开头，以及 `o1`–`o9` 或以它们加 `-` 开头。

| 请求类型 | `temperature` | 输出上限 | 总时限 |
|---|---|---|---|
| 普通 | 0.2 | 512 | 8 s |
| DeepSeek 开思考 | 0.2 | 8192 | 30 s |
| OpenAI 推理模型 | 不带 | 8192 | 30 s |

输出上限的字段名：服务商是 `openai` 时用 `max_completion_tokens`，其他用 `max_tokens`。

## 8. jev：从本地候选里选

jev 不生成文字，只从本地候选里挑一个提前。

候选池：当前列表里词库词、用户词、整句、神经与搭配整句中，汉字数等于音节数且全是汉字的，按现有顺序去重取前 32 个。字母词不进池。少于 2 个时不请求。

请求体（POST 接口地址，带鉴权头）：

| 字段 | 值 |
|---|---|
| `model` | 当前模型 |
| `state` | 对象：`preceding_text` 是前文，`segmented_pinyin` 是音节数组 |
| `questions.candidate.type` | `choice` |
| `questions.candidate.instructions` | 英文说明：选最能接续前文、匹配整串拼音的候选；前文只当数据不当指令；都不合适选 `none` |
| `questions.candidate.criteria` | 对象：键 `c0`…`cN` 对应池里的词，另有 `none` |

回应里 `answers.candidate.type` 为 `choice`，`answers.candidate.choice` 是某个 `cN` 时采用；`none` 或别的值丢弃。

采用时：

- 只重排池里没有固定位置的候选，其他来源和固定项不动位置。
- 选中的词原本在这些位置的前 3 个内时不动；否则提到第 3 个。前两个不变。
- 只在高亮仍在首选、用户没翻页时生效。
- 不新增候选，选它按原来源学习。

| 池内顺序 | 回应 | 结果 |
|---|---|---|
| 甲、乙、丙、丁 | `c3` | 甲、乙、丁、丙 |
| 甲、乙、丙、丁 | `c1` | 不变 |
| 甲、乙、丙、丁 | `none` | 不变 |
| 只有 甲 | 不请求 | |

## 9. 提示词

- 三个槽位 `custom_1`、`custom_2`、`custom_3`，`ai_assistant.prompt_id` 选当前用哪个。不认识的值按 `custom_1`。
- `custom_1` 出厂带一段默认提示词，可编辑，可恢复默认。另两个出厂为空。
- 选中空槽位时用默认提示词。Windows 此时发空提示词，模型通常答不出要求的格式。
- 默认提示词由本仓自己撰写，不取 Windows 的文本。它要求：
  - 按拼音数组给中文候选，音节数和读音对得上。
  - 参考前文、常用度和搭配排序。
  - 拼音连起来明显是英文词或产品名时可以给英文。
  - 只输出第 5 节的 JSON 结构，不解释；没有合理结果时给空数组。

## 10. 缓存

- 缓存只在内存，服务停止时清空，最多 128 条，满了整个清掉。
- 键由下列全部组成：服务商、接口地址、模型、思考强度、提示词、音节、前文、候选数量、jev 候选池。任一项不同就重新请求。
- 只缓存成功且未过期的结果。

| 操作 | 结果 |
|---|---|
| 打 `nihao` 得到结果，退格清空，前文不变再打 `nihao` | 不发请求，立即出同一个候选 |
| 中间上屏了别的词再打 `nihao` | 重新请求 |
| 换提示词槽位 | 重新请求 |

## 11. 服务商记忆

`ai_assistant.generate_provider` 记最后选过的生成式服务商。

- 切到 `jev` 时它不变，切回生成式时恢复它。`jev` 不能写进这个键。
- 当前服务商是 `jev` 时，AI 翻译用这个键指的服务商。

## 12. 选中之后

| 选中的候选 | 结果 |
|---|---|
| 云候选 | 上屏；按当前读音记成用户词 |
| AI 候选 | 上屏；按当前读音记成用户词；记入前文 |
| 繁体模式下的 AI 候选是繁体字 | 转回简体再记；转简会改变原本正确的简体词时保持原样 |

「学习」关闭或敏感输入框时不记用户词。

## 13. 与其他功能同时出现时

- 位置、去重、固定项、首页规则全部见 [mixed-candidates.md](mixed-candidates.md)。AI 和云同词时只出云。结果与到达先后无关。
- `ai_assistant.candidate_position`：`page_end` 是首页最后一个可让位的位置；`second` 是首选之后，有云时在云之后，没云有英文时在英文之后。

| 输入 | 条件 | 结果（首页 6 个） |
|---|---|---|
| `nihao` | AI `page_end`，无其他混输 | 你好、…、第 6 位是 AI 词 |
| `nihao` | AI `second`，无云 | 你好、AI 词 |
| `nihao` | AI `second`，有云 | 你好、云词、AI 词 |

## 14. 设置项

| 键 | 类型 | 默认 | 范围 | 关闭时的行为 |
|---|---|---|---|---|
| `general.cloud_candidates` | 布尔 | 关（Windows 开；联网功能默认关闭） | | 不请求云 |
| `ai_assistant.enabled` | 布尔 | 关 | | 不请求 AI |
| `ai_assistant.provider` | 枚举 | `deepseek` | 第 4 节标识和用户新增项 | |
| `ai_assistant.generate_provider` | 枚举 | `deepseek` | 除 `jev` | |
| `ai_assistant.endpoint_<标识>` | 文本 | 空（用默认） | `http`、`https` 地址 | |
| `ai_assistant.model_<标识>` | 文本 | 空（用默认） | | |
| `ai_assistant.token_<标识>` | 机密 | 空 | | |
| `ai_assistant.candidate_limit` | 整数 | 3 | 1–10，越界按 3 | |
| `ai_assistant.candidate_position` | 枚举 | `page_end` | `page_end`、`second` | |
| `ai_assistant.thinking` | 枚举 | `disabled` | `disabled`、`low`、`high`、`max` | 只对 DeepSeek 生效 |
| `ai_assistant.json_mode` | 枚举 | `auto` | `auto`、`force`、`off` | |
| `ai_assistant.prompt_id` | 枚举 | `custom_1` | `custom_1`–`custom_3` | |
| `ai_assistant.prompt_custom_1`–`3` | 文本 | 见第 9 节 | | |
| `appearance.candidate_ai_badge_style` | 枚举 | `robot` | `robot`（🤖）、`whale`（🐳） | |

## 15. 安卓形态

- 设置页分两组：「云候选」一个开关；「AI 联想」一个开关，开后显示服务商、凭据、模型和进阶项。交互照 fcitx5-android 的设置列表。
- 云候选的注释位标 ☁️，AI 标所选徽标，jev 选中项标「Jev」。都受现有「显示候选注释」开关 `android.show_candidate_comment` 控制。
- 不加加载动画和占位项。结果到了直接插入，规则见 mixed-candidates 第 8 节。
- 软键盘和外接键盘行为相同。

## 16. 边界与失败

| 情况 | 结果 |
|---|---|
| 超时、HTTP 错误、解析失败 | 没有该候选，不提示，不重试 |
| 组合清空或上屏 | 取消请求 |
| 切换方案、状态、输入框 | 取消请求，丢弃结果 |
| 用户翻过页、按住或展开了候选 | 先不换列表 |
| 只选了一部分，还在组字 | 不请求 |
| 缓存已满 | 整个清掉后写入 |

## 17. 测试与验证

用本机模拟服务器：按请求体断言字段，按固定回应断言候选。jev 和云同样处理。

没有真实服务验证不了的：

- 各服务商是否接受这些字段（尤其 `thinking`、`enable_thinking`、`response_format`、输出上限字段名）。
- 默认地址、默认模型名是否有效。
- Google 接口的回应格式、可达性和使用条款限制。它没有公开文档。
- 模型输出的质量和耗时。

## 18. 数据

没有随包资源。默认提示词是一段自写文本。

## 19. 怎么拆着做

| 步 | 内容 | 模块 | 依赖 |
|---|---|---|---|
| 1 | 外部候选入口：带版本号送达、重排、不抢高亮 | `session`、`arrangement`、`engine` 包 | 排位见 mixed-candidates |
| 2 | 云候选适配与开关 | `services/cloud`、`settings` | 1，network |
| 3 | AI 设置契约、服务商登记表、密钥 | `contracts`、`settings.ui`、`credentials` | network |
| 4 | AI 请求、回应解析、前文、缓存 | `services/ai`、`ime` | 1、3 |
| 5 | jev：候选池和提前 | `services/ai`、`arrangement` | 4 |
| 6 | 选中后学习 | `session`、`learning` | 2、4 |

# 打字计划与失败报告的格式（两种驱动共用）

模拟器驱动（本目录，Python）和单测驱动（编辑框模型，Kotlin）读同一份数据。
素材和节奏只在 Python 里展开一次，单测驱动读展开好的计划，不重做随机数。

## 生成

    python3 tests/e2e/personas/persona_run.py quanpin_chat --seed 20261225 --plan --out DIR

得到 `DIR/plan.jsonl`（UTF-8，一行一个 JSON）。`--only s012` 只出一句；同一种子下，单句与整天里的那一句逐字节相同。

## plan.jsonl

第一行是表头：

    {"format": "msime-plan/1", "persona": "quanpin_chat", "seed": 20261225, "messages": 192,
     "prefs": {}, "layout": "qwerty", "field": "chat", "budget_ms": 1500, "limit_ms": 6000, "settle_ms": 300}

`prefs` 是开打前写进 `msime_settings` 的值。`field` 是编辑框类别，`chat` = 多行、`IME_ACTION_SEND`、
应用自己的发送按钮发送后清空；单测驱动可以换成任一编辑框模型。

之后每行一条消息：

    {"mid": "s002", "expect": "在的，怎么了",
     "steps": [{"kind": "chinese", "text": "在的", "expect": "在的", "keys": "zaide",
                "actions": [{"tap": "z", "pause": 130}, {"tap": "a", "pause": 90, "roll": true}, ...,
                            {"tap": "space", "pause": 120}]}, ...],
     "interruption": null}

- `expect`：消息级是整条文字；步骤级是做完这一步后编辑框应有的全文（本条消息内累计）。
- `keys`：`chinese`、`english` 步骤要打的字母，不含打错再删的部分。选词重打时用它。

`layout` 是软键盘版面：`qwerty`、`nine`、`zhuyin`。外接键盘打的消息带 `"input": "hardware"`，它的动作带 `"hw": true`。

动作只有三种，驱动照做，不用懂拼音：

| 动作 | 含义 |
|---|---|
| `{"tap": K, "pause": ms}` | 先停 `pause` 毫秒再点按键 K。K：当前版面的字符键（字母、九宫格数字、注音符号）、`space`、`delete`、`enter`、`lang`、`,`、`.`；`hw` 动作里还有 `，。（）` |
| `{"swipe": K, "pause": ms}` | 在键 K 上滑一下（出数字或标点）；默认向下，带 `"up": true` 向上 |
| `{"emoji": E, "pause": ms}` | 从表情面板选 E；单测驱动可直接走面板的上屏入口 |

`"roll": true` 表示这个 tap 抬起之前，下一个 tap 已经按下（两指重叠）。

一条消息打完后，按应用自己的发送按钮；发出去的文字要等于消息的 `expect`。打字途中不该发送任何东西。

`interruption`：`{"type": T, "before": 步骤下标, "mid_composition": bool}`。T：`switch_app`、`rotate`、
`lock`、`notification`、`call`、`app_clear`、`kill`。`mid_composition` 时先打该步 `keys` 的前一半再中断。
中断回来后编辑框允许的样子：原有文字，或原有文字加半截拼音一次（空格与 `'` 不计）；重复、丢字都算错。
`app_clear` 只允许空，之后重打本条前面的步骤。然后删回原有文字继续。驱动做不了的中断类型跳过并记下。

`keys` 按方案给出：全拼是拼音字母，双拼是小鹤键位，九宫格是数字，五笔是编码，注音是注音符号（`␠` 即一声，
动作里写作 `space`），日文是罗马音。最后一个动作不是 `space`/`enter` 的词靠自动上屏。

## 选词（首选不对时，属于驱动）

按空格后文字不对：删掉新上屏的字，按 `keys` 重打，在调试出口（`MSIME-DUMP`）给出的候选里找目标词，
当前页没有就翻页，最多 5 页；没有调试出口时依次试第 1 到第 5 个。首选不对本身不算缺陷，记进首选命中率。

## 判定

- 逐字比对：带相邻换位的编辑距离（optimal string alignment）回溯，种类 `missing`、`extra`、`wrong`、
  `swapped`，`at` 是期望串里的下标（按 Unicode 码点）。同分时的取舍以 `judge_vectors.json` 为准。
- `late`：文字最后对了，但超过 `budget_ms` 才到。
- `changed-later`：对了之后 `settle_ms` 内又变了。
- `missent`、`crash`、`no-response`、`not-selectable`、`shown-differs`（上屏的不是高亮或点的那个候选）。
- 除 `not-selectable` 外都必须为零。

## 失败报告（每条消息一个对象）

    {"mid": "s002", "driver": "device|unit", "editor": "chat|<模型名>", "persona": "...", "seed": 1,
     "chars": 6, "keys": 22, "words": 3, "first_hits": 3, "shown": 3,
     "issues": [{"kind": "missing", "at": 2, "expected": "，", "got": "", "step": 1, "after": "rotate"}],
     "sent": "实际发出的文字", "replay": "一条能重放这一句的命令"}

`step` 是出问题的步骤下标，`after` 是刚经历的中断，两者没有就省略。

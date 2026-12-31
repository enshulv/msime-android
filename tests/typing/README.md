# 触屏打字评测

拿同一批“手指落点”去问三个问题：引擎能从偏了的落点里认出多少句子；两个版本之间哪些句子变好、哪些变坏；设备上的某一款键盘在同样的落点下打出什么。它是评估手段，不接进闸门，数字变了不代表出错。

模拟不代表真人。绝对正确率取决于题目和下面的假设，结果只用于版本之间、键盘之间的比较。

| 文件 | 做什么 |
|---|---|
| `touches.py` | 从题目（拼音和想要的字）生成落点，给引擎评分和设备放键用 |
| `nine.py` | 生成九宫格的落点（按偏一键开发与留出、完全打对、平常散布四组），交给 `score.py` |
| `shuangpin.py` | 生成双拼的落点（同样四组，`--scheme` 选方案），交给 `score.py` |
| `score.py` | 把落点喂给宿主编译的引擎，按档报首选正确、前三正确、单键耗时 |
| `kept.py` | 改引擎纠错后查打对的句子没有被改坏：混打简拼与整句打全两组，每份发行词库各比一次 |
| `device.py` | 把落点放到设备上当前的输入法，读回编辑框，报首选正确 |
| `scenarios.py` | 生成一套场景：各键盘的基本场景、操作场景、注入场景 |
| `longrun.py` | 长剧本：一个有固定偏向的人连打几千到几万键，途中处境变化 |
| `check.py` | 大样本校准检查，带一条必败的反证 |
| `events.py`、`inject/Inj2.kt` | 把一例场景变成带接触面的多指触摸，注入到设备 |
| `model.py` | 手指模型和各类注入，上面几个生成器共用 |
| `geometry.py`、`geometry.json`、`geometry-combined.json` | 键位几何，数据可换；后一份只写与默认不同的行 |
| `spelling.py` | 每种键盘上一句话要按哪些键 |
| `sentences.tsv`、`phrases-{zh,en,ja}.tsv` | 自拟的日常短句 |

所有生成器同种子逐字节相同。需要 Python 3.11 以上。命令都在仓库根目录执行。

## 引擎评分与设备放键

引擎评分要 Linux（或 WSL2）、CMake、C++17 编译器。

```bash
python3 tests/typing/touches.py --seed 1 --out touches.json
python3 tests/typing/score.py touches.json
python3 tests/typing/score.py touches.json --model <模型文件> --dict <词库目录>
```

`--only extra|omit|swap|neighbor|ghost` 只留下注入的错误恰好是这一种的句子，方便单看一类；这样的句子不多，配合 `--repeat` 使用。留下的句子与不加 `--only` 时逐字节相同。`--seed` 换一批落点，`--sentences` 换题目，`--repeat 5` 让每句有五份落点。默认生成五档：稳、平常、赶、大接触面、双拇指。给了 `--finger`、`--contact`、`--pace` 中的任何一个时，只生成指定的那一种组合。

`--noise 类=强度` 调某一类注入（见下文）。`touches.py` 默认不带第二触点和定向的邻键注入，要时用 `--noise ghost_brush=1` 这样打开。

`score.py` 的 `--pinyin`、`--english` 可以单独换某个词库。`--no-landing` 只送落到的字母，不送邻键的可能性，用来看落点证据本身起了多大作用。

评分默认打印两张表：按档的总数，和按错误类型分开的数。下面是节选，数字只示意格式。

```text
档	句数	首选正确	前三正确	单键耗时均值/p95(ms)
平常	88	54 (61%)	56 (64%)	2.78/6.81

按错误类型（同一句可以落在多类）：档	类型	句数	首选正确	前三正确
平常	无错	22	19 (86%)	20 (91%)
平常	落到别的键	62	35 (56%)	36 (58%)
```

“无错”是没有漏键、多键、颠倒、定向邻键和第二触点的注入，每个落点也都落在想按的键上；重叠和滑动不单独分类。“落到别的键”来自落点散布，其余几类是注入的。有触点在字母区外时，表下面另打一行句数。

### 双拼

```bash
python3 tests/typing/shuangpin.py off-dev --scheme xiaohe --out shuang-off.json
python3 tests/typing/score.py shuang-off.json --model app/src/main/assets/model/sc.lm
```

题目和各组与九宫格相同（见下）。要敲 `;` 的句子略去。

### 九宫格

```bash
python3 tests/typing/nine.py off-dev --out nine-off.json
python3 tests/typing/score.py nine-off.json --model app/src/main/assets/model/sc.lm
```

题目是 `sentences.tsv` 与 `phrases-zh.tsv` 的整句。`off-dev`、`off-hold` 每句恰好一键落在正交邻键靠本键的一侧，两组按拼音散列分开，调参只看 `off-dev`；`right` 每键都落在本键内靠中央处；`scatter` 按手指散布放键；`centre` 每键点在键正中；`mixed` 用 `mixed.tsv` 的混拼句，每键按 `--spread` 散布并截在本键内。

### 两个版本对照

```bash
python3 tests/typing/score.py touches.json --out before.json
python3 tests/typing/score.py touches.json --repo <另一棵源码树> --against before.json
```

后一条命令照常出表，再列出首选由错变对和由对变错的句子。两次必须用同一份 `touches.json`，否则拒绝对照。

### 打对的句子不许变错

改整句纠错、换键或补字母之后跑一遍。`--before` 是改动前的源码树，`--assets` 给发行用的每一份词库（随包一份、发行版一份），只给一份时脚本报错，确实只有一份时加 `--one-dictionary`。

```bash
python3 tests/typing/kept.py --before <改动前的源码树> \
    --assets app/src/main/assets --assets <另一棵树>/app/src/main/assets
```

两组题目各按四档落点散布放键（0 是全部点在键中心）：`mixed.tsv` 是整句里夹简拼的打法，打全的句子取自 `sentences.tsv` 与 `phrases-zh.tsv`。任何一句由对变错就逐句列出并以 1 退出。

### 在设备上放键

```bash
python3 tests/typing/device.py touches.json layout.json --serial emulator-5554 --limit 3
```

放键之前：

1. 设备是 Android 12 以上（清空编辑框要用 `input keycombination`）。
2. 打开一个有多行输入框的页面，点一下让它取得焦点。
3. 选中被测键盘，切到中文全拼的 26 键布局。先用 `--limit 1` 确认打得出字。

布局描述由评测者照截图量出来，坐标是屏幕像素。仓里不带任何别的键盘的数据。

```json
{
  "corners": {"top_left": [0, 1600], "top_right": [1080, 1600],
              "bottom_left": [0, 2080], "bottom_right": [1080, 2080]},
  "row_offsets": [0, 0.5, 1.5],
  "space": [540, 2165],
  "delete": [995, 2008]
}
```

- `corners`：字母键区的四角。上边两角取 q 键左上角和 p 键右上角；下边两角取第三行下沿上、与它们对齐的两点。这个矩形宽十个键、高三行。
- `row_offsets`：三行第一个字母键的左缘离矩形左缘几个键宽。常见值是 0、0.5、1.5。
- `space`、`delete`：空格键和删除键的中心。

每一句：清空编辑框，按落点放键，点一次空格，读编辑框。读回的整句与想要的字完全相同才算对。`--profile 平常` 只放一档，`--out`、`--against` 与评分脚本相同。

## 场景

```bash
python3 tests/typing/scenarios.py --out scenes
python3 tests/typing/scenarios.py --out scenes --group basic --keyboard nine --keyboard wubi86
python3 tests/typing/scenarios.py --out scenes --group injection --noise omit=3
```

`--group` 是 `basic`、`ops`、`injection`，默认三组都生成。注入组里 `--noise` 给的强度乘在 1、5 两级上。`--jobs` 是同时生成的进程数，默认最多 8，结果与单进程相同。`--keyboard` 只生成指定键盘，`--limit` 让每个组合只用前几句。同一个键盘单独生成和整套生成，内容相同。

- **基本**：握法 7 种（两拇指、左右单拇指，各分侧指与否，另一手食指）乘速度 3 档（稳、平常、赶），乘下表的每个键盘。
- **操作**：选第二、第三候选，退格改字，切中英文，标点与数字，长句中途选词，回车发送。全拼 26 键与九宫格。按默认底行走：
  - 数字按 `123` 进数字九宫格，用“返回”回字母。左列一屏放不下的符号（时间里的 `:`）先上滑一次再点。
  - 问号在 26 键上长按 `。` 直接松手（弹出的第一项就是 `？`），九宫格上点左列的 `？`。
  - 成对符号在 26 键上下滑 `k`、`l`，九宫格经数字九宫格左列点 `(`、`)`。
  - 带手势的按键记 `gesture`（`long_press`、`swipe_down`、`scroll`）：长按看 `hold`，下滑和上滑看 `up` 与 `mm` 的差。
- **注入**：全拼上每类注入单独开，强度 1 与 5 两级；另有一份全部开到 5 倍、散布 2 倍的 `injection-extreme`。握法取两拇指和右手单拇指。

| 键盘 | 每个组合的句数 |
|---|---|
| `pinyin26` | 120 |
| `shuangpin-xiaohe`、`shuangpin-ziranma` | 60 |
| 引擎支持的其余双拼 | 30 |
| `nine` | 60 |
| `english26` | 30 |
| `wubi86` | 40 |
| `wubi98`、`wubixsj` | 20 |
| `fourteen`、`eighteen`、`zhuyin` | 20 |
| `romaji`、`jis` | 10 |

双拼编码在运行时从 `engine/src/shuangpin/tables.cpp` 读，引擎加减方案时这里跟着变；用到 `;` 的方案按带分号键的布局放键。五笔按打包词库里单字的最短码打，不足四码接空格；词库里查不到单字码的句子跳过。注音不打声调。手写和笔画没有。

每个文件是 `format: 2`，单位毫米。每例有 `intent`（想按的键）、`strokes`（主按键：`key` 想按的键、`at`、`hold`、`mm` 按下点相对键中心的偏移、`up` 抬起点、接触面、`injected`、`hit` 与 `up_hit` 按几何判出的命中键）、`ghosts`（第二触点）、`errors`。`engine-*.json` 是给 `score.py` 和 `device.py` 的 `format: 1`；落在字母区以外的触点它表达不了，记在 `device_only`。

## 注入的种类

`--noise 类=强度`，强度是相对下表基准的倍数，0 是关，`all=0` 全关。每一类单独开关，可以重复给，写在后面的覆盖前面的。

| 类 | 是什么 | 强度 1 时 |
|---|---|---|
| `scatter` | 落点的自然散布与偏移 | 按框外比例校准 |
| `neighbor` | 定向落进邻键，八个方向 | 2% 按键；基本场景默认关 |
| `omit` | 漏键 | 0.94% 字符 |
| `extra` | 多键：压到邻键或弹跳连击 | 0.97% 字符 |
| `swap` | 左右两半相邻两键颠倒 | 0.08% 字符 |
| `overlap` | 两指重叠按键（只有两拇指） | 异手相邻键的 5%、12%、25%（稳、平常、赶） |
| `slide` | 按住时滑向下一个键 2～5 mm | 1%、2%、4% |
| `ghost_pad` | 侧指指腹同时碰到屏幕 | 0.1% 按键，侧指 0.8% |
| `ghost_palm` | 掌根碰到屏幕边（只有单手拇指） | 0.3%，够远键时最多再加 1% |
| `ghost_thumb` | 另一只拇指搭上（只有两拇指） | 0.3%，侧指 0.6% |
| `ghost_brush` | 抬手时擦碰 | 0.2%，侧指 0.5% |

自然散布本身就会产生邻键误触；`neighbor` 是在它之上按指定方向多注入一些，用来检验纠错。

引擎评分只读落点，看不出 `overlap` 和 `slide`，所以这两类不生成 `engine-*` 文件。要测它们只能在设备上注入（`events.py` 加多指注入器）。

## 长剧本

```bash
python3 tests/typing/longrun.py --out long.json --keys 30000 --changes all --bad all
python3 tests/typing/longrun.py --out long.json --changes phone,posture --every 1000
python3 tests/typing/longrun.py --out again.json --keys 30000 --replay long.json
```

一个人有固定的整体偏移和每个键各自的偏移。`--changes` 打开途中的变化，可以叠加：

| 变化 | 取值 |
|---|---|
| `phone` | 小、参照、大三种屏宽 |
| `posture` | 上面的 7 种握法 |
| `environment` | 静止、走路、车上（落点抖动加大，滑动变多） |
| `layout` | 全拼、九宫格、小鹤双拼、十四键、十八键、英文 |
| `height` | 键盘高度 0.85、1、1.15、1.3 倍 |
| `person` | 两个偏向不同、快慢不同的人轮流用 |

`--bad` 是“教坏”类：`wrong_pick` 选错候选不改，`mash` 乱按一通，`storm` 满屏误碰。`--every` 是同一种变化平均隔多少键来一次。每种变化按种子独立排时间，打开另一种不改变它。`--replay` 用以前输出里的 `events` 重放同一条时间线，其余参数（种子、键数、`--noise`）照旧给。

输出是 `format: 3`：`events` 时间线、`contexts` 处境表、`cases` 每句一例。每个触点带真值与处境：`want` 是想按的键（多键、第二触点、乱按、满屏误碰是 `null`），`kind` 是来源，`x`、`y` 是屏幕毫米坐标，`mm` 是相对键中心的偏移，`hit` 是几何命中；例的 `context` 指向处境表。`wrong_pick` 的例带 `kept_wrong`，末键是 `cand2`。这里只生成和校验数据，不实现任何学习。

## 校准检查

```bash
python3 tests/typing/check.py
python3 tests/typing/check.py --broken
```

每个握法与速度用大样本重新生成，比对框外比例、漏键与多键比例，并检查只该在某种握法出现的触点。`--broken` 不校准、不注入错误，应当以非零状态退出。校准只证明生成器打中了自己定的目标，不证明真人如此。

## 键位几何

`geometry.json` 放三样：机型（屏宽、密度、键区下沿）、各布局每行的键和宽度权重（带左列的写明列里的项）、候选栏大小。放键规则与应用的 `KeyboardLayout.place` 相同。换一份数据用 `--geometry`。

默认数据的底行是“符”和“123”并列的排法。26 键、十四键、十八键、日语罗马字和假名从左到右是 `符`、`123`、`，`、空格、`。`、地球键、回车，宽 1.2、1.2、0.9、3.65、0.9、1.28、1.5 个字母键；九宫格是 `符`、`123`、空格、地球键、回车，宽 1、1、2.55、1、1.2。数据里这两个键叫 `sym`、`123`。`符` 打开符号面板（不在场景里），`123` 打开数字九宫格（`numbergrid`，含左列）。

两个键合成一个 `?123` 的设置用另一份数据：`--geometry tests/typing/geometry-combined.json`。那时 `?123` 进数字符号页（`numberpage`），操作场景跟着走那一页。

自身的测试按源码文本比对 `KeyboardLayouts.kt` 里 26 键类和九宫格的底行键与宽度（默认和合并两种），这些改了会报错。其余各行和注音布局没有比对，改了要自己同步。

参照机是 1080×2400、420 dpi。小屏、大屏两种机型，候选栏高 46 dp 和三个候选位置是假设。

## 多指注入

`adb shell input` 做不出两指重叠和接触面。`inject/Inj2.kt` 用隐藏接口注入多指事件，只带源码，要自己编译。它需要 Android 14 以上（用到 `InputManagerGlobal`），**没有在设备上验证过**。

```bash
ANDROID_JAR="$ANDROID_HOME/platforms/<平台>/android.jar"
kotlinc tests/typing/inject/Inj2.kt -cp "$ANDROID_JAR" -include-runtime -d out/inj2.jar
"$ANDROID_HOME/build-tools/<版本>/d8" --lib "$ANDROID_JAR" --output out out/inj2.jar
adb push out/classes.dex /data/local/tmp/inj2.dex
python3 tests/typing/events.py scenes/pinyin26.json 0 > events.txt
adb push events.txt /data/local/tmp/
adb shell CLASSPATH=/data/local/tmp/inj2.dex app_process /system/bin Inj2 /data/local/tmp/events.txt
```

默认按 `geometry.json` 的参照机换算像素。放到别的键盘上时，评测者量出键心像素，用 `--layout` 给：`{"pinyin26": {"q": [58, 1688], ...}}`。

## 和别的键盘比较

可在模拟器里自装一款常用输入法做对照，由评测者自选。不登录账号，只打示例句子。那款输入法的使用条款由评测者自己阅读确认。结果只反映当次版本与设定，不要拿来对外宣传。开着学习功能的键盘会受先打过的句子影响，跑之前清掉学习记录或关掉学习。

## 落点怎么来的

按键的落点偏移按毫米算，投到每种键盘的键中心上，所以同一个人在小键上错得多。`format: 1` 里以一个键距为单位（参照机全拼约 6.5 × 9.8 mm）。

生成器先给手指固有散布，再乘一个倍数，这个倍数按“落在键框外的比例”在参照机全拼上反算。每一句当作一个人：按人均和人与人的标准差抽一个框外比例（对数正态分布），再反算他的倍数。

### 有出处的数

| 量 | 值 | 出处 |
|---|---|---|
| 手指落点固有散布（横、竖） | σ² = α·d² + σa²，d 是键距；α 0.0073、0.0113，σa² 1.35、1.18 mm² | Bi 与 Zhai，*Bayesian Touch*，UIST 2013，表 2。圆目标的公式按轴套到矩形键上是外推 |
| 自然快打时落在目标键框外的比例，人均（人与人的标准差） | 食指 7.92%（5.8）、单拇指 6.59%（3.7）、双拇指 10.69%（7.4） | Yin 等，*Making Touchscreen Keyboards Adaptive to Keys, Hand Postures, and Individuals*，CHI 2013 |
| 偏移方向 | 偏下；双拇指左手偏左、右手偏右，单指偏向用的那只手一侧 | 同上，图 3 |
| 侧指：到目标的均方根距离倍数、按住时位移 | 1.38 倍；直触 0.68 mm、侧指 1.28 mm | Wang 与 Ren 关于手指斜触的研究（学位论文版表 4.2、4.3、4.5；桌面触摸屏，不是手机） |
| 多键、漏键、相邻两键颠倒占字符的比例 | 0.97%、0.94%、0.08% | Shi 等，*Simulating Errors in Touchscreen Typing*，CHI 2025（arXiv 2502.03560），表 1 中可手动改错的手机键盘用户一组 |
| 按键间隔量级；异手、同手、重复键的倍数 | 双拇指 267 ms、单指 381 ms；0.91、1.09、0.67（单指重复键 0.48） | Jiang 等，*How We Type: Eye and Finger Movement Strategies in Mobile Typing*，CHI 2020，表 1 |

单手拇指的框外比例两项研究相反（arXiv 1504.02134 的小样本里单拇指最高），这里取 Yin 的 6.59%。

论文里同一组的换键比例是 1.78%。换键不另外注入，由落点散布产生。那张表的数很可能是改错之后残留在文本里的错误，论文没有明说，所以把它们当注入比例时大概偏低。

### 假设

下面的系数没有论文数字支撑，结论依赖它们时要说明。

| 假设 | 取值 |
|---|---|
| 快慢对框外比例的倍数：稳、平常、赶 | 0.4、1、2 |
| 快慢对多键、漏键、颠倒比例的倍数 | 0.4、1、1.6 |
| 快慢的按键间隔、按住时长 | 250、180、140 ms（单指乘 1.43）；75、70、65 ms |
| 快慢对第二触点的倍数 | 0.7、1、1.5 |
| 重叠、滑动、各类第二触点、定向邻键的基准比例 | 见“注入的种类” |
| 接触面直径：小、中、大；对散布、多键的倍数 | 7、9、11 mm；0.92、1、1.15；0.6、1、1.8 |
| 直径比中档每大 1 mm | 触点中心下移 0.2 mm，横向外移 0.1 mm |
| 偏移大小 | 横 0.32 mm；下 0.78 mm（标准差 0.29）；每句左右偏的标准差 0.32 mm |
| 侧指的系统偏移、接触面 | 向拇指根 0.8 mm；12×8 mm（直触 7×6 mm） |
| 单手够键 | 拇指根在屏幕下角外 6 mm、键区下沿下 11 mm；离 45 mm 越远散布越大、越偏向指根；两拇指减半 |
| 长剧本的个人偏移 | 整体标准差 0.5 mm，每键 0.3 mm；个人散布倍数对数标准差 0.2 |
| 走路、车上 | 每轴加 0.6、1 mm 抖动，滑动 1.5、2 倍 |

多键在落点压到相邻键时更可能出现，落在那个相邻键上，否则是同一个键连击。漏键更可能出在快打、同指和重复字母上。

## 数字能说明什么

- 同一批落点上两个版本的差别，是可比的。绝对正确率取决于题目和上面的假设，不是任何人的真实错误率。
- 每档只有几十句，一两句的差别不说明问题。要下结论时加大 `--repeat`，或换几个种子看方向是否一致。
- 引擎评分按本仓键盘的规则把落点读成字母和邻键可能性（`keys.py` 对应 `app/.../keyboard/Landing.kt`，应用改了算法要跟着改）。它不含应用里快打时抬高首行触区这类处理，落到空格、删除等功能键上的情况也不模拟。
- 前三正确看前三个候选是否就是整句。多数情况下第二、第三个候选是前半句，所以它常常和首选相同。
- 单键耗时是引擎处理一个字母并取首选的时间，不含界面。
- 设备放键用 `adb shell input` 逐下发送。它做不出两指交叠，间隔也会被命令本身的开销拉长，接触面大小只体现在落点和多出的触摸上。读回的只有编辑框，所以没有前三和耗时。

## 自身的测试

```bash
python3 -m unittest discover -s tests/typing
```

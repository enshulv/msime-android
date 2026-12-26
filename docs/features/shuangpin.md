# 双拼

管辖代码：`engine/src/schemes/shuangpin*`

<!-- 不在本仓：android.shuangpin_custom name_en zero_initial_rule first_letter candidate_window_preedit_shuangpin_quanpin input.shuangpin_preedit_mode shuangpin_preedit_mode -->
<!-- 不在本仓：appearance.candidate_window_preedit_shuangpin_quanpin -->

本页规定自定义双拼方案和双拼预编辑的行为，对应 issue #1 的 1.2。辅助码见 [helpcode.md](helpcode.md)。

## 范围

| issue 清单项 | 安卓现状 | 规格位置 |
|---|---|---|
| 9 套内置方案 | 已有 | 本页只把它们用作自定义方案的起点 |
| 自定义双拼方案：编辑、导入导出、删除、校验 | 没有 | 〈方案文件〉〈校验〉〈管理方案〉 |
| 预编辑转换为全拼显示 | 部分：只显示原始按键 | 〈预编辑〉 |
| 双拼字母词 | 没有 | 只写与自定义方案的交界，行为归字母词规格 |
| 超级简拼 J 模式 | 没有 | 只写与自定义方案的交界，行为归本地快捷模式规格 |
| 双拼辅助码 | 部分 | [helpcode.md](helpcode.md) |

## 行为

### 双拼的基本规则

自定义方案和内置方案遵守同一套规则。

- 一个音节敲两个键：声母键加韵母键。零声母音节（没有声母的 `a`、`ai`、`an` 等）另有固定的两键编码。
- 末尾只敲了一个键时，它按声母查候选。
- 韵母键可以是 `;`。这时 `;` 跟在音节的第一键之后是韵母，在别的位置是标点或辅助码引导键。
- `chua`、`den`、`fiao`、`lo`、`lue`、`nou`、`nue`、`nun`、`zhei` 双拼打不出来。

### 内置方案的键位修正

安卓现有的两套内置表和 Windows 版有一处不同，按 Windows 版改。原来的键继续可用，前提是它和声母拼不出别的音节。

| 方案 | 韵母 `ve`（`lüe`、`nüe`） | 安卓现状 |
|---|---|---|
| 搜狗 | `t` 键 | `v` 键 |
| 首道 | `b` 键 | `l` 键 |

### 方案文件

一个方案是一个 UTF-8 的 `.toml` 文件，文件名（去掉扩展名）是方案标识。`android.shuangpin_custom` 记作 `custom/<文件名>`。

```toml
name = "我的双拼"          # 可选
name_en = "My layout"      # 可选
zero_initial_rule = "full_pinyin"   # 必填

[initials]                 # zh、ch、sh 必填，其余可省
zh = "v"
ch = "i"
sh = "u"

[finals]                   # 33 个韵母
a = "a"
ing = "k"
# ……

[zero_initials]            # 可选，单独指定个别零声母编码
er = "er"
```

字段规则：

| 字段 | 规则 |
|---|---|
| 显示名 | 依次取 `name`、`name_en`、文件名 |
| `zero_initial_rule` | 必填，取值见下表 |
| `[initials]` | 键名是声母 `b p m f d t n l g k h j q x r z c s y w zh ch sh`。值是一个 `a`–`z` 字母。`zh`、`ch`、`sh` 必填，其余缺省在自己的字母上。两个声母不能同键 |
| `[finals]` | 必须给全 `a o e i u v ai ei ui ao ou iu ie ue ve an en in un ang eng ing ong ia iao ian iang iong ua uo uai uan uang`。`ue` 和 `ve` 只写一个时另一个用同一个键。`er` 可选，缺省是 `r`。值是一个字母或 `;` |
| `[zero_initials]` | 键名限于 `a ai an ang ao e ei en eng er o ou`。值正好两键：第一键是字母，第二键是字母或 `;`。没写的按规则生成 |
| 大小写 | 声母名、韵母名、按键都不分大小写 |

`v` 表示 ü。多个韵母可以同键，条件是〈校验〉的音节回读能通过。

零声母规则决定零声母音节的两个键。表里假设各韵母在小鹤的键位上，`er` 的键是 `r`。

| `zero_initial_rule` | 编码方法 | `a` | `ang` | `ai` | `er` |
|---|---|---|---|---|---|
| `"o"` | `o` 加韵母键 | `oa` | `oh` | `od` | `or` |
| `"a"` | `a` 加韵母键 | `aa` | `ah` | `ad` | `ar` |
| `"first_letter"` | 韵母首字母加韵母键 | `aa` | `ah` | `ad` | `er` |
| `"full_pinyin"` | 两个字母的韵母照全拼敲，其余同 `first_letter` | `aa` | `ah` | `ai` | `er` |

安卓只需要解析 TOML 的这个子集：`#` 注释、顶层与 `[表]` 里的 `键 = 字符串`、双引号或单引号字符串。遇到子集以外的写法，按语法错误报告行号。不引入第三方 TOML 库。

### 校验

保存和导入时校验，加载时再校验一次。有任何错误的方案不能被选中。错误用中文逐条显示。

校验分三步，前一步有错就停：

1. 语法和字段：引号、字段类型、未知的声母或韵母名、按键不合法、缺 `zh`/`ch`/`sh`、声母同键、缺韵母。
2. 零声母：12 个编码互不相同。
3. 音节回读：把每个可打的音节按本方案编码，再解码。解出的不是原音节就报错，最多列 8 个，其余报总数。

| 输入（在小鹤示例上改动） | 结果 |
|---|---|
| 删掉 `zh = "v"` | `缺少声母 zh 的按键` |
| `ch = "v"` | `声母 ch 和 zh 都在 v 键上`（两个名字的先后不限） |
| 删掉 `ang` 和 `eng` 两行 | `缺少韵母的按键：ang、eng` |
| 删掉 `zero_initial_rule` | 提示缺少该字段，并列出四个取值 |
| `zero_initial_rule = "x"` | 提示只能取四个值之一，并带上现值 `x` |
| `ang = "s"`（与 `ong` 同键） | `音节 gong 按 gs 输入时会被读成 gang` 等（待核） |
| 某行漏了引号 | 提示第几行不是合法写法 |

一个键上的多个韵母与某声母都能拼成音节时，按韵母名的字母序取第一个。回读校验据此发现冲突。

### 管理方案

| 操作 | 条件 | 结果 |
|---|---|---|
| 从内置方案新建 | 任选 9 套之一 | 生成一份完整、能通过校验的方案文本，进入编辑 |
| 编辑并保存 | 校验通过 | 覆盖原文件。正在使用时立即生效，当前组合清空 |
| 编辑并保存 | 校验失败 | 不覆盖原文件，列出错误，编辑内容保留 |
| 导入 | 校验通过 | 存为 `custom/<文件名>`，不自动选中 |
| 导入 | 校验失败 | 不存，列出错误 |
| 导入 | 同名已存在 | 问用户覆盖还是改名 |
| 导入 | 文件名以 `.` 开头，或含 `/ \ : * ? " < > |` | 拒绝并提示改名 |
| 导出 | 任意自定义方案 | 原样写出文件内容，注释保留 |
| 删除 | 不在使用 | 确认后删除 |
| 删除 | 正在使用 | 确认后删除，方案回到小鹤 |
| 启动加载 | 选中的方案缺失或校验失败 | 本次按小鹤工作，设置页标出原因 |

### 预编辑

两处显示拼音串：编辑框里的组合文本（下称行内），键盘上方的预编辑条。两处各由一个设置决定显示原始按键还是全拼。

| 输入（小鹤） | 设置 | 行内 | 预编辑条 |
|---|---|---|---|
| `nihc` | 默认 | `nihc` | `nihc` |
| `nihc` | 只开 `candidate_window_preedit_shuangpin_quanpin` | `nihc` | `ni'hao` |
| `nihc` | `shuangpin_preedit_mode = "quanpin"` | `ni'hao` | `ni'hao` |
| `nihcu` | 预编辑条显示全拼 | 按行内设置 | `ni'hao'sh` |
| `aayi` | 预编辑条显示全拼 | 按行内设置 | `a'yi` |
| `uiui` | 预编辑条显示全拼 | 按行内设置 | `shi'shi` |

规则：

- 行内的取舍由预编辑样式在先决定：`appearance.tsf_preedit_style` 为默认的 `raw` 时，行内是原始按键，`shuangpin_preedit_mode = "quanpin"` 只改预编辑条；要在行内看到全拼，样式要选 `pinyin`。上表 `quanpin` 一行的行内值以样式选了 `pinyin` 为前提。
- 全拼显示按音节用 `'` 分开。单独的尾键显示它代表的声母。
- 辅助码字母不参与转换，原样跟在所属音节后面，见 [helpcode.md](helpcode.md)〈预编辑与上屏〉。
- 转换只改显示。回车上屏原文时，上屏的是原始按键。
- 自定义方案按它自己的键位转换。

## 与其他功能

- 自定义方案只影响 `schemes/` 把按键切成读音的方式。词库键是全拼，用户词和调频在换方案后照常有效。
- 本地快捷模式里按双拼读的编码（U 拆字、S 符号、T 日期时间、混入的日期时间）用当前方案，包括自定义方案。
- 超级简拼 J 模式只在双拼下可用。每个字母按简拼读，声母按当前方案的 `[initials]` 换算。小鹤 `nu` 读作 `n'sh`。J 模式里 `;` 是标点。
- 字母词的汉字部分按当前方案敲，字母照原样敲。小鹤下 `bic` 是 B超。
- `;` 是当前方案的韵母键时，它优先于二三候选的分号键。

## 设置项

| 键 | 类型 | 默认 | 范围 | 关闭或缺省时 |
|---|---|---|---|---|
| `input.shuangpin_schema` | 枚举 | `"xiaohe"` | `xiaohe ziranma shoudao microsoft sogou ziguang zhinengabc guobiao pinyinjiajia` | 不认识的值按小鹤 |
| `android.shuangpin_custom` | 字符串 | `""` | 空，或 `custom/<文件名>` | 空时用 `input.shuangpin_schema`；指向的方案不存在时按小鹤 |
| `input.shuangpin_preedit_mode` | 字符串 | `"shuangpin"` | `shuangpin`、`quanpin` | `shuangpin` 时两处都显示原始按键 |
| `appearance.candidate_window_preedit_shuangpin_quanpin` | 布尔 | `false` | | 关闭时预编辑条随 `shuangpin_preedit_mode` |

`input.shuangpin_schema` 的存储键仍是已发布的 `shuangpin_scheme`，整数 0–8 依次对应上表九个内置名。`android.shuangpin_custom` 非空时，它指的自定义方案生效；选内置方案时清空它。

## 安卓形态

- 设置 → 双拼方案是一个单选列表：九个内置方案在上，自定义方案在下。有错误的项置灰，点按显示原因。
- 列表末尾一行「管理自定义方案」进入子页。子页每个方案一行，菜单里有编辑、导出、删除；页顶有新建和导入。
- 导入导出走系统文件选择器（Storage Access Framework），不申请存储权限。
- 编辑用一个全屏等宽字体的文本页，保存时校验。不做逐键的图形化编辑器。
- 列表、子页和菜单沿用现有 Material 3 设置页组件，形式参考 fcitx5-android 的列表管理页。
- 外接键盘不需要额外处理：方案对软键盘和外接键盘相同。

## 边界与失败

| 情况 | 结果 |
|---|---|
| 空文件 | 校验失败：缺 `zero_initial_rule` |
| 带 BOM、CRLF | 正常解析 |
| 超过 64 KiB | 拒绝导入（本项目上限） |
| 打字中途换方案 | 清空当前组合 |
| 自定义方案目录不存在 | 列表只有内置方案 |
| 密码框 | 不涉及：方案设置与输入内容无关 |

## 数据

不需要随包资源。自定义方案由用户导入或在应用内创建，存应用私有目录 `shuangpin/custom/`，每个几 KiB。内置方案的键位表已在引擎里。

## 怎么拆着做

0. 修正搜狗、首道两处键位，单独提交。
1. 引擎：方案对象改为能在运行时构造，内置方案走同一个结构。落在 `engine/src/schemes/`，不改行为。
2. 引擎：方案文件解析与三步校验，带单元测试。解析结果进 `resources` 的方案登记表。依赖第 1 步。
3. 设置契约：加 `android.shuangpin_custom`。
4. Android：选择列表、导入导出删除、编辑页。落在 `settings.ui` 和 `data`。依赖第 2、3 步。
5. 预编辑全拼显示：引擎给两种形式，壳层按设置选用。可与第 1–4 步并行。

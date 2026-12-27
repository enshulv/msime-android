# 触屏皮肤

管辖代码：`app/src/main/java/app/msime/android/skin/`

本页写一套皮肤设计是什么、本机怎么存、浅色和深色各用哪套、怎么导入导出。皮肤怎么画成键面和面板底不在本页。

## 设计

一套设计是一个 JSON 对象。颜色是整数 `0xRRGGBB`，没有透明度。

| 字段 | 缺省 | 取值 |
|---|---|---|
| `background` | `0xE8F0EB` | 颜色 |
| `keyBackground` | `0xFFFFFF` | 颜色 |
| `keyForeground` | `0x17251D` | 颜色 |
| `accent` | `0x185C47` | 颜色 |
| `actionBackground` | `0x185C47` | 颜色 |
| `cornerRadius` | 8 | 0 到 20（dp） |
| `borderWidth` | 0 | 0 到 2（dp） |
| `shadow` | 0 | 0 到 0.4 |
| `pattern` | 0 | 整数 0 到 3：无、圆点、网格、波纹 |
| `monospaced` | false | 布尔 |
| `keyShape` | `rounded` | `rounded`、`capsule`、`ticket`、`pebble` |
| `keyMaterial` | `flat` | `flat`、`raised`、`glass`、`paper` |
| `keyOpacity` | 1 | 0.25 到 1 |
| `gradientEnd` | 无 | 颜色 |
| `gradientHorizontal` | false | 布尔 |
| `patternOpacity` | 0.15 | 0 到 0.5 |
| `customBorderColor` | 无（用 `accent`） | 颜色 |
| `photo` | 无 | 带填充的标准 base64，文本至多 682668 字符，解码后至多 512000 字节，文件头是 JPEG、PNG、GIF 或 WEBP |
| `photoShade` | 0.25 | 0 到 0.8 |
| `photoPosition` | 0.5 | 0 到 1 |
| `soundPack` | `default` | `[a-z0-9][a-z0-9-]{0,63}`。保留和导出，暂不生效 |
| `pressAnimation` | `none` | `none`、`bounce`、`ripple`、`glow`、`lift` |

两种读法：

| 读法 | 用在哪 | 不合格的字段 |
|---|---|---|
| 宽读 | 本机皮肤库、导入文件、旧版数据 | 数值夹到范围内；类型不对或不认识时取缺省；照片不合格时丢掉照片。`gradientEnd` 有值但不合格时取 `background` |
| 严读 | 社区下载 | 任一字段不合格整套拒收。缺字段和 `null` 照缺省。`soundPack`、`pressAnimation` 不读 |

未知字段两种读法都丢掉。

## 皮肤库

- 至多 200 套。名字去首尾空白后 1 到 32 个字符（按用户看到的字符计），UTF-8 至多 2048 字节。`id` 至多 128 字节，不含控制字符。
- 每套单独一个文件，索引只记 `id`、名字、时间和文件名，照片不进索引。位置是 `files/keyboard_skins/`，换机直传时带走，不进云备份。应用自己导出的备份带整个皮肤库，见 [backup-and-sync.md](backup-and-sync.md)。
- 索引损坏时原文件改存为 `index.json.broken`，按各套自己的文件重建；写不回去时照用重建出来的结果。某一套的文件损坏时只有那一套读不出来。

## 浅色与深色各用哪套

两个设置 `android.keyboard_skin_light`、`android.keyboard_skin_dark`，值是 `theme:<键盘主题>` 或 `design:<皮肤 id>`。缺省为空，跟随「键盘主题」。指向的皮肤不在库里或读不出时，也跟随「键盘主题」。删除皮肤时，指向它的选择一并清掉。

键盘主题里的水杉、浅色、纸白、夜青、墨是旧版的五款内置配色。

## 导入与导出

文件是一个数组，每项 `{id,name,design,updated_at}`，旧版能读。导出的 `design` 带照片。

导入旧版或本应用导出的文件，至多 16 MiB。嵌套超过 32 层、`[` 与 `{` 合计超过 1500 个、`[`、`{`、`,`、`;` 合计超过 101500 个的文件整个拒收，字符串和注释里的字符不计。Android 的解析器容忍注释和单引号，能解析的照常导入。逐项处理：

| 情况 | 结果 |
|---|---|
| 缺 `id`、`id` 或名字不合格、`design` 不是对象 | 这一项失败，其余照常 |
| 库里没有这个 `id` | 新增，保留 `id` 与 `updated_at`；库满时失败 |
| 同 `id`，设计相同 | 跳过 |
| 同 `id`，设计不同 | 原有的不动，导入的另存一套，名字加后缀；同一文件再导一次跳过 |
| 整个文件不是数组，或超过上限 | 什么都不改 |

导入不改变当前选用的皮肤。

## 「我的皮肤」页

在设置的外观页「键盘主题」一节。键盘画出皮肤之前，页头写明选择只是先记下来。

- 页头选看浅色键盘还是深色键盘，进页面时停在当前生效的那一种。点一项只改所看那一种的选用。
- 「内置配色」有跟随键盘主题，以及这一明暗下的内置配色（浅色：浅色、纸白；深色：水杉、夜青、墨）。
- 「我的皮肤」按皮肤库的次序列出，每套带预览，预览画到时才读那一套。选中的名字前有「✓」。
- 每套可以改名、导出、删除。删除前确认，指向它的选择一并清掉。
- 导出一次一套，文件名 `msime-<皮肤名>-<yyyyMMdd-HHmm>.json`；带照片时先说明文件里含照片。
- 导入在后台进行。导入后说明新增、跳过、失败各几套；库满时提示先删。

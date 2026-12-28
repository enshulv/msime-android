---
name: add-setting
description: 在本仓新增、改名、改默认值或删除一个设置项时使用，包括只给引擎用、不在设置页显示的选项。
---

# 设置项

一个设置项的键名、类型、默认值、范围只在 `contracts/settings/` 下写一次，C++ 和 Kotlin 两边由它生成。

## 新增

1. 在对应主题的 `contracts/settings/<主题>.toml` 里加一段 `[[setting]]`，按 `key` 的字母顺序插入。没有合适的主题就新建一个文件。
2. 填 `key`、`storage`、`type`、`default`、`scope`、`secret`、`title`。Windows 有同一项时，`key` 与 Windows 的键一字不差；只有安卓有的项用 `android.` 开头。新项的 `storage` 等于 `key`。
3. 默认值与关闭行为和 Windows 一致。要不同，填 `windows_default` 与 `default_reason`。会联网的功能默认关闭。
4. 运行 `python3 tools/generate_settings.py`，生成文件一起提交。生成文件不手改。
5. 在使用它的模块里读取。关闭时的行为要有测试。
6. 需要给用户看的，填下面的界面字段，设置页和设置搜索由它生成，不改界面代码。不给用户看的、在专用页里设置的，把键名和理由写进 `contracts/settings_hidden.toml`。每一项必须二者居其一，否则生成器报错。

## 界面字段

| 字段 | 含义 |
|---|---|
| `page` | 分类：`language`、`candidates`、`keyboard`、`appearance`、`voice`、`online`、`data`、`hardware`、`about`。填了它这一项才显示 |
| `section` | 页内分区标题，有 `page` 时必填 |
| `order` | 页内排序，小的在前，默认 1000 |
| `level` | 这一项在页里的层：`basic`（直接列在页上）、`advanced`（在该页的「高级设置」里）、`search`（不列出，只能搜到）。只要有一项填了它，有 `page` 的项就都要填 |
| `summary` | 行下的说明 |
| `synonyms` | 搜索同义词 |
| `labels` | 各取值的显示名，与 `values`、`allowed`、`choices`、`items` 一一对应；`enum` 和带 `items` 的列表必填 |
| `choices` | 范围型整数在界面上给出的几个档位 |
| `step`、`unit` | 范围型整数的步长和单位 |
| `flags` | 位集：`labels` 第 i 个对应第 i 位 |
| `editor` | 字符串项的专用编辑器：`chord`、`color`、`font`、`proxy` |
| `notice` | 联网开关的隐私说明。打开开关时先弹这段文字，确认才算开启 |

生成的清单 `SettingCatalog.entries` 含全部设置项（不显示的 `page` 为 `null`），要遍历设置的代码用它。

## 类型

| `type` | 附加字段 | Kotlin 里得到 |
|---|---|---|
| `bool` | 无 | `DEFAULT` |
| `int`、`long` | `min`、`max`；范围外另接受的值写 `extra`。只许取几个值时改写 `allowed`，不写 `min`、`max` | `DEFAULT`、`MIN`、`MAX`、`ALLOWED`、`EXTRA` |
| `enum` | `values`；`stored_as` 取 `string`（默认）、`int`（存序号）、`bool`（只有两个值，真为第二个）；`prefixes` 另接受以这些前缀开头的字符串，例如 `custom/` | `DEFAULT` 是存储类型的值，另有 `VALUES`、`PREFIXES` |
| `string` | 无 | `DEFAULT` |
| `string_list` | 可选 `items`（元素取值）、`max_items`。存储是逗号连接的一个字符串 | `DEFAULT`、`SEPARATOR`、`ITEMS`、`MAX_ITEMS` |
| `map` | 可选 `keys`、`values`、`max_entries`、`max_value_length`。存储是一个 JSON 对象字符串 | `DEFAULT`、`KEYS`、`VALUES`、`MAX_ENTRIES`、`MAX_VALUE_LENGTH` |

已发布的设置，`storage`、`type`、`stored_as`、默认值、枚举已有取值的顺序都不改，检查会比对基线。新取值只追加在末尾。

## 机密

密钥、密码、令牌写 `secret = true`、`type = "string"`、`default = ""`，不写 `storage`。它们生成在 `SecretKeys` 里，只有 `KEY`，没有偏好存储键：按 `key` 存进加密存储，不进偏好文件、备份和导出。

服务商可由用户新增的项（按服务商分别存的令牌等）不进契约，由功能自己存。

## 引擎侧的设置

`scope = "engine"` 的项成为 `SessionOptions` 的成员，只加契约一段，不改引擎的接线代码。填 `member` 和 `effect`（组合中改这一项时：`none` 不动，`requery` 重查，`clear` 丢弃组合；漏写生成器报错）；类型只能是 `bool`、`int`、`enum`、`string`。

| 写法 | C++ 成员 | 读写 |
|---|---|---|
| `bool`；`stored_as = "bool"` 的 `enum` | `bool` | `msime_set_option_by_key` |
| `int`，另填 `cpp_type` | `cpp_type` | 同上。越界收到范围内，不在 `allowed` 里的值忽略；枚举遇到不认识的值回默认值，读偏好用生成的 `read` |
| `enum`，另填 `cpp_type` | `engine/include/msime/types/input.h` 里先定义的枚举，顺序与 `values` 一致 | 同上 |
| `string`；带 `prefixes` 的 `enum` | `std::string` | `msime_set_option_text_by_key`。取值不对时返回 0 |

`option_id` 只给沿用整数选项号的旧接口，新项不填。

Kotlin 侧按键名读写：`MsimeEngine.setOptionByKey`、`getOptionByKey`、`setOptionText`、`getOptionText`。

## 合并冲突

生成文件冲突时不手工解：先解完 `contracts/settings/` 下的冲突，再运行 `python3 tools/generate_settings.py`，把三个生成文件整个覆盖后提交。

## 改默认值

想清楚老用户升级后看到什么。已经改过这一项的用户不受影响；没改过的用户会跟着变。不想让老用户跟着变时，加迁移并写测试。

## 改名或删除

保留 `storage` 里的旧存储键。确实要换时，在新的那一项写 `migrated_from = "旧存储键"`，写迁移代码，并加一条带旧键名字符串的迁移测试，让用户改过的值不丢。

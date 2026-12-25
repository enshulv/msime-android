# Zinnia

- 来源：https://github.com/taku910/zinnia ，提交 581faa8f6f15e4a7b21964be3a5ec36265c80e5b 的 `zinnia/` 目录
- 许可：BSD-3-Clause，全文见同目录 `COPYING`，版权 Taku Kudo
- 只取识别要用的文件，不带训练部分和命令行工具
- 换行统一成 LF

## 对上游的改动

| 文件 | 改动 | 原因 |
|---|---|---|
| `mmap.h` | 无条件包含 `config.h` | 上游由 autoconf 生成配置 |
| `config.h` | 新增，只声明要用到的系统头 | 同上 |
| `feature.cpp` | `getVertex` 在节点号超过 `kMaxCharacterSize` 时返回 | 节点号按递归深度翻倍，长而不均匀的笔画会耗尽内存；超过上限的节点本来就不参与特征，结果不变 |

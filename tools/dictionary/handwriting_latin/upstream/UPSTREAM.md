# Zinnia 训练部分

<!-- 不在本仓：zinnia/trainer.cpp tools/handwriting_latin/build.py -->

- 来源：https://github.com/taku910/zinnia ，提交 581faa8f6f15e4a7b21964be3a5ec36265c80e5b 的 `zinnia/trainer.cpp`、`svm.cpp`、`svm.h`
- 许可：BSD-3-Clause，全文见 `engine/src/handwriting/zinnia/COPYING`，版权 Taku Kudo
- 只用于 `tools/handwriting_latin/build.py` 在开发机上训练模型，不编进安装包
- 换行统一成 LF

## 对上游的改动

| 文件 | 改动 | 原因 |
|---|---|---|
| `trainer.cpp` | `Trainer::convert` 先取出行首的字符标签再分词 | 上游按空格、制表符和冒号分词，标签是冒号时整份模型转换失败 |

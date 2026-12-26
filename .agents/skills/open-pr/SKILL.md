---
name: open-pr
description: 准备开 PR、更新 PR 正文，或检查一个分支能不能提交评审时使用。
---

# 开 PR

<!-- 不在本仓：tools/dictionary/ -->

## 开之前

- `tools/gate.sh` 在最终版本上全部通过。审查之后又改过代码，要重新跑。
- 没参与实现的一方按 `review-change` 审过，阻断都已处理。
- 一个 PR 一个主题。两件不相干的事拆开。叠在别的 PR 上的，正文第一行写明先后。
- 改闸门（`tools/`（`tools/dictionary/` 除外）、`.github/`、`.githooks/`、`contracts/boundaries.toml`、`app/lint.xml`、`.editorconfig`、`.clang-format`）单独开 PR，不和产品代码放在一起；只收紧上限、只删豁免的可以随产品提交。
- 每个 `fix` 提交带着让它转红的测试，放在同一个提交里。
- `git log <基线>..HEAD` 每个提交只做一件事，信息是 `type(scope): 摘要`。
- 没有带进无关文件、调试代码、本机路径、密钥、用户数据。

## 正文

照 `.github/pull_request_template.md` 填，CI 会检查必填的几节：

- **改了什么**：用户看到的变化，一到三句。
- **归属**：新增了哪些状态，归哪个模块。没有就写「无」。
- **验证**：命令和结果，设备或模拟器版本，走过的步骤。没做的照实写。改了重放基准或 JVM 金样时写一行「期望文件改动：原因」。
- 新增构建依赖时写一行「新增依赖：坐标，依据哪个 issue」，并把声明登记进 `contracts/dependencies.toml`。
- **独立审查**：谁审的（另一个代理或人），发现几条、怎么处理。
- **已知限制**：知道但没修的，和理由。没有就写「无」。
- 界面改动附改前改后的截图，写明参考 Gboard 还是 fcitx5-android 的哪个交互。

只写最终结果，不写中间改过几版。勾选框里没做到的留空。

issue 里的事没有全部做完时用 `Refs #编号`，全部做完才用 `Fixes #编号`。

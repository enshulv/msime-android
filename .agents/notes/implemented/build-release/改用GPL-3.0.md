# 决策：改用 GPL-3.0

状态：现行

## 决策

- 本仓整体按 GPL-3.0-only 发布，仓库所有者 2026-12-30 同意。此前按 LGPL-2.1-or-later 发布的版本仍按当时的许可。
- 本项目编写的文件标 `GPL-3.0-only`。改编自 fcitx5-android 的文件标 `LGPL-2.1-or-later AND GPL-3.0-only`，上游版权行与改编说明保留。第三方代码与数据的许可不改。
- 移植默认仍照 `docs/features/` 的行为规格实现。直接搬源码时，来源许可要与 GPL-3.0-only 相容，保留版权与许可声明，并在 `NOTICE.md` 登记。

## 理由

引擎移植自 MSIME-Windows（GPL-3.0）与 msime（仓库 GPL-3.0-only，引擎目录 `crates/engine` 为 MPL-2.0）。该目录没有附加 Exhibit B，依 MPL-2.0 第 3.3 节可以并入 GPL-3.0 分发，这些部分同时仍可按 MPL-2.0 取得。随包数据里也有按 GPL-3.0 发布的部分。LGPL-2.1 第 3 条允许把 LGPL 代码按 GPL 分发，所以改编自 fcitx5-android 的部分可以和它们一起按 GPL-3.0 分发。

用 `only` 而不是 `or-later`，是为了和两个来源仓一致。

## 排除方案

- 继续用 LGPL-2.1-or-later：和来源仓的许可对不上。
- GPL-3.0-or-later：来源仓没有给「或更高版本」的授权。

## 怎么套用

新文件的文件头写 `GPL-3.0-only`。引入依赖、模型、数据前，查它的许可能否和 GPL-3.0-only 一起分发。

## 相关

- 取代 [移植按行为规格重写](../../superseded/build-release/移植按行为规格重写.md)。

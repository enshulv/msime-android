---
name: 从 MSIME-Windows / msime 移植功能
about: 规格明确、可独立 PR 的移植任务（供人工或外部 Agent 领取）
title: "[port] "
labels: ["port", "from-windows"]
assignees: []
---

## 来源（固定基线）

<!-- 不在本仓：docs/features.md installer/ -->
- 上游仓与固定 commit：`MSIME-Windows @ d82203581061` 和/或 `msime @ 4d61487564`
- 相关源码：`engine/...`、`server/src/...`、`msime/crates/engine/src/nine_key*`（列具体文件）
- 功能说明：对应 `docs/features.md` / `installer/default_config/config.default.toml` / `docs/features/`

## Android 落点
- 引擎：`engine/include/msime/...`、`engine/src/...`
- JNI/C API：`engine/src/capi.cpp`、`app/src/main/cpp/jni_bridge.cpp`
- Kotlin/UI：`app/src/main/java/app/msime/android/...`（Kotlin）
- 设置项：`SettingsStore` 键名 / `SettingsActivity` 位置 / 默认值 / 是否迁移旧值
- 资源/词库：`app/src/main/assets/...`（体积与来源说明）

## 行为规格
（逐条写清输入 → 期望输出、边界条件、错误/离线降级。不要只链接 Windows 文档。）

```
输入: ...  期望: ...
输入: ...  期望: ...
```

## 验收标准
- [ ] 主机端测试：`bash tests/run_tests.sh` 通过，且新增用例覆盖上述规格
- [ ] APK 构建：`bash gradlew assembleDebug` 通过（涉及 Android 端时）
- [ ] 设置项默认值、关闭行为与 Windows 配置语义一致（或在下方说明差异）
- [ ] 提供真机/模拟器验证步骤（涉及交互/网络/权限时）
- [ ] 不改无关文件；不引入未在 issue 中批准的依赖

## 语言要求（必填勾选）
- [ ] 引擎/核心逻辑为 C++17（不使用 Rust）
- [ ] Android 端新增/修改代码使用 Kotlin（不新增 Java）
- [ ] 如涉及迁移既有 Java 文件为 Kotlin，已说明范围且不改变行为

## UI / 交互要求（涉及界面时必填）
- [ ] 风格参考 Gboard / fcitx5-android，并复用现有组件
- [ ] 简洁优雅：无多余页面/弹窗/按钮/设置项，信息层级清楚
- [ ] 附设计说明及截图或真机/模拟器验证步骤

## 非目标 / 禁止项
- 不移植 Windows 专属壳层（如涉及，写明 Android 等价做法）
- 不提交任何 API Key / Token / 真实用户数据
- 提交信息使用 `type(scope): 摘要`，不加 `Co-Authored-By` 或 AI 生成标记
- 其他：

## 依赖 / 风险
- 依赖 issue：#...
- 风险（性能、包体积、权限、合规、许可证）：

## 给实现者的提示
- 参考实现路径：
- 可复用的现有代码：
- 已知坑：

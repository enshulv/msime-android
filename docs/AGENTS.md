# docs/AGENTS.md — 文档放哪

<!-- 不在本仓：CLAUDE.md -->
    <!-- 不在本仓：PickerWindow.kt shuangpin_direct_helpcode -->

每个事实只写在一处，别处用链接指过去。

| 位置 | 放什么 | 不放什么 |
|---|---|---|
| 根目录 `AGENTS.md` | 每次改动都要知道的规矩；按任务读哪份 | 理由的展开、只和一个组件有关的规矩 |
| `engine/AGENTS.md`、`app/AGENTS.md` | 改这个组件时要知道的规矩和坑 | 根目录已经写过的规矩 |
| `docs/README.md` | 文档索引，每份一行 | 正文 |
| `docs/architecture.md` | 模块归属、依赖方向、数据流 | 理由（写进决策记录） |
| `docs/spec.md` | 各项功能都要遵守的现行规则 | 单项功能的规格、理由 |
| `docs/features/<主题>.md` | 一类功能的行为规格：输入、期望输出、边界、设置项 | 实现细节、进度 |
| `docs/assets.md` | 资源文件的来源、许可、重建方法 | 资源本身 |
| `docs/术语表.md` | 本项目自定的词和领域词 | 通用技术词 |
| `.agents/notes/` | 决策记录：定了什么、为什么、排除了什么 | 现行规则的复述、待办 |
| `.agents/skills/` | 一类任务的做法，一个任务一个技能 | 规则的理由 |

## 写法

- 写当前状态。过去怎么做的、为什么改，写进决策记录。
- 引用代码写文件名和函数名，不写行号。
- 能由检查脚本或测试守住的规矩不写成文字。
- 改动推翻了文档里的某条规则时，在同一个 PR 里改掉那条。

## 各工具怎么读到这些

共用格式以 Codex 的约定为准，其他工具用很薄的一层接过来，内容只有一份：

| 内容 | 唯一出处 | 其他工具 |
|---|---|---|
| 规矩 | `AGENTS.md`，从根到当前目录合计不超过 32 KiB | Claude Code 在没有 `CLAUDE.md` 时直接读它，本仓不放 `CLAUDE.md` |
| 技能 | `.agents/skills/<名字>/SKILL.md` | `.claude/skills/<名字>/SKILL.md` 是指过去的短文件 |
| 审查代理 | 技能 `review-change` | `.codex/agents/reviewer.toml` 与 `.claude/agents/reviewer.md` 只写「照这个技能做」 |
| 编辑后检查 | `tools/check.py --hook` | `.codex/hooks.json` 与 `.claude/settings.json` 调同一条命令 |

Codex 的项目 hook 要使用者审查并信任后才运行，所以 hook 只负责早点提醒，拦截以 CI 为准。

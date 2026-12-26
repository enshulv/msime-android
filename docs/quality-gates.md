# 质量闸门

管辖代码：`tools/checks/`、`tools/gate.py`、`tools/check.py`、`tools/check_pr.py`、`tools/org_context/`、`.github/workflows/ci.yml`、`.github/context.toml`

<!-- 不在本仓：app/src/test/java -->

规则尽量做成会失败的检查，文字只留给机器判断不了的部分。闸门误报时先修闸门，不在文档里教人绕过。同一道闸门在本地和 CI 里跑的是同一个脚本。

## 三个时机

| 时机 | 跑什么 | 拦不拦 |
|---|---|---|
| 代理改完文件 | `tools/check.py --hook`，只看改过的文件 | 把问题告诉代理，不拦 |
| 提交前、推送前 | `tools/gate.sh --quick`、`tools/gate.sh` | 装了 git hook 就拦 |
| PR | CI 跑全部闸门 | 拦，以它为准 |

CI 只在 `main`、`develop` 的推送和 PR 上触发。PR 上另取基线版本的 `tools/`，对 PR 的树再查一遍，同一个 PR 删掉一项检查也躲不过这一遍。

## PR 上按改动范围跳过

只有 PR 事件会跳过检查；推到 `main`、`develop` 一律全跑。判定在 `tools/ci_scope.py`，PR 上用基线版本的那一份，基线没有时全跑。

| PR 里改到的全部路径 | 跳过 |
|---|---|
| 只有 `docs/` 下的 `.md`、`README.md`、各级 `AGENTS.md` | `engine`、`sanitize`、`android` |
| 另外只有应用代码：`app/src/main/java`、`kotlin`、`res`、`AndroidManifest.xml`、`app/src/debug`、`app/src/test/java`、`kotlin` | `engine`、`sanitize` |
| 其他任何路径 | 不跳过 |

应用目录里这几处仍然全跑：`res/font`、`res/raw`（随包资源）、`app/src/test/kotlin/app/msime/android/testing`（测试夹具）、`SettingKeys.kt` 与 `SettingCatalog.kt`（引擎测试会读）。引擎测试新读了 `app/` 下的文件时，`tools/tests/test_ci_scope.py` 会失败。

`checks` 任务从不跳过。应用单元测试整套跑，不按改动挑。`gate` 只接受判定为可跳过的任务以 `skipped` 结束；判定任务没成功、该跑的任务被跳过或取消，都算没过。

## 分支保护

下面两项只有仓库管理员能在分支保护里打开，仓内做不到：

- 把 CI 的 `gate` 设成必需检查，否则失败的 PR 仍然能合。
- 开启「需要代码负责人审查」，`.github/CODEOWNERS` 才生效。没开时，改坏 `ci.yml` 和检查脚本的 PR 只能靠人看出来。

## 闸门清单

| 闸门 | 守住什么 | 规则 | 实现 |
|---|---|---|---|
| 生成文件 | `contracts/settings/` 改了却没重新生成 | `settings` | `tools/check.py` |
| 设置契约 | 缺默认值、越界默认值、机密项没标记、与 Windows 默认值不同却没写理由 | `settings` | `tools/check.py` |
| 方案名字 | `schemes/` 和方案能力表之外的 `InputScheme::` | `api` | `tools/check.py` |
| 跨 JNI 的编号 | `engine` 包或声明 `external fun` 的文件里出现 `.ordinal`、`entries[`、`values()[` | `api` | `tools/check.py` |
| 快捷模式登记 | 引擎的引导字母与应用 `ime/QuickMode.kt` 的描述对不上、两个模式同一字母、模式类没进 `mode_order.def` | `mode-list` | `tools/check.py`（`mode-list`） |
| 输入服务只接线 | `core/MsimeInputService` 里出现 `KeyAction`、读设置项、词库文件或装载词库的类；按键分派模块 `ime/KeyDispatch.kt` 被删掉或改名也不过 | `service-wiring` | `tools/check.py`（`service-wiring`） |
| 引擎访问 | 在持锁取到的句柄之外调 `external`、带出句柄；`ime/EngineConfigurator.kt` 之外写引擎选项；带句柄的 `external` 没在 `contracts/engine_access.toml` 登记 | engine-access | `tools/check.py` |
| 按名字判断输入方案 | Android 端代码拿 `EngineScheme.X`、`ChineseScheme.X` 做 `==`、`!=`、`when` 分支、集合成员，或按名字导入取值；生成的换算文件 `ime/SchemeNumbers` 除外。只是选定某个方案（缺省、九宫格）不算 | `api` | `tools/check.py` |
| 设置键名 | `app/src/main` 的 Kotlin 里手写契约的存储键名或 `opt_` 开头的字面量 | `settings` | `tools/check.py` |
| 已发布的设置 | 相对基线，存储键不见了，或类型、`stored_as`、默认值、枚举已有取值变了。新的一项写 `migrated_from` 并带迁移测试时放行 | `settings-ratchet` | `tools/check.py --base <基线>` |
| 代码位置 | 代码文件不在 `contracts/boundaries.toml` 登记的根目录里；`package` 与目录不一致 | `location` | `tools/check.py` |
| 构建依赖 | Gradle 模块、插件、仓库、依赖、下载地址没登记在 `contracts/dependencies.toml`，或在固定的块之外声明 | `dependency-registry` | `tools/check.py` |
| 依赖声明 | 打进安装包的直接依赖没在 `NOTICE.md` 写出 `group:artifact` 坐标；带 `UPSTREAM.md` 的外来源码目录没在 `NOTICE.md` 出现 | `notice` | `tools/check.py` |
| 依赖方向 | 视图引用引擎、服务互相引用、在 `net` 之外联网（含 JNI 目录）、在 `ime.EditorGateway` 之外写编辑框 | `dependency` | `tools/check.py` |
| 最低系统版本 | 构建脚本里的 `minSdk` 超过 `contracts/boundaries.toml` 的 `min_sdk_max`，或不是直接写出的数字 | `min-sdk` | `tools/check.py`（`min-sdk`） |
| 隐私许可 | `app/src/main` 里写盘的非私有方法既不收 `RecordPermit`、又没在 `contracts/privacy.toml` 登记；收了许可既不查 `current` 也不往下传；`engine/src` 里提交用户数据的函数既不收 `LearningPermit` 又没登记；另建 `PrivacyGate`、在方法之外取许可或把许可存成属性、把 `LearningPermit` 存成成员、绕过许可碰学习开关。`exempt` 可以比代码先登记一步：这次新加、还没用到的只提示；基线里就有却没用到的，改动碰了登记的那个文件或 `contracts/privacy.toml` 时报错，碰不到时只提示。不带 `--base` 时一律只提示，因为分不清是刚登记还是忘了删，判错会让两步之间的主干变红；CI 带 `--base`。看不见的几种见 [architecture.md](architecture.md) 的〈能不能留记录〉 | `privacy` | `tools/check.py` 的 `privacy` |
| 生长位置 | 出现没登记的引擎模块或 Android 包；`legacy` 例外表变长；超过登记的行数上限；上限的路径匹配不到文件 | `growth` | `tools/check.py` |
| 只许收紧 | 相对基线放宽了上限、层次、引用权、例外表或源码根，而同一个改动里有产品代码 | `ratchet` | `tools/check.py --base <基线>` |
| 改闸门单独走 | 同一个改动里既改 `tools/`（词库构建 `tools/dictionary/` 除外，它按产品代码算）、`.github/`、`.githooks/`、`contracts/boundaries.toml`、`app/lint.xml`、`.editorconfig`、`.clang-format`，又改产品代码。只收紧上限、只删豁免的除外；基线还没有闸门文件时跳过 | `gate-scope` | `tools/check.py --base <基线>` |
| 代码里的汉字 | 代码里带汉字的字串超过 `tools/checks/han_literals.toml` 放行的条数 | `han-literal` | `tools/check.py` |
| 候选来源清单 | 引擎里在特性表外按来源名字做判断或另列一组来源；生成的清单与特性表不一致 | `source-list` | `tools/check.py` |
| 界面文字双语 | 有译文的语言缺一条、多一条，或字符串数组两边条目数不同；本来不翻译的写 `translatable="false"` | `translation` | `tools/check.py` |
| 语言 | 新增 Java 文件、引入 Rust | `language` | `tools/check.py` |
| 资源与二进制 | 随包文件、`res/raw`、`.jar`、`.aar` 和任何二进制文件没登记来源、许可，或 SHA256 对不上 | `asset` | `tools/check.py` |
| 读方 | 设置里的布尔开关、可选资源清单里的项没有任何应用或引擎代码提到它（只能证明有人提到，证明不了拨动它或导入之后行为真的跟着变） | `readers` | `tools/check.py`（`readers`） |
| 机密 | 提交了像密钥的字符串 | `secret` | `tools/check.py` |
| 文档 | 链接失效、`AGENTS.md` 超长、决策记录状态与目录不符、技能指针不同步 | `docs-link`、`docs-fact`、`docs-agents`、`docs-note`、`docs-skill`、`docs-claude` | `tools/check.py` |
| 改行为要带测试 | 改了 `engine/src` 或 `app/src/main` 的代码，却没有新增或改动任何测试的内容；测试的断言净减少 | `tests` | `tools/check.py --base <基线>` |
| 新测试咬得住 | 每个改到 `engine/` 或 `app/src/main` 的 `fix` 提交，拿它自己改的测试跑它修复前的代码：这个提交新增或改动的每条用例都要失败。守的是不变行为、修复前就通过的，在提交说明里逐条写一行 `Unchanged-behavior: <类名>.<用例名>: <理由>`，引擎测试写 `<目录>.<文件名>: <理由>`；理由里的文字与数字少于 4 个的不认；改动的测试文件里认出的用例数与 `@Test` 个数不一致时直接拦下；至少有一条新增或改动的用例在修复前失败。只改了辅助代码、没改任何用例时，要这些测试文件里有用例失败。没有这类提交而 PR 标题是 `fix` 时，拿整个 PR 对基线做同样的事，声明写在任一提交说明里；没有产品代码改动的 `fix` 直接拦下。编译不过、环境故障都不算失败 | — | `tools/prove_red.sh` |
| 引擎测试 | 行为回归 | — | `tests/run_tests.sh` |
| 内存与未定义行为 | 越界、释放后使用、整数溢出 | — | 同一批测试加 ASan、UBSan；`tools/dictionary/tests` 是纯 Python 且要读整棵树，只在不带消毒器的那次跑 |
| 改动行覆盖 | 引擎里新写的代码没有任何测试执行过 | — | `tools/changed_coverage.py` |
| 警告 | 编译警告当错误 | — | `engine/CMakeLists.txt`、Gradle |
| 格式与 lint | clang-format、ktlint、Android Lint | — | `tools/gate.sh` |
| 单元测试与 APK | Kotlin 逻辑、能不能编过 | — | Gradle |
| PR 正文 | 缺验证记录、缺独立审查结论、带 AI 生成标记；改了重放基准或 JVM 金样没写原因；新增构建依赖没写明 | — | `tools/check_pr.py` |

## 期望文件

`tests/golden/expected/` 与 `app/src/test/resources/golden/` 只在用户看得见的行为有意改变时更新。`check.py --base` 列出改动的期望文件，PR 正文「验证」一节要写一行「期望文件改动：原因」。

## 已知限制

下面这些改法闸门拦不住，靠独立审查：

- 密钥拆成几段字符串再拼起来，机密扫描看不见。
- 改动行覆盖按总行数算 80%，大改动里可以有五分之一没执行过；没被编译到的头文件不计；JNI 桥与 Kotlin 不在范围内。
- 联网与写编辑框按名字查，经反射拼出类名、或经第三方库间接调用时看不见。
- 写盘方法同样按名字查。经别的文件里已登记的方法写用户输入（`spreading` 列出的几个除外）、往已登记的方法体里添新的写入、用没列出的写盘接口，都看不见。
- 构建脚本和 CMake 里可以写任意代码，闸门只核对声明和源码根；在里面关掉 lint、去掉 `-Werror`、改坏 `tests/run_tests.sh` 也看不见。
- 测试的内容有改动、断言数没减少就算带了测试，断言本身是否有用要人看。
- `app/src/main` 的 Kotlin 里写出契约的存储键名或 `opt_` 开头的字面量会被拦下；手写的默认值、拼接出来的键名看不见，契约之外的键（状态与统计数据）不受「已发布的设置」检查。
- `fix` 提交把类型写成别的，就不会要求它证明测试咬得住。
- 反查逐条判只到 Kotlin 的 `@Test` 用例；引擎测试按测试程序判，同一个程序里别的断言失败就算这个文件红。改了辅助函数而没改用例本身，这条用例不算改动。
- 同一个 PR 同时删掉 CI 里的基线检查步骤并改坏 PR 版本的检查时，只有代码负责人审查能挡。

## 不在闸门里的

下面几样机器判断不了，靠技能和独立审查：规格理解得对不对、测试断言的是不是真正的行为、界面好不好用、结构还要不要调整。

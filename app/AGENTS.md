# app/AGENTS.md — Android 端

Kotlin。包的归属与依赖方向见 [docs/architecture.md](../docs/architecture.md)。

## 规矩

- `MsimeInputService` 只接系统回调并转交，不放业务逻辑。〔靠评审〕
- 只有 `ime.EditorGateway` 调用 `InputConnection`，只有 `engine` 包声明 `external` 函数，只有 `settings` 包读写设置的 `SharedPreferences`，只有 `net` 包发起网络请求。〔检查：api〕
- 引擎在主线程上调用。词库加载、文件、网络在后台，结果带着发起时的组合版本号回到主线程，版本号对不上就丢弃。〔靠评审〕
- 视图只渲染状态、发出动作，不查引擎，不读设置。〔检查：dependency〕
- 凭据用 Android Keystore 加密，不进备份、不进导出文件、不进日志。〔靠评审〕
- 密码框和带 `IME_FLAG_NO_PERSONALIZED_LEARNING` 的输入框里：不学习、不统计、不联网、不记剪贴板。写用户输入的方法收 `privacy.RecordPermit`，归属见 [docs/architecture.md](../docs/architecture.md)。〔检查：privacy〕
- 界面文字用简体中文，写在 `res/values/strings.xml`。〔靠评审〕
- 新增界面先看有没有能复用的键盘、候选条、面板或设置行组件，交互参照 Gboard 与 fcitx5-android。默认关闭的功能不占主界面。〔靠评审〕

## 验证

- 纯逻辑写 JVM 单元测试（`app/src/test/`），不需要设备。
- 改了界面、输入流程或权限，照技能 [verify-on-device](../.agents/skills/verify-on-device/SKILL.md) 走一遍冒烟清单。

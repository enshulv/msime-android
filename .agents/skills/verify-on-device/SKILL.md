---
name: verify-on-device
description: 在 Android 模拟器或真机上验证改动。改了界面、按键与候选流程、面板、设置页、权限、服务生命周期之后使用。
---

# 真机与模拟器验证

单元测试看不到系统回调的先后、窗口遮挡和真实编辑框的行为，这些要在设备上看。

## 准备

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell ime enable app.msime.android.dev/app.msime.android.core.MsimeInputService
adb shell ime set app.msime.android.dev/app.msime.android.core.MsimeInputService
```

调试包的包名带 `.dev`，不会覆盖已安装的正式版。

## 冒烟清单

每次都走：

1. 全拼输入 `nihao`，选首选，文字出现在编辑框里。
2. 输入一半退格到空，键盘回到空闲状态，编辑框里没有残留拼音。
3. 只选长句的前两个字，剩下的拼音继续组字。
4. 切到九键、双拼各打一个词。
5. 打开并关闭表情、符号、剪贴板面板。
6. 切到密码框，确认是英文，且不出现学习过的词。
7. 输入到一半切到另一个应用再回来，没有崩溃，没有重复上屏。
8. 横屏、深色模式各看一次。

改动碰到的功能，把它规格里的每条例子都打一遍。

## 看什么

- `adb logcat -b crash` 没有新的崩溃；`adb logcat` 里没有用户输入的文字。
- 改了界面的，改前改后各截一张同样状态的图。

把系统版本、机型或模拟器镜像、走过的步骤和结果写进 PR。没走的照实写没走。

# 决策：本地语音识别用 sherpa-onnx，整包能单独拿掉

状态：现行

## 决策

本地识别的运行库是上游发布的 `sherpa-onnx-static-link-onnxruntime-2.0.4.aar`，构建时从 GitHub 发布下载并核对 SHA256。只有 `services/voice/local/SherpaRuntime.kt` 引用它，应用按类名反射创建；识别规则写在同一目录的其他文件里，对着接口写，用替身测试。

模型按上游原样的 `tar.bz2` 下载与导入，解码在 `resources` 包里自己实现。

## 理由

运行库需要仓库所有者批准后才能对外分发，所以删掉它时不该改动别的代码：删 `SherpaRuntime.kt`、`app/build.gradle.kts` 的两行依赖与 `verifySherpaOnnx`、`settings.gradle.kts` 的仓库块、`contracts/dependencies.toml` 和 `NOTICE.md` 的对应条目，本地识别随即按「不可用」处理。

静态链接版只有一个原生库，比分开带 ONNX Runtime 的版本小。

三个识别模型在上游只发布 `tar.bz2`。JDK 和 Android 都没有 bzip2 解码，引入压缩库是又一个需要批准的依赖。

## 排除方案

- 用 HuggingFace 上的单个文件代替压缩包：整句模型的编码器与发布包字节不同，流式模型在同一账号下找不到。
- 把模型转成 zip 另行托管：托管地址要仓库所有者决定。

# Cursor XR 离线中文识别

`sherpa-zh-arm64-1.12.39.aar` 包含下列第三方组件。模型、词表、官方 JVM 类和 ARM64 原生库均保持原样。应用的录音和断句逻辑在 `Voice.kt` 中。构建时需保留 AAR 中的 `assets/voice/NOTICE.txt`、`LICENSE-sherpa-onnx` 和 `LICENSE-onnxruntime`。

| 组件 | 来源 | 许可 |
| --- | --- | --- |
| sherpa-onnx 1.12.39 | [Android 静态链接版](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.39) 的 classes.jar 和 arm64-v8a 原生库 | Apache-2.0 |
| ONNX Runtime | [Microsoft ONNX Runtime](https://github.com/microsoft/onnxruntime)，由上述原生库静态链接 | MIT |
| 中文流式 Zipformer Small CTC int8 | [2025-04-01 模型和词表](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-small-ctc-zh-int8-2025-04-01) | Apache-2.0 |

## SHA-256

| 文件 | 校验值 |
| --- | --- |
| 原始 sherpa-onnx-static-link-onnxruntime-1.12.39.aar | `fc2264f9c1bd287ab3a645a8f4941581ba55b110db082f65ba1fe0b6028dc471` |
| model.int8.onnx | `68c9c943840f7d9cf3e8a4970ba50f404feb5277f611fa82b7e72267786fa84a` |
| tokens.txt | `6fed8c6c248516f38e7faa19404b57413e8ce259f1cbc1fa4aebc86eac32fdfd` |
| 本项目的 sherpa-zh-arm64-1.12.39.aar | `ac3094ba1a5476abd06971213e56dbbe48feeeb2ca582431aadf96310192a576` |

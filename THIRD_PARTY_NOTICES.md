# 第三方组件声明

## PaddleOCR 模型与字典

| 应用内文件 | 上游组件 | 官方来源（固定修订） |
|---|---|---|
| `detection.onnx` | `PP-OCRv6_small_det` | Hugging Face `PaddlePaddle/PP-OCRv6_small_det_onnx` @ `28fe5895c24fd108c19eb3e8479f4ab385fbfc62` |
| `orientation.onnx` | `PP-LCNet_x0_25_textline_ori` | Hugging Face `PaddlePaddle/PP-LCNet_x0_25_textline_ori_onnx` @ `aea1f18d97338aaf84b463f90192f2820524a00a` |
| `recognition.onnx` | `PP-OCRv6_small_rec` | Hugging Face `PaddlePaddle/PP-OCRv6_small_rec_onnx` @ `b8f84f0b80c529de40b4fbb3544b84fa7233a513` |
| `characters.txt` | `ppocr/utils/dict/ppocrv6_dict.txt` | GitHub `PaddlePaddle/PaddleOCR` @ `b03f46425e8ff4442b268ce449e3eef758146cd4` |

- 许可证：Apache License 2.0
- 上游地址：https://github.com/PaddlePaddle/PaddleOCR 、https://huggingface.co/PaddlePaddle
- 许可证正文：[licenses/PaddleOCR-Apache-2.0.txt](licenses/PaddleOCR-Apache-2.0.txt)

三个模型均取自官方发布的 ONNX，字典与识别模型内嵌字符表逐项一致。方向分类模型和字典按原样分发。

**修改说明（Apache License 2.0 第 4 条）**：本仓库修改了 `detection.onnx` 与 `recognition.onnx`，把元素数不少于 1024 的 float32 权重改存为 float16，并在计算图最前面为每个这样的权重加入一个 Cast 节点，运行时还原为 float32（ADR-040）。网络结构、算子和其余权重均未改动，也未经过训练、量化计算、剪枝或字符表裁剪。官方文件与转换后文件的下载地址、字节数和 SHA-256，以及确定性转换过程，由 `tools/ocr-models/fetch_models.py` 记录并可重新生成；`PpOcrResourceLocks.kt` 锁定转换后的文件，CI 校验已提交文件。

## Microsoft ONNX Runtime

- Android：`com.microsoft.onnxruntime:onnxruntime-android:1.29.0`
- iOS：NuGet `Microsoft.ML.OnnxRuntime:1.24.2` 中的 `onnxruntime.xcframework`，由 `tools/ios/fetch_onnxruntime.py` 锁定字节数和 SHA-256；Objective-C 绑定源码取自 `onnxruntime-swift-package-manager` `1.24.2`（提交 `b7fb7f7d`），随仓库保存在 `iosApp/Vendor/onnxruntime-swift-package-manager/`，附原 MIT `LICENSE`
- Desktop：`com.microsoft.onnxruntime:onnxruntime:1.29.0`
- HarmonyOS：OHPM `@ohos/onnxruntime:1.0.0`（OpenHarmony 三方库组织为鸿蒙编译的 ONNX Runtime 1.23.2，MIT，https://gitcode.com/OpenHarmony-ApplicationTPC/ohos_onnxruntime ），连带 `@ohos/aki:1.3.3`（Apache License 2.0，https://gitcode.com/CPF-ApplicationTPC/aki ）；两者的 sha512 完整性哈希由 `harmonyApp/entry/oh-package-lock.json5` 固定。Kotlin 使用的 C API 头文件 `onnxruntime_c_api.h`、`onnxruntime_ep_c_api.h` 取自 Maven Central `com.microsoft.onnxruntime:onnxruntime-android:1.23.2` 的 `headers/`（AAR SHA-1 `6c74a76bb284681c2d73288095c7320f1f7079b2`），原样保存在 `shared/recognition/src/ohosMain/cinterop/onnxruntime/`
- 许可证：MIT
- 上游地址：https://github.com/microsoft/onnxruntime （2026-11-18 起在 GitHub 返回 404）、https://www.nuget.org/packages/Microsoft.ML.OnnxRuntime
- 许可证正文：[licenses/ONNX-Runtime-MIT.txt](licenses/ONNX-Runtime-MIT.txt)

## Lucide 图标

| 应用内文件 | 上游组件 |
|---|---|
| `shared/src/commonMain/kotlin/roc/win/lottery/app/ui/LucideIcons.kt` | `com.composables:icons-lucide:1.1.0` 中 47 个图标的路径数据 |

- 许可证：图标本身为 Lucide 的 ISC License（其中源自 Feather 的图标另附 MIT License）；Compose 封装为 Composable Horizons 的 MIT License
- 上游地址：https://github.com/lucide-icons/lucide 、https://github.com/composablehorizons/composeicons
- 许可证正文：[licenses/Lucide-ISC.txt](licenses/Lucide-ISC.txt)、[licenses/Composeicons-MIT.txt](licenses/Composeicons-MIT.txt)

**修改说明**：该库没有鸿蒙构件，仓库改为只保留用到的图标，把原库生成的 ImageVector 构建代码还原为 SVG 路径字符串；视口、描边宽度、端点、拐角、斜接上限与填充均与原库一致，逐个图标核对过路径节点（ADR-041）。

## CPF-KMP-CMP 鸿蒙构建组件

仅鸿蒙安装包（`-PwinLottery.ohos=true` 构建、`harmonyApp` 打包）包含以下社区组件，Android、iOS、Windows 与 macOS 安装包不包含：

- Kotlin/Native、Compose Multiplatform、Skiko 及 kotlinx 系列库的 CPF-KMP-CMP 社区版（`-0.1.0` 后缀），以及 OHPM 包 `@cpf-kmp-cmp/compose`：Apache License 2.0，上游地址 https://gitcode.com/CPF-KMP-CMP
- `io.ktor:ktor-client-curl` 社区版静态链接的 libcurl（curl License）、OpenSSL（Apache License 2.0）与 nghttp2（MIT License）

正式分发前必须把适用许可证正文和 ONNX Runtime 官方 `ThirdPartyNotices.txt` 纳入发布材料，并按目标平台核对最终二进制中的第三方组件。本文件不是完整的全项目依赖清单。

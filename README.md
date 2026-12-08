# 给我中

<div align="center">
  <p><strong>基于 Kotlin Multiplatform 的纸质彩票识别与中奖测算工具</strong></p>
  <p>Android、iOS、Windows、macOS 与 HarmonyOS（实验版）共享业务规则、数据访问、结构化存储和 Compose Multiplatform 界面。</p>
  <p>
    <img alt="当前版本" src="https://img.shields.io/badge/version-1.3.12-2f7d32">
    <img alt="项目状态" src="https://img.shields.io/badge/status-V1.4%20in%20progress-d97706">
    <img alt="技术架构" src="https://img.shields.io/badge/Kotlin-Multiplatform-7f52ff">
    <img alt="目标平台" src="https://img.shields.io/badge/platform-Android%20%7C%20iOS%20%7C%20Windows%20%7C%20macOS%20%7C%20HarmonyOS-1565c0">
    <a href="LICENSE"><img alt="许可协议" src="https://img.shields.io/badge/license-Apache%202.0-1565c0"></a>
  </p>
</div>

> [!WARNING]
> **免责声明与开奖数据合规提示**
>
> - **结果与责任**：本项目用于学习、研究和辅助核对，不构成购彩、投资或收益建议。识别、随机选号和中奖测算结果仅供参考，最终结果以彩票发行机构的官方信息及实体彩票兑奖结果为准。本项目不核验彩票真伪、撤单或兑奖状态，也不提供代购、自动购彩或收益承诺。软件按“原样”提供；在适用法律允许的最大范围内，作者不对因使用或无法使用本项目而产生的损失承担责任。请理性参与彩票活动。
> - **当前数据源**：大乐透使用中国体育彩票官网前端内部接口 `webapi.sporttery.cn/gateway/lottery/getHistoryPageListV1.qry` 和 `getDigitalDrawInfoV1.qry`，历史期辅助核对还会读取 `pdf.sporttery.cn` 的官方开奖公告；双色球使用中国福利彩票官网前端内部接口 `www.cwl.gov.cn/cwl_admin/front/cwlkj/search/kjxx/findDrawNotice` 和 `findKjxx/forIssue`。这些接口不是面向第三方承诺服务的开放 API，完整参数与校验方式见[开奖数据与规则](docs/02-draw-data-and-rules.md)。
> - **数据使用边界**：期号、开奖号码、开奖日期、奖池和奖级金额是官方向社会公布的开奖事实。当前接口可以公开访问，但不是承诺向第三方长期提供的开放 API，也没有公开的 API Key、SLA 或字段兼容保证。当前开源项目只在个人设备上由用户操作触发精确期号查询，或读取最新一期向前最多 500 期的历史开奖。读取到的期号、日期和号码会以规范化形式保存在本机，之后只在用户打开走势或 AI 页且距上次核对超过 30 分钟、或手动刷新时增量补拉最新几期，并可在“关于与隐私”中清除。查询开奖时，已开奖并核对过的期次（号码和奖级金额）也保存在本机，再次查询只补查未开奖或奖金待确认的期次，按固定开奖日程判断未到开奖时间的期次不联网；不运行集中式采集服务、不后台轮询、不内置或分发历史开奖数据库，官网原始响应不落盘。
> - **版本更新检查**：应用启动时若距上次成功检查超过 24 小时，会向 GitHub 公开接口 `api.github.com/repos/Roc-egg/WinLottery/releases/latest` 读取一次最新正式发布版的版本号、说明和下载地址，不发送票据、记录、AI 配置或设备信息；可在“关于与隐私”中关闭自动检查或随时手动检查，发现新版本后由系统浏览器下载安装包或打开发布页。
> - **发布与处置要求**：开源代码和个人自用不等于对商店上架、集中式数据服务或商业运营作出合规承诺。未来若转向高频批量采集、历史数据镜像、付费数据服务或应用市场公开运营，应重新核对官网条款、访问限制和目标地区要求，必要时联系中国体育彩票 `95086`、中国福利彩票 `954168` 或更换有明确服务协议的数据源。若上游明确禁止自动访问或返回访问限制，不得绕过控制，应停止对应联网能力并引导用户前往官网核验。

## 项目总进度

更新日期：2026-12-08。当前稳定版本为 `1.3.12 (17)`，识别模型权重改用半精度存放、Android 原生库改为压缩存放，Android 安装包由 62.8 MB 降到约 30.7 MB，识别结果不变；应用图标改为极光池水与立体锦鲤；同版本发布页另附 HarmonyOS 手机实验版未签名 HAP，功能与其他平台一致，需要用自己的华为账号签名后安装（ADR-041 至 ADR-044）；`1.3.11 (16)` 把四个平台的应用图标换成“锦鲤戏珠”新图形；此前的 `1.3.10 (15)` 新增版本更新检查：启动时每 24 小时最多向 GitHub 读取一次最新发布版，发现新版本时提示并由系统浏览器下载安装包，可在“关于与隐私”中关闭自动检查或手动检查；行距很紧的票面按号码间空白切分，减少漏注；iOS 改用微软官方 NuGet 包中的 ONNX Runtime，修复上游 Swift 包仓库被移除后无法构建（`1.3.9` 因此未发布，内容并入 `1.3.10`）；`1.3.8 (13)` 把 AI 分析结果按彩种连同查询时间保存在本机，记录页直接显示每张票已开奖、中奖期数和税前奖金，大乐透开奖号码审核后即可比对中奖、奖金待公告后确认。各版本更新内容见 [docs/release-notes](docs/release-notes)。V1.4 已立项推进，V1.5 尚未开始。

| 状态 | 版本数量 | 当前范围 |
|---|---:|---|
| **已完成** | **4** | V1、V1.1、V1.2、V1.3 |
| **进行中** | **1** | V1.4 |
| **未完成** | **1** | V1.5 |

版本数量只表示路线节点，不代表各版本工作量相同，也不作为完成度百分比。

## 版本路线

| 版本 | 状态 | 目标 | 当前结论 |
|---|---|---|---|
| V1 | **已完成** | Android/iOS 纸质彩票识别与中奖测算闭环 | 已按个人自用内部基线关闭 |
| V1.1 | **已完成** | Room 3 本地记录、二次查询、导入导出与跨端迁移 | 已按固定双虚拟机基线关闭 |
| V1.2 | **已完成** | 大乐透、双色球合法随机号码，支持期数和每期注数 | 响应式 UI、双端 Release 与覆盖升级验收均已关闭 |
| V1.3 | **已完成** | 跨平台真实走势图和可回测数学研究 | 双端 Release、标准字号专项与 `1.2.0 (4) → 1.3.0 (5)` 覆盖升级均已关闭 |
| V1.4 | **进行中** | 基于 V1.3 历史数据的大模型分析 | 已冻结用户自备密钥、逐次确认、会话快照和严格输出边界 |
| V1.5 | **未完成** | 传统文化娱乐推演 | 概念规划，待隐私与合规专项评审 |

### 当前状态

V1.4 已按 ADR-025 立项。首发在本机保存的规范化开奖数据（ADR-026）之上，由用户自行选择 AI 服务商并提供密钥，连接配置和密钥只加密保存在本机（ADR-031；鸿蒙版用系统通用密钥库加密，见 ADR-043；桌面版密钥只在本次运行有效）；每次请求前展示实际发送范围并单独确认，模型输出使用严格结构协议且必须再次通过本地彩票规则校验。当前正在实现共享领域契约、稳定快照和失败关闭，不建设自有服务器；AI 密钥、发送快照和分析结果不写入 Room 数据库或导出包。

## 已完成能力

| 能力域 | 已完成内容 |
|---|---|
| 票据输入 | Android/iOS 拍照、鸿蒙系统相机拍照；各平台系统选图、无图手动录入、原图对照和人工校正 |
| 本地识别 | 五个平台共用 PP-OCRv6 small ONNX 流水线、图片质量检查、共享保守票面解析和失败关闭 |
| 中奖测算 | 大乐透、双色球、快乐8（选一至选十单式）；单期与受控连续多期；多注单式、倍数和大乐透追加 |
| 开奖证据 | 按精确期号查询、双官方数据面核对、历史官方 PDF 证据和内容冲突阻断 |
| 记录管理 | Room 3 跨平台结构化存储、增删清空、二次查询和数据库显式迁移 |
| 数据迁移 | 四平台与鸿蒙系统文件选择器、规范化 JSON 导入导出、SHA-256 校验和冲突处理 |
| 随机选号 | 大乐透、双色球合法随机号码；`1..20` 期、每期 `1..10` 注、最多 `200` 注及受控跨期模式 |
| 历史走势 | 大乐透前后区、双色球红蓝球；官方最新期向前 `50 / 80 / 120 / 300 / 500` 期及遗漏统计 |
| 数学研究 | 固定频次遗漏策略、下一期候选、450 期样本外前推回测、精确随机基线与责任说明 |
| 桌面客户端 | Windows/macOS 系统导图、本地 PP-OCR、人工校正、官网查询、Room 与逻辑包交换 |
| 鸿蒙客户端（实验） | 系统相机与图库、本地 PP-OCR（64 张票样的可确认字段与投注行和 Android 一致）、官网查询与大乐透公告核对、Room、导出导入、走势、选号、AI（密钥加密保存）与更新检查 |
| 工程交付 | KMP 独立宿主与 `:shared` 架构、CI、R8 Release、签名 APK、未签名真机 IPA、DMG、MSI、鸿蒙未签名 HAP 和跨平台回归 |

## 支持范围

| 当前支持 | 当前不支持或未承诺 |
|---|---|
| 大乐透 `26014` 起、双色球 `2026014` 起、快乐8 `2024001` 起 | 更早历史规则 |
| 1 至 20 期连续票，跨年度时按官网实际期号接续 | 超过 20 期 |
| 单式、多注单式、复式（含套餐票，大乐透和双色球）、倍数、大乐透追加 | 胆拖、快乐8 复式及未知票型 |
| Android、iOS、Windows、macOS 与 HarmonyOS（实验版）个人自用 | 应用市场公开分发、完整真机矩阵和商用数据授权 |
| 四平台系统选图、共享本地 OCR、人工确认、官网查询与 Room | 桌面摄像头、真实票准确率承诺、目标平台裁剪及完整签名/公证 |
| 鸿蒙手机实验版（arm64，API 17+）：系统相机拍照、系统选图、本地 OCR、官网查询与大乐透公告核对、走势、记录与导出导入、选号、AI（密钥加密保存）与更新检查 | 鸿蒙应用市场分发；已签名、可直接安装的鸿蒙安装包 |

自动识别结果始终需要用户确认。只要从官网取得该期开奖号码，应用就直接给出中奖或未中奖结论，奖金未公布时显示待官方确认；期号、开奖号码或规则状态无法确定时，应用不会输出确定的“未中奖”结论。

## 技术架构

项目采用 JetBrains 当前共享 UI 项目结构。Android、iOS、Desktop 与 HarmonyOS 分别使用独立宿主，其中 Desktop 同时服务 Windows 和 macOS；共享 UI 和应用装配位于 `:shared`，业务模块保持单向依赖，领域层不依赖 Compose、网络、数据库或 OCR。

```text
:androidApp  :desktopApp   iosApp (Xcode)   harmonyApp (DevEco)
     └────────────┴──┬────────────┴──────────────────┘
                     ↓
                  :shared
        ┌────────────┼────────────┐
        ↓            ↓            ↓
:shared:data  :shared:persistence  :shared:recognition
        └────────────┼────────────┘
                     ↓
              :shared:domain
```

`iosApp` 通过静态 `Shared.framework` 接入共享代码，不属于 Gradle 项目。鸿蒙宿主 `harmonyApp` 是 DevEco 工程，通过 `:shared` 链接出的 `libkn.so` 接入，只在打开鸿蒙构建开关时参与（ADR-041）。`:desktopApp` 为独立 ONNX Runtime 工作进程额外直接依赖 `:shared:recognition`。

### 技术栈

| 层级 | 主要技术 |
|---|---|
| 跨平台 | Kotlin Multiplatform、Compose Multiplatform、Coroutines、kotlinx.serialization |
| Android | Android Application、CameraX、ONNX Runtime、R8 |
| iOS | SwiftUI 宿主、Kotlin/Native、AVFoundation、ONNX Runtime Swift |
| Windows/macOS | Compose Desktop、系统文件选择器、ONNX Runtime Java、Room 3、MSI/DMG |
| HarmonyOS（实验） | CPF-KMP-CMP 社区版 Kotlin/Native 与 Compose、ArkTS 宿主、系统相机与文件/图片选择器、PDF Kit、通用密钥库 HUKS、ONNX Runtime（`@ohos/onnxruntime`）、Ktor Curl、Room 3 |
| 数据访问 | Ktor、OkHttp、Darwin、Curl（鸿蒙）、官方 JSON/PDF 数据适配 |
| 本地存储 | Room 3、SQLite Bundled、规范化 JSON 逻辑包 |
| 质量保障 | Kotlin Test、Android Instrumentation、iOS Simulator、桌面成品 OCR 验收、鸿蒙真机 OCR 验收、Spotless、GitHub Actions |

## 验证状态

当前最新验收基线已经完成：

- V1.3 的 `spotlessCheck`、共享领域/JVM 测试、Android 与 iOS Simulator ARM64 编译通过；生产候选和 450 期前推回测复用同一策略实现。
- Android R8 Release APK、lint、签名和压缩结构通过，173 个任务全量执行成功；iOS Simulator Release 为 `BUILD SUCCEEDED`，两端均以非 Debug 进程启动。
- 固定 Android Emulator 与 iOS Simulator 的标准字号专项通过，覆盖双彩种五档真实走势、横屏 `01..35` 完整矩阵、数学候选、精确随机基线、责任说明和一级页面往返状态保留。
- 验收时官网最新期为大乐透 `26096`、双色球 `2026098`；500 期大乐透样本为 `23049..26096`，没有使用静态演示期号。
- V1 至 V1.2 的最大字号、`200` 注边界、双色球逐期独立、V1.1 记录往返、横竖屏与固定虚拟机回归结论继续保留。
- `1.2.0 (4)` 至 `1.3.0 (5)` 的双端 Release 覆盖升级验证通过，真实 Room 记录与匿名数据完整保留，升级遗留临时票图已清扫。
- HarmonyOS 实验版在 HUAWEI Mate 80（API 26）真机上完成验收：64 张票样的质量检查拒绝数、可确认字段（155）与投注行（72）和 Android 真机一致，数字字符为 2,385 对 2,387，13 张真实票全部可直接确认、注数逐张正确；系统相机与图库、大乐透公告核对、AI 密钥加密保存、更新检查、导出后重装再导入均通过（ADR-042、ADR-043）。`v1.3.12` 发布页的未签名 HAP 从已推送提交构建，核心库与真机验收包逐字节相同（ADR-044）。
- Windows 11 x64 已构建桌面补丁包 `WinLottery-1.3.1.msi`，Windows ICO 与 macOS ICNS 均由 Android/iOS 的 1024 px 品牌 AppIcon 生成；最终 `.exe` 的 ONNX Runtime `1.29.0` CPU 探针与合成票面 PP-OCRv5 验收通过。MSI 元数据检查覆盖 x64、固定至 LocalAppData 的当前用户安装、禁止自选盘符、开始菜单、固定升级标识和关键 OCR 载荷。

上述结果不代表生产 IPA、已签名的鸿蒙安装包、应用商店上架、所有真机型号、运营商网络或公开分发合规已经完成。Windows MSI 仍未完成干净系统安装、升级、降级阻断与卸载，真实票连续导入、代码签名或 SmartScreen 验收。

## 本地构建

```bash
# Android 调试包
./gradlew :androidApp:assembleDebug

# macOS/Windows 桌面开发入口
./gradlew :desktopApp:run

# Windows x64 MSI、安装元数据和最终启动器本地 OCR 验收
.\gradlew.bat :desktopApp:verifyPackagedWindowsMsi :desktopApp:verifyPackagedOnnxRuntime :desktopApp:verifyPackagedDesktopOcr

# 共享测试矩阵
./gradlew spotlessCheck jvmTest testAndroidHostTest iosSimulatorArm64Test

# 仓库锁定的 Android Emulator 与 iOS Simulator 回归
./tools/mobile/run-current-vm-tests.sh
```

iOS 首次构建前先在仓库根目录运行 `python3 -I tools/ios/fetch_onnxruntime.py`，从 nuget.org 的微软官方包取出并校验 ONNX Runtime xcframework（见 ADR-039），再用 Xcode 打开 `iosApp/iosApp.xcodeproj`，构建 `iosApp` Scheme。固定虚拟机脚本会校验精确设备身份，目标不匹配时直接停止，不会回退到其他 ADB 或 iOS 设备。

### 鸿蒙版（实验）

鸿蒙版使用 CPF-KMP-CMP 社区工具链（KMP `2.4.21-0.1.0`、CMP `1.12.0-0.1.0`，社区标注为 Canary），由 `-PwinLottery.ohos=true` 单独打开，默认构建与四个已发布平台不受影响；社区版本集中在 `gradle/ohos-versions.properties`。需要安装 DevEco Studio（含 HarmonyOS SDK API 17 及以上）。

```bash
# 链接 libkn.so，并把它、导出头文件和识别模型复制进 harmonyApp（发布包用 publishReleaseBinariesToHarmonyApp）
./gradlew -PwinLottery.ohos=true :shared:publishDebugBinariesToHarmonyApp
```

然后用 DevEco Studio 打开 `harmonyApp`，在 Project Structure → Signing Configs 中勾选 Support HarmonyOS 与自动签名，连接设备后运行。签名配置会写入 `harmonyApp/build-profile.json5`，含本机路径和加密口令，不要提交。目前只构建真机 `arm64-v8a`。拍照用系统相机、导入用系统图库选择器，本地识别使用 `@ohos/onnxruntime`（ONNX Runtime 1.23.2）与其他平台相同的 PP-OCR 模型（ADR-042）。票据导出导入用系统文件选择器，AI 密钥用通用密钥库加密保存，大乐透官方 PDF 公告用 PDF Kit 交叉核对（需 API 23 及以上），版本更新提示打开 GitHub 发布页（ADR-043）。

GitHub 构建机没有鸿蒙 SDK，鸿蒙发布包在本机构建后补传到对应 Release（ADR-044）：

```bash
# 提交须已推送到 origin/main；在临时工作树中构建，本机签名配置不会进入产物
tools/harmony/package-unsigned-hap.sh v1.3.13 v1.3.13
```

产物在 `build/harmony-release/<标签>/`：未签名 HAP、许可证声明包、`RELEASE-METADATA-harmonyos.txt` 和 `SHA256SUMS-harmonyos.txt`，上传时不覆盖 Release 已有附件。

`v1.3.1` 起，GitHub Release 同时发布 Android `arm64-v8a` 签名 APK、iOS `iphoneos arm64` 未签名 IPA、macOS Apple Silicon 未签名 DMG 和 Windows x64 未签名 MSI，并附统一 SHA-256 清单。未签名 IPA 不能直接安装，使用者必须自行准备有效证书和描述文件完成重新签名；桌面发布包尚未完成 Developer ID、公证或 Authenticode 签名，系统可能要求手动确认来源。

`v1.3.12` 起另附鸿蒙 `arm64-v8a` 未签名 HAP（实验版），由维护者本机构建后补传，可能晚于其他安装包出现，校验和见单独的 `SHA256SUMS-harmonyos.txt`。鸿蒙手机只安装带有效签名的应用，使用者必须用自己的华为账号签名后安装，例如用 DevEco Studio 为包名 `roc.win.lottery` 生成调试证书和 Profile，再用 SDK 自带的 `hap-sign-tool` 签名、`hdc install` 安装；他人账号能否沿用这个包名尚未验证。第三方侧载工具的安全性与兼容性需由使用者自行判断。

## 项目文档

| 文档 | 内容 |
|---|---|
| [产品与技术方案](docs/01-product-and-architecture.md) | 产品边界、用户流程、KMP 架构和安全策略 |
| [开奖数据与规则](docs/02-draw-data-and-rules.md) | 官方数据证据、规则版本和失败关闭条件 |
| [交付与验收计划](docs/03-delivery-plan.md) | 批次范围、测试分层和验收标准 |
| [架构决策记录](docs/04-decisions.md) | 已冻结的产品与技术决策 |
| [V1 至 V1.5 路线图](docs/05-version-roadmap.md) | 各版本目标、前置条件和完成状态 |
| [V1.1 交付记录](docs/delivery/V1.1-progress.md) | Room 3、记录管理、跨端迁移和关闭证据 |
| [V1.2 交付记录](docs/delivery/V1.2-progress.md) | 随机选号、响应式 UI、覆盖升级和关闭证据 |
| [V1.3 交付记录](docs/delivery/V1.3-progress.md) | 真实走势图、数学研究、双虚拟机证据和版本关闭结论 |
| [V1.4 交付记录](docs/delivery/V1.4-progress.md) | AI 安全边界、共享契约、适配器、跨平台界面和版本关闭进度 |

详细修复过程、逐次验收记录和研究材料保留在 `docs/`，不再堆叠到项目主页。

## 开源许可

本项目采用 [Apache License 2.0](LICENSE) 开源。该协议允许个人及商业使用、修改和分发，也提供明确的专利授权；使用者需要遵守协议中的版权、许可声明和变更说明要求。

- **二次开发与分发**：请保留完整的 `LICENSE`、版权声明及 [NOTICE](NOTICE) 中的归属信息，并按协议要求说明所做修改。
- **许可边界**：Apache License 2.0 仅覆盖本仓库有权许可的源代码，不授予体彩、福彩接口及开奖数据、第三方依赖、模型、名称或商标的使用权；这些内容继续适用各自的授权和规则。

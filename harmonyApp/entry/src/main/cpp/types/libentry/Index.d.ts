import { ArkUIViewController } from "@cpf-kmp-cmp/compose/src/main/cpp/types/libcompose_arkui_utils";
import { resourceManager } from "@kit.LocalizationKit";

/** 创建承载共享 Compose 界面的控制器；资源管理器用于读取随包的识别模型，版本名用于检查更新。 */
export const MainArkUIViewController: (
  filesDir: string,
  cacheDir: string,
  databaseDir: string,
  resourceManager: resourceManager.ResourceManager,
  versionName: string
) => ArkUIViewController;

/** 注册 Kotlin 请求系统能力的处理函数：handler(requestId, action, argument)。 */
export const registerPlatformBridge: (handler: (requestId: number, action: string, argument: string) => void) => void;

/** 回传系统能力结果：`success`、带内容的 `success:<内容>`、`cancelled` 或 `failure:<说明>`。 */
export const completePlatformRequest: (requestId: number, result: string) => void;

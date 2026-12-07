import { ArkUIViewController } from "@cpf-kmp-cmp/compose/src/main/cpp/types/libcompose_arkui_utils";

/** 创建承载共享 Compose 界面的控制器；三个参数依次为应用的 filesDir、cacheDir 和 databaseDir。 */
export const MainArkUIViewController: (filesDir: string, cacheDir: string, databaseDir: string) => ArkUIViewController;

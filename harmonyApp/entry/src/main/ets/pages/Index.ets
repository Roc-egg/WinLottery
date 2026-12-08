import { ArkUIViewController, Compose } from '@cpf-kmp-cmp/compose';
import { bundleManager, common } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import nativeApi from 'libentry.so';
import { registerPlatformBridge } from '../platform/PlatformBridge';

const DOMAIN = 0x0000;
const TAG = 'WinLottery';

/** 读取当前安装包的版本名；读取失败时返回空串，应用不检查更新。 */
function installedVersionName(): string {
  try {
    return bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).versionName;
  } catch (e) {
    hilog.error(DOMAIN, TAG, 'Failed to read version name: %{public}s', JSON.stringify(e));
    return '';
  }
}

@Entry
@Component
struct Index {
  private controller: ArkUIViewController | undefined = undefined;

  @State errorMessage: string = '';

  aboutToAppear() {
    try {
      // 目录从应用上下文读取后交给 Kotlin，数据库、偏好和临时票图都留在应用沙箱内；
      // 资源管理器用于读取随包的识别模型。系统能力处理函数须在界面可操作前注册。
      const context = getContext(this) as common.UIAbilityContext;
      registerPlatformBridge(context);
      this.controller = nativeApi.MainArkUIViewController(
        context.filesDir, context.cacheDir, context.databaseDir, context.resourceManager, installedVersionName());
      if (!this.controller) {
        this.errorMessage = '界面初始化失败';
      }
    } catch (e) {
      hilog.error(DOMAIN, TAG, 'Failed to create controller: %{public}s', JSON.stringify(e));
      this.errorMessage = '界面初始化失败';
    }
  }

  build() {
    Column() {
      if (this.controller) {
        Compose({
          controller: this.controller,
          libraryName: 'entry',
          // 共享界面没有可返回的层级时不拦截，交还系统退出应用。
          onBackPressed: () => false
        })
        .width('100%')
        .height('100%')
      } else {
        Text(this.errorMessage)
      }
    }
    .width('100%')
    .height('100%')
  }

  onPageShow() {
    this.controller?.onPageShow();
  }

  onPageHide() {
    this.controller?.onPageHide();
  }

  onBackPress(): boolean {
    return this.controller ? this.controller.onBackPress() : false;
  }
}

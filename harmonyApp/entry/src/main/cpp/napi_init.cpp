// 向 ArkTS 注册 Compose 初始化、应用入口和系统能力通道：
// - MainArkUIViewController 取出应用目录与资源管理器，交给 Kotlin 创建承载共享界面的控制器；
// - registerPlatformBridge / completePlatformRequest 让 Kotlin 请求 ArkTS 调用系统选图器和相机并取回结果。
#include "libkn_api.h"
#include "napi/native_api.h"
#include "hilog/log.h"
#include <rawfile/raw_file_manager.h>

#include <cstdint>
#include <memory>
#include <string>

#undef LOG_DOMAIN
#undef LOG_TAG
#define LOG_DOMAIN 0x0000
#define LOG_TAG "WinLottery"

namespace {

constexpr size_t kDirectoryArgumentCount = 3;
// 目录之后依次是资源管理器和安装包版本名。
constexpr size_t kControllerArgumentCount = kDirectoryArgumentCount + 2;

// ArkTS 注册的系统能力处理函数；Kotlin 可在任意线程经它投递请求。
napi_threadsafe_function g_platformBridge = nullptr;

// 投递给 ArkTS 主线程的一次请求。
struct PlatformRequest {
    int64_t id;
    std::string action;
    std::string argument;
};

// 读取 UTF-8 字符串参数；类型不符或读取失败时返回 false。
bool ReadString(napi_env env, napi_value value, std::string &out) {
    napi_valuetype type = napi_undefined;
    if (napi_typeof(env, value, &type) != napi_ok || type != napi_string) {
        return false;
    }
    size_t length = 0;
    if (napi_get_value_string_utf8(env, value, nullptr, 0, &length) != napi_ok) {
        return false;
    }
    out.resize(length + 1);
    size_t copied = 0;
    if (napi_get_value_string_utf8(env, value, &out[0], out.size(), &copied) != napi_ok) {
        return false;
    }
    out.resize(copied);
    return !out.empty();
}

// 以失败结果结束一次请求。
void FailPlatformRequest(int64_t id, const char *message) {
    std::string result = std::string("failure:") + message;
    WinLotteryCompletePlatformRequest(id, result.c_str());
}

// 在 ArkTS 主线程调用已注册的处理函数：handler(requestId, action, argument)。
void CallPlatformHandler(napi_env env, napi_value handler, void * /* context */, void *data) {
    std::unique_ptr<PlatformRequest> request(static_cast<PlatformRequest *>(data));
    if (env == nullptr || handler == nullptr) {
        FailPlatformRequest(request->id, "鸿蒙系统能力已关闭");
        return;
    }
    napi_value args[3] = {nullptr};
    napi_value undefined = nullptr;
    bool called = napi_create_int64(env, request->id, &args[0]) == napi_ok &&
                  napi_create_string_utf8(env, request->action.c_str(), request->action.size(), &args[1]) == napi_ok &&
                  napi_create_string_utf8(env, request->argument.c_str(), request->argument.size(), &args[2]) ==
                      napi_ok &&
                  napi_get_undefined(env, &undefined) == napi_ok &&
                  napi_call_function(env, undefined, handler, 3, args, nullptr) == napi_ok;
    if (!called) {
        bool pending = false;
        if (napi_is_exception_pending(env, &pending) == napi_ok && pending) {
            napi_value exception = nullptr;
            napi_get_and_clear_last_exception(env, &exception);
        }
        OH_LOG_ERROR(LOG_APP, "platform handler call failed");
        FailPlatformRequest(request->id, "无法调用系统能力");
    }
}

// 交给 Kotlin 的投递函数，可在任意线程调用；字符串在返回前复制。
void PostPlatformRequest(int64_t id, const char *action, const char *argument) {
    if (g_platformBridge == nullptr) {
        FailPlatformRequest(id, "鸿蒙系统能力尚未就绪，请稍后重试");
        return;
    }
    auto *request = new PlatformRequest{id, action != nullptr ? action : "", argument != nullptr ? argument : ""};
    if (napi_call_threadsafe_function(g_platformBridge, request, napi_tsfn_nonblocking) != napi_ok) {
        delete request;
        FailPlatformRequest(id, "无法调用系统能力");
    }
}

// ArkTS 调用 registerPlatformBridge(handler) 注册系统能力处理函数。
napi_value RegisterPlatformBridge(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value args[1] = {nullptr};
    napi_valuetype type = napi_undefined;
    if (napi_get_cb_info(env, info, &argc, args, nullptr, nullptr) != napi_ok || argc != 1 ||
        napi_typeof(env, args[0], &type) != napi_ok || type != napi_function) {
        napi_throw_type_error(env, nullptr, "registerPlatformBridge 需要一个处理函数");
        return nullptr;
    }
    if (g_platformBridge != nullptr) {
        WinLotteryInstallPlatformBridge(nullptr);
        napi_release_threadsafe_function(g_platformBridge, napi_tsfn_abort);
        g_platformBridge = nullptr;
    }
    napi_value name = nullptr;
    napi_create_string_utf8(env, "WinLotteryPlatformBridge", NAPI_AUTO_LENGTH, &name);
    if (napi_create_threadsafe_function(env, args[0], nullptr, name, 0, 1, nullptr, nullptr, nullptr,
                                        CallPlatformHandler, &g_platformBridge) != napi_ok) {
        g_platformBridge = nullptr;
        napi_throw_error(env, nullptr, "无法注册系统能力处理函数");
        return nullptr;
    }
    WinLotteryInstallPlatformBridge(reinterpret_cast<void *>(&PostPlatformRequest));
    return nullptr;
}

// ArkTS 完成系统操作后调用 completePlatformRequest(requestId, result)。
napi_value CompletePlatformRequest(napi_env env, napi_callback_info info) {
    size_t argc = 2;
    napi_value args[2] = {nullptr};
    int64_t id = 0;
    std::string result;
    if (napi_get_cb_info(env, info, &argc, args, nullptr, nullptr) != napi_ok || argc != 2 ||
        napi_get_value_int64(env, args[0], &id) != napi_ok || !ReadString(env, args[1], result)) {
        napi_throw_type_error(env, nullptr, "completePlatformRequest 需要请求编号和结果文本");
        return nullptr;
    }
    WinLotteryCompletePlatformRequest(id, result.c_str());
    return nullptr;
}

// ArkTS 调用 MainArkUIViewController(filesDir, cacheDir, databaseDir, resourceManager)，返回交给 Compose 组件的控制器。
napi_value CreateMainController(napi_env env, napi_callback_info info) {
    size_t argc = kControllerArgumentCount;
    napi_value args[kControllerArgumentCount] = {nullptr};
    if (napi_get_cb_info(env, info, &argc, args, nullptr, nullptr) != napi_ok || argc != kControllerArgumentCount) {
        napi_throw_type_error(env, nullptr,
                              "MainArkUIViewController 需要 filesDir、cacheDir、databaseDir、resourceManager 和 versionName 五个参数");
        return nullptr;
    }
    std::string directories[kDirectoryArgumentCount];
    for (size_t i = 0; i < kDirectoryArgumentCount; ++i) {
        if (!ReadString(env, args[i], directories[i])) {
            napi_throw_type_error(env, nullptr, "应用目录参数必须是非空字符串");
            return nullptr;
        }
    }
    // 资源管理器句柄用于读取随包的识别模型，应用存续期间不释放；取不到时 Kotlin 关闭拍照与识别。
    NativeResourceManager *resourceManager = OH_ResourceManager_InitNativeResourceManager(env, args[3]);
    if (resourceManager == nullptr) {
        OH_LOG_ERROR(LOG_APP, "native resource manager unavailable");
    }
    // 版本名用于检查更新；读取失败时传空串，Kotlin 不检查更新。
    std::string versionName;
    if (!ReadString(env, args[4], versionName)) {
        versionName.clear();
    }
    OH_LOG_INFO(LOG_APP, "create main controller");
    return reinterpret_cast<napi_value>(MainArkUIViewController(env, directories[0].c_str(), directories[1].c_str(),
                                                                directories[2].c_str(), resourceManager,
                                                                versionName.c_str()));
}

}  // namespace

EXTERN_C_START
static napi_value Init(napi_env env, napi_value exports) {
    androidx_compose_ui_arkui_init(env, exports);
    napi_property_descriptor desc[] = {
        {"MainArkUIViewController", nullptr, CreateMainController, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"registerPlatformBridge", nullptr, RegisterPlatformBridge, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"completePlatformRequest", nullptr, CompletePlatformRequest, nullptr, nullptr, nullptr, napi_default,
         nullptr},
    };
    napi_define_properties(env, exports, sizeof(desc) / sizeof(desc[0]), desc);
    return exports;
}
EXTERN_C_END

static napi_module entryModule = {
    .nm_version = 1,
    .nm_flags = 0,
    .nm_filename = nullptr,
    .nm_register_func = Init,
    .nm_modname = "entry",
    .nm_priv = nullptr,
    .reserved = {nullptr},
};

extern "C" __attribute__((constructor)) void RegisterEntryModule(void) {
    napi_module_register(&entryModule);
}

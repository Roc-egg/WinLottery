package roc.win.lottery.app.theme

import androidx.compose.runtime.Composable
import roc.win.lottery.persistence.ThemePreference

/**
 * 鸿蒙宿主窗口跟随系统深浅色，应用内单独选择深浅色时状态栏仍跟随系统。
 *
 * 同步状态栏需要经 ArkTS 调用窗口接口，留待接入。
 */
@Composable
internal actual fun PlatformAppearanceEffect(
    preference: ThemePreference,
    darkTheme: Boolean,
) = Unit

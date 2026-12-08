package roc.win.lottery.app.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.SystemBarProperties
import androidx.compose.ui.window.setWindowSystemBarProperties
import roc.win.lottery.persistence.ThemePreference

/**
 * 鸿蒙宿主窗口为沉浸布局（见 EntryAbility），这里让状态栏背景透明、文字和图标随应用实际深浅色切换，
 * 与 Android 边到边的透明状态栏一致。
 *
 * 底部手势导航条由系统按背后内容自动取色，鸿蒙不提供导航栏颜色接口。
 */
@Composable
internal actual fun PlatformAppearanceEffect(
    preference: ThemePreference,
    darkTheme: Boolean,
) {
    val context = LocalContext.current
    LaunchedEffect(context, darkTheme) {
        setWindowSystemBarProperties(
            context,
            SystemBarProperties(
                statusBarColor = TRANSPARENT,
                statusBarContentColor = if (darkTheme) LIGHT_CONTENT else DARK_CONTENT,
            ),
        )
    }
}

/** 透明状态栏背景。 */
private const val TRANSPARENT = "#00000000"

/** 深色界面上的状态栏文字颜色。 */
private const val LIGHT_CONTENT = "#E5FFFFFF"

/** 浅色界面上的状态栏文字颜色。 */
private const val DARK_CONTENT = "#E5000000"

package io.github.xyxio.xplayer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * XPlayer 固定深色主题：深蓝黑背景 + 浅蓝控件。
 * 不使用系统动态取色（Material You），避免颜色随壁纸变成暗绿等不可控色。
 */
private val XPlayerDarkColors = darkColorScheme(
    primary = Color(0xFF7CC4FF),              // 浅蓝：主按钮/高亮/滑块
    onPrimary = Color(0xFF04263D),            // 浅蓝底上的深色文字/图标
    primaryContainer = Color(0xFF1F3D56),
    onPrimaryContainer = Color(0xFFCDE8FF),
    inversePrimary = Color(0xFF3F8FC4),
    secondary = Color(0xFF9CD0F5),
    onSecondary = Color(0xFF0A2A3F),
    secondaryContainer = Color(0xFF1B364A),   // 圆形「最近播放」按钮底
    onSecondaryContainer = Color(0xFFCDE8FF),
    tertiary = Color(0xFF8FD8E8),
    onTertiary = Color(0xFF06313C),
    tertiaryContainer = Color(0xFF1A3D48),
    onTertiaryContainer = Color(0xFFC8ECF5),
    background = Color(0xFF0E131A),           // 深蓝黑背景
    onBackground = Color(0xFFE4EDF6),
    surface = Color(0xFF0E131A),
    onSurface = Color(0xFFE4EDF6),
    surfaceVariant = Color(0xFF1B2532),       // 封面占位/卡片底
    onSurfaceVariant = Color(0xFF9FB3C8),     // 次要文字
    surfaceTint = Color(0xFF7CC4FF),
    inverseSurface = Color(0xFFDDE6F0),
    inverseOnSurface = Color(0xFF1A232E),
    outline = Color(0xFF5A7189),
    outlineVariant = Color(0xFF2B3A4C),       // 分隔线
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF1A2533),
    surfaceDim = Color(0xFF0B1016),
    surfaceContainerLowest = Color(0xFF0A0F15),
    surfaceContainerLow = Color(0xFF121A23),
    surfaceContainer = Color(0xFF16202B),     // 弹窗/菜单底色
    surfaceContainerHigh = Color(0xFF1C2835),
    surfaceContainerHighest = Color(0xFF223040),
)

@Composable
fun XPlayerTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = XPlayerDarkColors,
        content = content,
    )
}

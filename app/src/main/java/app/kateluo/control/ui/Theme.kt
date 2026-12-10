package app.kateluo.control.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF12633A), onPrimary = Color.White,
    background = Color(0xFFF4F6F3), onBackground = Color(0xFF17201B),
    surface = Color(0xFFF4F6F3), onSurface = Color(0xFF17201B),
    surfaceVariant = Color(0xFFE1E6E1), onSurfaceVariant = Color(0xFF4A554E),
    secondaryContainer = Color(0xFFCFE6D7), onSecondaryContainer = Color(0xFF0B3D23),
    error = Color(0xFFA3341F),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF6FD39A), onPrimary = Color(0xFF06301A),
    background = Color(0xFF111714), onBackground = Color(0xFFE8EEE9),
    surface = Color(0xFF111714), onSurface = Color(0xFFE8EEE9),
    surfaceVariant = Color(0xFF2A332E), onSurfaceVariant = Color(0xFFB4C0B8),
    secondaryContainer = Color(0xFF1E4A32), onSecondaryContainer = Color(0xFFCFEBDA),
    error = Color(0xFFFFB4A2),
)

/** Cores do botão principal, com texto branco legível (contraste maior que 4,5:1) nos dois temas. */
object PlugColors {
    val on = Color(0xFF177A45)
    val off = Color(0xFF4F5B54)
    val unknown = Color(0xFF7A5A10)
}

@Composable
fun KateluoTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

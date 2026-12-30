package com.v2ray.ang.ui.compose

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.handler.MmkvManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Lulaoshi brand palette, matched to lulaoshi.cc / go.lulaoshi.cc teak style:
// cream graph-paper background, deep ink text, brand pink, highlight yellow.
val brandCream = Color(0xFFFBF6EF)
val brandInk = Color(0xFF2B0E16)
val brandPink = Color(0xFFE86FA4)
val brandDeepPink = Color(0xFFD94F8C)
val brandPalePink = Color(0xFFFBE3EE)
val brandYellow = Color(0xFFF6DE6B)
val brandGrid = Color(0xFFEFE3D8)
val brandBorder = Color(0xFFE3D9CE)
val brandMuted = Color(0xFF9A8A90)

private val LightColor = lightColorScheme(
    primary = brandDeepPink,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = brandPalePink,
    onPrimaryContainer = brandInk,
    secondary = brandPink,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = brandPalePink,
    onSecondaryContainer = brandInk,
    tertiary = Color(0xFFF2B705),
    onTertiary = brandInk,
    tertiaryContainer = brandYellow,
    onTertiaryContainer = brandInk,
    error = Color(0xFFE5483F),
    errorContainer = Color(0xFFFDECEA),
    onError = Color(0xFFFFFFFF),
    onErrorContainer = Color(0xFF8F1D14),
    background = brandCream,
    onBackground = brandInk,
    surface = Color(0xFFFFFFFF),
    onSurface = brandInk,
    surfaceVariant = brandPalePink,
    onSurfaceVariant = Color(0xFF7A5A68),
    outline = brandInk,
    outlineVariant = brandBorder,
    inverseSurface = brandInk,
    inverseOnSurface = brandCream,
    inversePrimary = brandPink,
    scrim = Color(0xFF000000),
    surfaceTint = brandPink,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF4F9),
    surfaceContainer = brandCream,
    surfaceContainerHigh = brandGrid,
    surfaceContainerHighest = brandPalePink,
)

private val DarkColor = darkColorScheme(
    primary = brandPink,
    onPrimary = brandInk,
    primaryContainer = Color(0xFF5C243C),
    onPrimaryContainer = brandPalePink,
    secondary = Color(0xFFF2A7C3),
    onSecondary = brandInk,
    secondaryContainer = Color(0xFF4A2736),
    onSecondaryContainer = brandPalePink,
    tertiary = brandYellow,
    onTertiary = brandInk,
    tertiaryContainer = Color(0xFF6B5A14),
    onTertiaryContainer = brandYellow,
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onError = Color(0xFF690005),
    onErrorContainer = Color(0xFFFFDAD6),
    background = brandInk,
    onBackground = brandCream,
    surface = Color(0xFF3A1622),
    onSurface = brandCream,
    surfaceVariant = Color(0xFF4A2736),
    onSurfaceVariant = Color(0xFFF9CFE0),
    outline = Color(0xFFF9CFE0),
    outlineVariant = Color(0xFF5C243C),
    inverseSurface = brandCream,
    inverseOnSurface = brandInk,
    inversePrimary = brandDeepPink,
    scrim = Color(0xFF000000),
    surfaceTint = brandPink,
    surfaceContainerLowest = Color(0xFF1E0810),
    surfaceContainerLow = Color(0xFF33121E),
    surfaceContainer = Color(0xFF3A1622),
    surfaceContainerHigh = Color(0xFF46202E),
    surfaceContainerHighest = Color(0xFF52283A),
)

// Semantic Colors (green/yellow/red match the import page line labels)
val colorPing = Color(0xFF1E9E5A) // Green: fast
val colorPingYellow = Color(0xFF9A6B00) // Amber: usable
val colorPingRed = Color(0xFFE5483F) // Red: unreachable
val colorConfigType = brandDeepPink
val colorFabActive = Color(0xFF1E9E5A) // Connected: green
val colorFabInactiveLight = brandPink // Not connected: brand pink
val colorFabInactiveDark = brandPink
val dividerColorLight = brandBorder
val dividerColorDark = Color(0xFF5C243C)

// Toast Colors 85%
val toastNormalBgLight = Color(0xD9353A3E) // Dark Gray
val toastNormalBgDark = Color(0xD94A4F54) // Darker Gray
val toastSuccessBg = Color(0xD9388E3C) // Green
val toastErrorBg = Color(0xD9D50000) // Red
val toastInfoBg = Color(0xD93F51B5) // Indigo Blue
val toastIconCircleBg = Color(0x33FFFFFF) // Semi-transparent White
val toastTextColor = Color.White // White

object ThemeManager {
    private val _themeMode = MutableStateFlow(
        MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "0") ?: "0"
    )
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_COLOR, false)
    )
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    fun setThemeMode(mode: String) {
        MmkvManager.encodeSettings(AppConfig.PREF_UI_MODE_NIGHT, mode)
        _themeMode.value = mode
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_DYNAMIC_COLOR, enabled)
        _dynamicColorEnabled.value = enabled
    }

    fun refresh() {
        _themeMode.value =
            MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "0") ?: "0"
        _dynamicColorEnabled.value =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_COLOR, false)
    }
}

@Composable
fun resolveDarkTheme(): Boolean {
    val mode by ThemeManager.themeMode.collectAsState()
    return when (mode) {
        "1" -> false
        "2" -> true
        else -> isSystemInDarkTheme()
    }
}

val LocalDarkTheme = compositionLocalOf { false }

@Composable
fun AppTheme(
    darkTheme: Boolean = resolveDarkTheme(),
    content: @Composable () -> Unit
) {
    val dynamicColor by ThemeManager.dynamicColorEnabled.collectAsState()
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColor
        else -> LightColor
    }
    val snackbarController = rememberAppSnackbarController()

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalDarkTheme provides darkTheme,
        LocalAppSnackbar provides snackbarController
    ) {
        MaterialTheme(
            colorScheme = colorScheme
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AppSnackbarBridge(controller = snackbarController)
                content()
                AppSnackbarHost(hostState = snackbarController.hostState)
            }
        }
    }
}

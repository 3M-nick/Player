package io.github.nick3m.player.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.github.nick3m.player.data.Accent
import io.github.nick3m.player.data.Look
import io.github.nick3m.player.data.ThemeMode

/** Dvojice (pro tmavý, pro světlý vzhled), aby měl text na obou pozadích dostatečný kontrast. */
private fun Accent.colors() = when (this) {
    Accent.AMBER -> Color(0xFFFFB86B) to Color(0xFF8A4B00)
    Accent.TEAL -> Color(0xFF6FD8C8) to Color(0xFF00695E)
    Accent.ROSE -> Color(0xFFFFB0C8) to Color(0xFF9B2355)
    else -> Color(0xFFC3B8FF) to Color(0xFF5142B0)
}

@Composable
fun PlayerTheme(look: Look, content: @Composable () -> Unit) {
    val dark = when (look.mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val context = LocalContext.current
    val scheme = when {
        look.accent == Accent.SYSTEM -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> {
            val primary = look.accent.colors().first
            fun tint(alpha: Float) = primary.copy(alpha = alpha).compositeOver(Color(0xFF111114))
            darkColorScheme(
                primary = primary, onPrimary = Color(0xFF17151F),
                primaryContainer = tint(.28f), onPrimaryContainer = Color(0xFFF3F0F7),
                secondaryContainer = tint(.24f), onSecondaryContainer = Color(0xFFF3F0F7),
                background = tint(.03f), surface = tint(.03f),
                surfaceContainerLow = tint(.06f), surfaceContainer = tint(.08f),
                surfaceContainerHigh = tint(.11f), surfaceContainerHighest = tint(.15f), surfaceVariant = tint(.15f),
            )
        }
        else -> {
            val primary = look.accent.colors().second
            fun tint(alpha: Float) = primary.copy(alpha = alpha).compositeOver(Color.White)
            lightColorScheme(
                primary = primary, onPrimary = Color.White,
                primaryContainer = tint(.18f), onPrimaryContainer = Color(0xFF1B1A20),
                secondaryContainer = tint(.15f), onSecondaryContainer = Color(0xFF1B1A20),
                background = tint(.02f), surface = tint(.02f),
                surfaceContainerLow = tint(.04f), surfaceContainer = tint(.06f),
                surfaceContainerHigh = tint(.08f), surfaceContainerHighest = tint(.11f), surfaceVariant = tint(.11f),
            )
        }
    }
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let {
            WindowCompat.getInsetsController(it, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

package com.example.pocketai.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    @Test fun gradientKeepsWhiteLabelsReadable() {
        RedStops.forEach { checkText(Color.White, it) }
    }

    @Test fun lightTheme() = verify(LightColorScheme)
    @Test fun darkTheme() = verify(DarkColorScheme)

    private fun verify(colors: ColorScheme) = with(colors) {
        checkText(onPrimary, primary)
        checkText(onPrimaryContainer, primaryContainer)
        checkText(onSecondary, secondary)
        checkText(onSecondaryContainer, secondaryContainer)
        checkText(onTertiary, tertiary)
        checkText(onTertiaryContainer, tertiaryContainer)
        checkText(onError, error)
        checkText(onErrorContainer, errorContainer)
        checkText(inverseOnSurface, inverseSurface)
        listOf(surface, surfaceContainerLowest, surfaceContainer, surfaceContainerHigh).forEach { background ->
            checkText(onSurface, background)
            checkText(onSurfaceVariant, background)
            checkText(primary, background)
            checkText(error, background)
        }
    }

    private fun checkText(text: Color, background: Color) {
        val a = text.luminance()
        val b = background.luminance()
        val ratio = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
        assertTrue("Contrast $ratio for $text against $background", ratio >= 4.5f)
    }
}

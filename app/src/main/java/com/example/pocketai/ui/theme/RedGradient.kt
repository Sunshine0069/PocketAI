package com.example.pocketai.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

internal val RedStops = listOf(
    Color(0xFFFFCCD5),
    Color(0xFFFFDCE8),
    Color(0xFFFFCCD5),
)
internal val OnRedGradient = Color(0xFF50223F)
internal val RedGradient = Brush.linearGradient(RedStops)

@Composable
internal fun RedGradientButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = ButtonDefaults.shape
    Button(
        onClick = onClick,
        modifier = if (enabled) modifier.background(RedGradient, shape) else modifier,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = OnRedGradient),
        contentPadding = contentPadding,
        content = content,
    )
}

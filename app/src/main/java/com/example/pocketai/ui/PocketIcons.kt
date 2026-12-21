package com.example.pocketai.ui

import com.example.pocketai.ui.theme.withFeedback
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

internal enum class Glyph(private val path: String) {
    Music("M9 17V5L20 3V15 M9 9L20 7 M9 17a3.5 3 0 1 1 -7 0a3.5 3 0 1 1 7 0 M20 15a3.5 3 0 1 1 -7 0a3.5 3 0 1 1 7 0"),
    Globe("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0 M3 12H21 M12 3C6 8 6 16 12 21C18 16 18 8 12 3Z"),
    History("M3 6H21 M3 12H16 M3 18H12"),
    NewChat("M12 4H6Q3 4 3 7V18Q3 21 6 21H17Q20 21 20 18V12 M9 15L10 11L18.5 2.5Q19.5 1.5 20.5 2.5L21.5 3.5Q22.5 4.5 21.5 5.5L13 14Z"),
    Settings("M3 7H7 M12 7H21 M3 17H12 M17 17H21 M7 7a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0 M12 17a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0"),
    Next("M9 5L16 12L9 19"),
    Back("M20 12H4 M11 5L4 12L11 19"),
    Forward("M6 18L18 6 M7 6H18V17"),
    Send("M12 20V4 M5 11L12 4L19 11"),
    Headphones("M3 14V11a9 9 0 0 1 18 0V14 M3 13H6Q8 13 8 15V19Q8 21 6 21H5Q3 21 3 19Z M21 13H18Q16 13 16 15V19Q16 21 18 21H19Q21 21 21 19Z"),
    Captions("M5 4H19Q22 4 22 7V17Q22 20 19 20H5Q2 20 2 17V7Q2 4 5 4Z M6 11H8 M12 11H18 M6 15H12 M16 15H18"),
    HangUp("M2 13Q12 3 22 13V16Q22 17 21 17L17 16Q16 16 16 15V13Q12 11 8 13V15Q8 16 7 16L3 17Q2 17 2 16Z"),
    MicOff("M3 3L21 21 M9 5a3 3 0 0 1 6 0V10 M9 9V12a3 3 0 0 0 5 2 M5 11V12a7 7 0 0 0 12 5 M19 11V12L18.8 13 M12 19V22"),
    Mic("M9 5a3 3 0 0 1 6 0V12a3 3 0 0 1 -6 0Z M5 11V12a7 7 0 0 0 14 0V11 M12 19V22"),
    Stop("M7 5H17Q19 5 19 7V17Q19 19 17 19H7Q5 19 5 17V7Q5 5 7 5Z"),
    Done("M4 12L10 18L20 6"),
    Chat("M6 4H18Q21 4 21 7V15Q21 18 18 18H10L5 21V18Q3 18 3 15V7Q3 4 6 4Z M8 9H16 M8 13H13"),
    Delete("M4 6H20 M9 6V3H15V6 M6 6L7 20Q7 21 9 21H15Q17 21 17 20L18 6 M10 10V17 M14 10V17"),
    Idea("M9 17C9 14 5.5 13 5.5 9a6.5 6.5 0 0 1 13 0C18.5 13 15 14 15 17Z M10 21H14 M12 17V12L10 10 M12 12L14 10"),
    Calendar("M5 5H19Q21 5 21 7V19Q21 21 19 21H5Q3 21 3 19V7Q3 5 5 5Z M7 3V7 M17 3V7 M3 10H21 M8 15L11 18L16 13"),
    Pen("M4 20L15 9 M6 18V12L15 3H21V9L17 13H14L15 15L12 18Z"),
    Refresh("M20 10A8 8 0 1 0 19 16 M20 4V10H14"),
    Cloud("M7 18A5 5 0 0 1 6 8A7 7 0 0 1 19 10A4 4 0 0 1 18 18Z"),
    Phone("M8 2H16Q19 2 19 5V19Q19 22 16 22H8Q5 22 5 19V5Q5 2 8 2Z M11 18H13"),
    Key("M3 9a6 6 0 1 0 12 0a6 6 0 1 0 -12 0 M13 13L21 21 M17 17L20 14 M20 20L22 18"),
    Sound("M3 9H7L12 5V19L7 15H3Z M16 8Q20 12 16 16 M19 5Q25 12 19 19");

    val vector by lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                fill = if (this == Stop) SolidColor(Color.Black) else null,
            ).build()
    }
}

@Composable
internal fun PocketAction(
    glyph: Glyph,
    label: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = withFeedback(onClick), enabled = enabled) {
        Icon(glyph.vector, stringResource(label), tint = LocalContentColor.current)
    }
}

private val pocket = PathParser().parsePathString(
    "M22 42Q22 21 44 21H64Q85 21 85 43V58Q85 78 64 78H49L32 89Q29 91 29 87V73Q22 68 22 55Z",
).toPath()
private val glint = PathParser().parsePathString(
    "M0 -20Q3 -3 20 0Q3 3 0 20Q-3 3 -20 0Q-3 -3 0 -20Z",
).toPath()

@Composable
internal fun PocketMark(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.size(112.dp)) {
        val factor = size.minDimension / 104f
        withTransform({ scale(factor, factor, Offset.Zero) }) {
            drawCircle(colors.primaryContainer, 48f, Offset(52f, 52f))
            withTransform({ rotate(-8f, Offset(52f, 52f)) }) {
                drawPath(pocket, Brush.linearGradient(
                    listOf(colors.inversePrimary, colors.primary),
                    Offset(26f, 18f), Offset(76f, 78f),
                ))
            }
            withTransform({ translate(53f, 49f) }) { drawPath(glint, Color.White) }
            withTransform({ translate(84f, 20f); scale(0.52f, 0.52f, Offset.Zero) }) {
                drawPath(glint, colors.secondary)
            }
            drawCircle(colors.tertiary, 3.5f, Offset(9f, 74f))
        }
    }
}

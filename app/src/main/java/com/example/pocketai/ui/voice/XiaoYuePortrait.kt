package com.example.pocketai.ui.voice

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import com.example.pocketai.viewmodel.VoiceStage
import kotlin.math.PI
import kotlin.math.sin

/** Original portrait in a 240 × 240 viewport. Geometry and brushes live in the orb's draw cache. */
internal class XiaoYuePortrait {
    private val paths = mutableMapOf<String, Path>()
    private fun shape(data: String) = paths.getOrPut(data) { PathParser().parsePathString(data).toPath() }
    private val crop = Path().apply { addOval(Rect(Offset(120f, 120f), 102f)) }
    private val ink = Color(0xFF462535)
    private val cream = Color(0xFFFFFAEF)
    private val gold = Color(0xFFFFBB4F)
    private val hair = Brush.verticalGradient(
        listOf(Color(0xFF432637), Color(0xFF80464A), Color(0xFF4D2A3B), Color(0xFFAD5F55)), 22f, 202f,
    )
    private val face = Brush.verticalGradient(
        listOf(Color(0xFFFFBC9E), Color(0xFFFFE7CC), Color(0xFFFFD1B4)), 90f, 178f,
    )
    private val mint = Brush.verticalGradient(listOf(Color(0xFF90F5DF), Color(0xFF159595)), 185f, 226f)
    private val blush = Brush.radialGradient(
        listOf(Color(0xAFFF7F85), Color.Transparent), Offset.Zero, 17f,
    )
    private val iris = Brush.verticalGradient(
        listOf(ink, Color(0xFF784043), Color(0xFFF6A34C)), 111f, 138f,
    )
    private val sky = Brush.verticalGradient(
        listOf(Color(0xFF65D9C8), Color(0xFFDCFFF3), Color(0xFFFFEFCA)), 18f, 220f,
    )

    fun draw(
        scope: DrawScope,
        stage: VoiceStage,
        expression: XiaoYueExpression,
        timeMs: Float,
        tilt: Float,
        level: Float,
    ) = with(scope) {
        val breath = sin(timeMs * (6 * PI / FACE_CYCLE_MS).toFloat())
        val blink = if (stage == VoiceStage.Muted) 0f else eyeOpenness(timeMs)
        val unit = size.minDimension / 240f
        scale(unit, unit, Offset.Zero) {
            clipPath(crop) {
                drawPath(crop, sky)
                drawCircle(Color.White.copy(alpha = 0.45f), 12f, Offset(27f, 155f))
                drawCircle(Color.White.copy(alpha = 0.55f), 7f, Offset(206f, 79f))
                val listening = stage == VoiceStage.Listening
                val nod = if (listening) breath.coerceAtLeast(0f) else 0f
                translate(top = 1.7f * breath + 1.4f * nod) {
                    rotate(tilt + breath * 1.2f, Offset(120f, 170f)) {
                        portrait(stage, expression, breath, blink, level)
                    }
                }
                if (expression == XiaoYueExpression.Happy) {
                    sparkle(58f, 61f, 5f + breath * 2f, gold)
                    sparkle(189f, 49f, 7f - breath * 2f, Color.White)
                }
                sparkle(38f, 83f, 6f, Color.White)
                sparkle(204f, 161f, 7f, Color.White)
                sparkle(195f, 171f, 3f, gold)
            }
            drawPath(crop, Color.White.copy(alpha = 0.82f), style = Stroke(2.4f))
        }
    }

    private fun DrawScope.portrait(
        stage: VoiceStage,
        expression: XiaoYueExpression,
        breath: Float,
        blink: Float,
        level: Float,
    ) {
        val shy = expression == XiaoYueExpression.Shy
        val happy = expression == XiaoYueExpression.Happy
        val caring = expression == XiaoYueExpression.Caring
        val listening = stage == VoiceStage.Listening
        val thinking = stage == VoiceStage.Thinking
        // Long hair and turned-out curls behind the shoulders.
        drawPath(shape("M48 116 C36 50 82 27 115 28 C169 20 201 66 192 126 C187 161 216 174 198 199 Q205 181 186 172 Q206 211 154 226 L75 220 Q38 217 51 175 Q33 194 50 208 C12 183 55 158 48 116Z"), hair)
        drawPath(shape("M64 126 Q43 202 104 206 L150 210 Q204 202 176 121Z"), ink)

        // Mint cardigan, Peter Pan collar and a gold star clasp.
        scale(1f + breath * 0.012f, 1f - breath * 0.045f, Offset(120f, 224f)) {
            drawPath(shape("M49 235 Q50 193 91 187 L109 179 L133 179 L148 187 Q192 193 193 235Z"), mint)
        }
        drawPath(shape("M103 165 L137 165 L139 188 Q121 219 101 188Z"), Color(0xFFFFBA99))
        drawPath(shape("M100 182 Q103 194 120 201 Q138 194 140 182 L154 188 Q151 217 120 204 Q89 217 86 188Z"), cream)
        drawLine(Color(0xFF148580), Offset(120f, 205f), Offset(120f, 227f), 2f)
        sparkle(120f, 205f, 7f, gold)

        drawPath(shape("M61 104 C59 38 181 38 179 104 L172 130 C168 155 132 184 120 184 C108 184 72 155 68 130Z"), face)
        for (side in listOf(1f, -1f)) {
            scale(side, 1f, Offset(120f, 120f)) {
                translate(85f, 142f) {
                    scale(if (shy) 1.16f else 0.82f, if (shy) 0.72f else 0.52f, Offset.Zero) {
                        drawCircle(blush, 17f, Offset.Zero)
                        if (shy) drawCircle(blush, 17f, Offset.Zero)
                    }
                }
                drawPath(shape("M79 143 l2 -3 M84 144 l2 -3 M89 144 l2 -3"), Color(0xBBEA7D7A), style = Stroke(1.4f, cap = StrokeCap.Round))
                val brow = when {
                    caring -> "M78 105 Q90 106 101 97"
                    thinking && side > 0 -> "M78 100 Q88 91 100 97"
                    happy || listening -> "M78 101 Q89 92 101 99"
                    else -> "M78 102 Q88 95 100 100"
                }
                drawPath(shape(brow), Color(0xFF874C44), style = Stroke(2.7f, cap = StrokeCap.Round))
                if (blink < 0.15f) {
                    drawPath(shape("M79 126 Q91 115 103 126"), ink, style = Stroke(3.4f, cap = StrokeCap.Round))
                } else {
                    val eyeHeight = when {
                        happy -> 0.79f
                        shy -> 0.87f
                        listening -> 1.08f
                        else -> 1f
                    }
                    scale(1f, blink * eyeHeight, Offset(91f, 124f)) {
                        drawOval(cream, Offset(77f, 110f), Size(29f, 28f))
                        val gaze = when {
                            thinking -> -2.3f + 0.6f * breath
                            shy -> 1.7f
                            else -> 0f
                        }
                        val vertical = when {
                            thinking -> -2f
                            shy -> 1.8f
                            else -> 0f
                        }
                        translate(gaze * side, vertical) {
                            drawOval(iris, Offset(81f, 110f), Size(23f, 28f))
                            drawOval(ink, Offset(86f, 112f), Size(13f, 20f))
                            drawCircle(Color.White, if (listening) 5.2f else 4.5f, Offset(87f, 117.5f))
                            drawCircle(Color.White, 2f, Offset(98f, 129f))
                            drawCircle(Color(0xFFFFD983), 1.6f, Offset(89f, 134f))
                        }
                        drawPath(shape("M76 125 Q76 119 69 114 Q74 116 77 115 L74 108 Q78 113 82 111 Q101 102 107 121 Q99 108 85 114 Q79 117 76 125Z"), ink)
                    }
                }
            }
        }
        drawPath(shape("M118 142 Q120 144 122 142"), Color(0xFFE38E78), style = Stroke(2f, cap = StrokeCap.Round))
        val opening = if (stage == VoiceStage.Ready) 0.82f else level
        if (opening > 0.065f) {
            val width = (if (happy) 0.94f else 0.65f) + opening * 0.34f
            scale(width, 0.13f + opening, Offset(120f, 154f)) {
                drawPath(shape("M107 153 Q120 158 133 153 C132 171 108 171 107 153Z"), Color(0xFF9F394A))
                drawPath(shape("M111 162 Q120 157 129 162 Q120 171 111 162Z"), Color(0xFFFF8590))
            }
        } else {
            val mouth = when {
                thinking -> "M115 158 Q120 155 125 158"
                caring -> "M112 158 Q120 156 128 158"
                happy -> "M107 153 Q120 168 133 153"
                shy -> "M113 156 Q120 162 127 156"
                else -> "M110 155 Q120 164 130 155"
            }
            drawPath(shape(mouth), Color(0xFFAD4757), style = Stroke(2.7f, cap = StrokeCap.Round))
        }

        // Swept fringe, soft highlights and two face-framing locks.
        drawPath(shape("M53 133 C36 86 53 32 111 30 C151 19 199 59 185 128 Q189 154 165 169 Q179 149 168 110 Q147 95 138 73 Q136 95 148 103 Q130 95 125 75 Q113 100 93 103 Q103 94 105 81 Q90 102 72 110 Q61 149 75 169 Q51 154 53 133Z"), hair)
        drawPath(shape("M64 89 Q72 57 109 50 Q83 60 75 81Z M80 81 Q88 62 111 55 Q98 63 92 76Z M144 53 Q171 60 177 87 Q166 69 144 53Z"), Color(0x58FFB483))
        drawPath(shape("M57 102 Q61 82 72 74 M98 70 Q109 58 120 56 M179 112 Q188 147 178 157"), Color(0x65FFCAAA), style = Stroke(1.7f, cap = StrokeCap.Round))

        // Cushioned headphones and a daisy pin.
        val band = shape("M47 119 C31 -3 208 -3 193 119")
        drawPath(band, Color(0xFF167B79), style = Stroke(10f))
        drawPath(band, Color(0xFF91F8E0), style = Stroke(6f))
        for (side in listOf(1f, -1f)) {
            scale(side, 1f, Offset(120f, 120f)) {
                drawOval(Color(0xFF10555D), Offset(35f, 102f), Size(29f, 49f))
                drawOval(Color(0xFF35C9B5), Offset(32f, 103f), Size(26f, 45f))
                drawOval(Color(0xFFAAFFEB), Offset(35f, 108f), Size(18f, 33f))
                sparkle(44f, 125f, 6f, Color.White)
            }
        }
        val pin = Offset(172f, 84f)
        repeat(5) { i ->
            rotate(i * 72f, pin) { drawOval(cream, Offset(166.8f, 70f), Size(10.4f, 15f)) }
        }
        drawCircle(gold, 5.4f, pin)
        drawCircle(Color(0xFFFFE290), 2.2f, pin - Offset(1f, 1f))
    }

    private fun DrawScope.sparkle(x: Float, y: Float, radius: Float, color: Color) {
        translate(x, y) {
            scale(radius, radius, Offset.Zero) {
                drawPath(shape("M0 -1 Q0 0 0.85 0 Q0 0 0 1 Q0 0 -0.85 0 Q0 0 0 -1Z"), color)
            }
        }
    }
}

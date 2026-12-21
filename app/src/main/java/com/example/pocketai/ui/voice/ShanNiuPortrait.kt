package com.example.pocketai.ui.voice

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs

/** The bitmap, lashes, brows and lips share the same crop and rotation pivot. */
internal class ShanNiuPortrait {
    private val path = Path()
    private val opening = Path()
    private val ink = Color(0xFF321D26)
    private val eyelid = Brush.verticalGradient(
        0f to Color(0x00FBD6C5), 0.22f to Color(0xFFFAD4C3),
        0.65f to Color(0xFFF7C3AF), 1f to Color(0xFFE9A597),
        startY = -46f, endY = 48f,
    )
    private val cheek = Brush.radialGradient(
        listOf(Color(0xFFFF7779), Color(0x00FF7779)), Offset.Zero, 72f,
    )
    private val skin = Brush.radialGradient(
        0f to Color(0xFFFCDCCD), 0.73f to Color(0xFFFBDCCC), 1f to Color(0x00FBDCCC),
        center = Offset.Zero, radius = 100f,
    )
    private val cavity = Brush.verticalGradient(
        listOf(Color(0xFF551F2A), Color(0xFFB44350)), -6f, 46f,
    )
    private val fine = Stroke(2.5f, cap = StrokeCap.Round)
    private val viewport = IntSize(1344, 1344)

    fun draw(scope: DrawScope, image: ImageBitmap, radius: Float, angle: Float, pose: ShanNiuPose) = with(scope) {
        // A small overscan keeps the circular crop filled at the extremes of a breath.
        val unit = 2f * radius / (viewport.width - 32)
        translate(center.x, center.y) {
            scale(unit, unit, Offset.Zero) {
                translate(-672f, -672f + pose.lift) {
                    rotate(angle + pose.roll, Offset(672f, 672f)) {
                        drawImage(
                            image, srcSize = IntSize(image.width, image.width),
                            dstSize = viewport, filterQuality = FilterQuality.Medium,
                        )
                        translate(465f, 489f) { eye(pose, 1f) }
                        translate(790f, 479f) {
                            scale(-1f, 1f, Offset.Zero) { eye(pose, -1f) }
                        }
                        if (pose.blush > 0f) {
                            translate(534f, 570f) { flush(pose.blush) }
                            translate(728f, 561f) { flush(pose.blush) }
                        }
                        translate(637f, 684f) {
                            rotate(-2.5f, Offset.Zero) { lips(pose.jaw, pose.smile, pose.roundness) }
                        }
                    }
                }
            }
        }
    }

    private fun DrawScope.flush(amount: Float) {
        scale(1f, 0.55f, Offset.Zero) { drawCircle(cheek, 72f, Offset.Zero, alpha = amount) }
    }

    // Origin is the outer canthus. The upper lid sweeps down over the original iris.
    private fun DrawScope.eye(pose: ShanNiuPose, side: Float) {
        val brow = (pose.brow + side * pose.browOffset).coerceIn(0f, 1f)
        if (brow > 0f) {
            val lift = 20f * brow
            translate(80f, -48f) {
                scale(0.52f, 0.23f, Offset.Zero) { drawCircle(skin, 100f, Offset.Zero, alpha = brow) }
            }
            path.reset()
            path.moveTo(12f, -56f)
            path.cubicTo(49f, -52f, 82f, -33f - lift, 109f, -37f - lift)
            path.cubicTo(86f, -52f - lift, 45f, -62f, 12f, -56f)
            drawPath(path, Color(0xFF704943), alpha = brow)
        }
        val close = 1f - pose.lids
        if (close <= 0.001f) return
        val y = 46f * close
        val outer = 13f * close
        val inner = 27f + 4f * close
        val control = -22f + 1.54f * y
        path.reset()
        path.moveTo(0f, -38f)
        path.cubicTo(38f, -50f, 108f, -43f, 115f, inner)
        path.lineTo(110f, inner)
        path.cubicTo(77f, control + 4f, 32f, control - 2f, 0f, outer)
        path.close()
        drawPath(path, eyelid)
        // The outer lash is thicker and trails the lid, with a tapered inner corner.
        path.reset()
        path.moveTo(-15f, outer - 6f)
        path.lineTo(0f, outer - 4f)
        path.cubicTo(29f, control - 11f, 80f, control - 4f, 111f, inner)
        path.cubicTo(79f, control + 7f, 38f, control + 6f, 5f, outer + 5f)
        path.close()
        drawPath(path, ink)
        if (close > 0.5f) {
            val fade = (close - 0.5f) * 2f
            drawLine(ink, Offset(8f, outer + 5f), Offset(-4f, outer + 10f), 3.8f, alpha = fade)
            drawLine(ink, Offset(16f, outer + 10f), Offset(6f, outer + 17f), 3.2f, alpha = fade)
        }
    }

    private fun DrawScope.lips(jaw: Float, smile: Float, roundness: Float) {
        if (jaw == 0f && smile == 0f) return
        val blend = (jaw * 5f + abs(smile) * 3f).coerceAtMost(1f)
        scale(1f, 0.49f, Offset.Zero) { drawCircle(skin, 100f, Offset.Zero, alpha = blend) }
        val width = 60f + 10f * smile - 11f * jaw - 16f * roundness
        val corner = -8f - 12f * smile + 9f * jaw
        val top = 5f - 15f * jaw
        val bottom = 5f + 36f * jaw + 6f * roundness
        path.reset()
        path.moveTo(-width, corner)
        path.cubicTo(-30f, top - 12f, -12f, top - 12f, 0f, top - 8f)
        path.cubicTo(13f, top - 12f, 30f, top - 12f, width, corner)
        path.cubicTo(width * 0.5f, bottom + 26f, -width * 0.5f, bottom + 26f, -width, corner)
        drawPath(path, Color(0xFFEA9785), alpha = blend)

        opening.reset()
        opening.moveTo(-width, corner)
        opening.cubicTo(-width * 0.55f, top + 2f, width * 0.55f, top + 2f, width, corner)
        opening.cubicTo(width * 0.55f, bottom + 2f + 14f * jaw, -width * 0.55f, bottom + 2f + 14f * jaw, -width, corner)
        opening.close()
        if (jaw > 0f) {
            drawPath(opening, cavity, alpha = blend)
            clipPath(opening) {
                drawOval(Color(0xFFEE7E89), Offset(-35f, bottom - 17f), Size(70f, 33f))
                if (jaw > 0.34f) {
                    drawOval(Color(0xFFFFF3E8), Offset(-42f, top - 12f), Size(84f, 19f),
                        alpha = ((jaw - 0.34f) * 2f).coerceAtMost(1f))
                }
            }
        }
        drawPath(opening, Color(0xFF762E33), alpha = blend, style = fine)
        drawLine(Color(0xFFFFF1E2), Offset(-11f, bottom + 6f), Offset(6f, bottom + 5f),
            strokeWidth = 3.2f, cap = StrokeCap.Round, alpha = blend)
    }
}

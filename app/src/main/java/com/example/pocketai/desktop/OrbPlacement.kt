package com.example.pocketai.desktop

import kotlin.math.roundToInt

internal data class OrbPlacement(val right: Boolean = true, val height: Float = .58f) {
    fun x(range: Int) = if (right) range.coerceAtLeast(0) else 0
    fun y(range: Int) = (height.coerceIn(0f, 1f) * range.coerceAtLeast(0)).roundToInt()

    companion object {
        fun inCloseZone(x: Int, y: Int, width: Int, height: Int, size: Int): Boolean =
            height >= size && y >= height - size / 2 && kotlin.math.abs(x - width / 2) <= size


        fun from(x: Int, y: Int, width: Int, height: Int) = OrbPlacement(
            x >= width / 2, (y.toFloat() / height.coerceAtLeast(1)).coerceIn(0f, 1f),
        )
    }
}

package com.flowdrop

/**
 * Pure layout rules for the docked pill. Kept free of Android types so JVM unit tests can cover them.
 */
object DockGeometry {

    /** Width of the compact docked pill. */
    const val COLLAPSED_WIDTH_DP = 36

    /** Width while a drag is in progress and the basket is showing its Drop label. */
    const val EXPANDED_WIDTH_DP = 120

    /** Height of the pill. It is taller than wide so it reads as a vertical dock on the edge. */
    const val HEIGHT_DP = 96

    /** Minimum gap kept between the pill and the top or bottom of the screen. */
    const val EDGE_MARGIN_DP = 12

    /** Keeps the pill fully on screen. Returns the margin when the screen is too short to fit it. */
    fun clampY(y: Int, screenHeight: Int, dockHeight: Int, margin: Int): Int {
        val maxY = screenHeight - dockHeight - margin
        if (maxY <= margin) return margin
        return y.coerceIn(margin, maxY)
    }

    /** Default starting position: about a third of the way down the screen. */
    fun initialY(screenHeight: Int, dockHeight: Int, margin: Int): Int =
        clampY(screenHeight / 3, screenHeight, dockHeight, margin)
}

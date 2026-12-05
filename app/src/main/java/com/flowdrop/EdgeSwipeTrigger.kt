package com.flowdrop

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * A 16dp invisible strip along the right edge. A leftward swipe from it summons the shelf.
 * Uses TYPE_APPLICATION_OVERLAY, so SYSTEM_ALERT_WINDOW must be granted.
 */
class EdgeSwipeTrigger(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onSwipe: () -> Unit
) {
    private var strip: View? = null
    private var downX = 0f

    fun show() {
        if (strip != null) return
        val density = context.resources.displayMetrics.density
        val view = View(context).apply {
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> downX = event.rawX
                    MotionEvent.ACTION_UP -> {
                        if (downX - event.rawX > SWIPE_DISTANCE_DP * density) onSwipe()
                    }
                }
                true
            }
        }
        val params = WindowManager.LayoutParams(
            (EDGE_WIDTH_DP * density).toInt(),
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.END or Gravity.TOP }
        windowManager.addView(view, params)
        strip = view
    }

    fun hide() {
        strip?.let { runCatching { windowManager.removeView(it) } }
        strip = null
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private companion object {
        const val EDGE_WIDTH_DP = 16f
        const val SWIPE_DISTANCE_DP = 48f
    }
}

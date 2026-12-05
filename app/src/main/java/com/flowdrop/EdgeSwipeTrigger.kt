package com.flowdrop

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * A 16dp strip along the right screen edge. A leftward swipe or a drag entering it summons the shelf.
 * The window only covers that strip, so touches elsewhere pass straight through to apps below.
 */
class EdgeSwipeTrigger(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onSummon: () -> Unit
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
                        if (downX - event.rawX > SWIPE_DISTANCE_DP * density) onSummon()
                    }
                }
                true
            }
            setOnDragListener { v, event ->
                when (event.action) {
                    DragEvent.ACTION_DRAG_STARTED -> event.clipDescription != null
                    DragEvent.ACTION_DRAG_ENTERED -> {
                        onSummon()
                        true
                    }
                    DragEvent.ACTION_DROP -> DragAndDropController.handleDragEvent(v, event)
                    else -> true
                }
            }
        }
        val params = WindowManager.LayoutParams(
            (EDGE_WIDTH_DP * density).toInt(),
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.END or Gravity.TOP }
        windowManager.addView(view, params)
        strip = view
    }

    fun hide() {
        strip?.let { runCatching { windowManager.removeView(it) } }
        strip = null
    }

    @Suppress("DEPRECATION")
    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private companion object {
        const val EDGE_WIDTH_DP = 16f
        const val SWIPE_DISTANCE_DP = 48f
    }
}

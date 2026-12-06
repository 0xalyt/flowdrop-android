package com.flowdrop

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/** Small visible handle; never installs an invisible full-height edge gesture target. */
class EdgeSwipeTrigger(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onSummon: () -> Unit
) {
    private var handle: View? = null

    fun show() {
        if (handle != null) return
        val density = context.resources.displayMetrics.density
        val view = TextView(context).apply {
            text = "F"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = "Open FlowDrop floating shelf"
            isClickable = true
            isFocusable = true
            background = GradientDrawable().apply {
                setColor(Color.rgb(229, 62, 62))
                cornerRadius = 18f * density
                setStroke((1f * density).toInt().coerceAtLeast(1), Color.WHITE)
            }
            setOnClickListener { onSummon() }
            setOnDragListener { target, event ->
                when (event.action) {
                    DragEvent.ACTION_DRAG_STARTED -> event.clipDescription != null
                    DragEvent.ACTION_DRAG_ENTERED -> { onSummon(); true }
                    DragEvent.ACTION_DROP -> DragAndDropController.handleDragEvent(target, event)
                    else -> true
                }
            }
        }
        val params = WindowManager.LayoutParams(
            (52f * density).toInt(),
            (64f * density).toInt(),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        windowManager.addView(view, params)
        handle = view
    }

    fun hide() {
        handle?.let { runCatching { windowManager.removeView(it) } }
        handle = null
    }

    @Suppress("DEPRECATION")
    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
}

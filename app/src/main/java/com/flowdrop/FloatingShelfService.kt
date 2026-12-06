package com.flowdrop

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.flowdrop.ui.ShelfOverlay
import kotlin.math.abs

/**
 * Foreground service hosting three entry points into the shelf:
 *
 * 1. A compact dock pill on the right edge. It is draggable vertically. When any drag starts, it
 *    expands into a Drop basket. A tap opens the shelf.
 * 2. The fallback edge strip, a leftward swipe or a drag entering it, and shake. These stay so the
 *    shelf is reachable even if the pill's drag events are swallowed by the phone's OEM.
 * 3. The shelf window itself, shown only while open.
 *
 * Touch passthrough: every window uses FLAG_NOT_FOCUSABLE and FLAG_NOT_TOUCH_MODAL, and each window is
 * sized to its own content only, so touches outside those rectangles reach the apps below.
 */
class FloatingShelfService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner {

    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val removeShelfRunnable = Runnable { removeShelfWindow() }

    private lateinit var windowManager: WindowManager
    private var shelfRoot: FrameLayout? = null
    private var dockRoot: FrameLayout? = null
    private var dockParams: WindowManager.LayoutParams? = null
    private var dockLabel: TextView? = null
    private var dockY = -1
    private var edgeTrigger: EdgeSwipeTrigger? = null
    private var shakeDetector: ShakeDetector? = null

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    override fun onCreate() {
        super.onCreate()
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startForegroundCompat()
        edgeTrigger = EdgeSwipeTrigger(this, windowManager) { showShelf() }.also { it.show() }
        shakeDetector = ShakeDetector(this) { toggleShelf() }.also { it.start() }
        showDock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_SHOW -> showShelf()
            ACTION_HIDE -> hideShelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        shakeDetector?.stop()
        shakeDetector = null
        edgeTrigger?.hide()
        edgeTrigger = null
        removeDockWindow()
        mainHandler.removeCallbacks(removeShelfRunnable)
        removeShelfWindow()
        ShelfRepository.setOpen(false)
        store.clear()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun screenHeight(): Int = resources.displayMetrics.heightPixels

    /** Compact pill on the right edge. Expands on drag start, opens the shelf on tap. */
    private fun showDock() {
        if (dockRoot != null) return
        if (dockY < 0) {
            dockY = DockGeometry.initialY(screenHeight(), dp(DockGeometry.HEIGHT_DP), dp(DockGeometry.EDGE_MARGIN_DP))
        }

        val label = TextView(this).apply {
            text = "Drop here"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 11f
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawY = 0f
        var downY = 0
        var moved = false

        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(0xE60A0A0A.toInt())
                setStroke(dp(1), 0xFFE53E3E.toInt())
            }
            contentDescription = "FlowDrop dock"
            addView(label, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setOnDragListener { view, event -> handleDockDrag(view, event) }
            setOnTouchListener { _, event ->
                val params = dockParams ?: return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawY = event.rawY
                        downY = params.y
                        moved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = event.rawY - downRawY
                        if (abs(dy) > touchSlop) moved = true
                        if (moved) {
                            params.y = DockGeometry.clampY(
                                downY + dy.toInt(),
                                screenHeight(),
                                dp(DockGeometry.HEIGHT_DP),
                                dp(DockGeometry.EDGE_MARGIN_DP)
                            )
                            dockY = params.y
                            runCatching { windowManager.updateViewLayout(this, params) }
                        }
                    }
                    MotionEvent.ACTION_UP -> if (!moved) showShelf()
                }
                true
            }
        }

        val params = WindowManager.LayoutParams(
            dp(DockGeometry.COLLAPSED_WIDTH_DP),
            dp(DockGeometry.HEIGHT_DP),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.TOP
            y = dockY
        }
        windowManager.addView(root, params)
        dockRoot = root
        dockParams = params
        dockLabel = label
    }

    private fun handleDockDrag(view: View, event: DragEvent): Boolean {
        return when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> {
                if (event.clipDescription == null) {
                    false
                } else {
                    setDockExpanded(true)
                    true
                }
            }
            DragEvent.ACTION_DRAG_ENTERED, DragEvent.ACTION_DRAG_LOCATION -> true
            DragEvent.ACTION_DROP -> {
                val handled = DragAndDropController.handleDragEvent(view, event)
                if (handled) showShelf()
                handled
            }
            DragEvent.ACTION_DRAG_ENDED -> {
                setDockExpanded(false)
                true
            }
            else -> true
        }
    }

    private fun setDockExpanded(expanded: Boolean) {
        val params = dockParams ?: return
        val root = dockRoot ?: return
        params.width = dp(if (expanded) DockGeometry.EXPANDED_WIDTH_DP else DockGeometry.COLLAPSED_WIDTH_DP)
        dockLabel?.visibility = if (expanded) View.VISIBLE else View.GONE
        runCatching { windowManager.updateViewLayout(root, params) }
    }

    private fun removeDockWindow() {
        val root = dockRoot ?: return
        dockRoot = null
        dockParams = null
        dockLabel = null
        runCatching { windowManager.removeView(root) }
    }

    private fun showShelf() {
        mainHandler.removeCallbacks(removeShelfRunnable)
        ShelfRepository.setOpen(true)
        if (shelfRoot != null) return

        val density = resources.displayMetrics.density
        val compose = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                ShelfOverlay(
                    onRequestClose = { hideShelf() },
                    authority = "$packageName.fileprovider"
                )
            }
        }
        val root = FrameLayout(this).apply {
            setViewTreeLifecycleOwner(this@FloatingShelfService)
            setViewTreeSavedStateRegistryOwner(this@FloatingShelfService)
            setViewTreeViewModelStoreOwner(this@FloatingShelfService)
            addView(
                compose,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
            // Plain View listener so drops from other apps reach DragAndDropController.
            setOnDragListener { view, event -> DragAndDropController.handleDragEvent(view, event) }
        }
        val params = WindowManager.LayoutParams(
            (SHELF_WIDTH_DP * density).toInt(),
            (resources.displayMetrics.heightPixels * SHELF_HEIGHT_FRACTION).toInt(),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        windowManager.addView(root, params)
        shelfRoot = root
    }

    /** Starts the close animation, then removes the window once the exit has finished. */
    private fun hideShelf() {
        ShelfRepository.setOpen(false)
        mainHandler.removeCallbacks(removeShelfRunnable)
        mainHandler.postDelayed(removeShelfRunnable, EXIT_ANIMATION_MS)
    }

    private fun toggleShelf() {
        if (ShelfRepository.isOpen.value) hideShelf() else showShelf()
    }

    private fun removeShelfWindow() {
        val root = shelfRoot ?: return
        shelfRoot = null
        runCatching { windowManager.removeView(root) }
    }

    private fun startForegroundCompat() {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, FlowDropApp.CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @Suppress("DEPRECATION")
    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

    companion object {
        const val ACTION_SHOW = "com.flowdrop.action.SHOW"
        const val ACTION_HIDE = "com.flowdrop.action.HIDE"
        private const val NOTIFICATION_ID = 1001
        private const val SHELF_WIDTH_DP = 240f
        private const val SHELF_HEIGHT_FRACTION = 0.75f
        private const val EXIT_ANIMATION_MS = 360L

        fun start(context: Context) {
            val intent = Intent(context, FloatingShelfService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingShelfService::class.java))
        }
    }
}

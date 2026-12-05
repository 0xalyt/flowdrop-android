package com.flowdrop

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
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

/**
 * Foreground service hosting the floating shelf.
 *
 * Touch passthrough: the shelf is a ComposeView inside a window that is sized to the shelf card only
 * (about 240dp wide, 75% of screen height) and added only while the shelf is open. Every overlay window
 * uses FLAG_NOT_FOCUSABLE and FLAG_NOT_TOUCH_MODAL, so touches outside the card reach the apps below.
 */
class FloatingShelfService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner {

    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val removeShelfRunnable = Runnable { removeShelfWindow() }

    private lateinit var windowManager: WindowManager
    private var shelfRoot: FrameLayout? = null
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
        mainHandler.removeCallbacks(removeShelfRunnable)
        removeShelfWindow()
        ShelfRepository.setOpen(false)
        store.clear()
        super.onDestroy()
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

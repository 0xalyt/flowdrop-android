package com.flowdrop

import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID

/** Real system-delivered global drag from a cooperating, separately installed test APK. */
@RunWith(AndroidJUnit4::class)
class CrossAppDragInteropTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val targetContext get() = instrumentation.targetContext
    private val testContext get() = instrumentation.context
    private val device get() = UiDevice.getInstance(instrumentation)

    @Before
    fun clearShelf() {
        ShelfRepository.clear()
    }

    @After
    fun cleanUp() {
        ShelfRepository.clear()
        runCatching { device.pressHome() }
        runCatching { device.setOrientationNatural() }
    }

    @Test
    fun globalTextDragAcrossTwoVisibleAppsIsImported() {
        assumeTrue("Split-screen automation is scoped to the Android 10/API 29 emulator", Build.VERSION.SDK_INT == 29)
        val marker = "FLOWDROP_DRAG_TEXT_${UUID.randomUUID()}"
        startSplitScreen(marker)

        val source = findVisible(DragTestSourceActivity.TEXT_SOURCE_DESCRIPTION).visibleBounds
        val target = findVisible(DragTestSourceActivity.DROP_TARGET_DESCRIPTION).visibleBounds
        assertOppositeLandscapePanes(source, target)
        injectLongPressDrag(source, target)

        await("Text dropped from the helper app should be imported by FlowDrop") {
            ShelfRepository.items.value.any { it.kind == ShelfItemKind.TEXT && it.text == marker }
        }
        assertTrue(ShelfRepository.items.value.any { it.kind == ShelfItemKind.TEXT && it.text == marker })
    }

    @Test
    fun globalContentUriDragCopiesPayloadUsingTemporaryReadGrant() {
        assumeTrue("Split-screen automation is scoped to the Android 10/API 29 emulator", Build.VERSION.SDK_INT == 29)
        startSplitScreen("FLOWDROP_URI_${UUID.randomUUID()}")

        val source = findVisible(DragTestSourceActivity.URI_SOURCE_DESCRIPTION).visibleBounds
        val target = findVisible(DragTestSourceActivity.DROP_TARGET_DESCRIPTION).visibleBounds
        assertOppositeLandscapePanes(source, target)
        injectLongPressDrag(source, target)

        await("URI dropped by the separate test APK should be copied into FlowDrop storage") {
            ShelfRepository.items.value.any { item ->
                item.kind == ShelfItemKind.FILE && item.uri?.path?.let { File(it).isFile } == true
            }
        }
        val imported = ShelfRepository.items.value.first { it.kind == ShelfItemKind.FILE }
        val copiedFile = File(requireNotNull(imported.uri).path!!)
        assertEquals(DragTestContentProvider.PAYLOAD, copiedFile.readText())
        assertTrue("The source content URI remains in the separate test provider", imported.uri!!.scheme == "file")
    }

    private fun startSplitScreen(payload: String) {
        assertNotEquals("The test drag source must be a separate installed package", targetContext.packageName, testContext.packageName)
        device.setOrientationLeft()
        device.waitForIdle()
        val targetOutput = shell(
            "am start -W --windowingMode 3 --activity-clear-task -n " +
                "${targetContext.packageName}/com.flowdrop.MainActivity"
        )
        assertTrue("Could not launch FlowDrop into the primary split-screen pane: $targetOutput", targetOutput.contains("Status: ok"))

        val sourceOutput = shell(
            "am start -W --windowingMode 4 --activity-clear-task " +
                "-n ${testContext.packageName}/com.flowdrop.DragTestSourceActivity " +
                "--es ${DragTestSourceActivity.EXTRA_PAYLOAD} $payload"
        )
        assertTrue("Could not launch the cooperating source into the secondary pane: $sourceOutput", sourceOutput.contains("Status: ok"))
        device.waitForIdle()
    }

    private fun assertOppositeLandscapePanes(source: Rect, target: Rect) {
        assertTrue("The emulator must be in landscape for the two panes", device.displayWidth > device.displayHeight)
        val sourceIsLeft = source.centerX() < device.displayWidth / 2
        val targetIsLeft = target.centerX() < device.displayWidth / 2
        assertNotEquals("Both app controls must be visible in separate split-screen panes", sourceIsLeft, targetIsLeft)
    }

    private fun injectLongPressDrag(source: Rect, target: Rect) {
        val downTime = SystemClock.uptimeMillis()
        inject(MotionEvent.ACTION_DOWN, source.centerX(), source.centerY(), downTime)
        // Hold long enough for the source TextView's real long-click listener to begin a global drag.
        SystemClock.sleep(900L)
        val steps = 30
        for (step in 1..steps) {
            val fraction = step.toFloat() / steps
            val x = source.centerX() + ((target.centerX() - source.centerX()) * fraction).toInt()
            val y = source.centerY() + ((target.centerY() - source.centerY()) * fraction).toInt()
            inject(MotionEvent.ACTION_MOVE, x, y, downTime)
            SystemClock.sleep(35L)
        }
        inject(MotionEvent.ACTION_UP, target.centerX(), target.centerY(), downTime)
        device.waitForIdle()
    }

    private fun inject(action: Int, x: Int, y: Int, downTime: Long) {
        val event = MotionEvent.obtain(
            downTime,
            SystemClock.uptimeMillis(),
            action,
            x.toFloat(),
            y.toFloat(),
            0
        ).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        try {
            assertTrue("Could not inject the split-screen drag gesture", instrumentation.uiAutomation.injectInputEvent(event, true))
        } finally {
            event.recycle()
        }
    }

    private fun findVisible(description: String): UiObject2 {
        val deadline = SystemClock.uptimeMillis() + 15_000L
        while (SystemClock.uptimeMillis() < deadline) {
            device.findObject(By.desc(description))?.let { return it }
            SystemClock.sleep(100L)
        }
        throw AssertionError("No visible view found with content description: $description")
    }

    private fun shell(command: String): String {
        val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    private fun await(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15_000L
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(50L)
        }
        assertTrue(message, condition())
    }
}

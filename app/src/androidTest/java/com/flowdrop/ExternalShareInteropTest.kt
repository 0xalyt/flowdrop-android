package com.flowdrop

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Exercises manifest-resolved ACTION_SEND from the separate instrumentation APK into FlowDrop.
 * This crosses an app-package boundary; it does not simulate the Sharesheet UI itself.
 */
@RunWith(AndroidJUnit4::class)
class ExternalShareInteropTest {

    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val targetContext
        get() = instrumentation.targetContext

    @Before
    fun clearShelf() {
        ShelfRepository.clear()
    }

    @After
    fun cleanUp() {
        ShelfRepository.clear()
    }

    @Test
    fun separateTestPackageCanSendTextThroughAndroidIntentResolution() {
        val marker = "External app share ${UUID.randomUUID()}"
        val senderContext = instrumentation.context
        assertNotEquals("The sender must be the separate test APK", targetContext.packageName, senderContext.packageName)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, marker)
            setPackage(targetContext.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        senderContext.startActivity(sendIntent)

        val deadline = SystemClock.uptimeMillis() + 10_000L
        while (SystemClock.uptimeMillis() < deadline && !hasImportedMarker(marker)) {
            instrumentation.waitForIdleSync()
            SystemClock.sleep(50L)
        }

        assertTrue("FlowDrop did not import the text sent by the separate test package", hasImportedMarker(marker))
    }

    private fun hasImportedMarker(marker: String): Boolean =
        ShelfRepository.items.value.any { it.kind == ShelfItemKind.TEXT && it.text == marker }
}

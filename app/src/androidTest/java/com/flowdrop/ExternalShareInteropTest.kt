package com.flowdrop

import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Exercises the manifest-resolved ACTION_SEND path from the separate instrumentation APK into
 * FlowDrop. This crosses an app-package boundary; it does not simulate the Sharesheet UI itself.
 */
@RunWith(AndroidJUnit4::class)
class ExternalShareInteropTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val targetContext
        get() = InstrumentationRegistry.getInstrumentation().targetContext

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
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val senderContext = instrumentation.context
        assertNotEquals("The sender must be the separate test APK", targetContext.packageName, senderContext.packageName)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, marker)
            setPackage(targetContext.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        senderContext.startActivity(sendIntent)

        composeRule.waitUntil(timeoutMillis = 10_000L) {
            ShelfRepository.items.value.any { it.kind == ShelfItemKind.TEXT && it.text == marker }
        }
        composeRule.onAllNodesWithText(marker).assertCountEquals(2)
    }
}

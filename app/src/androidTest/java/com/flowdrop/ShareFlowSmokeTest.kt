package com.flowdrop

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Emulator smoke tests for launching FlowDrop and handling Android share intents. */
@RunWith(AndroidJUnit4::class)
class ShareFlowSmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val sourceFiles = mutableListOf<File>()

    @Before
    fun resetShelf() {
        ShelfRepository.clear()
        sourceFiles.clear()
    }

    @After
    fun cleanUp() {
        ShelfRepository.clear()
        sourceFiles.forEach { it.delete() }
    }

    @Test
    fun appLaunchesAndShowsDropZone() {
        composeRule.onNodeWithText("FlowDrop").assertIsDisplayed()
        composeRule.onNodeWithText("DROP ZONE").assertIsDisplayed()
    }

    @Test
    fun sendIntentAddsSharedTextToShelf() {
        val sharedText = "FlowDrop emulator share smoke ${UUID.randomUUID()}"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, sharedText)
        }

        launchIncomingIntent(intent)
        awaitShelf("ACTION_SEND text should be imported") {
            ShelfRepository.items.value.any { it.text == sharedText && it.kind == ShelfItemKind.TEXT }
        }
        composeRule.onNodeWithText(sharedText).assertIsDisplayed()
    }

    @Test
    fun sendMultipleCopiesFilesAndCleanupPreservesOriginals() {
        val first = createSource("first-${UUID.randomUUID()}.txt", "first file payload")
        val second = createSource("second-${UUID.randomUUID()}.txt", "second file payload")
        val marker = "SEND_MULTIPLE text ${UUID.randomUUID()}"
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, marker)
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(first.second, second.second))
        }

        launchIncomingIntent(intent)
        awaitShelf("SEND_MULTIPLE text and both files should be imported") {
            ShelfRepository.items.value.any { it.text == marker } &&
                ShelfRepository.items.value.count { it.kind == ShelfItemKind.FILE } == 2
        }

        val imported = ShelfRepository.items.value.filter { it.kind == ShelfItemKind.FILE }
        assertEquals(2, imported.size)
        val importedFiles = imported.map { File(requireNotNull(it.uri).path!!) }
        assertTrue(importedFiles.all { it.isFile })
        assertTrue(importedFiles.all { copy -> first.first.absolutePath != copy.absolutePath && second.first.absolutePath != copy.absolutePath })
        assertEquals("first file payload", importedFiles.single { it.readText() == "first file payload" }.readText())
        assertTrue(first.first.isFile)
        assertTrue(second.first.isFile)

        val removed = imported.first()
        val removedCopy = File(requireNotNull(removed.uri).path!!)
        ShelfRepository.remove(removed.id)
        assertFalse("Removing a shelf item should delete its private copy", removedCopy.exists())
        assertTrue("Removing a copy must leave its source file intact", first.first.isFile && second.first.isFile)

        val remainingCopies = ShelfRepository.items.value
            .filter { it.kind == ShelfItemKind.FILE }
            .map { File(requireNotNull(it.uri).path!!) }
        ShelfRepository.clear()
        assertTrue("Clearing the shelf should delete remaining private copies", remainingCopies.none { it.exists() })
        assertTrue("Clearing copies must leave both source files intact", first.first.isFile && second.first.isFile)
    }

    @Test
    fun unrelatedIntentActionIsIgnored() {
        val before = ShelfRepository.items.value
        DragAndDropController.importSharedIntent(
            context,
            Intent(Intent.ACTION_VIEW).putExtra(Intent.EXTRA_TEXT, "must not be imported")
        )
        assertEquals(before, ShelfRepository.items.value)
    }

    private fun launchIncomingIntent(intent: Intent) {
        // Start through Android from the foreground singleTop activity. This delivers
        // ACTION_SEND / ACTION_SEND_MULTIPLE via onNewIntent without creating a second
        // task that leaves the Compose ActivityScenario paused during rule cleanup.
        val explicitIntent = Intent(intent)
            .setClass(composeRule.activity, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            composeRule.activity.startActivity(explicitIntent)
        }
    }

    private fun createSource(name: String, contents: String): Pair<File, Uri> {
        val directory = File(context.cacheDir, "shelf").apply { mkdirs() }
        val file = File(directory, name).apply { writeText(contents) }
        sourceFiles += file
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    private fun awaitShelf(message: String, condition: () -> Boolean) {
        val deadline = android.os.SystemClock.uptimeMillis() + 10_000L
        while (!condition() && android.os.SystemClock.uptimeMillis() < deadline) {
            android.os.SystemClock.sleep(25L)
        }
        assertTrue(message, condition())
    }
}

package com.flowdrop

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.flowdrop.ui.FlowDropHomeScreen
import com.flowdrop.ui.FlowDropTheme
import java.io.File

/** Main in-app shelf and explicit optional floating-shelf controls. */
class MainActivity : ComponentActivity() {

    private var overlayGranted by mutableStateOf(false)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val filePicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            DragAndDropController.importUris(applicationContext, uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overlayGranted = Settings.canDrawOverlays(this)
        setContent {
            FlowDropTheme {
                val items by ShelfRepository.items.collectAsState()
                FlowDropHomeScreen(
                    items = items,
                    overlayGranted = overlayGranted,
                    onAddText = DragAndDropController::addText,
                    onPickFiles = { filePicker.launch(arrayOf("*/*")) },
                    onPaste = ::pasteText,
                    onShare = ::shareItem,
                    onCopy = ::copyText,
                    onRemove = ShelfRepository::remove,
                    onClear = ShelfRepository::clear,
                    onRequestOverlay = ::requestOverlayPermission,
                    onStartShelf = ::startFloatingShelf,
                    onStopShelf = { FloatingShelfService.stop(this) },
                    onDrop = DragAndDropController::handleDragEvent
                )
            }
        }
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        overlayGranted = Settings.canDrawOverlays(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming?.action == Intent.ACTION_SEND || incoming?.action == Intent.ACTION_SEND_MULTIPLE) {
            DragAndDropController.importSharedIntent(applicationContext, incoming)
        }
    }

    private fun requestOverlayPermission() {
        startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        )
    }

    private fun startFloatingShelf() {
        if (!overlayGranted) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        FloatingShelfService.start(this)
    }

    private fun pasteText() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrBlank()) {
            Toast.makeText(this, "There is no text on the clipboard", Toast.LENGTH_SHORT).show()
        } else {
            DragAndDropController.addText(text)
        }
    }

    private fun copyText(item: ShelfItem) {
        val text = item.text ?: return
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(item.label, text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun shareItem(item: ShelfItem) {
        try {
            val send = when (item.kind) {
                ShelfItemKind.TEXT, ShelfItemKind.LINK -> Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, item.text.orEmpty())
                }
                ShelfItemKind.IMAGE, ShelfItemKind.FILE -> {
                    val source = item.uri?.path?.let(::File) ?: return
                    if (!source.isFile) return
                    val contentUri = FileProvider.getUriForFile(
                        this,
                        "$packageName.fileprovider",
                        source
                    )
                    Intent(Intent.ACTION_SEND).apply {
                        type = item.mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        clipData = ClipData.newUri(contentResolver, item.label, contentUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }
            startActivity(Intent.createChooser(send, "Send with"))
        } catch (_: Exception) {
            Toast.makeText(this, "This item could not be shared", Toast.LENGTH_LONG).show()
        }
    }
}

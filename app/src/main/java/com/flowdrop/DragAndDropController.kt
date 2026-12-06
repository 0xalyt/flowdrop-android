package com.flowdrop

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.DragEvent
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Native Android drag/drop plus bounded local imports from Share and the document picker. */
object DragAndDropController {

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun addText(text: String) {
        val accepted = DropRules.acceptText(text) ?: return
        val kind = if (DropRules.isUrl(accepted)) ShelfItemKind.LINK else ShelfItemKind.TEXT
        publishShelfItem(
            ShelfItem(
                id = ShelfRepository.newId(),
                kind = kind,
                label = DropRules.labelFor(accepted),
                text = accepted
            )
        )
    }

    /** Imports files selected with ACTION_OPEN_DOCUMENT; each copy is bounded and private to the app. */
    fun importUris(context: Context, uris: List<Uri>) {
        val appContext = context.applicationContext
        ioScope.launch(Dispatchers.IO) {
            uris.distinct().take(MAX_IMPORT_ITEMS).forEach { importUri(appContext, it) }
        }
    }

    /** Handles standard Android Sharesheet SEND and SEND_MULTIPLE payloads. */
    @Suppress("DEPRECATION")
    fun importSharedIntent(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        // Text imports are small and should update the Compose-observed shelf on the UI thread.
        text?.let(::addText)
        val appContext = context.applicationContext
        if (uris.isNotEmpty()) {
            ioScope.launch(Dispatchers.IO) {
                uris.distinct().take(MAX_IMPORT_ITEMS).forEach { importUri(appContext, it) }
            }
        }
    }

    /** Use as an OnDragListener. The grant is held until URI data has been copied into app storage. */
    fun handleDragEvent(view: View, event: DragEvent): Boolean {
        return when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> event.clipDescription != null
            DragEvent.ACTION_DROP -> handleDrop(view, event)
            else -> true
        }
    }

    private fun handleDrop(view: View, event: DragEvent): Boolean {
        val clip = event.clipData ?: return false
        val permissions = findActivity(view.context)?.requestDragAndDropPermissions(event)
        val canReadUris = permissions != null
        val appContext = view.context.applicationContext
        ioScope.launch(Dispatchers.IO) {
            try {
                ingest(appContext, clip, canReadUris)
                if (!canReadUris && hasUriItem(clip)) {
                    mainHandler.post {
                        Toast.makeText(
                            appContext,
                            "For image or file drops, keep FlowDrop open in split screen or use Share",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } finally {
                runCatching { permissions?.release() }
            }
        }
        return true
    }

    private fun ingest(context: Context, clip: ClipData, canReadUris: Boolean) {
        for (i in 0 until minOf(clip.itemCount, MAX_IMPORT_ITEMS)) {
            val item = clip.getItemAt(i)
            val uri = item.uri
            if (uri != null) {
                if (canReadUris) importUri(context, uri)
                continue
            }
            item.coerceToText(context)?.toString()?.let(::addText)
        }
    }

    private fun importUri(context: Context, uri: Uri) {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val copied = copyToShelf(context, uri) ?: return
        val label = copied.name.substringAfter('_', copied.name)
        publishShelfItem(
            ShelfItem(
                id = ShelfRepository.newId(),
                kind = if (DropRules.isImage(mime)) ShelfItemKind.IMAGE else ShelfItemKind.FILE,
                label = label,
                uri = Uri.fromFile(copied),
                mimeType = mime
            )
        )
    }

    private fun publishShelfItem(item: ShelfItem) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            ShelfRepository.add(item)
        } else {
            mainHandler.post { ShelfRepository.add(item) }
        }
    }

    private fun hasUriItem(clip: ClipData): Boolean {
        for (i in 0 until clip.itemCount) if (clip.getItemAt(i).uri != null) return true
        return false
    }

    private fun copyToShelf(context: Context, uri: Uri): File? {
        val dir = File(context.cacheDir, "shelf").apply { mkdirs() }
        val name = DropRules.sanitizeFileName(displayName(context, uri))
            ?: "drop_${System.currentTimeMillis()}.bin"
        val target = File(dir, "${ShelfRepository.newId()}_$name")
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { src ->
                FileOutputStream(target).use { dst ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val read = src.read(buffer)
                        if (read < 0) break
                        total += read.toLong()
                        if (total > MAX_BYTES) throw IOException("Import exceeds the size limit")
                        dst.write(buffer, 0, read)
                    }
                }
            }
            target
        } catch (_: Exception) {
            runCatching { target.delete() }
            null
        }
    }

    private fun displayName(context: Context, uri: Uri): String? {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        if (!queried.isNullOrBlank()) return queried
        val base = uri.lastPathSegment ?: return null
        if (base.contains('.')) return base
        val ext = runCatching {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(context.contentResolver.getType(uri))
        }.getOrNull()
        return if (ext != null) "$base.$ext" else base
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        var guard = 0
        while (current != null && guard < 20) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
            guard++
        }
        return null
    }

    /** Outbound global drag. Targets that support Android drops receive a temporary read grant. */
    fun startOutboundDrag(view: View, item: ShelfItem, authority: String): Boolean {
        val clip = when (item.kind) {
            ShelfItemKind.TEXT, ShelfItemKind.LINK -> ClipData.newPlainText(item.label, item.text.orEmpty())
            ShelfItemKind.IMAGE, ShelfItemKind.FILE -> {
                val file = item.uri?.path?.let(::File) ?: return false
                if (!file.exists()) return false
                val contentUri = FileProvider.getUriForFile(view.context, authority, file)
                ClipData.newUri(view.context.contentResolver, item.label, contentUri)
            }
        }
        return view.startDragAndDrop(
            clip,
            View.DragShadowBuilder(view),
            item,
            View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ
        )
    }

    private const val BUFFER_BYTES = 16 * 1024
    private const val MAX_BYTES = 32L * 1024 * 1024
    private const val MAX_IMPORT_ITEMS = 12
}

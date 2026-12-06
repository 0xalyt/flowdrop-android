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
    private val importFileLock = Any()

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
        importUrisInBackground(context.applicationContext, uris)
    }

    /** Handles standard Android Sharesheet SEND and SEND_MULTIPLE payloads. */
    @Suppress("DEPRECATION")
    fun importSharedIntent(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return
        intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(::addText)
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        importUrisInBackground(context.applicationContext, uris)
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
                val failed = ingest(appContext, clip, canReadUris)
                if (failed > 0) {
                    val message = if (!canReadUris && hasUriItem(clip)) {
                        "For image or file drops, keep FlowDrop open in split screen or use Share"
                    } else {
                        importFailureMessage(failed)
                    }
                    postToast(appContext, message)
                }
            } finally {
                runCatching { permissions?.release() }
            }
        }
        return true
    }

    private fun ingest(context: Context, clip: ClipData, canReadUris: Boolean): Int {
        var failures = 0
        val count = minOf(clip.itemCount, MAX_IMPORT_ITEMS)
        for (i in 0 until count) {
            val item = clip.getItemAt(i)
            val uri = item.uri
            if (uri != null) {
                if (!canReadUris || !importUri(context, uri)) failures++
                continue
            }
            item.coerceToText(context)?.toString()?.let(::addText)
        }
        failures += (clip.itemCount - count).coerceAtLeast(0)
        return failures
    }

    private fun importUrisInBackground(context: Context, uris: List<Uri>) {
        val uniqueUris = uris.distinct()
        if (uniqueUris.isEmpty()) return
        ioScope.launch(Dispatchers.IO) {
            val selected = uniqueUris.take(MAX_IMPORT_ITEMS)
            var failed = 0
            selected.forEach { if (!importUri(context, it)) failed++ }
            failed += (uniqueUris.size - selected.size).coerceAtLeast(0)
            if (failed > 0) postToast(context, importFailureMessage(failed))
        }
    }

    private fun importFailureMessage(failed: Int): String =
        if (failed > 1) {
            "Some items couldn't be added. Select up to $MAX_IMPORT_ITEMS files; each is 32 MB max and the temporary shelf stores up to 64 MB."
        } else {
            "That item couldn't be added. Check file access and the 32 MB per-file / 64 MB temporary shelf limits."
        }

    private fun postToast(context: Context, message: String) {
        mainHandler.post { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }

    private fun importUri(context: Context, uri: Uri): Boolean {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val copied = copyToShelf(context, uri) ?: return false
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
        return true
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

    /** Serializes copy operations so parallel imports cannot exceed the aggregate cache budget. */
    private fun copyToShelf(context: Context, uri: Uri): File? = synchronized(importFileLock) {
        val dir = File(context.cacheDir, "shelf")
        if ((!dir.isDirectory && !dir.mkdirs()) || !dir.isDirectory) return@synchronized null
        val remaining = ShelfCache.MAX_TOTAL_BYTES - ShelfCache.cachedBytes(dir)
        if (remaining <= 0L) return@synchronized null
        val allowedForFile = minOf(MAX_FILE_BYTES, remaining)
        val name = DropRules.sanitizeFileName(displayName(context, uri))
            ?: "drop_${System.currentTimeMillis()}.bin"
        val target = File(dir, "${ShelfRepository.newId()}_$name")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return@synchronized null
            input.use { src ->
                FileOutputStream(target).use { dst ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val read = src.read(buffer)
                        if (read < 0) break
                        total += read.toLong()
                        if (total > allowedForFile) throw IOException("Import exceeds the file or shelf size limit")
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
    private const val MAX_FILE_BYTES = 32L * 1024L * 1024L
    private const val MAX_IMPORT_ITEMS = 12
}

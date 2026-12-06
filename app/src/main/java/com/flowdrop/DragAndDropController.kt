package com.flowdrop

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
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

/**
 * Inbound: handles DragEvent.ACTION_DROP and parses ClipData into shelf items.
 *
 * A cross-app drag hands over content URIs that stay unreadable until the receiving window takes
 * Activity.requestDragAndDropPermissions(); that grant is bound to an Activity token, so a drop that
 * lands on the service-hosted floating shelf can keep text and links but cannot read images or
 * files. Those arrive through Share, the photo picker, or a drop on the in-app screen, and the shelf
 * says so instead of failing silently.
 *
 * Outbound: starts a global drag from a shelf item with View.startDragAndDrop and DRAG_FLAG_GLOBAL.
 */
object DragAndDropController {

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Use as an OnDragListener. Returns true to accept the drag or drop. */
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
        ioScope.launch {
            try {
                ingest(appContext, clip, canReadUris)
                if (!canReadUris && hasUriItem(clip)) {
                    mainHandler.post {
                        Toast.makeText(
                            appContext,
                            "Image and file drags need FlowDrop open in split screen, or use Share",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } finally {
                releaseQuietly(permissions)
            }
        }
        return true
    }

    private fun releaseQuietly(permissions: android.view.DragAndDropPermissions?) {
        runCatching { permissions?.release() }
    }

    private fun hasUriItem(clip: ClipData): Boolean {
        for (i in 0 until clip.itemCount) {
            if (clip.getItemAt(i).uri != null) return true
        }
        return false
    }

    private fun ingest(context: Context, clip: ClipData, canReadUris: Boolean) {
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            val uri: Uri? = item.uri
            if (uri != null) {
                if (!canReadUris) continue
                val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                val copied = copyToShelf(context, uri) ?: continue
                val label = copied.name.substringAfter('_', copied.name)
                ShelfRepository.add(
                    ShelfItem(
                        id = ShelfRepository.newId(),
                        kind = if (DropRules.isImage(mime)) ShelfItemKind.IMAGE else ShelfItemKind.FILE,
                        label = label,
                        uri = Uri.fromFile(copied),
                        mimeType = mime
                    )
                )
                continue
            }
            val text = DropRules.acceptText(item.coerceToText(context)?.toString()) ?: continue
            val kind = if (DropRules.isUrl(text)) ShelfItemKind.LINK else ShelfItemKind.TEXT
            ShelfRepository.add(
                ShelfItem(
                    id = ShelfRepository.newId(),
                    kind = kind,
                    label = DropRules.labelFor(text),
                    text = text
                )
            )
        }
    }

    /** Copies a content URI into app cache so the item survives the source app revoking its grant. */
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
                        if (total > MAX_BYTES) throw IOException("Drop exceeds the size limit")
                        dst.write(buffer, 0, read)
                    }
                }
            }
            target
        } catch (e: Exception) {
            runCatching { target.delete() }
            null
        }
    }

    private fun displayName(context: Context, uri: Uri): String? {
        val queried = runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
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

    /** The nearest Activity in the context chain, or null for a service-hosted overlay window. */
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

    /** Starts a global drag so the item can be dropped into any other app. */
    fun startOutboundDrag(view: View, item: ShelfItem, authority: String): Boolean {
        val clip = when (item.kind) {
            ShelfItemKind.TEXT, ShelfItemKind.LINK ->
                ClipData.newPlainText(item.label, item.text.orEmpty())
            ShelfItemKind.IMAGE, ShelfItemKind.FILE -> {
                val file = item.uri?.path?.let { File(it) } ?: return false
                if (!file.exists()) return false
                val contentUri = FileProvider.getUriForFile(view.context, authority, file)
                ClipData.newUri(view.context.contentResolver, item.label, contentUri)
            }
        }
        val shadow = View.DragShadowBuilder(view)
        return view.startDragAndDrop(
            clip,
            shadow,
            item,
            View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ
        )
    }

    private const val BUFFER_BYTES = 16 * 1024
    private const val MAX_BYTES = 32L * 1024 * 1024
}

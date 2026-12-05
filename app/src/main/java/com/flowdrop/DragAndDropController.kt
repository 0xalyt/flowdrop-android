package com.flowdrop

import android.content.ClipData
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.DragEvent
import android.view.View
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/**
 * Inbound: handles DragEvent.ACTION_DROP and parses ClipData (text, links, images, content URIs)
 * into ShelfItems. Content URIs are requested with View.requestDragAndDropPermissions and copied
 * to the app cache on a background thread, then the grant is released.
 *
 * Outbound: starts a drag from a shelf item with View.startDragAndDrop and DRAG_FLAG_GLOBAL.
 */
object DragAndDropController {

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
        // Must be requested while the drag is still in progress, and the grant must outlive the copy.
        val permission = view.requestDragAndDropPermissions(event)
        val appContext = view.context.applicationContext
        ioScope.launch {
            try {
                ingest(appContext, clip)
            } finally {
                permission?.release()
            }
        }
        return true
    }

    private fun ingest(context: Context, clip: ClipData) {
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            val uri = item.uri
            if (uri != null) {
                val mime = context.contentResolver.getType(uri)
                val copied = copyToShelf(context, uri) ?: continue
                val label = copied.name.substringAfter('_')
                val kind = if (mime?.startsWith("image/") == true) ShelfItemKind.IMAGE else ShelfItemKind.FILE
                ShelfRepository.add(
                    ShelfItem(
                        id = ShelfRepository.newId(),
                        kind = kind,
                        label = label,
                        uri = Uri.fromFile(copied),
                        mimeType = mime
                    )
                )
                continue
            }
            val text = item.coerceToText(context)?.toString()?.trim()
            if (text.isNullOrEmpty()) continue
            if (isUrl(text)) {
                ShelfRepository.add(ShelfItem(ShelfRepository.newId(), ShelfItemKind.LINK, text, text = text))
            } else {
                ShelfRepository.add(
                    ShelfItem(ShelfRepository.newId(), ShelfItemKind.TEXT, text.take(80), text = text)
                )
            }
        }
    }

    /** Copies a content URI into app cache so it survives after the source app revokes its grant. */
    private fun copyToShelf(context: Context, uri: Uri): File? {
        return try {
            val dir = File(context.cacheDir, "shelf").apply { mkdirs() }
            val target = File(dir, "${ShelfRepository.newId()}_${displayName(context, uri)}")
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { src ->
                FileOutputStream(target).use { dst -> src.copyTo(dst, BUFFER_BYTES) }
            }
            target
        } catch (e: Exception) {
            null
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        val raw = queried ?: uri.lastPathSegment?.substringAfterLast('/')
        val safe = raw?.replace(Regex("[^A-Za-z0-9._-]"), "_")?.takeIf { it.isNotBlank() }
        if (safe != null) return safe
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(context.contentResolver.getType(uri))
        return "file_${System.currentTimeMillis()}.${ext ?: "bin"}"
    }

    private fun isUrl(text: String): Boolean =
        !text.contains(' ') && (text.startsWith("http://") || text.startsWith("https://"))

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
}

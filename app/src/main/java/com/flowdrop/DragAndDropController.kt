package com.flowdrop

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.net.Uri
import android.view.DragEvent
import android.view.View
import android.webkit.MimeTypeMap
import androidx.core.view.ContentInfoCompat
import androidx.core.view.OnReceiveContentListener
import androidx.core.view.ViewCompat
import java.io.File
import java.io.FileOutputStream

/**
 * Parses incoming ClipData (text, links, images, content URIs) into ShelfItems,
 * requests cross-app read permission for content URIs, and starts outbound drags.
 */
object DragAndDropController {

    /** Accept drops and shares onto a view and push parsed items into the shelf. */
    fun attachDropTarget(view: View) {
        ViewCompat.setOnReceiveContentListener(
            view,
            arrayOf("text/*", "image/*", "application/*", "*/*"),
            object : OnReceiveContentListener {
                override fun onReceiveContent(v: View, payload: ContentInfoCompat): ContentInfoCompat? {
                    handleClip(v.context, payload.clip)
                    return null
                }
            }
        )
    }

    /** Handles a DragEvent.ACTION_DROP. Returns true if the drop was consumed. */
    fun handleDragEvent(view: View, event: DragEvent): Boolean {
        return when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> event.clipDescription != null
            DragEvent.ACTION_DROP -> {
                val clip = event.clipData ?: return false
                val activity = view.context
                // Cross-app read permission for content URIs (needs an Activity context).
                val permission = (activity as? android.app.Activity)
                    ?.requestDragAndDropPermissions(event)
                handleClip(activity, clip, permission)
                permission?.release()
                true
            }
            else -> true
        }
    }

    fun handleClip(
        context: Context,
        clip: ClipData?,
        permission: android.view.DragAndDropPermissions? = null
    ) {
        if (clip == null) return
        val mime = clip.description
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            val text = item.coerceToTextOrNull(context)
            val uri = item.uri
            when {
                uri != null && isImage(context, uri, mime) -> {
                    val local = copyToShelf(context, uri) ?: continue
                    ShelfRepository.add(
                        ShelfItem(ShelfRepository.newId(), ShelfItemKind.IMAGE, local.name, Uri.fromFile(local), mimeType = "image/*")
                    )
                }
                uri != null -> {
                    val local = copyToShelf(context, uri) ?: continue
                    ShelfRepository.add(
                        ShelfItem(ShelfRepository.newId(), ShelfItemKind.FILE, local.name, Uri.fromFile(local), mimeType = mime.getMimeType(0))
                    )
                }
                !text.isNullOrBlank() && isUrl(text) -> ShelfRepository.add(
                    ShelfItem(ShelfRepository.newId(), ShelfItemKind.LINK, text.trim(), text = text.trim())
                )
                !text.isNullOrBlank() -> ShelfRepository.add(
                    ShelfItem(ShelfRepository.newId(), ShelfItemKind.TEXT, text.take(80), text = text)
                )
            }
        }
    }

    private fun isImage(context: Context, uri: Uri, mime: ClipDescription?): Boolean {
        if (mime?.hasMimeType("image/*") == true) return true
        return context.contentResolver.getType(uri)?.startsWith("image/") == true
    }

    private fun ClipDescription.getMimeType(index: Int): String? =
        if (mimeTypeCount > index) getMimeType(index) else null

    /**
     * Copies a content URI into app cache so it stays available after the source app
     * revokes its grant. Streamed in chunks to keep memory use flat.
     */
    private fun copyToShelf(context: Context, uri: Uri): File? {
        return try {
            val dir = File(context.cacheDir, "shelf").apply { mkdirs() }
            val name = displayName(context, uri)
            val target = File(dir, "${ShelfRepository.newId()}_$name")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
            } ?: return null
            target
        } catch (e: Exception) {
            null
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        val fromPath = uri.lastPathSegment?.substringAfterLast('/')
        if (!fromPath.isNullOrBlank()) return fromPath.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(context.contentResolver.getType(uri))
        return "file_${System.currentTimeMillis()}.${ext ?: "bin"}"
    }

    private fun isUrl(text: String): Boolean {
        val t = text.trim()
        return !t.contains(' ') && (t.startsWith("http://") || t.startsWith("https://"))
    }

    /**
     * Starts an outbound drag so the user can drop an item into any other app.
     * DRAG_FLAG_GLOBAL lets the drag cross app boundaries.
     */
    fun startOutboundDrag(view: View, item: ShelfItem, authority: String): Boolean {
        val clip = when (item.kind) {
            ShelfItemKind.TEXT, ShelfItemKind.LINK ->
                ClipData.newPlainText(item.label, item.text.orEmpty())
            ShelfItemKind.IMAGE, ShelfItemKind.FILE -> {
                val file = item.uri?.path?.let { File(it) } ?: return false
                val contentUri = androidx.core.content.FileProvider.getUriForFile(view.context, authority, file)
                ClipData.newUri(view.context.contentResolver, item.label, contentUri)
            }
        }
        val shadow = View.DragShadowBuilder(view)
        @Suppress("DEPRECATION")
        return view.startDragAndDrop(clip, shadow, item, View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ)
    }
}

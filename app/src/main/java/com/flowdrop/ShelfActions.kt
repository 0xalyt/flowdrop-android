package com.flowdrop

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Fallback actions for a shelf item: copy to clipboard and system share sheet. These work even for
 * apps that do not accept View drag-and-drop.
 */
object ShelfActions {

    /** Returns true when the clipboard was set. */
    fun copyToClipboard(context: Context, item: ShelfItem, authority: String): Boolean {
        val clip = when (item.kind) {
            ShelfItemKind.TEXT, ShelfItemKind.LINK ->
                ClipData.newPlainText(item.label, item.text.orEmpty())
            ShelfItemKind.IMAGE, ShelfItemKind.FILE -> {
                val uri = fileUriFor(context, item, authority) ?: return false
                ClipData.newUri(context.contentResolver, item.label, uri)
            }
        }
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(clip)
        return true
    }

    /** Opens the system share sheet. Returns true when the sheet was launched. */
    fun share(context: Context, item: ShelfItem, authority: String): Boolean {
        val intent = when (item.kind) {
            ShelfItemKind.TEXT, ShelfItemKind.LINK ->
                Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, item.text.orEmpty())
            ShelfItemKind.IMAGE, ShelfItemKind.FILE -> {
                val uri = fileUriFor(context, item, authority) ?: return false
                Intent(Intent.ACTION_SEND)
                    .setType(item.mimeType ?: "*/*")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val chooser = Intent.createChooser(intent, item.label)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
        return true
    }

    /** Shareable URI for a cached file, or null when the file is missing. */
    fun fileUriFor(context: Context, item: ShelfItem, authority: String): Uri? {
        val path = item.uri?.path ?: return null
        val file = File(path)
        if (!file.exists()) return null
        return FileProvider.getUriForFile(context, authority, file)
    }
}

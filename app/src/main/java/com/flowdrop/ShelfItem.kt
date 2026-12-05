package com.flowdrop

import android.net.Uri

enum class ShelfItemKind { TEXT, LINK, IMAGE, FILE }

data class ShelfItem(
    val id: String,
    val kind: ShelfItemKind,
    val label: String,
    val uri: Uri? = null,
    val text: String? = null,
    val mimeType: String? = null,
    val addedAtMillis: Long = System.currentTimeMillis()
)

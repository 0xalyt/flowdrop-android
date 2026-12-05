package com.flowdrop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

/**
 * In-memory shelf store plus open/closed state. Capped so memory stays small on low-RAM devices.
 * Evicted or removed image/file items also delete their cached backing file.
 */
object ShelfRepository {
    private const val MAX_ITEMS = 12

    private val _items = MutableStateFlow<List<ShelfItem>>(emptyList())
    val items: StateFlow<List<ShelfItem>> = _items.asStateFlow()

    private val _isOpen = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = _isOpen.asStateFlow()

    fun setOpen(open: Boolean) {
        _isOpen.value = open
    }

    @Synchronized
    fun add(item: ShelfItem) {
        val all = listOf(item) + _items.value
        _items.value = all.take(MAX_ITEMS)
        all.drop(MAX_ITEMS).forEach(::discardBackingFile)
    }

    @Synchronized
    fun remove(id: String) {
        val removed = _items.value.filter { it.id == id }
        _items.value = _items.value.filterNot { it.id == id }
        removed.forEach(::discardBackingFile)
    }

    @Synchronized
    fun clear() {
        val old = _items.value
        _items.value = emptyList()
        old.forEach(::discardBackingFile)
    }

    fun newId(): String = UUID.randomUUID().toString()

    private fun discardBackingFile(item: ShelfItem) {
        if (item.kind == ShelfItemKind.IMAGE || item.kind == ShelfItemKind.FILE) {
            item.uri?.path?.let { runCatching { File(it).delete() } }
        }
    }
}

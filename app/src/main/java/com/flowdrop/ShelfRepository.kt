package com.flowdrop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** In-memory shelf store. Capped so memory stays small on low-RAM devices. */
object ShelfRepository {
    private const val MAX_ITEMS = 12

    private val _items = MutableStateFlow<List<ShelfItem>>(emptyList())
    val items: StateFlow<List<ShelfItem>> = _items.asStateFlow()

    fun add(item: ShelfItem) {
        _items.value = (listOf(item) + _items.value).take(MAX_ITEMS)
    }

    fun remove(id: String) {
        _items.value = _items.value.filterNot { it.id == id }
    }

    fun clear() {
        _items.value = emptyList()
    }

    fun newId(): String = UUID.randomUUID().toString()
}

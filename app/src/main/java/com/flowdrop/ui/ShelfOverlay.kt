package com.flowdrop.ui

import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.dragAndDropTarget
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import com.flowdrop.DragAndDropController
import com.flowdrop.ShelfItem
import com.flowdrop.ShelfItemKind
import com.flowdrop.ShelfRepository
import coil.compose.AsyncImage

/**
 * The shelf: a glassmorphic card anchored to the right edge. Spring-animated slide in/out,
 * accepts drops from other apps, and exposes a long-press drag handle per item for outbound drags.
 */
@Composable
fun ShelfOverlay(visible: Boolean, onDismiss: () -> Unit, authority: String) {
    val items by ShelfRepository.items.collectAsState()
    val context = LocalContext.current

    val dropTarget = remember(context) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                DragAndDropController.handleClip(context, event.toAndroidDragEvent().clipData)
                return true
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim: tap outside the card to dismiss.
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(onClick = onDismiss)
            )
        }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
            ) { it },
            exit = slideOutHorizontally(
                animationSpec = spring(stiffness = Spring.StiffnessMedium)
            ) { it }
        ) {
            ShelfCard(
                items = items,
                authority = authority,
                onDismiss = onDismiss,
                onRemove = { ShelfRepository.remove(it) },
                onClear = { ShelfRepository.clear() },
                dropTarget = dropTarget
            )
        }
    }
}

@Composable
private fun ShelfCard(
    items: List<ShelfItem>,
    authority: String,
    onDismiss: () -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    dropTarget: DragAndDropTarget
) {
    val shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    Column(
        modifier = Modifier
            .fillMaxHeight(0.75f)
            .width(232.dp)
            .padding(vertical = 48.dp)
            .shadow(16.dp, shape)
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(Color(0xE6161616), Color(0xE60A0A0A)))
            )
            .border(1.dp, Color(0x22FFFFFF), shape)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { true },
                target = dropTarget
            )
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Shelf",
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold
            )
            Row {
                if (items.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Filled.Delete, contentDescription = "Clear shelf", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close shelf", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Drop anything here",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items = items, key = { it.id }) { item ->
                    ShelfCardItem(item = item, authority = authority, onRemove = { onRemove(item.id) })
                }
            }
        }
    }
}

@Composable
private fun ShelfCardItem(item: ShelfItem, authority: String, onRemove: () -> Unit) {
    val cardShape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Color(0xFF161616))
            .border(1.dp, Color(0x14FFFFFF), cardShape)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Thumbnail(item)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.label,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = item.kind.name.lowercase().replaceFirstChar { it.uppercase() },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
        DragHandle(item = item, authority = authority)
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Thumbnail(item: ShelfItem) {
    val boxModifier = Modifier
        .size(44.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(Color(0xFF0A0A0A))
    Box(modifier = boxModifier, contentAlignment = Alignment.Center) {
        when (item.kind) {
            ShelfItemKind.IMAGE -> AsyncImage(
                model = item.uri,
                contentDescription = item.label,
                modifier = Modifier.fillMaxSize()
            )
            ShelfItemKind.LINK -> Text("URL", color = com.flowdrop.ui.FlowAccent, style = MaterialTheme.typography.labelSmall)
            ShelfItemKind.TEXT -> Text("TXT", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            ShelfItemKind.FILE -> Text("FILE", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Long-press to start an outbound drag into another app. Uses View.startDragAndDrop with DRAG_FLAG_GLOBAL. */
@Composable
private fun DragHandle(item: ShelfItem, authority: String) {
    AndroidView(
        modifier = Modifier.size(width = 28.dp, height = 36.dp),
        factory = { ctx ->
            View(ctx).apply {
                contentDescription = "Drag ${item.label} out"
                setBackgroundColor(0x1AE53E3E)
                setOnLongClickListener { v ->
                    DragAndDropController.startOutboundDrag(v, item, authority)
                }
            }
        },
        update = { view ->
            view.setOnLongClickListener { v ->
                DragAndDropController.startOutboundDrag(v, item, authority)
            }
        }
    )
}

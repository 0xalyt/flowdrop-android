package com.flowdrop.ui

import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.view.DragEvent
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.flowdrop.DragAndDropController
import com.flowdrop.ShelfItem
import com.flowdrop.ShelfItemKind

@Composable
fun FlowDropHomeScreen(
    items: List<ShelfItem>,
    overlayGranted: Boolean,
    onAddText: (String) -> Unit,
    onPickFiles: () -> Unit,
    onPaste: () -> Unit,
    onShare: (ShelfItem) -> Unit,
    onCopy: (ShelfItem) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onRequestOverlay: () -> Unit,
    onStartShelf: () -> Unit,
    onStopShelf: () -> Unit,
    onDrop: (android.view.View, DragEvent) -> Boolean
) {
    var showTextDialog by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowBase)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = FlowAccent, shape = RoundedCornerShape(13.dp), modifier = Modifier.size(38.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text("F", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                }
            }
            Spacer(Modifier.width(11.dp))
            Text("FlowDrop", color = FlowText, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Move it along.", color = FlowText, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineLarge)
            Text(
                "Collect a few things here, then send or drag them where they belong.",
                color = FlowTextDim,
                style = MaterialTheme.typography.bodyLarge
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("DROP ZONE", color = FlowAccent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(112.dp),
                factory = { ctx ->
                    val density = ctx.resources.displayMetrics.density
                    FrameLayout(ctx).apply {
                        contentDescription = "Drop text, links, images, or files here"
                        background = GradientDrawable().apply {
                            setColor(AndroidColor.rgb(22, 22, 22))
                            cornerRadius = 22f * density
                            setStroke((1f * density).toInt().coerceAtLeast(1), AndroidColor.rgb(73, 73, 73))
                        }
                        setOnDragListener { view, event ->
                            when (event.action) {
                                DragEvent.ACTION_DRAG_STARTED -> event.clipDescription != null
                                DragEvent.ACTION_DROP -> onDrop(view, event)
                                else -> true
                            }
                        }
                        addView(
                            TextView(ctx).apply {
                                text = "Drop content here\nImages and files work best in split screen"
                                textSize = 15f
                                setTextColor(AndroidColor.rgb(245, 245, 245))
                                gravity = Gravity.CENTER
                                contentDescription = "Drop text, links, images, or files here. For cross-app dragging, keep FlowDrop open in split screen."
                            },
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                }
            )
            Text(
                "Android drag works when the other app accepts the drop. Keep both apps in split screen for the native drag path; use Share or Copy elsewhere.",
                color = FlowTextDim,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onPickFiles,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = FlowAccent)
            ) { Text("Add files") }
            OutlinedButton(onClick = { showTextDialog = true }, modifier = Modifier.weight(1f)) {
                Text("Add text")
            }
        }
        OutlinedButton(onClick = onPaste, modifier = Modifier.fillMaxWidth()) { Text("Paste from clipboard") }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = FlowCard)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Floating shelf", color = FlowText, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (overlayGranted) "Optional overlay access is enabled. The visible handle appears only while the shelf is running."
                    else "Optional: show a small, visible FlowDrop handle above other apps. Android asks for special display-over-other-apps access. FlowDrop does not capture your screen.",
                    color = FlowTextDim,
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!overlayGranted) {
                        Button(
                            onClick = onRequestOverlay,
                            colors = ButtonDefaults.buttonColors(containerColor = FlowAccent)
                        ) { Text("Set up (optional)") }
                    } else {
                        Button(
                            onClick = onStartShelf,
                            colors = ButtonDefaults.buttonColors(containerColor = FlowAccent)
                        ) { Text("Start shelf") }
                        OutlinedButton(onClick = onStopShelf) { Text("Stop") }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Your shelf", color = FlowText, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (items.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear all", color = FlowTextDim) }
        }

        if (items.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = FlowCard)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Nothing here yet", color = FlowText, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Share something to FlowDrop, paste text, choose a file, or drop content above while both apps are visible.",
                        color = FlowTextDim,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            items.forEach { item ->
                ShelfItemCard(item, onShare, onCopy, onRemove)
            }
        }

        Text("Items stay on this device. Shared files are sent as copies; originals are left untouched.", color = FlowTextDim, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(8.dp))
    }

    if (showTextDialog) {
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text("Add text") },
            text = {
                TextField(
                    value = draft,
                    onValueChange = { draft = it.take(20_000) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Paste a link or write a note") },
                    minLines = 3,
                    maxLines = 6,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = FlowCard,
                        unfocusedContainerColor = FlowCard
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (draft.isNotBlank()) onAddText(draft)
                    draft = ""
                    showTextDialog = false
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { draft = ""; showTextDialog = false }) { Text("Cancel") }
            },
            containerColor = FlowCard
        )
    }
}

@Composable
private fun ShelfItemCard(
    item: ShelfItem,
    onShare: (ShelfItem) -> Unit,
    onCopy: (ShelfItem) -> Unit,
    onRemove: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = FlowCard)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.kind == ShelfItemKind.IMAGE && item.uri != null) {
                    AsyncImage(
                        model = item.uri,
                        contentDescription = item.label,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Surface(color = Color(0xFF262626), shape = RoundedCornerShape(12.dp), modifier = Modifier.size(52.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(item.kind.name.take(4), color = FlowAccent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.label, color = FlowText, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.kind.name.lowercase().replaceFirstChar { it.uppercase() }, color = FlowTextDim, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (!item.text.isNullOrBlank()) {
                Text(item.text.take(180), color = FlowTextDim, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onShare(item) }) { Text("Send") }
                if (item.kind == ShelfItemKind.TEXT || item.kind == ShelfItemKind.LINK) {
                    TextButton(onClick = { onCopy(item) }) { Text("Copy") }
                }
                TextButton(onClick = { onRemove(item.id) }) { Text("Remove", color = FlowTextDim) }
            }
        }
    }
}

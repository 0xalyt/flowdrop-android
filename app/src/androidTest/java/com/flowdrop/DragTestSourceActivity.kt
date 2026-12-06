package com.flowdrop

import android.app.Activity
import android.content.ClipData
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Separate test-APK source app that opts into Android's global drag contract. */
class DragTestSourceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val payload = intent.getStringExtra(EXTRA_PAYLOAD) ?: "drag-test-payload"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
            contentDescription = "FlowDrop cooperating drag source"
        }
        root.addView(sourceView("Drag text into FlowDrop", TEXT_SOURCE_DESCRIPTION) { view ->
            val clip = ClipData.newPlainText("drag-test-text", payload)
            view.startDragAndDrop(
                clip,
                View.DragShadowBuilder(view),
                null,
                View.DRAG_FLAG_GLOBAL
            )
        })
        root.addView(sourceView("Drag a text file into FlowDrop", URI_SOURCE_DESCRIPTION) { view ->
            val uri = Uri.parse("content://${packageName}.dragtest.provider/fixtures/drag.txt")
            val clip = ClipData.newUri(contentResolver, "drag-grant.txt", uri)
            view.startDragAndDrop(
                clip,
                View.DragShadowBuilder(view),
                null,
                View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ
            )
        })
        setContentView(root)
    }

    private fun sourceView(label: String, description: String, start: (View) -> Boolean): TextView =
        TextView(this).apply {
            text = label
            textSize = 20f
            gravity = Gravity.CENTER
            contentDescription = description
            setPadding(24, 36, 24, 36)
            setOnLongClickListener { view -> start(view) }
        }

    companion object {
        const val EXTRA_PAYLOAD = "com.flowdrop.test.DRAG_PAYLOAD"
        const val TEXT_SOURCE_DESCRIPTION = "flowdrop_test_text_drag_source"
        const val URI_SOURCE_DESCRIPTION = "flowdrop_test_uri_drag_source"
        const val DROP_TARGET_DESCRIPTION = "Drop text, links, images, or files here"
    }
}

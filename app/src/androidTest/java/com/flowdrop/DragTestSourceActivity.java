package com.flowdrop;

import android.app.Activity;
import android.content.ClipData;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Separate test-APK source app that opts into Android's global drag contract. */
public final class DragTestSourceActivity extends Activity {
    public static final String EXTRA_PAYLOAD = "com.flowdrop.test.DRAG_PAYLOAD";
    public static final String TEXT_SOURCE_DESCRIPTION = "flowdrop_test_text_drag_source";
    public static final String URI_SOURCE_DESCRIPTION = "flowdrop_test_uri_drag_source";
    public static final String DROP_TARGET_DESCRIPTION = "Drop text, links, images, or files here";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String payload = getIntent().getStringExtra(EXTRA_PAYLOAD);
        if (payload == null) payload = "drag-test-payload";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(24, 24, 24, 24);
        root.setContentDescription("FlowDrop cooperating drag source");
        root.addView(sourceView("Drag text into FlowDrop", TEXT_SOURCE_DESCRIPTION, payload, false));
        root.addView(sourceView("Drag a text file into FlowDrop", URI_SOURCE_DESCRIPTION, payload, true));
        setContentView(root);
    }

    private TextView sourceView(String label, String description, final String payload, final boolean uriSource) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(20f);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        view.setPadding(24, 36, 24, 36);
        view.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View draggedView) {
                ClipData clip;
                int flags = View.DRAG_FLAG_GLOBAL;
                if (uriSource) {
                    Uri uri = Uri.parse("content://" + getPackageName() + ".dragtest.provider/fixtures/drag.txt");
                    clip = ClipData.newUri(getContentResolver(), "drag-grant.txt", uri);
                    flags |= View.DRAG_FLAG_GLOBAL_URI_READ;
                } else {
                    clip = ClipData.newPlainText("drag-test-text", payload);
                }
                return draggedView.startDragAndDrop(clip, new View.DragShadowBuilder(draggedView), null, flags);
            }
        });
        return view;
    }
}

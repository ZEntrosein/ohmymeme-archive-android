// Synthetic cross-application fixture, ZEntrosein, 2026-12-10. GPL-3.0. Test APK only, no Kotlin runtime.
package com.ohmymeme.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.TextView;

public class DragSourceActivity extends Activity {
    public static final String READY = "com.zentrosein.ohmymeme.archive.test.DRAG_READY";
    private final Handler timer = new Handler(Looper.getMainLooper());
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setDimAmount(0f);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.width = (int) (140 * getResources().getDisplayMetrics().density);
        lp.height = (int) (100 * getResources().getDisplayMetrics().density);
        getWindow().setAttributes(lp);
        TextView source = new TextView(this);
        source.setText("Test GIF\nLong press and drag");
        source.setTextColor(Color.WHITE);
        source.setBackgroundColor(0xff166534);
        source.setGravity(Gravity.CENTER);
        source.setOnLongClickListener(v -> {
            ClipData clip = getIntent().getBooleanExtra("text", false)
                ? ClipData.newPlainText("fixture", "https://example.invalid/not-a-local-image.gif")
                : new ClipData("fixture", new String[] {"application/octet-stream"},
                    new ClipData.Item(Uri.parse("content://" + DragSourceProvider.AUTHORITY + "/image.gif")));
            int flags = View.DRAG_FLAG_GLOBAL;
            if (getIntent().getBooleanExtra("grant", false)) flags |= View.DRAG_FLAG_GLOBAL_URI_READ;
            return source.startDragAndDrop(clip, new View.DragShadowBuilder(source), null, flags);
        });
        source.setOnDragListener((v, event) -> {
            if (event.getAction() == DragEvent.ACTION_DRAG_ENDED) finish();
            return true;
        });
        setContentView(source);
        source.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                if (source.getWidth() == 0 || source.getHeight() == 0) return;
                source.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                int[] xy = new int[2]; source.getLocationOnScreen(xy);
                sendBroadcast(new Intent(READY).setPackage("com.zentrosein.ohmymeme.archive")
                    .putExtra("x", xy[0] + source.getWidth() / 2).putExtra("y", xy[1] + source.getHeight() / 2));
            }
        });
        timer.postDelayed(this::finish, 15000);
    }
    @Override public void onDestroy() { timer.removeCallbacksAndMessages(null); super.onDestroy(); }
}

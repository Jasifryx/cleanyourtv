package io.github.jasifryx.sketchbook;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Her drawings full screen, nothing else on screen: newest first, Left and Right go through older ones.
 * Setup, once, over ADB (never committed):
 * {@code am start -n io.github.jasifryx.sketchbook/.SketchActivity --es url https://... --es key <view key>}
 */
public final class SketchActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ImageView image;
    private JSONArray list;
    private int index;
    private int loadSeq;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setup(getIntent());
        image = new ImageView(this);
        image.setBackgroundColor(Color.BLACK);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        setContentView(image);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setup(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        index = 0;
        Bitmap b = BitmapFactory.decodeFile(Sync.latestFile(this).getPath());
        if (b != null) image.setImageBitmap(b);
        new Thread(() -> {
            boolean fresh = Sync.run(getApplicationContext());
            JSONArray l = Sync.list(getApplicationContext());
            ui.post(() -> {
                if (isFinishing()) return;
                if (l != null) list = l;
                if (index == 0 && (fresh || b == null)) show(0);
            });
        }).start();
    }

    private void setup(Intent i) {
        String url = i.getStringExtra("url"), key = i.getStringExtra("key");
        if (url == null && key == null) return;
        SharedPreferences.Editor e = Sync.cfg(this).edit();
        if (url != null) {
            url = url.trim();
            while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
            if (!url.startsWith("https://")) return;
            e.putString("url", url);
        }
        if (key != null) e.putString("key", key.trim());
        e.commit();
        PollJob.schedule(this);
        Toast.makeText(this, "Sketchbook is set up", Toast.LENGTH_SHORT).show();
    }

    private void show(int i) {
        if (list == null || list.length() == 0) return;
        index = Math.max(0, Math.min(list.length() - 1, i));
        JSONObject d = list.optJSONObject(index);
        if (d == null) return;
        String id = d.optString("id");
        int seq = ++loadSeq;
        new Thread(() -> {
            byte[] bytes = Sync.image(getApplicationContext(), id);
            Bitmap b = bytes == null ? null : BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            ui.post(() -> {
                if (seq == loadSeq && !isFinishing() && b != null) image.setImageBitmap(b);
            });
        }).start();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { show(index + 1); return true; }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { show(index - 1); return true; }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
    }
}

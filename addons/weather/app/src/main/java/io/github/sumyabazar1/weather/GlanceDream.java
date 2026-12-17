package io.github.sumyabazar1.weather;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.service.dreams.DreamService;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * A minimal screensaver: the Photo Prints album as the backdrop, and in the bottom-left corner the time, the date
 * and one quiet line each for what is playing, the weather and chess.com ratings. The chess.com name is set once
 * over ADB: am start -n io.github.sumyabazar1.weather/.WeatherActivity --es chess NAME
 * Against burn-in the photo changes every minute and the text block shifts a few pixels every five minutes,
 * always inside the screen's safe margins.
 */
public final class GlanceDream extends DreamService {
    private static final long SHIFT_MS = 5 * 60_000L, PHOTO_MS = 60_000L, MEDIA_MS = 5_000L, FETCH_MS = 30 * 60_000L;
    private static final int SHIFT = 6, DIM = 0xCCFFFFFF;
    private static final Uri PHOTOS = Uri.parse("content://io.github.shivamsingh262.photoprints.photos");

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final List<String> photos = new ArrayList<>();
    private int photoAt;
    private FrameLayout root, photoLayer;
    private ImageView back, front;
    private LinearLayout block;
    private TextView music, weather, chess;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        root = new FrameLayout(this);
        root.setBackground(Forecast.backdrop(2, false));
        back = photoView();
        front = photoView();
        photoLayer = new FrameLayout(this);
        photoLayer.addView(back);
        photoLayer.addView(front);
        root.addView(photoLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] {0xB3000000, 0x00000000}));
        root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        style(time, 64, 0xFFFFFFFF);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE, d MMMM");
        date.setFormat24Hour("EEEE, d MMMM");
        style(date, 18, DIM);
        block.addView(time);
        block.addView(date);
        music = line();
        weather = line();
        chess = line();
        block.addView(music);
        block.addView(weather);
        block.addView(chess);
        int margin = dp(56);   // inside the TV's overscan-safe area
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        lp.setMargins(margin, margin, margin, margin);
        root.addView(block, lp);
        setContentView(root);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        main.post(media);
        main.post(fetch);
        main.post(photo);
        main.postDelayed(shift, SHIFT_MS);
    }

    @Override
    public void onDreamingStopped() {
        main.removeCallbacksAndMessages(null);
        super.onDreamingStopped();
    }

    /** A few pixels from the home spot, never more, so the corner text never sits on the same pixels for long. */
    private final Runnable shift = new Runnable() {
        @Override public void run() {
            block.setTranslationX(dp(random.nextInt(2 * SHIFT + 1) - SHIFT));
            block.setTranslationY(dp(random.nextInt(2 * SHIFT + 1) - SHIFT));
            main.postDelayed(this, SHIFT_MS);
        }
    };

    private final Runnable media = new Runnable() {
        @Override public void run() {
            showPlaying();
            main.postDelayed(this, MEDIA_MS);
        }
    };

    private final Runnable fetch = new Runnable() {
        @Override public void run() {
            new Thread(GlanceDream.this::load).start();
            main.postDelayed(this, FETCH_MS);
        }
    };

    private final Runnable photo = new Runnable() {
        @Override public void run() {
            int w = root.getWidth() > 0 ? root.getWidth() : 1920, h = root.getHeight() > 0 ? root.getHeight() : 1080;
            new Thread(() -> {
                Bitmap b = nextPhoto(w, h);
                if (b != null) main.post(() -> show(b));
            }).start();
            main.postDelayed(this, PHOTO_MS);
        }
    };

    private void show(Bitmap b) {
        ImageView old = front;
        front = back;
        back = old;
        front.setImageBitmap(b);
        front.setAlpha(0f);
        front.bringToFront();   // inside the photo layer only: the shade and the text stay above it
        front.animate().alpha(1f).setDuration(2_000).start();
    }

    /** The next photo from Photo Prints, scaled down near the screen size; null without the add-on or photos. */
    private Bitmap nextPhoto(int w, int h) {
        try {
            if (photoAt >= photos.size()) {
                photos.clear();
                photoAt = 0;
                try (Cursor c = getContentResolver().query(PHOTOS, null, null, null, null)) {
                    while (c != null && c.moveToNext()) photos.add(c.getString(0));
                }
                Collections.shuffle(photos, random);
                if (photos.isEmpty()) return null;
            }
            Uri uri = PHOTOS.buildUpon().appendPath(photos.get(photoAt++)).build();
            BitmapFactory.Options o = new BitmapFactory.Options();
            try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "r")) {
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFileDescriptor(pfd.getFileDescriptor(), null, o);
            }
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= w && o.outHeight / (o.inSampleSize * 2) >= h) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "r")) {
                return BitmapFactory.decodeFileDescriptor(pfd.getFileDescriptor(), null, o);
            }
        } catch (Exception noPhotos) {
            return null;
        }
    }

    private void showPlaying() {
        try {
            MediaSessionManager msm = getSystemService(MediaSessionManager.class);
            for (MediaController mc : msm.getActiveSessions(new ComponentName(this, MediaWatcher.class))) {
                PlaybackState st = mc.getPlaybackState();
                MediaMetadata md = mc.getMetadata();
                if (st == null || st.getState() != PlaybackState.STATE_PLAYING || md == null) continue;
                String title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                if (title == null || title.isEmpty()) continue;
                String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                set(music, "\u266A  " + title + (artist == null || artist.isEmpty() ? "" : "  \u00B7  " + artist));
                return;
            }
        } catch (SecurityException listenerOff) {
            // The MediaWatcher listener is not allowed: no music line.
        }
        set(music, "");
    }

    /** Weather and chess off the main thread; each line keeps its last value when a read fails. */
    private void load() {
        SharedPreferences prefs = getSharedPreferences("place", Context.MODE_PRIVATE);
        String name = prefs.getString("name", "");
        if (!name.isEmpty()) {
            try {
                Forecast.Report r = Forecast.fetch(Double.longBitsToDouble(prefs.getLong("lat", 0)),
                        Double.longBitsToDouble(prefs.getLong("lon", 0)), Forecast.MIN_DAYS);
                boolean f = getSharedPreferences("options", Context.MODE_PRIVATE).getBoolean("fahrenheit",
                        "f".equalsIgnoreCase(getString(R.string.temperature_unit).trim()));
                String line = Forecast.degrees(r.tempC, f) + "\u00B0  " + getString(Forecast.sky(r.code, r.day))
                        + "  \u00B7  " + name;
                main.post(() -> set(weather, line));
            } catch (Exception offline) {
                // Try again at the next fetch.
            }
        }
        String user = getSharedPreferences("options", Context.MODE_PRIVATE).getString("chess", "");
        if (!user.isEmpty()) {
            try {
                String line = chessLine(get("https://api.chess.com/pub/player/" + user + "/stats"));
                if (!line.isEmpty()) main.post(() -> set(chess, "\u265E  " + line));
            } catch (Exception offline) {
                // Try again at the next fetch.
            }
        }
    }

    /** "Rapid 676 · Blitz 824 · Bullet 626", for the time controls played. */
    static String chessLine(JSONObject stats) {
        StringBuilder out = new StringBuilder();
        String[][] kinds = {{"chess_rapid", "Rapid"}, {"chess_blitz", "Blitz"}, {"chess_bullet", "Bullet"}};
        for (String[] k : kinds) {
            JSONObject o = stats.optJSONObject(k[0]);
            if (o == null || o.optJSONObject("last") == null) continue;
            if (out.length() > 0) out.append("  ·  ");
            out.append(k[1]).append(' ').append(o.optJSONObject("last").optInt("rating"));
        }
        return out.toString();
    }

    private static JSONObject get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(8_000);
        c.setRequestProperty("User-Agent", "CleanYourTV-Weather-screensaver");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            c.disconnect();
        }
    }

    // ---- views -------------------------------------------------------------------------------------

    private ImageView photoView() {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return v;
    }

    private TextView line() {
        TextView t = new TextView(this);
        style(t, 16, DIM);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMaxWidth(dp(560));
        t.setPadding(0, dp(4), 0, 0);
        t.setVisibility(View.GONE);
        return t;
    }

    private static void set(TextView t, String text) {
        t.setText(text);
        t.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void style(TextView t, int size, int colour) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit());
        t.setTextColor(colour);
        t.setShadowLayer(dp(6), 0, dp(1), 0x99000000);
    }

    /** Sizes in 1/1280 of the screen width, the same on any density. */
    private int dp(int v) {
        return Math.round(v * unit());
    }

    private float unit() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        return Math.max(m.widthPixels, m.heightPixels) / 1280f;
    }
}

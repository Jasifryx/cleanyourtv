package io.github.sumyabazar1.weather;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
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
import java.util.Random;

/**
 * A screensaver in the Glass look: the time and date, what is playing, the weather for the city chosen in the
 * app and chess.com ratings. The chess.com name is set once over ADB:
 * am start -n io.github.sumyabazar1.weather/.WeatherActivity --es chess NAME
 * The whole block drifts to a new spot every minute and the backdrop follows the sky, so nothing sits still.
 */
public final class GlanceDream extends DreamService {
    private static final long DRIFT_MS = 60_000L, MEDIA_MS = 5_000L, FETCH_MS = 30 * 60_000L;
    private static final int GLASS = 0x1FFFFFFF, EDGE = 0x33FFFFFF, DIM = 0xB3FFFFFF;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private FrameLayout root;
    private LinearLayout block, music, weather, chess;
    private ImageView art;
    private TextView songTitle, songArtist, temp, sky, place, chessLines;
    private volatile boolean running;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        root = new FrameLayout(this);
        root.setBackground(Forecast.backdrop(2, false));
        block = column(Gravity.CENTER_HORIZONTAL);

        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        style(time, 120, 0xFFFFFFFF, Typeface.create("sans-serif-thin", Typeface.NORMAL));
        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE, d MMMM");
        date.setFormat24Hour("EEEE, d MMMM");
        style(date, 26, DIM, null);
        block.addView(time);
        block.addView(date);

        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        cards.setPadding(0, dp(32), 0, 0);

        music = card();
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        art.setBackground(glass(dp(12)));
        row.addView(art, new LinearLayout.LayoutParams(dp(84), dp(84)));
        LinearLayout words = column(Gravity.START);
        words.setPadding(dp(16), 0, 0, 0);
        TextView label = text(14, 0xFF1ED760);
        label.setText("NOW PLAYING");
        songTitle = text(24, 0xFFFFFFFF);
        songTitle.setMaxWidth(dp(300));
        songTitle.setSingleLine(true);
        songTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        songArtist = text(18, DIM);
        songArtist.setMaxWidth(dp(300));
        songArtist.setSingleLine(true);
        songArtist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(label);
        words.addView(songTitle);
        words.addView(songArtist);
        row.addView(words);
        music.addView(row);

        weather = card();
        place = text(14, 0xFF5AB4F0);
        temp = text(44, 0xFFFFFFFF);
        sky = text(18, DIM);
        weather.addView(place);
        weather.addView(temp);
        weather.addView(sky);

        chess = card();
        TextView chessLabel = text(14, 0xFF81B64C);
        chessLabel.setText("CHESS.COM");
        chessLines = text(18, 0xFFFFFFFF);
        chessLines.setLineSpacing(dp(4), 1f);
        chess.addView(chessLabel);
        chess.addView(chessLines);

        for (View v : new View[] {music, weather, chess}) {
            v.setVisibility(View.GONE);
            cards.addView(v);
        }
        block.addView(cards);
        root.addView(block, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        running = true;
        main.post(drift);
        main.post(media);
        main.post(fetch);
    }

    @Override
    public void onDreamingStopped() {
        running = false;
        main.removeCallbacksAndMessages(null);
        super.onDreamingStopped();
    }

    /** Glide to a random spot inside the free space, slowly, so no pixel holds the same text for long. */
    private final Runnable drift = new Runnable() {
        @Override public void run() {
            float freeX = Math.max(0, root.getWidth() - block.getWidth()) / 2f;
            float freeY = Math.max(0, root.getHeight() - block.getHeight()) / 2f;
            block.animate().translationX((random.nextFloat() * 2 - 1) * freeX)
                    .translationY((random.nextFloat() * 2 - 1) * freeY)
                    .setDuration(DRIFT_MS / 2).setInterpolator(new AccelerateDecelerateInterpolator()).start();
            main.postDelayed(this, DRIFT_MS);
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
                if (artist == null || artist.isEmpty()) artist = appName(mc.getPackageName());
                Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
                songTitle.setText(title);
                songArtist.setText(artist);
                art.setImageBitmap(b);
                art.setVisibility(b == null ? View.GONE : View.VISIBLE);
                music.setVisibility(View.VISIBLE);
                return;
            }
        } catch (SecurityException listenerOff) {
            // The MediaWatcher listener is not allowed: no music card.
        }
        music.setVisibility(View.GONE);
    }

    private String appName(String pkg) {
        try {
            return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Weather and chess off the main thread; each card keeps its last values when a read fails. */
    private void load() {
        SharedPreferences prefs = getSharedPreferences("place", Context.MODE_PRIVATE);
        String name = prefs.getString("name", "");
        if (!name.isEmpty()) {
            try {
                Forecast.Report r = Forecast.fetch(Double.longBitsToDouble(prefs.getLong("lat", 0)),
                        Double.longBitsToDouble(prefs.getLong("lon", 0)), Forecast.MIN_DAYS);
                boolean f = getSharedPreferences("options", Context.MODE_PRIVATE).getBoolean("fahrenheit",
                        "f".equalsIgnoreCase(getString(R.string.temperature_unit).trim()));
                String hiLo = r.days.isEmpty() ? "" : "  ·  Tomorrow " + Forecast.degrees(r.days.get(0).maxC, f)
                        + "° / " + Forecast.degrees(r.days.get(0).minC, f) + "°";
                String skyText = getString(Forecast.sky(r.code, r.day)) + hiLo;
                main.post(() -> {
                    root.setBackground(Forecast.backdrop(r.code, r.day));
                    place.setText(name.toUpperCase());
                    temp.setText(Forecast.degrees(r.tempC, f) + "°");
                    sky.setText(skyText);
                    weather.setVisibility(View.VISIBLE);
                });
            } catch (Exception offline) {
                // Try again at the next fetch.
            }
        }
        String user = getSharedPreferences("options", Context.MODE_PRIVATE).getString("chess", "");
        if (!user.isEmpty()) {
            try {
                String lines = chessLines(get("https://api.chess.com/pub/player/" + user + "/stats"));
                if (!lines.isEmpty()) main.post(() -> {
                    chessLines.setText(lines);
                    chess.setVisibility(View.VISIBLE);
                });
            } catch (Exception offline) {
                // Try again at the next fetch.
            }
        }
    }

    /** "Rapid 676  18-11-1" per time control played, then the best puzzle rating. */
    static String chessLines(JSONObject stats) {
        StringBuilder out = new StringBuilder();
        String[][] kinds = {{"chess_rapid", "Rapid"}, {"chess_blitz", "Blitz"}, {"chess_bullet", "Bullet"},
                {"chess_daily", "Daily"}};
        for (String[] k : kinds) {
            JSONObject o = stats.optJSONObject(k[0]);
            if (o == null || o.optJSONObject("last") == null) continue;
            JSONObject rec = o.optJSONObject("record");
            if (out.length() > 0) out.append('\n');
            out.append(k[1]).append("  ").append(o.optJSONObject("last").optInt("rating"));
            if (rec != null) out.append("   ").append(rec.optInt("win")).append('-').append(rec.optInt("loss"))
                    .append('-').append(rec.optInt("draw"));
        }
        JSONObject tactics = stats.optJSONObject("tactics");
        if (tactics != null && tactics.optJSONObject("highest") != null) {
            if (out.length() > 0) out.append('\n');
            out.append("Puzzles  ").append(tactics.optJSONObject("highest").optInt("rating"));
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

    // ---- Glass pieces ------------------------------------------------------------------------------

    private LinearLayout card() {
        LinearLayout c = column(Gravity.START);
        c.setBackground(glass(dp(24)));
        c.setPadding(dp(24), dp(20), dp(24), dp(20));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins(dp(10), 0, dp(10), 0);
        c.setLayoutParams(lp);
        return c;
    }

    private GradientDrawable glass(int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(GLASS);
        g.setStroke(dp(1), EDGE);
        g.setCornerRadius(radius);
        return g;
    }

    private LinearLayout column(int gravity) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(gravity);
        return l;
    }

    private TextView text(int sp, int colour) {
        TextView t = new TextView(this);
        style(t, sp, colour, null);
        return t;
    }

    private static void style(TextView t, int sp, int colour, Typeface face) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        if (face != null) t.setTypeface(face);
        t.setShadowLayer(8, 0, 2, 0x66000000);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}

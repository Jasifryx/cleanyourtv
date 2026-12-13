package io.github.jasifryx.nightmode;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final String TAG = "NightMode";
    static final String ENABLED = "enabled";
    static final String HOST = "display_host";
    static final String SET_ID = "set_id";
    static final String NIGHT_START = "night_start";   // minutes after midnight
    static final String DAY_START = "day_start";       // earliest the morning settings come back
    static final String NIGHT_PICTURE = "night_picture"; // LG "dx" data, e.g. 05; empty = leave the picture alone
    static final String DAY_PICTURE = "day_picture";
    static final String NIGHT_VOLUME = "night_volume";
    static final String DAY_VOLUME = "day_volume";
    static final String APPLIED = "applied";           // "night", "day" or ""
    static final String LAST = "last_result";

    private Prefs() {}

    static SharedPreferences of(Context c) {
        return c.getSharedPreferences("night_mode", Context.MODE_PRIVATE);
    }

    static boolean enabled(SharedPreferences p) { return p.getBoolean(ENABLED, true); }
    static String host(SharedPreferences p) { return p.getString(HOST, ""); }
    static String setId(SharedPreferences p) { return p.getString(SET_ID, "01"); }
    static int nightStart(SharedPreferences p) { return p.getInt(NIGHT_START, 21 * 60 + 30); }
    static int dayStart(SharedPreferences p) { return p.getInt(DAY_START, 4 * 60); }
    static String picture(SharedPreferences p, boolean night) {
        return p.getString(night ? NIGHT_PICTURE : DAY_PICTURE, "");
    }
    static int volume(SharedPreferences p, boolean night) {
        return p.getInt(night ? NIGHT_VOLUME : DAY_VOLUME, night ? 6 : 50);
    }

    /** True between night start and the morning time (the window may run past midnight). */
    static boolean isNight(int minute, int nightStart, int dayStart) {
        if (nightStart == dayStart) return false;
        if (nightStart < dayStart) return minute >= nightStart && minute < dayStart;
        return minute >= nightStart || minute < dayStart;
    }

    static String clock(int minutes) {
        int h = minutes / 60, m = minutes % 60;
        return String.format("%d:%02d %s", h % 12 == 0 ? 12 : h % 12, m, h < 12 ? "AM" : "PM");
    }
}

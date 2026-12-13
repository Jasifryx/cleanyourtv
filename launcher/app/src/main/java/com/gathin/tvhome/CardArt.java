package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;

import java.io.InputStream;

/**
 * Live artwork for a module card (this fork's addition to docs/specs/card.md): the card's activity names a
 * content provider of its own package in a {@code com.gathin.tvhome.card_art} meta-data string, and the card
 * shows {@code content://<authority>/art} in place of its banner. The provider calls notifyChange on that URI
 * when the picture changes; MainActivity watches it and swaps the tile's artwork. Anything wrong (no provider,
 * another package's provider, an image that is not banner shaped) falls back to the app's banner.
 */
final class CardArt {
    static final String META_DATA = "com.gathin.tvhome.card_art";
    private static final int MAX_WIDTH = 960;

    private CardArt() {}

    /** The art URI a card declares, or null. Only a provider of the card's own package counts. */
    static Uri uri(PackageManager pm, ComponentName component) {
        try {
            ActivityInfo ai = pm.getActivityInfo(component, PackageManager.GET_META_DATA);
            Bundle md = ai.metaData;
            String authority = md != null ? md.getString(META_DATA) : null;
            if (authority == null || authority.isEmpty()) return null;
            ProviderInfo provider = pm.resolveContentProvider(authority, 0);
            if (provider == null || !component.getPackageName().equals(provider.packageName)) return null;
            return Uri.parse("content://" + authority + "/art");
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    /** The picture at {@code uri}, at most MAX_WIDTH wide, or null when there is none yet or it can't be read. */
    static Drawable load(Context ctx, Uri uri) {
        if (uri == null) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || !AppAdapter.isBannerShaped(bounds.outWidth, bounds.outHeight)) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 1;
            while (bounds.outWidth / (opts.inSampleSize * 2) >= MAX_WIDTH) opts.inSampleSize *= 2;
            Bitmap bmp;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            return bmp != null ? new BitmapDrawable(ctx.getResources(), bmp) : null;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }
}

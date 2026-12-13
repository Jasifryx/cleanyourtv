package io.github.jasifryx.phoneremote;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import java.io.ByteArrayOutputStream;

/** The phone home-screen icon, drawn once: a blue tile with a white d-pad ring. */
final class Icon {
    private Icon() {}

    static byte[] png(int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.rgb(11, 16, 32));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.rgb(91, 124, 255));
        float r = size * 0.32f;
        c.drawCircle(size / 2f, size / 2f, r, p);
        p.setColor(Color.WHITE);
        c.drawCircle(size / 2f, size / 2f, r * 0.45f, p);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        b.recycle();
        return out.toByteArray();
    }
}

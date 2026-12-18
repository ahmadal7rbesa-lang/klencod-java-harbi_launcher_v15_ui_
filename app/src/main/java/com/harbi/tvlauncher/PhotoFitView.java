package com.harbi.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.io.File;

/**
 * Shows a user photo without cropping people's faces (v10).
 *
 * Default "fit" mode: the whole photo is drawn inside the screen keeping
 * its exact aspect ratio (portrait phone photos included), and the empty
 * space around it is filled with a heavily blurred, dimmed copy of the
 * same photo over navy — never black bars, never a crop, never a stretch.
 *
 * Optional "fill" mode (settings, off by default) keeps the old behaviour:
 * the photo covers the whole screen and the overflow is cropped.
 */
public class PhotoFitView extends View {

    /** Pref: false (default) = whole photo; true = fill screen with crop. */
    static final String PREF_FILL = "photo_fill_screen";

    private final Paint paint = new Paint(
            Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint overlay = new Paint();
    private Bitmap bitmap;
    private Bitmap blurBitmap;
    private boolean fill;

    public PhotoFitView(Context ctx) {
        super(ctx);
        setFocusable(false);
        SharedPreferences prefs = ctx.getSharedPreferences(
                MainActivity.PREFS, Context.MODE_PRIVATE);
        fill = prefs.getBoolean(PREF_FILL, false);
    }

    public void setBitmap(Bitmap bmp) {
        bitmap = bmp;
        blurBitmap = null;
        if (bmp != null && bmp.getWidth() > 0 && bmp.getHeight() > 0) {
            // Tiny copy; drawn scaled up with bilinear filtering it becomes
            // a soft blur of the same photo (works on Android 9, no
            // RenderEffect needed).
            int w = 24;
            int h = Math.max(1, Math.round(24f * bmp.getHeight() / bmp.getWidth()));
            try {
                blurBitmap = Bitmap.createScaledBitmap(bmp, w, h, true);
            } catch (Exception ignored) {
                blurBitmap = null;
            }
        }
        invalidate();
    }

    public void setFill(boolean fill) {
        this.fill = fill;
        invalidate();
    }

    /** Decodes a photo file downsampled to at most maxDim on either side,
     *  keeping the original aspect ratio. */
    static Bitmap decode(File f, int maxDim) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        canvas.drawColor(0xFF050B18);
        if (bitmap == null) return;
        if (fill) {
            drawCover(canvas, bitmap, w, h);
            return;
        }
        // Blurred backdrop of the same photo filling the empty space.
        if (blurBitmap != null) {
            drawCover(canvas, blurBitmap, w, h);
            overlay.setColor(0x73050B18);
            canvas.drawRect(0, 0, w, h, overlay);
        }
        // The whole photo, exact aspect ratio, centred, nothing cropped.
        float scale = Math.min((float) w / bitmap.getWidth(),
                (float) h / bitmap.getHeight());
        float dw = bitmap.getWidth() * scale;
        float dh = bitmap.getHeight() * scale;
        RectF dst = new RectF((w - dw) / 2f, (h - dh) / 2f,
                (w + dw) / 2f, (h + dh) / 2f);
        canvas.drawBitmap(bitmap, null, dst, paint);
    }

    /** Draws bmp covering w x h (overflow cropped) — backdrop / fill mode. */
    private void drawCover(Canvas canvas, Bitmap bmp, int w, int h) {
        float scale = Math.max((float) w / bmp.getWidth(),
                (float) h / bmp.getHeight());
        float dw = bmp.getWidth() * scale;
        float dh = bmp.getHeight() * scale;
        RectF dst = new RectF((w - dw) / 2f, (h - dh) / 2f,
                (w + dw) / 2f, (h + dh) / 2f);
        canvas.drawBitmap(bmp, null, dst, paint);
    }
}

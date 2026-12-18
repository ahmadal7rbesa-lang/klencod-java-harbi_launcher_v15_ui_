package com.harbi.tvlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/**
 * Built-in home background approximating the approved design picture:
 * navy desert night, stars and a milky-way band, crescent moon, distant
 * mosque with two minarets and warm windows, palm silhouettes, rocky
 * edges and layered dunes. Drawn in code (no image asset), so it stays
 * light and scales to any TV. It approximates the rendered picture; it
 * is not a copy of it. A user-chosen wallpaper replaces it entirely.
 */
public class DesertNightView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public DesertNightView(Context ctx) {
        super(ctx);
        setFocusable(false);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        // Sky.
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFF02081A, 0xFF06142E, 0xFF0B1F3D, 0xFF13263F},
                new float[]{0f, 0.38f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        // Milky-way band: soft overlapping glows on a diagonal.
        Random rnd = new Random(7);
        for (int i = 0; i < 46; i++) {
            float t = i / 45f;
            float cx = w * (0.30f + 0.42f * t) + (rnd.nextFloat() - 0.5f) * w * 0.10f;
            float cy = h * (0.02f + 0.40f * t) + (rnd.nextFloat() - 0.5f) * h * 0.08f;
            float r = w * (0.05f + rnd.nextFloat() * 0.07f);
            paint.setShader(new RadialGradient(cx, cy, r,
                    new int[]{0x1E9DB8E8, 0x00000000}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r, paint);
        }
        paint.setShader(null);

        // Stars.
        rnd = new Random(42);
        for (int i = 0; i < 260; i++) {
            float sx = rnd.nextFloat() * w;
            float sy = rnd.nextFloat() * h * 0.58f;
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(50 + rnd.nextInt(190));
            float r = dp(0.6f) + rnd.nextFloat() * dp(0.9f);
            canvas.drawCircle(sx, sy, r, paint);
            if (rnd.nextInt(24) == 0) { // a few sparkles
                paint.setAlpha(150);
                paint.setStrokeWidth(dp(0.7f));
                paint.setStyle(Paint.Style.STROKE);
                float s = dp(4);
                canvas.drawLine(sx - s, sy, sx + s, sy, paint);
                canvas.drawLine(sx, sy - s, sx, sy + s, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
        paint.setAlpha(255);

        // Crescent moon, right of centre like the picture.
        float mx = w * 0.715f, my = h * 0.135f, mr = dp(17);
        paint.setShader(new RadialGradient(mx, my, mr * 3.2f,
                new int[]{0x33F3D9A4, 0x00000000}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(mx, my, mr * 3.2f, paint);
        paint.setShader(null);
        paint.setColor(0xFFF3D9A4);
        canvas.drawCircle(mx, my, mr, paint);
        paint.setColor(0xFF081831);
        canvas.drawCircle(mx + mr * 0.55f, my - mr * 0.38f, mr * 0.88f, paint);

        // Distant rocky edges (right cliff, left rocks).
        paint.setColor(0xFF0A1526);
        Path rock = new Path();
        rock.moveTo(w, h * 0.30f);
        rock.lineTo(w * 0.955f, h * 0.36f);
        rock.lineTo(w * 0.975f, h * 0.46f);
        rock.lineTo(w * 0.94f, h * 0.58f);
        rock.lineTo(w * 0.965f, h * 0.72f);
        rock.lineTo(w, h * 0.78f);
        rock.close();
        canvas.drawPath(rock, paint);
        rock.reset();
        rock.moveTo(0, h * 0.52f);
        rock.lineTo(w * 0.035f, h * 0.58f);
        rock.lineTo(w * 0.02f, h * 0.72f);
        rock.lineTo(0, h * 0.80f);
        rock.close();
        canvas.drawPath(rock, paint);

        // Far dune ridge behind the mosque.
        dune(canvas, w, h, 0.52f, 0xFF16263F, 0x00000000);

        drawMosque(canvas, w, h);
        drawPalm(canvas, w * 0.085f, h * 0.60f, dp(46));
        drawPalm(canvas, w * 0.135f, h * 0.62f, dp(34));
        drawPalm(canvas, w * 0.895f, h * 0.66f, dp(30));

        // Layered dunes with warm crest light.
        dune(canvas, w, h, 0.62f, 0xFF1C2A3E, 0x66C9974F);
        dune(canvas, w, h, 0.74f, 0xFF241F2B, 0x80D9A95C);
        dune(canvas, w, h, 0.87f, 0xFF17131F, 0x99E0B06A);

        // Sparse shrubs: small dark tufts on the near dunes.
        rnd = new Random(99);
        paint.setColor(0xFF0B0F16);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.4f));
        for (int i = 0; i < 26; i++) {
            float sx = rnd.nextFloat() * w;
            float sy = h * (0.70f + rnd.nextFloat() * 0.27f);
            float s = dp(5) + rnd.nextFloat() * dp(7);
            for (int b = -2; b <= 2; b++) {
                canvas.drawLine(sx, sy, sx + b * s * 0.45f, sy - s, paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);

        // Gentle darkening top and bottom so header/footer text stays readable.
        paint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0x59020818, 0x00020818, 0x00020818, 0x66020818},
                new float[]{0f, 0.22f, 0.78f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
    }

    /** One dune layer whose crest sits near {@code base} of the height. */
    private void dune(Canvas canvas, int w, int h, float base, int fill, int crest) {
        Path p = new Path();
        p.moveTo(0, h);
        p.lineTo(0, h * (base + 0.06f));
        p.cubicTo(w * 0.18f, h * (base - 0.05f), w * 0.34f, h * (base + 0.07f),
                w * 0.52f, h * (base + 0.01f));
        p.cubicTo(w * 0.70f, h * (base - 0.05f), w * 0.86f, h * (base + 0.06f),
                w, h * (base + 0.02f));
        p.lineTo(w, h);
        p.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        canvas.drawPath(p, paint);
        if (crest != 0) {
            Path c = new Path();
            c.moveTo(0, h * (base + 0.06f));
            c.cubicTo(w * 0.18f, h * (base - 0.05f), w * 0.34f, h * (base + 0.07f),
                    w * 0.52f, h * (base + 0.01f));
            c.cubicTo(w * 0.70f, h * (base - 0.05f), w * 0.86f, h * (base + 0.06f),
                    w, h * (base + 0.02f));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(crest);
            canvas.drawPath(c, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    /** Distant mosque silhouette with lit windows, centre-left. */
    private void drawMosque(Canvas canvas, int w, int h) {
        float ground = h * 0.60f;
        float cx = w * 0.255f;
        float bw = w * 0.115f;          // main block width
        float bh = h * 0.085f;          // main block height
        int silhouette = 0xFF0D1B30;
        int rim = 0xFF8A6A34;
        int window = 0xFFFFC978;

        // Minarets.
        float[] minaretX = {cx - bw * 0.72f, cx + bw * 0.72f};
        for (float x : minaretX) {
            float mw = dp(9);
            float top = ground - h * 0.235f;
            paint.setColor(silhouette);
            canvas.drawRect(x - mw / 2, top + dp(16), x + mw / 2, ground, paint);
            // Balcony.
            canvas.drawRect(x - mw * 0.95f, top + dp(30), x + mw * 0.95f, top + dp(36), paint);
            // Cap and spire.
            Path cap = new Path();
            cap.moveTo(x - mw * 0.8f, top + dp(16));
            cap.lineTo(x, top);
            cap.lineTo(x + mw * 0.8f, top + dp(16));
            cap.close();
            canvas.drawPath(cap, paint);
            paint.setColor(window);
            canvas.drawCircle(x, top - dp(3), dp(1.8f), paint);
            // Lit slits.
            for (int i = 0; i < 3; i++) {
                float wy = top + dp(48) + i * dp(26);
                if (wy < ground - dp(8)) {
                    canvas.drawRect(x - dp(1.6f), wy, x + dp(1.6f), wy + dp(7), paint);
                }
            }
            // Gold rim on the lit side.
            paint.setColor(rim);
            paint.setAlpha(160);
            canvas.drawRect(x + mw / 2 - dp(1.2f), top + dp(16), x + mw / 2, ground, paint);
            paint.setAlpha(255);
        }

        // Main block and dome.
        paint.setColor(silhouette);
        canvas.drawRect(cx - bw / 2, ground - bh, cx + bw / 2, ground, paint);
        float domeR = bw * 0.30f;
        RectF dome = new RectF(cx - domeR, ground - bh - domeR * 1.25f,
                cx + domeR, ground - bh + domeR * 0.55f);
        canvas.drawArc(dome, 180, 180, true, paint);
        paint.setColor(window);
        canvas.drawCircle(cx, ground - bh - domeR * 1.32f, dp(2), paint);
        // Arched lit windows.
        int cols = 5;
        for (int i = 0; i < cols; i++) {
            float wx = cx - bw / 2 + bw * (i + 0.5f) / cols;
            float ww = dp(5), wh = bh * 0.42f;
            float wy = ground - wh - dp(6);
            RectF arch = new RectF(wx - ww / 2, wy, wx + ww / 2, wy + ww);
            paint.setAlpha(235);
            canvas.drawArc(arch, 180, 180, true, paint);
            canvas.drawRect(wx - ww / 2, wy + ww / 2, wx + ww / 2, wy + wh, paint);
            paint.setAlpha(255);
        }
        // Warm glow spilling from the mosque.
        paint.setShader(new RadialGradient(cx, ground - bh * 0.5f, bw * 0.9f,
                new int[]{0x2AFFBE6E, 0x00000000}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, ground - bh * 0.5f, bw * 0.9f, paint);
        paint.setShader(null);
    }

    private void drawPalm(Canvas canvas, float x, float groundY, float height) {
        paint.setColor(0xFF081120);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3));
        Path trunk = new Path();
        trunk.moveTo(x, groundY);
        trunk.quadTo(x + height * 0.10f, groundY - height * 0.6f,
                x + height * 0.22f, groundY - height);
        canvas.drawPath(trunk, paint);
        float tx = x + height * 0.22f, ty = groundY - height;
        paint.setStrokeWidth(dp(2.2f));
        for (int i = 0; i < 7; i++) {
            double ang = Math.PI * (0.08 + i * 0.14);
            float ex = tx + (float) Math.cos(ang) * height * 0.55f;
            float ey = ty - (float) Math.sin(ang) * height * 0.34f + height * 0.16f;
            Path frond = new Path();
            frond.moveTo(tx, ty);
            frond.quadTo(tx + (ex - tx) * 0.6f, ty - height * 0.30f, ex, ey);
            canvas.drawPath(frond, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }
}

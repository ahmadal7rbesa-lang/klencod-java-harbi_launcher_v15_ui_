package com.harbi.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Screensaver shared by the DreamService and the in-launcher idle timer.
 * Three gold-bordered translucent bottom cards:
 * 1) Next prayer + remaining time
 * 2) Rotating dhikr + subtitle
 * 3) Clock + Hijri/Gregorian date
 */
public class ScreensaverView extends FrameLayout {

    private static final int GOLD = 0xFFD4AF37;
    private static final int GOLD_TEXT = 0xFFF5C15C;
    private static final int CARD_BG = 0xC40B1018;
    private static final int MUTED = 0xFFD1DAE8;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView clockView, dateView, nextView, remainingView, duaView, duaSubView;
    private int duaIndex;
    private final List<Integer> duaOrder = new ArrayList<>();
    private int duaPos;
    private Typeface ruqaa, ruqaaBold;
    private String[] times;
    private boolean running;
    private final List<File> saverImages = new ArrayList<>();
    private PhotoFitView imageViewA, imageViewB;
    private boolean showingA = true;
    private int saverIndex;

    public ScreensaverView(Context ctx) {
        super(ctx);
        setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        setBackgroundColor(0xFF050B18);

        try {
            ruqaa = Typeface.createFromAsset(ctx.getAssets(), "fonts/ArefRuqaa-Regular.ttf");
            ruqaaBold = Typeface.createFromAsset(ctx.getAssets(), "fonts/ArefRuqaa-Bold.ttf");
        } catch (Exception e) {
            ruqaa = Typeface.DEFAULT;
            ruqaaBold = Typeface.DEFAULT_BOLD;
        }

        SharedPreferences prefs0 = ctx.getSharedPreferences(
                MainActivity.PREFS, Context.MODE_PRIVATE);
        File saverDir = new File(ctx.getFilesDir(), "screensaver");
        File[] saverFiles = saverDir.listFiles((d, name) -> name.endsWith(".jpg"));
        if (saverFiles != null) {
            Arrays.sort(saverFiles, (a, b) -> a.getName().compareTo(b.getName()));
            Collections.addAll(saverImages, saverFiles);
        }

        if (!saverImages.isEmpty()) {
            saverIndex = Math.floorMod(prefs0.getInt("saver_next", 0), saverImages.size());
            prefs0.edit().putInt("saver_next", saverIndex + 1).apply();
            imageViewA = saverImageView(ctx, saverImages.get(saverIndex));
            imageViewB = saverImageView(ctx, null);
            imageViewB.setAlpha(0f);
            addView(imageViewA, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            addView(imageViewB, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            addView(new DesertNightView(ctx), new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        // Subtle bottom gradient scrim so cards stay crisp over bright areas
        View scrim = new View(ctx);
        scrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00050B18, 0x44050B18, 0xB8050B18}));
        LayoutParams scrimLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(210));
        scrimLp.gravity = Gravity.BOTTOM;
        addView(scrim, scrimLp);

        // 3 bottom cards row with TV overscan-safe margins
        LinearLayout cardsRow = new LinearLayout(ctx);
        cardsRow.setOrientation(LinearLayout.HORIZONTAL);
        cardsRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        cardsRow.setGravity(Gravity.CENTER_VERTICAL);
        cardsRow.setPadding(dp(36), dp(12), dp(36), dp(26));
        LayoutParams rowLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.gravity = Gravity.BOTTOM;
        addView(cardsRow, rowLp);

        // Card 1 (Right in RTL): Prayer + remaining
        LinearLayout prayerCard = createCard(ctx);
        prayerCard.setGravity(Gravity.CENTER);
        nextView = text("", 20, GOLD_TEXT, true);
        nextView.setTypeface(ruqaaBold);
        nextView.setGravity(Gravity.CENTER);
        remainingView = text("", 15, Color.WHITE, false);
        remainingView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams remLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        remLp.topMargin = dp(4);
        prayerCard.addView(nextView);
        prayerCard.addView(remainingView, remLp);

        LinearLayout.LayoutParams card1Lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        card1Lp.setMarginEnd(dp(14));
        cardsRow.addView(prayerCard, card1Lp);

        // Card 2 (Center): Rotating dhikr
        LinearLayout duaCard = createCard(ctx);
        duaCard.setGravity(Gravity.CENTER);
        duaView = text("", 23, Color.WHITE, true);
        duaView.setTypeface(ruqaaBold);
        duaView.setGravity(Gravity.CENTER);
        duaView.setSingleLine(false);
        duaView.setMaxLines(2);
        duaSubView = text("ذكر يتغير دوريًا", 13, MUTED, false);
        duaSubView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        duaCard.addView(duaView);
        duaCard.addView(duaSubView, subLp);

        LinearLayout.LayoutParams card2Lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f);
        card2Lp.setMarginEnd(dp(14));
        cardsRow.addView(duaCard, card2Lp);

        // Card 3 (Left in RTL): Clock + Hijri/Gregorian date
        LinearLayout timeCard = createCard(ctx);
        timeCard.setGravity(Gravity.CENTER);
        clockView = text("", 28, Color.WHITE, true);
        clockView.setGravity(Gravity.CENTER);
        dateView = text("", 14, MUTED, false);
        dateView.setTypeface(ruqaa);
        dateView.setGravity(Gravity.CENTER);
        dateView.setSingleLine(false);
        dateView.setMaxLines(2);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dateLp.topMargin = dp(3);
        timeCard.addView(clockView);
        timeCard.addView(dateView, dateLp);

        LinearLayout.LayoutParams card3Lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cardsRow.addView(timeCard, card3Lp);

        shuffleDuas(-1);
        duaPos = 0;
        duaIndex = duaOrder.get(0);
        duaView.setText(Adhkar.ITEMS[duaIndex]);
    }

    private LinearLayout createCard(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(20), dp(14), dp(20), dp(14));

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(CARD_BG);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), GOLD);
        card.setBackground(bg);
        return card;
    }

    public void start() {
        if (running) return;
        running = true;
        loadPrayer();
        handler.post(tick);
        handler.postDelayed(duaTick, 25000);
        if (saverImages.size() > 1) handler.postDelayed(imageTick, 5 * 60_000L);
    }

    public void stop() {
        running = false;
        handler.removeCallbacksAndMessages(null);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private void loadPrayer() {
        SharedPreferences prefs = getContext()
                .getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
        PrayerTimes.load(getContext(), prefs.getInt("city", 0), prefs.getInt("method", 0),
                (t, fromCache) -> handler.post(() -> {
                    if (t != null) times = t;
                    updatePrayer();
                }));
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            updateClock();
            updatePrayer();
            handler.postDelayed(this, 15000);
        }
    };

    private final Runnable duaTick = new Runnable() {
        @Override public void run() {
            if (!running || duaView == null) return;
            duaView.animate().alpha(0f).setDuration(800).withEndAction(() -> {
                duaPos++;
                if (duaPos >= duaOrder.size()) {
                    shuffleDuas(duaIndex);
                    duaPos = 0;
                }
                duaIndex = duaOrder.get(duaPos);
                duaView.setText(Adhkar.ITEMS[duaIndex]);
                duaView.animate().alpha(1f).setDuration(800).start();
            }).start();
            handler.postDelayed(this, 25000);
        }
    };

    private void shuffleDuas(int avoidFirst) {
        duaOrder.clear();
        for (int i = 0; i < Adhkar.ITEMS.length; i++) duaOrder.add(i);
        Collections.shuffle(duaOrder);
        if (duaOrder.size() > 1 && duaOrder.get(0) == avoidFirst) {
            Collections.swap(duaOrder, 0, 1);
        }
    }

    private final Runnable imageTick = new Runnable() {
        @Override public void run() {
            if (!running || saverImages.size() < 2) return;
            saverIndex = (saverIndex + 1) % saverImages.size();
            PhotoFitView incoming = showingA ? imageViewB : imageViewA;
            PhotoFitView outgoing = showingA ? imageViewA : imageViewB;
            Bitmap bmp = PhotoFitView.decode(saverImages.get(saverIndex), 1920);
            if (bmp != null && incoming != null) {
                incoming.setBitmap(bmp);
                incoming.animate().alpha(1f).setDuration(2500).start();
                outgoing.animate().alpha(0f).setDuration(2500).start();
                showingA = !showingA;
            }
            handler.postDelayed(this, 5 * 60_000L);
        }
    };

    private PhotoFitView saverImageView(Context ctx, File f) {
        PhotoFitView img = new PhotoFitView(ctx);
        if (f != null) {
            Bitmap bmp = PhotoFitView.decode(f, 1920);
            if (bmp != null) img.setBitmap(bmp);
        }
        return img;
    }

    private void updateClock() {
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        clockView.setText(String.format(Locale.US, "%02d:%02d %s",
                h12, now.get(Calendar.MINUTE), h < 12 ? "ص" : "م"));
        String[] days = {"الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};
        String[] months = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
                "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};
        String gregorian = days[now.get(Calendar.DAY_OF_WEEK) - 1] + "، "
                + now.get(Calendar.DAY_OF_MONTH) + " " + months[now.get(Calendar.MONTH)]
                + " " + now.get(Calendar.YEAR) + " م";
        String hijri = hijriDate(now);
        dateView.setText(hijri == null ? gregorian : hijri + "  •  " + gregorian);
    }

    private String hijriDate(Calendar now) {
        if (Build.VERSION.SDK_INT < 26) return null;
        try {
            java.time.LocalDate date = java.time.LocalDate.of(
                    now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1,
                    now.get(Calendar.DAY_OF_MONTH));
            java.time.chrono.HijrahDate hijri = java.time.chrono.HijrahDate.from(date);
            String[] months = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر",
                    "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان",
                    "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};
            int m = hijri.get(java.time.temporal.ChronoField.MONTH_OF_YEAR);
            int d = hijri.get(java.time.temporal.ChronoField.DAY_OF_MONTH);
            int y = hijri.get(java.time.temporal.ChronoField.YEAR);
            return d + " " + months[Math.max(0, Math.min(11, m - 1))] + " " + y + " هـ";
        } catch (Exception e) {
            return null;
        }
    }

    private void updatePrayer() {
        if (times == null) {
            nextView.setText("مواقيت الصلاة غير متاحة حاليًا");
            remainingView.setText("");
            return;
        }
        int[] left = new int[1];
        int next = PrayerTimes.nextPrayer(times, left);
        nextView.setText("الصلاة القادمة: " + PrayerTimes.NAMES[next] + " "
                + PrayerTimes.format12(times[next]));
        remainingView.setText("المتبقي " + PrayerTimes.formatRemaining(left[0])
                .replaceFirst("^بعد ", ""));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
}

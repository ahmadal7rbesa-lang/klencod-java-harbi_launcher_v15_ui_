package com.harbi.tvlauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AlHarbi TV — private, lightweight Android TV launcher.
 * Local settings only: no store, no ads, no recommendations, no tracking.
 */
public class MainActivity extends Activity {

    static final String PREFS = "launcher_prefs";
    static final String CUSTOM_BG_FILE = "custom_bg.jpg";
    private static final int REQ_PICK_BG = 4101;
    private static final int REQ_PICK_SAVER = 4102;
    private static final int REQ_STORAGE = 4103;

    // Live instance so PhoneImageReceiver can refresh the UI after applying
    // an image pushed from the phone manager.
    private static java.lang.ref.WeakReference<MainActivity> liveInstance;
    private PhoneImageReceiver phoneImageReceiver;
    private static final int[] IDLE_MINUTES = {1, 2, 5, 10, 15};

    private static final int[] ACCENTS = {0xFFF5B82E, 0xFF2ECC71, 0xFF38BDF8, 0xFFA78BFA};
    private static final String[] ACCENT_NAMES = {"ذهبي", "أخضر", "سماوي", "بنفسجي"};
    private static final int[] BGS = {0xFF0A1428, 0xFF05070A, 0xFF071A12, 0xFF150A28};
    private static final String[] BG_NAMES = {"كحلي", "أسود", "أخضر داكن", "بنفسجي داكن"};

    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    // Remote long-press (v12): on the Mi Box, holding OK on a tile used to
    // open the system recents screen ("مسح الكل" unreachable) instead of
    // the app options. The stock View long-click depends on key repeats
    // that this remote/system combination does not deliver reliably, and
    // the system long-press gesture wins the race. So center-key presses
    // on tiles/rows are tracked here in dispatchKeyEvent: the whole
    // down/repeat/up sequence is consumed, a 400ms timer (before the
    // system long-press threshold) opens the options dialog, and a short
    // press performs the normal click on release. Tiles/rows carry their
    // options action as their View tag (a Runnable).
    private static final long LONG_PRESS_MS = 400;
    private View centerDownView;
    private boolean centerLongFired;
    private Runnable centerLongRunnable;
    // After options open from a held OK, the dialog must swallow the
    // matching key-up so it does not select the first option ("فتح").
    private boolean swallowCenterUpInDialog;

    private FrameLayout root;
    private TextView clockView, dateView, greetingView, wifiView;
    private ScreensaverView screensaverOverlay;
    private TextView nextPrayerBadge, prayerCityView;
    private final LinearLayout[] prayerBoxes = new LinearLayout[PrayerTimes.KEYS.length];
    private final TextView[] prayerNameViews = new TextView[PrayerTimes.KEYS.length];
    private final TextView[] prayerTimeViews = new TextView[PrayerTimes.KEYS.length];
    private final TextView[] prayerMarkViews = new TextView[PrayerTimes.KEYS.length];
    private final PrayerIconView[] prayerIconViews = new PrayerIconView[PrayerTimes.KEYS.length];
    private View settingsButton;
    private int settingsButtonId = View.generateViewId();
    private View wifiButton;
    private int wifiButtonId = View.generateViewId();
    private LinearLayout appsRow, favRow;
    private View firstAppCard, firstFavCard;
    private FrameLayout settingsOverlay;
    private FrameLayout manageOverlay;
    private ScrollView contentScroll;
    // App management (v6): hidden-apps / all-apps screen opened from settings.
    private boolean manageHiddenOnly;
    private String manageFocusKey; // pkg, or tab_hidden / tab_all / close
    private int manageFocusIndex;
    private final List<View> manageRowViews = new ArrayList<>();
    private final List<String> manageRowPkgs = new ArrayList<>();
    private View manageTabHidden, manageTabAll, manageClose;
    // Image galleries (v6): multiple wallpaper / screensaver photos.
    private FrameLayout imageOverlay;
    private boolean imageSaverMode;
    private String imageFocusKey;
    private int imageFocusIndex;
    private final List<View> imageRowViews = new ArrayList<>();
    private final List<String> imageRowNames = new ArrayList<>();
    private View imageClose;

    // Focus memory (v5): remember exactly where the remote cursor was so
    // rebuilding the rows after hide/show/favorite/reorder/delete/add, or
    // returning from a dialog, settings, or the system delete confirmation,
    // restores the same app (or the nearest one in the same row) instead of
    // jumping back to the start of the first row.
    private static final int FOCUS_CARD = 0, FOCUS_ADD_TILE = 1, FOCUS_GEAR = 2, FOCUS_WIFI = 3;
    private int mainFocusType = FOCUS_CARD;
    private String focusPkg;
    private boolean focusFavRow;
    private int focusIndex;
    private String pendingFocusPkg;
    private boolean pendingFocusFavRow;
    private final Map<String, View> appCards = new LinkedHashMap<>();
    private final Map<String, View> favCards = new LinkedHashMap<>();
    private final List<String> appsRowPkgs = new ArrayList<>();
    private final List<String> favRowPkgs = new ArrayList<>();
    private View addTileView;
    private final List<View> settingButtons = new ArrayList<>();
    private int nextSettingIndex;
    private int settingFocusIndex;
    private boolean screensaverFromSettings;

    private static final class AppEntry {
        String pkg;
        String label;
        android.graphics.drawable.Drawable icon;
        ComponentName component;
        boolean system;
    }

    private final List<AppEntry> allApps = new ArrayList<>();
    private String[] prayerTimes;

    private int accent() { return ACCENTS[prefs.getInt("accent", 0)]; }
    private int bg() { return BGS[prefs.getInt("bg", 0)]; }
    private int panel() { return 0xFF16233D; }
    private int muted() { return 0xFF9AA8C2; }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /** Tile size from screen width so about seven tiles span the row,
        like the approved design, on any TV resolution/density. */
    private int tileWidth() {
        float widthDp = getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density;
        int w = Math.round((widthDp - 88 - 6 * 14) / 7f);
        return Math.max(dp(96), Math.min(dp(168), dp(w)));
    }

    private int tileHeight() {
        return Math.round(tileWidth() * 0.74f);
    }

    // ------------------------------------------------ remote focus (v9)
    // Root cause of the stuck menus: ScrollView/HorizontalScrollView are
    // focusable by default, so DPAD from a tab/close button landed on the
    // scroll container itself (its rect starts right below the tabs and
    // covers the rows); the container then ate every up/down press to
    // scroll instead of moving focus into the rows. The home screen under
    // an open overlay also stayed focusable, so focus search could jump
    // to covered cards. Fixes: scroll containers never take focus, every
    // menu gets an explicit nextFocus chain, and whatever is under the
    // top overlay is blocked from focus while it is open.

    private int ensureId(View v) {
        if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
        return v.getId();
    }

    private void makeRemoteFocusable(View v) {
        v.setFocusable(true);
        v.setFocusableInTouchMode(true);
        v.setClickable(true);
        ensureId(v);
    }

    /** Containers scroll; they must never steal the remote cursor. */
    private void scrollContainerNoFocus(ViewGroup container) {
        container.setFocusable(false);
        container.setFocusableInTouchMode(false);
        container.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
    }

    /** Explicit up/down chain; left/right stay put (no jump behind overlay). */
    private void wireVertical(List<View> views) {
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            makeRemoteFocusable(v);
            v.setNextFocusUpId(ensureId(i > 0 ? views.get(i - 1) : v));
            v.setNextFocusDownId(ensureId(
                    i < views.size() - 1 ? views.get(i + 1) : v));
            v.setNextFocusLeftId(ensureId(v));
            v.setNextFocusRightId(ensureId(v));
        }
    }

    private void focusView(View v) {
        if (v == null) return;
        Runnable go = () -> {
            if (!v.isShown()) return;
            v.requestFocus();
            v.post(() -> v.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), false));
        };
        handler.post(go);
        // Retry once after layout settles (overlay just became visible).
        handler.postDelayed(() -> { if (v.isShown() && !v.isFocused()) go.run(); }, 120);
    }

    private boolean overlayVisible(FrameLayout overlay) {
        return overlay != null && overlay.getVisibility() == View.VISIBLE;
    }

    /** Only the top overlay may hold focus; block everything beneath it. */
    private void updateOverlayFocusBlock() {
        boolean settingsOpen = overlayVisible(settingsOverlay);
        boolean manageOpen = overlayVisible(manageOverlay);
        boolean imageOpen = overlayVisible(imageOverlay);
        if (contentScroll != null) contentScroll.setDescendantFocusability(
                (settingsOpen || manageOpen || imageOpen)
                        ? ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        : ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (settingsOverlay != null) settingsOverlay.setDescendantFocusability(
                (manageOpen || imageOpen)
                        ? ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        : ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (manageOverlay != null) manageOverlay.setDescendantFocusability(
                imageOpen ? ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        : ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (imageOverlay != null) imageOverlay.setDescendantFocusability(
                ViewGroup.FOCUS_AFTER_DESCENDANTS);
    }

    private boolean isDescendantOf(View v, View parent) {
        View cur = v;
        while (cur != null) {
            if (cur == parent) return true;
            android.view.ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return false;
    }

    /** Dialogs: put the cursor on the first item/button immediately. */
    private void showDialog(AlertDialog dialog) {
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_APP_SWITCH
                    || keyCode == KeyEvent.KEYCODE_MENU) {
                return true; // never let recents/menu leak through a dialog
            }
            if (swallowCenterUpInDialog && isCenterKey(keyCode)
                    && event.getAction() == KeyEvent.ACTION_UP) {
                swallowCenterUpInDialog = false;
                return true;
            }
            return false;
        });
        dialog.show();
        handler.post(() -> {
            try {
                android.widget.ListView list = dialog.getListView();
                if (list != null && list.getCount() > 0) {
                    list.setSelection(0);
                    list.requestFocus();
                    return;
                }
            } catch (Exception ignored) {}
            View b = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (b == null) b = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (b != null) b.requestFocus();
        });
    }

    private void wireManageFocus() {
        if (manageTabHidden == null || manageTabAll == null || manageClose == null) return;
        makeRemoteFocusable(manageTabHidden);
        makeRemoteFocusable(manageTabAll);
        makeRemoteFocusable(manageClose);
        for (View row : manageRowViews) makeRemoteFocusable(row);
        View firstRow = manageRowViews.isEmpty() ? manageClose : manageRowViews.get(0);
        View lastRow = manageRowViews.isEmpty() ? null
                : manageRowViews.get(manageRowViews.size() - 1);
        View selectedTab = manageHiddenOnly ? manageTabHidden : manageTabAll;
        // RTL: hidden tab sits on the right, all tab on the left.
        manageTabHidden.setNextFocusUpId(ensureId(manageTabHidden));
        manageTabHidden.setNextFocusDownId(ensureId(firstRow));
        manageTabHidden.setNextFocusLeftId(ensureId(manageTabAll));
        manageTabHidden.setNextFocusRightId(ensureId(manageTabHidden));
        manageTabAll.setNextFocusUpId(ensureId(manageTabAll));
        manageTabAll.setNextFocusDownId(ensureId(firstRow));
        manageTabAll.setNextFocusRightId(ensureId(manageTabHidden));
        manageTabAll.setNextFocusLeftId(ensureId(manageTabAll));
        for (int i = 0; i < manageRowViews.size(); i++) {
            View row = manageRowViews.get(i);
            row.setNextFocusUpId(ensureId(
                    i > 0 ? manageRowViews.get(i - 1) : selectedTab));
            row.setNextFocusDownId(ensureId(
                    i < manageRowViews.size() - 1 ? manageRowViews.get(i + 1) : manageClose));
            row.setNextFocusLeftId(ensureId(row));
            row.setNextFocusRightId(ensureId(row));
        }
        manageClose.setNextFocusUpId(ensureId(lastRow != null ? lastRow : selectedTab));
        manageClose.setNextFocusDownId(ensureId(manageClose));
        manageClose.setNextFocusLeftId(ensureId(manageClose));
        manageClose.setNextFocusRightId(ensureId(manageClose));
    }

    private void wireImageFocus() {
        List<View> order = new ArrayList<>(imageRowViews);
        if (imageClose != null) order.add(imageClose);
        wireVertical(order);
    }

    private void wireHomeFocus() {
        List<View> apps = new ArrayList<>();
        for (String pkg : appsRowPkgs) {
            View c = appCards.get(pkg);
            if (c != null) apps.add(c);
        }
        List<View> favs = new ArrayList<>();
        for (String pkg : favRowPkgs) {
            View c = favCards.get(pkg);
            if (c != null) favs.add(c);
        }
        if (addTileView != null) favs.add(addTileView);
        for (View v : apps) makeRemoteFocusable(v);
        for (View v : favs) makeRemoteFocusable(v);
        // RTL rows: first card is rightmost; LEFT moves to the next card.
        for (int i = 0; i < apps.size(); i++) {
            View c = apps.get(i);
            c.setNextFocusLeftId(ensureId(i < apps.size() - 1 ? apps.get(i + 1) : c));
            c.setNextFocusRightId(ensureId(i > 0 ? apps.get(i - 1) : c));
            if (settingsButton != null) c.setNextFocusUpId(ensureId(settingsButton));
            View below = favs.isEmpty() ? c
                    : favs.get(Math.min(i, favs.size() - 1));
            c.setNextFocusDownId(ensureId(below));
        }
        for (int i = 0; i < favs.size(); i++) {
            View c = favs.get(i);
            c.setNextFocusLeftId(ensureId(i < favs.size() - 1 ? favs.get(i + 1) : c));
            c.setNextFocusRightId(ensureId(i > 0 ? favs.get(i - 1) : c));
            View above = apps.isEmpty() ? settingsButton
                    : apps.get(Math.min(i, apps.size() - 1));
            if (above != null) c.setNextFocusUpId(ensureId(above));
            c.setNextFocusDownId(ensureId(c));
        }
        View firstBelow = !apps.isEmpty() ? apps.get(0)
                : (!favs.isEmpty() ? favs.get(0) : null);
        if (settingsButton != null) {
            makeRemoteFocusable(settingsButton);
            settingsButton.setNextFocusUpId(ensureId(settingsButton));
            if (firstBelow != null) settingsButton.setNextFocusDownId(ensureId(firstBelow));
            settingsButton.setNextFocusLeftId(ensureId(settingsButton));
            if (wifiButton != null) settingsButton.setNextFocusRightId(ensureId(wifiButton));
        }
        if (wifiButton != null) {
            makeRemoteFocusable(wifiButton);
            wifiButton.setNextFocusUpId(ensureId(wifiButton));
            if (firstBelow != null) wifiButton.setNextFocusDownId(ensureId(firstBelow));
            wifiButton.setNextFocusRightId(ensureId(wifiButton));
            if (settingsButton != null) wifiButton.setNextFocusLeftId(ensureId(settingsButton));
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        liveInstance = new java.lang.ref.WeakReference<>(this);
        // Dynamic registration: implicit custom broadcasts from the phone
        // manager (am broadcast -a ...) do not reach manifest receivers.
        phoneImageReceiver = new PhoneImageReceiver();
        IntentFilter phoneFilter = new IntentFilter();
        phoneFilter.addAction(PhoneImages.ACTION_SET_WALLPAPER);
        phoneFilter.addAction(PhoneImages.ACTION_SET_SCREENSAVER);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(phoneImageReceiver, phoneFilter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(phoneImageReceiver, phoneFilter);
            }
        } catch (Exception ignored) {}
        loadApps();
        buildUi();
        loadPrayer();
        handler.post(tick);
    }

    // ------------------------------------- wallpaper/screensaver from phone

    private boolean hasStoragePermission() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Asks once, the first time the updated launcher is shown. */
    private void requestStoragePermissionOnce() {
        if (hasStoragePermission() || prefs.getBoolean("phone_perm_asked", false)) return;
        prefs.edit().putBoolean("phone_perm_asked", true).apply();
        try {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},
                    REQ_STORAGE);
        } catch (Exception ignored) {}
    }

    static void requestStoragePermissionIfAlive() {
        MainActivity a = liveInstance == null ? null : liveInstance.get();
        if (a == null) return;
        a.runOnUiThread(() -> {
            if (!a.hasStoragePermission()) {
                try {
                    a.requestPermissions(
                            new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},
                            REQ_STORAGE);
                } catch (Exception ignored) {}
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_STORAGE) return;
        if (hasStoragePermission()) {
            checkPhoneImages();
            Toast.makeText(this, "تمام، الحين تقدر تعيّن الخلفية من جوالك ✅",
                    Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "بدون إذن التخزين ما أقدر أقرأ صورة الجوال. "
                    + "تقدر تسمح من إعدادات الواجهة ⚙", Toast.LENGTH_LONG).show();
        }
        if (settingsOverlay != null
                && settingsOverlay.getVisibility() == View.VISIBLE) {
            buildUi();
            openSettings();
        }
    }

    /**
     * Fallback for a missed broadcast: if the shared phone image changed
     * since it was last applied, apply it now that the launcher is back.
     */
    private void checkPhoneImages() {
        if (!hasStoragePermission()) return;
        new Thread(() -> {
            PhoneImages.Result wall = PhoneImages.apply(this, false, false);
            PhoneImages.Result saver = PhoneImages.apply(this, true, false);
            if (wall == PhoneImages.Result.APPLIED
                    || saver == PhoneImages.Result.APPLIED) {
                runOnUiThread(() -> {
                    buildUi();
                    Toast.makeText(this, wall == PhoneImages.Result.APPLIED
                                    ? "🖼 تعيّنت خلفية الشاشة من جوالك ✅"
                                    : "🌙 تعيّنت صورة شاشة التوقف من جوالك ✅",
                            Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    /** Called by PhoneImageReceiver after a phone image was applied. */
    static void refreshAfterPhoneImage(boolean saver) {
        MainActivity a = liveInstance == null ? null : liveInstance.get();
        if (a == null) return;
        a.runOnUiThread(() -> {
            boolean saverWasShowing = a.screensaverOverlay != null;
            a.buildUi();
            if (saver && saverWasShowing) a.showScreensaver();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadApps();
        buildUi();
        loadPrayer();
        IntentFilter filter = new IntentFilter();
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.RSSI_CHANGED_ACTION);
        filter.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        try { registerReceiver(wifiReceiver, filter); } catch (Exception ignored) {}
        updateWifi();
        requestStoragePermissionOnce();
        checkPhoneImages();
        resetIdleTimer();
    }

    @Override
    protected void onPause() {
        cancelCenterTracking();
        try { unregisterReceiver(wifiReceiver); } catch (Exception ignored) {}
        handler.removeCallbacks(idleRunnable);
        hideScreensaver(false);
        super.onPause();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        if (screensaverOverlay == null) resetIdleTimer();
    }

    private static boolean isCenterKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                || keyCode == KeyEvent.KEYCODE_BUTTON_A;
    }

    private void cancelCenterTracking() {
        if (centerLongRunnable != null) handler.removeCallbacks(centerLongRunnable);
        centerLongRunnable = null;
        if (centerDownView != null) centerDownView.setPressed(false);
        centerDownView = null;
        centerLongFired = false;
    }

    /** Options action tagged on the focused tile/row, or null. */
    private Runnable focusedOptionsAction() {
        View focused = getCurrentFocus();
        if (focused != null && focused.isShown()
                && focused.getTag() instanceof Runnable) {
            return (Runnable) focused.getTag();
        }
        return null;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (screensaverOverlay != null) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                hideScreensaver(true);
                resetIdleTimer();
            }
            return true;
        }
        int kc0 = event.getKeyCode();
        // Recents/menu keys must never surface the system recents screen
        // from inside the launcher: on a tile they mean "options".
        if (kc0 == KeyEvent.KEYCODE_APP_SWITCH || kc0 == KeyEvent.KEYCODE_MENU) {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getRepeatCount() == 0) {
                resetIdleTimer();
                Runnable options = focusedOptionsAction();
                if (options != null) {
                    cancelCenterTracking();
                    swallowCenterUpInDialog = true;
                    options.run();
                }
            }
            return true;
        }
        if (isCenterKey(kc0)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() > 0) {
                    // Repeats of a tracked press are consumed so the system
                    // never sees a held OK and opens recents.
                    return centerDownView != null
                            || super.dispatchKeyEvent(event);
                }
                Runnable options = focusedOptionsAction();
                if (options != null) {
                    resetIdleTimer();
                    cancelCenterTracking();
                    centerDownView = getCurrentFocus();
                    centerLongFired = false;
                    centerDownView.setPressed(true);
                    final View target = centerDownView;
                    centerLongRunnable = () -> {
                        if (centerDownView != target) return;
                        centerLongFired = true;
                        target.setPressed(false);
                        swallowCenterUpInDialog = true;
                        options.run();
                    };
                    handler.postDelayed(centerLongRunnable, LONG_PRESS_MS);
                    return true;
                }
            } else if (event.getAction() == KeyEvent.ACTION_UP
                    && centerDownView != null) {
                View target = centerDownView;
                boolean fired = centerLongFired;
                cancelCenterTracking();
                if (!fired && target.isShown()) target.performClick();
                return true;
            }
        } else if (event.getAction() == KeyEvent.ACTION_DOWN
                && centerDownView != null) {
            // Another key while OK is held: abandon the pending press.
            cancelCenterTracking();
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            resetIdleTimer();
            int kc = event.getKeyCode();
            if (kc == KeyEvent.KEYCODE_DPAD_UP || kc == KeyEvent.KEYCODE_DPAD_DOWN
                    || kc == KeyEvent.KEYCODE_DPAD_LEFT || kc == KeyEvent.KEYCODE_DPAD_RIGHT) {
                // If focus was lost or sits under an open overlay, pull it
                // back into the visible menu instead of a dead remote.
                FrameLayout top = overlayVisible(imageOverlay) ? imageOverlay
                        : overlayVisible(manageOverlay) ? manageOverlay
                        : overlayVisible(settingsOverlay) ? settingsOverlay : null;
                View focused = getCurrentFocus();
                if (focused == null || !focused.isShown()
                        || (top != null && !isDescendantOf(focused, top))) {
                    if (top == imageOverlay) restoreImageFocus();
                    else if (top == manageOverlay) restoreManageFocus();
                    else if (top == settingsOverlay) openSettings();
                    else restoreMainFocus();
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (screensaverOverlay != null) {
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                hideScreensaver(true);
                resetIdleTimer();
            }
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try { unregisterReceiver(phoneImageReceiver); } catch (Exception ignored) {}
        if (liveInstance != null && liveInstance.get() == this) liveInstance.clear();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (imageOverlay != null && imageOverlay.getVisibility() == View.VISIBLE) {
            closeImageGallery();
            return;
        }
        if (manageOverlay != null && manageOverlay.getVisibility() == View.VISIBLE) {
            closeManageApps();
            return;
        }
        if (settingsOverlay != null && settingsOverlay.getVisibility() == View.VISIBLE) {
            settingsOverlay.setVisibility(View.GONE);
            updateOverlayFocusBlock();
            restoreMainFocus();
            return;
        }
        // Launcher: back does nothing.
    }

    // ------------------------------------------------------------------ wifi

    private final BroadcastReceiver wifiReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            updateWifi();
        }
    };

    private void updateWifi() {
        if (wifiView == null) return;
        String label;
        int color;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkInfo active = cm == null ? null : cm.getActiveNetworkInfo();
            WifiManager wm = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            boolean wifiOn = wm != null && wm.isWifiEnabled();
            if (active != null && active.isConnected()
                    && active.getType() == ConnectivityManager.TYPE_ETHERNET) {
                label = "سلكي • متصل";
                color = 0xFF2DD4BF;
            } else if (active != null && active.isConnected()
                    && active.getType() == ConnectivityManager.TYPE_WIFI && wm != null) {
                WifiInfo info = wm.getConnectionInfo();
                int level = info == null ? -1
                        : WifiManager.calculateSignalLevel(info.getRssi(), 5);
                String[] strengths = {"ضعيفة جدًا", "ضعيفة", "متوسطة", "قوية", "ممتازة"};
                String bars = level >= 0 ? "▂▄▆█".substring(0, Math.min(4, level + 1)) : "";
                String ssid = info == null ? null : info.getSSID();
                if (ssid != null) ssid = ssid.replace("\"", "").trim();
                // Android 9 hides the SSID without location permission; show
                // only what is honestly available instead of asking for it.
                boolean hasSsid = ssid != null && !ssid.isEmpty()
                        && !ssid.equals("<unknown ssid>") && !ssid.equals("0x");
                label = "الواي فاي  " + (bars.isEmpty() ? "متصل" : bars)
                        + (hasSsid ? "  " + ssid : "");
                color = level >= 2 ? 0xFF2DD4BF : accent();
            } else if (active != null && active.isConnected()) {
                label = "متصل";
                color = 0xFF2DD4BF;
            } else if (!wifiOn) {
                label = "الواي فاي مغلق";
                color = 0xFFFF8A80;
            } else {
                label = "الواي فاي غير متصل";
                color = 0xFFFF8A80;
            }
        } catch (Exception e) {
            label = "الواي فاي";
            color = muted();
        }
        wifiView.setText(label.trim());
        wifiView.setTextColor(wifiView.isFocused() ? 0xFF0A1428 : color);
    }

    // ----------------------------------------------------------- screensaver

    private final Runnable idleRunnable = this::showScreensaver;

    private void resetIdleTimer() {
        handler.removeCallbacks(idleRunnable);
        if (!prefs.getBoolean("screensaver_idle", true)) return;
        int minutes = IDLE_MINUTES[Math.min(IDLE_MINUTES.length - 1,
                Math.max(0, prefs.getInt("screensaver_minutes", 2)))];
        handler.postDelayed(idleRunnable, minutes * 60_000L);
    }

    private void showScreensaver() {
        if (screensaverOverlay != null || root == null) return;
        screensaverOverlay = new ScreensaverView(this);
        root.addView(screensaverOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        screensaverOverlay.start();
    }

    private void hideScreensaver(boolean restoreFocus) {
        if (screensaverOverlay == null) return;
        screensaverOverlay.stop();
        if (root != null) root.removeView(screensaverOverlay);
        screensaverOverlay = null;
        if (!restoreFocus) { screensaverFromSettings = false; return; }
        if (screensaverFromSettings) {
            screensaverFromSettings = false;
            openSettings();
        } else {
            restoreMainFocus();
        }
    }

    // ------------------------------------------- wallpaper / saver images
    // Multiple photos can be added from the gallery; one is the current
    // wallpaper, screensaver photos rotate calmly between appearances.

    private File customBgFile() {
        return new File(getFilesDir(), CUSTOM_BG_FILE);
    }

    private File wallpaperDir() { return new File(getFilesDir(), "wallpapers"); }
    private File saverDir() { return new File(getFilesDir(), "screensaver"); }

    private List<File> listImages(File dir) {
        List<File> out = new ArrayList<>();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".jpg"));
        if (files != null) {
            java.util.Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
            Collections.addAll(out, files);
        }
        return out;
    }

    /** Moves a v4/v5 single custom wallpaper into the gallery, once. */
    private void migrateLegacyWallpaper() {
        File legacy = customBgFile();
        if (!legacy.exists()) return;
        File dir = wallpaperDir();
        if (!dir.exists()) dir.mkdirs();
        if (listImages(dir).isEmpty()) {
            File dest = new File(dir, "img_0000000000000.jpg");
            if (legacy.renameTo(dest)) {
                prefs.edit().putString("wallpaper_current", dest.getName()).apply();
            }
        }
    }

    private File currentWallpaperFile() {
        migrateLegacyWallpaper();
        String name = prefs.getString("wallpaper_current", "");
        if (name == null || name.isEmpty()) return null;
        File f = new File(wallpaperDir(), name);
        return f.exists() ? f : null;
    }

    private void pickImages(boolean saver) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(intent, saver ? REQ_PICK_SAVER : REQ_PICK_BG);
        } catch (Exception e) {
            Toast.makeText(this, "ما لقيت منتقي صور على الرسيفر. "
                    + "ثبّت تطبيق ملفات أو معرض وجرّب من جديد.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if ((requestCode != REQ_PICK_BG && requestCode != REQ_PICK_SAVER)
                || resultCode != RESULT_OK || data == null) return;
        boolean saver = requestCode == REQ_PICK_SAVER;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                Uri u = data.getClipData().getItemAt(i).getUri();
                if (u != null) uris.add(u);
            }
        }
        if (uris.isEmpty() && data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        Toast.makeText(this, "جاري تجهيز الصور…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            File dir = saver ? saverDir() : wallpaperDir();
            if (!dir.exists()) dir.mkdirs();
            int added = 0;
            String lastName = null;
            for (Uri uri : uris) {
                String name = "img_" + System.currentTimeMillis() + "_" + added + ".jpg";
                if (saveImage(uri, new File(dir, name))) {
                    added++;
                    lastName = name;
                }
            }
            final int addedCount = added;
            final String last = lastName;
            runOnUiThread(() -> {
                if (addedCount > 0) {
                    if (!saver && last != null) {
                        prefs.edit().putString("wallpaper_current", last).apply();
                    }
                    imageSaverMode = saver;
                    buildUi();
                    openSettings();
                    Toast.makeText(this, saver
                            ? "أُضيفت " + addedCount + " صورة لشاشة التوقف ✅"
                            : "أُضيفت " + addedCount + " صورة، وآخر وحدة صارت الخلفية ✅",
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "ما قدرت أقرأ الصور، جرّب صور ثانية",
                            Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    /** Copies a picked image inside the app, downscaled to at most 1920px
     *  on either side, exact aspect ratio kept. */
    private boolean saveImage(Uri uri, File dest) {
        return PhoneImages.saveDownscaled(
                () -> getContentResolver().openInputStream(uri), dest);
    }

    // Image gallery overlay: pick the current wallpaper / manage saver photos.

    private void openImageGallery(boolean saver) {
        imageSaverMode = saver;
        if (imageOverlay != null && root != null) {
            root.removeView(imageOverlay);
            imageOverlay = buildImageGallery();
            root.addView(imageOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (imageOverlay == null) return;
        imageOverlay.setVisibility(View.VISIBLE);
        updateOverlayFocusBlock();
        restoreImageFocus();
    }

    private void closeImageGallery() {
        if (imageOverlay != null) imageOverlay.setVisibility(View.GONE);
        updateOverlayFocusBlock();
        openSettings();
    }

    private void restoreImageFocus() {
        if (imageOverlay == null) return;
        handler.post(() -> {
            if (imageOverlay.getVisibility() != View.VISIBLE) return;
            View target = null;
            if ("close".equals(imageFocusKey)) target = imageClose;
            else if (imageFocusKey != null) {
                int i = imageRowNames.indexOf(imageFocusKey);
                if (i >= 0) target = imageRowViews.get(i);
            }
            if (target == null && !imageRowViews.isEmpty()) {
                int idx = Math.max(0, Math.min(imageFocusIndex, imageRowViews.size() - 1));
                target = imageRowViews.get(idx);
            }
            if (target == null) target = imageClose;
            focusView(target);
        });
    }

    private FrameLayout buildImageGallery() {
        imageRowViews.clear();
        imageRowNames.clear();
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xE605070A);
        overlay.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout panelBox = new LinearLayout(this);
        panelBox.setOrientation(LinearLayout.VERTICAL);
        panelBox.setPadding(dp(32), dp(26), dp(32), dp(26));
        panelBox.setBackground(shape(panel(), accent(), 1, 22));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(980), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.CENTER;
        lp.topMargin = dp(30);
        lp.bottomMargin = dp(30);
        overlay.addView(panelBox, lp);

        panelBox.addView(text(imageSaverMode ? "🌙 صور شاشة التوقف" : "🖼 صور الخلفية",
                28, Color.WHITE, true));
        TextView sub = text(imageSaverMode
                ? "الصور تتبدل بهدوء بين كل ظهور لشاشة التوقف. اضغط صورة لاختيارها أو حذفها."
                : "اضغط صورة لتعيينها خلفية حالية أو حذفها. تقدر تضيف أكثر من صورة من الإعدادات.",
                15, muted(), false);
        sub.setPadding(0, dp(6), 0, dp(16));
        panelBox.addView(sub);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scrollContainerNoFocus(scroll);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scrollContainerNoFocus(list);
        scroll.addView(list);
        panelBox.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        List<File> images = listImages(imageSaverMode ? saverDir() : wallpaperDir());
        String current = prefs.getString("wallpaper_current", "");
        int index = 0;
        for (File f : images) {
            list.addView(imageRow(f, index, !imageSaverMode && f.getName().equals(current)));
            index++;
        }
        if (images.isEmpty()) {
            TextView empty = text(imageSaverMode
                    ? "ما فيه صور لشاشة التوقف بعد. أضف صورًا من الإعدادات ← إضافة صور لشاشة التوقف."
                    : "ما فيه صور خلفية بعد. أضف صورًا من الإعدادات ← إضافة صور من الاستوديو.",
                    18, Color.WHITE, false);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(dp(6), 1f);
            empty.setPadding(dp(20), dp(48), dp(20), dp(48));
            list.addView(empty);
        }

        Button close = new Button(this);
        close.setText("رجوع للإعدادات");
        close.setTextSize(18);
        close.setTextColor(0xFF0A1428);
        close.setBackground(shape(accent(), 0, 0, 14));
        imageClose = close;
        makeRemoteFocusable(close);
        close.setOnFocusChangeListener((v, has) -> {
            if (has) imageFocusKey = "close";
            v.setBackground(has ? shape(accent(), 0xFF0A1428, 3, 14)
                    : shape(accent(), 0, 0, 14));
            v.setScaleX(has ? 1.02f : 1f);
            v.setScaleY(has ? 1.02f : 1f);
        });
        close.setOnClickListener(v -> closeImageGallery());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        clp.topMargin = dp(14);
        panelBox.addView(close, clp);
        scrollContainerNoFocus(panelBox);
        wireImageFocus();
        return overlay;
    }

    private View imageRow(File f, int index, boolean isCurrent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        makeRemoteFocusable(row);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        row.setBackground(shape(0xFF0D1830, 0xFF2C3E5E, 1, 16));
        imageRowViews.add(row);
        imageRowNames.add(f.getName());

        ImageView thumb = new ImageView(this);
        // Whole photo in the thumbnail too — no cropped faces (v10).
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        thumb.setBackgroundColor(0xFF0A1428);
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 8;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (bmp != null) thumb.setImageBitmap(bmp);
        } catch (Exception ignored) {}
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(128), dp(72));
        tlp.setMarginEnd(dp(18));
        row.addView(thumb, tlp);

        TextView label = text("صورة " + (index + 1), 20, Color.WHITE, true);
        row.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (isCurrent) row.addView(text("★ الخلفية الحالية", 16, accent(), true));

        row.setOnFocusChangeListener((v, has) -> {
            if (has) {
                imageFocusKey = f.getName();
                imageFocusIndex = index;
            }
            v.setBackground(has ? shape(0xFF14264A, accent(), 3, 16)
                    : shape(0xFF0D1830, 0xFF2C3E5E, 1, 16));
        });
        row.setOnClickListener(v -> showImageOptions(f, index));
        row.setOnLongClickListener(v -> { showImageOptions(f, index); return true; });
        row.setTag((Runnable) () -> showImageOptions(f, index));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(96));
        rlp.bottomMargin = dp(10);
        row.setLayoutParams(rlp);
        return row;
    }

    private void showImageOptions(File f, int index) {
        String[] options = imageSaverMode
                ? new String[]{"اجعلها أول صورة تظهر", "حذف الصورة"}
                : new String[]{"تعيين كخلفية حالية", "حذف الصورة"};
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("صورة " + (index + 1))
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        if (imageSaverMode) {
                            List<File> imgs = listImages(saverDir());
                            int i = imgs.indexOf(f);
                            if (i >= 0) prefs.edit().putInt("saver_next", i).apply();
                            Toast.makeText(this, "بتبدأ شاشة التوقف بهذي الصورة ✅",
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            prefs.edit().putString("wallpaper_current", f.getName()).apply();
                            Toast.makeText(this, "صارت هي الخلفية الحالية ✅",
                                    Toast.LENGTH_SHORT).show();
                        }
                        buildUi();
                    } else {
                        boolean wasCurrent = f.getName()
                                .equals(prefs.getString("wallpaper_current", ""));
                        if (f.delete()) {
                            if (!imageSaverMode && wasCurrent) {
                                prefs.edit().remove("wallpaper_current").apply();
                            }
                            Toast.makeText(this, "انحذفت الصورة", Toast.LENGTH_SHORT).show();
                        }
                        buildUi();
                    }
                })
                .create();
        dialog.setOnDismissListener(d -> {
            if (imageOverlay != null && imageOverlay.getVisibility() == View.VISIBLE) {
                restoreImageFocus();
            }
        });
        showDialog(dialog);
    }

    // ------------------------------------------------------------------ apps

    private void loadApps() {
        allApps.clear();
        PackageManager pm = getPackageManager();
        Map<String, AppEntry> byPkg = new LinkedHashMap<>();
        String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : categories) {
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            List<ResolveInfo> list = pm.queryIntentActivities(intent, 0);
            for (ResolveInfo ri : list) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || byPkg.containsKey(pkg)) continue;
                AppEntry e = new AppEntry();
                e.pkg = pkg;
                e.label = String.valueOf(ri.loadLabel(pm));
                e.icon = ri.loadIcon(pm);
                e.component = new ComponentName(pkg, ri.activityInfo.name);
                e.system = (ri.activityInfo.applicationInfo.flags
                        & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                byPkg.put(pkg, e);
            }
        }
        allApps.addAll(byPkg.values());
        List<String> order = orderList();
        Collections.sort(allApps, (a, b) -> {
            int ia = order.indexOf(a.pkg), ib = order.indexOf(b.pkg);
            if (ia >= 0 || ib >= 0) {
                if (ia < 0) return 1;
                if (ib < 0) return -1;
                return Integer.compare(ia, ib);
            }
            return a.label.compareToIgnoreCase(b.label);
        });
    }

    private List<String> orderList() {
        String raw = prefs.getString("order", "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            for (String p : raw.split(",")) if (!p.isEmpty()) out.add(p);
        }
        return out;
    }

    private Set<String> stringSet(String key) {
        Set<String> s = prefs.getStringSet(key, null);
        return s == null ? new HashSet<>() : new HashSet<>(s);
    }

    private List<AppEntry> visibleApps() {
        Set<String> hidden = stringSet("hidden");
        boolean showHidden = prefs.getBoolean("show_hidden", false);
        List<AppEntry> out = new ArrayList<>();
        for (AppEntry e : allApps) {
            if (hidden.contains(e.pkg) && !showHidden) continue;
            out.add(e);
        }
        return out;
    }

    private void launch(AppEntry e) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(e.component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ex) {
            try {
                Intent i = getPackageManager().getLaunchIntentForPackage(e.pkg);
                if (i != null) startActivity(i);
                else Toast.makeText(this, "ما قدرت أفتح " + e.label, Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {
                Toast.makeText(this, "ما قدرت أفتح " + e.label, Toast.LENGTH_SHORT).show();
            }
        }
    }

    // -------------------------------------------------------------------- ui

    private GradientDrawable shape(int fill, int stroke, int strokeW, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (strokeW > 0) d.setStroke(dp(strokeW), stroke);
        return d;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private void buildUi() {
        boolean settingsWasOpen = settingsOverlay != null
                && settingsOverlay.getVisibility() == View.VISIBLE;
        boolean manageWasOpen = manageOverlay != null
                && manageOverlay.getVisibility() == View.VISIBLE;
        boolean imageWasOpen = imageOverlay != null
                && imageOverlay.getVisibility() == View.VISIBLE;
        if (screensaverOverlay != null) {
            screensaverOverlay.stop();
            screensaverOverlay = null;
        }
        appCards.clear();
        favCards.clear();
        appsRowPkgs.clear();
        favRowPkgs.clear();
        addTileView = null;
        root = new FrameLayout(this);
        root.setBackgroundColor(bg());
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        boolean usedCustomBg = false;
        File bgFile = currentWallpaperFile();
        if (bgFile != null && bgFile.exists()) {
            try {
                Bitmap bmp = PhotoFitView.decode(bgFile, 1920);
                if (bmp != null) {
                    // v10: whole photo, no crop (faces stay visible), blurred
                    // backdrop fills the sides; fill mode only if user chose it.
                    PhotoFitView bgImg = new PhotoFitView(this);
                    bgImg.setBitmap(bmp);
                    root.addView(bgImg, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    // Light dim so text and cards stay readable over any photo.
                    View dim = new View(this);
                    GradientDrawable dimGrad = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{0x40050B18, 0x26050B18, 0x66050B18});
                    dim.setBackground(dimGrad);
                    root.addView(dim, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    usedCustomBg = true;
                }
            } catch (Exception ignored) {}
        }
        if (!usedCustomBg) {
            root.addView(new DesertNightView(this), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        ScrollView scroll = new ScrollView(this);
        contentScroll = scroll;
        scrollContainerNoFocus(scroll);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        scrollContainerNoFocus(content);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(44), dp(16), dp(44), dp(10));
        scroll.addView(content);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        content.addView(buildHeader());
        content.addView(buildPrayerCard());
           

        Set<String> favs = stringSet("favorites");
        List<AppEntry> favApps = new ArrayList<>();
        List<AppEntry> otherApps = new ArrayList<>();
        for (AppEntry e : visibleApps()) {
            if (favs.contains(e.packageName)) favApps.add(e);
            else otherApps.add(e);
        }

        List<AppEntry> combinedApps = new ArrayList<>();
        combinedApps.addAll(favApps);
        combinedApps.addAll(otherApps);

        content.addView(sectionTitle("تطبيقاتي", combinedApps.size() + " تطبيقات"));
        appsRow = new LinearLayout(this);
        appsRow.setOrientation(LinearLayout.HORIZONTAL);
        appsRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        appsRow.setClipToPadding(false);
        appsRow.setPadding(dp(36), dp(8), dp(36), dp(12));
        firstAppCard = fillRow(appsRow, combinedApps, false);

        View addTile = addFavoriteTile();
        addTileView = addTile;
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.setMarginStart(dp(14));
        appsRow.addView(addTile, addLp);

        android.widget.HorizontalScrollView rowScroll = hScroll(appsRow);
        rowScroll.setClipToPadding(false);
        rowScroll.setHorizontalScrollBarEnabled(false);
        content.addView(rowScroll);


        content.addView(buildFooter());

        settingsOverlay = buildSettings();
        settingsOverlay.setVisibility(View.GONE);
        root.addView(settingsOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        manageOverlay = buildManageApps();
        manageOverlay.setVisibility(View.GONE);
        root.addView(manageOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        imageOverlay = buildImageGallery();
        imageOverlay.setVisibility(View.GONE);
        root.addView(imageOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        updateClock();
        updateWifi();
        updatePrayerViews();
        wireHomeFocus();
        updateOverlayFocusBlock();
        if (imageWasOpen) {
            settingsOverlay.setVisibility(View.VISIBLE);
            openImageGallery(imageSaverMode);
        } else if (manageWasOpen) {
            // Returning from an edit/delete inside app management: stay there,
            // with settings still underneath, focus restored in the list.
            settingsOverlay.setVisibility(View.VISIBLE);
            openManageApps(manageHiddenOnly);
        } else if (settingsWasOpen) openSettings();
        else restoreMainFocus();
    }

    /** Restores the remote cursor to where it was before a rebuild/dialog. */
    private void restoreMainFocus() {
        if (root == null) return;
        // Post so the new hierarchy is laid out before focusing/scrolling.
        handler.post(() -> {
            if (imageOverlay != null
                    && imageOverlay.getVisibility() == View.VISIBLE) return;
            if (manageOverlay != null
                    && manageOverlay.getVisibility() == View.VISIBLE) return;
            if (settingsOverlay != null
                    && settingsOverlay.getVisibility() == View.VISIBLE) return;
            View target = null;
            if (pendingFocusPkg != null) {
                target = (pendingFocusFavRow ? favCards : appCards).get(pendingFocusPkg);
                if (target != null) {
                    mainFocusType = FOCUS_CARD;
                    focusPkg = pendingFocusPkg;
                    focusFavRow = pendingFocusFavRow;
                    focusIndex = (pendingFocusFavRow ? favRowPkgs : appsRowPkgs)
                            .indexOf(pendingFocusPkg);
                }
                pendingFocusPkg = null;
            }
            if (target == null && mainFocusType == FOCUS_GEAR) target = settingsButton;
            if (target == null && mainFocusType == FOCUS_WIFI) target = wifiButton;
            if (target == null && mainFocusType == FOCUS_ADD_TILE) target = addTileView;
            if (target == null && focusPkg != null) {
                target = (focusFavRow ? favCards : appCards).get(focusPkg);
            }
            if (target == null) {
                // The focused app disappeared (hidden/deleted/unfavorited):
                // take the nearest card in the same row at the same position.
                List<String> rowPkgs = focusFavRow ? favRowPkgs : appsRowPkgs;
                Map<String, View> rowCards = focusFavRow ? favCards : appCards;
                if (!rowPkgs.isEmpty()) {
                    int idx = Math.max(0, Math.min(focusIndex, rowPkgs.size() - 1));
                    target = rowCards.get(rowPkgs.get(idx));
                } else if (focusFavRow) {
                    target = addTileView;
                }
            }
            if (target == null) target = firstAppCard;
            if (target == null) target = firstFavCard;
            if (target == null) target = settingsButton;
            focusView(target);
        });
    }

    /** Scrolls the row (and page) so the restored card is actually visible. */
    private void scrollCardIntoView(View card) {
        card.post(() -> {
            android.graphics.Rect rect = new android.graphics.Rect(
                    0, 0, card.getWidth(), card.getHeight());
            // HorizontalScrollView/ScrollView ancestors honour this request.
            card.requestRectangleOnScreen(rect, false);
        });
    }

    private void restoreOnDismiss(AlertDialog dialog) {
        dialog.setOnDismissListener(d -> {
            if (overlayVisible(imageOverlay)) {
                restoreImageFocus();
            } else if (overlayVisible(manageOverlay)) {
                restoreManageFocus();
            } else if (overlayVisible(settingsOverlay)) {
                openSettings();
            } else {
                restoreMainFocus();
            }
        });
    }

    private HorizontalScrollView hScroll(LinearLayout row) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        scrollContainerNoFocus(hs);
        scrollContainerNoFocus(row);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(dp(4), dp(8), dp(4), dp(8));
        hs.addView(row);
        return hs;
    }

    private LinearLayout sectionTitle(String s, String count) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(14), dp(4), dp(2));
        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(text(s, 19, Color.WHITE, true));
        View bar = new View(this);
        bar.setBackground(shape(accent(), 0, 0, 2));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(38), dp(3));
        blp.topMargin = dp(4);
        titleCol.addView(bar, blp);
        row.addView(titleCol);
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        row.addView(text(count, 13, muted(), false));
        return row;
    }

    private int lighten(int color, float f) {
        return Color.rgb(
                (int) (Color.red(color) + (255 - Color.red(color)) * f),
                (int) (Color.green(color) + (255 - Color.green(color)) * f),
                (int) (Color.blue(color) + (255 - Color.blue(color)) * f));
    }

    private int darken(int color, float f) {
        return Color.rgb(
                (int) (Color.red(color) * (1 - f)),
                (int) (Color.green(color) * (1 - f)),
                (int) (Color.blue(color) * (1 - f)));
    }

    private View addFavoriteTile() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        makeRemoteFocusable(card);
        card.setPadding(dp(14), dp(14), dp(14), dp(10));
        card.setBackground(cardBg(false));
        TextView plus = text("+", 30, accent(), true);
        plus.setGravity(Gravity.CENTER);
        card.addView(plus);
        TextView label = text("إضافة", 14, Color.WHITE, false);
        label.setGravity(Gravity.CENTER);
        card.addView(label);
        card.setOnFocusChangeListener((v, has) -> {
            if (has) {
                mainFocusType = FOCUS_ADD_TILE;
                focusFavRow = true;
                focusIndex = favRowPkgs.size();
            }
            v.setBackground(cardBg(has));
            v.animate().scaleX(has ? 1.09f : 1f).scaleY(has ? 1.09f : 1f)
                    .setDuration(160).start();
        });
        card.setOnClickListener(v -> showAddFavorite());
        return card;
    }

    private void showAddFavorite() {
        Set<String> favs = stringSet("favorites");
        List<AppEntry> candidates = new ArrayList<>();
        for (AppEntry e : visibleApps()) if (!favs.contains(e.pkg)) candidates.add(e);
        if (candidates.isEmpty()) {
            Toast.makeText(this, "كل تطبيقاتك في المفضلة", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) labels[i] = candidates.get(i).label;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("إضافة للمفضلة")
                .setItems(labels, (d, which) -> {
                    String pkg = candidates.get(which).pkg;
                    favs.add(pkg);
                    prefs.edit().putStringSet("favorites", favs).apply();
                    pendingFocusPkg = pkg;
                    pendingFocusFavRow = true;
                    buildUi();
                })
                .create();
        restoreOnDismiss(dialog);
        showDialog(dialog);
    }

    /** Opens the receiver's Wi-Fi/network settings so the network can be changed. */
    private void openWifiSettings() {
        String[] actions = {Settings.ACTION_WIFI_SETTINGS,
                "android.settings.NETWORK_SETTINGS", Settings.ACTION_SETTINGS};
        for (String action : actions) {
            try {
                startActivity(new Intent(action)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception ignored) {}
        }
        Toast.makeText(this, "ما قدرت أفتح إعدادات الواي فاي، افتحها من إعدادات الرسيفر",
                Toast.LENGTH_LONG).show();
    }

    /** Bottom hints row like the design: navigation hints, brand line. */
    private LinearLayout buildFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(4), dp(10), dp(4), 0);
        TextView brand = text("الحربي TV  •  تجربة مشاهدة أرقى", 12, 0xFFD8C49A, false);
        footer.addView(brand);
        View spacer = new View(this);
        footer.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView hints = text("✥ للتنقل    •    Enter للفتح    •    ← رجوع"
                + "    •    اضغط مطولًا على تطبيق لخياراته", 12, muted(), false);
        footer.addView(hints);
        return footer;
    }

    /** Gold TV-with-play logo drawn in code, like the design picture. */
    private final class LogoView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        LogoView(android.content.Context c) { super(c); setFocusable(false); }
        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            float cx = w / 2f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2.4f));
            paint.setColor(accent());
            // Antennae.
            canvas.drawLine(cx, h * 0.30f, cx - w * 0.30f, h * 0.04f, paint);
            canvas.drawLine(cx, h * 0.30f, cx + w * 0.30f, h * 0.04f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx - w * 0.30f, h * 0.04f, dp(2.2f), paint);
            canvas.drawCircle(cx + w * 0.30f, h * 0.04f, dp(2.2f), paint);
            // Screen with double gold rim.
            paint.setStyle(Paint.Style.STROKE);
            android.graphics.RectF outer = new android.graphics.RectF(
                    w * 0.06f, h * 0.28f, w * 0.94f, h * 0.88f);
            canvas.drawRoundRect(outer, dp(9), dp(9), paint);
            paint.setStrokeWidth(dp(1.2f));
            android.graphics.RectF inner = new android.graphics.RectF(
                    w * 0.13f, h * 0.35f, w * 0.87f, h * 0.81f);
            canvas.drawRoundRect(inner, dp(7), dp(7), paint);
            // Play triangle.
            paint.setStyle(Paint.Style.FILL);
            Path play = new Path();
            play.moveTo(cx - w * 0.10f, h * 0.46f);
            play.lineTo(cx - w * 0.10f, h * 0.70f);
            play.lineTo(cx + w * 0.16f, h * 0.58f);
            play.close();
            canvas.drawPath(play, paint);
            // Stand line.
            paint.setStrokeWidth(dp(2.2f));
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(cx - w * 0.22f, h * 0.96f, cx + w * 0.22f, h * 0.96f, paint);
        }
    }

    /** Thin gold line icon for a prayer slot, drawn in code. */
    private final class PrayerIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind; // 0 mosque, 1 sunrise, 2 sun, 3 cloud-sun, 4 sunset
        private int color = 0xFFF5C15C;
        PrayerIconView(android.content.Context c, int kind) {
            super(c);
            this.kind = kind;
            setFocusable(false);
        }
        void setIconColor(int c) { color = c; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            float cx = w / 2f, cy = h / 2f;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.7f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            if (kind == 0) { // mosque: dome + two minarets
                float base = h * 0.86f;
                canvas.drawLine(w * 0.10f, base, w * 0.90f, base, paint);
                android.graphics.RectF dome = new android.graphics.RectF(
                        cx - w * 0.20f, h * 0.30f, cx + w * 0.20f, base);
                canvas.drawArc(dome, 180, 180, false, paint);
                canvas.drawLine(cx, h * 0.30f, cx, h * 0.16f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, h * 0.13f, dp(1.8f), paint);
                paint.setStyle(Paint.Style.STROKE);
                for (float x : new float[]{w * 0.16f, w * 0.84f}) {
                    canvas.drawLine(x, base, x, h * 0.26f, paint);
                    Path cap = new Path();
                    cap.moveTo(x - w * 0.07f, h * 0.26f);
                    cap.lineTo(x, h * 0.10f);
                    cap.lineTo(x + w * 0.07f, h * 0.26f);
                    canvas.drawPath(cap, paint);
                    canvas.drawLine(x - w * 0.08f, h * 0.44f, x + w * 0.08f, h * 0.44f, paint);
                }
                // Door arch.
                android.graphics.RectF door = new android.graphics.RectF(
                        cx - w * 0.07f, h * 0.58f, cx + w * 0.07f, base);
                canvas.drawArc(door, 180, 180, false, paint);
                canvas.drawLine(cx - w * 0.07f, h * 0.65f, cx - w * 0.07f, base, paint);
                canvas.drawLine(cx + w * 0.07f, h * 0.65f, cx + w * 0.07f, base, paint);
            } else if (kind == 2) { // sun
                canvas.drawCircle(cx, cy, w * 0.20f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    canvas.drawLine(
                            cx + (float) Math.cos(a) * w * 0.28f,
                            cy + (float) Math.sin(a) * w * 0.28f,
                            cx + (float) Math.cos(a) * w * 0.40f,
                            cy + (float) Math.sin(a) * w * 0.40f, paint);
                }
            } else if (kind == 3) { // cloud with sun
                canvas.drawCircle(w * 0.66f, h * 0.34f, w * 0.15f, paint);
                for (int i = 0; i < 5; i++) {
                    double a = -Math.PI * 0.9 + i * Math.PI / 4.5;
                    canvas.drawLine(
                            w * 0.66f + (float) Math.cos(a) * w * 0.21f,
                            h * 0.34f + (float) Math.sin(a) * w * 0.21f,
                            w * 0.66f + (float) Math.cos(a) * w * 0.29f,
                            h * 0.34f + (float) Math.sin(a) * w * 0.29f, paint);
                }
                Path cloud = new Path();
                cloud.moveTo(w * 0.18f, h * 0.78f);
                cloud.arcTo(new android.graphics.RectF(w * 0.12f, h * 0.48f, w * 0.48f, h * 0.82f), 90, 180);
                cloud.arcTo(new android.graphics.RectF(w * 0.36f, h * 0.40f, w * 0.72f, h * 0.78f), 180, 180);
                cloud.lineTo(w * 0.82f, h * 0.78f);
                canvas.drawPath(cloud, paint);
            } else { // sunrise (1) / sunset (4): half sun over horizon
                float horizon = h * 0.72f;
                android.graphics.RectF sun = new android.graphics.RectF(
                        cx - w * 0.22f, horizon - w * 0.22f, cx + w * 0.22f, horizon + w * 0.22f);
                canvas.drawArc(sun, 180, 180, false, paint);
                for (int i = 0; i < 5; i++) {
                    double a = Math.PI + i * Math.PI / 4;
                    canvas.drawLine(
                            cx + (float) Math.cos(a) * w * 0.30f,
                            horizon + (float) Math.sin(a) * w * 0.30f,
                            cx + (float) Math.cos(a) * w * 0.40f,
                            horizon + (float) Math.sin(a) * w * 0.40f, paint);
                }
                canvas.drawLine(w * 0.08f, horizon, w * 0.92f, horizon, paint);
                canvas.drawLine(w * 0.24f, h * 0.88f, w * 0.76f, h * 0.88f, paint);
                // Small arrow: up for sunrise, down for sunset.
                float ay = kind == 1 ? h * 0.20f : h * 0.34f;
                float dir = kind == 1 ? -1 : 1;
                canvas.drawLine(cx, ay - dir * dp(5), cx, ay + dir * dp(5), paint);
                canvas.drawLine(cx, ay + dir * dp(6), cx - dp(4), ay + dir * dp(1), paint);
                canvas.drawLine(cx, ay + dir * dp(6), cx + dp(4), ay + dir * dp(1), paint);
            }
        }
    }

    private LinearLayout buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        // Right side (start in RTL): logo + name + subtitle, like the design.
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brandCol = new LinearLayout(this);
        brandCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        brandRow.addView(text("الحربي", 27, Color.WHITE, true));
        brandRow.addView(text(" TV", 27, accent(), true));
        brandCol.addView(brandRow);
        greetingView = text("واجهة التلفاز الرئيسية", 13, 0xFFD8C49A, false);
        brandCol.addView(greetingView);
        right.addView(brandCol);
        LogoView logo = new LogoView(this);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(58), dp(52));
        logoLp.setMarginStart(dp(12));
        right.addView(logo, logoLp);
        header.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Left side, visual order: gear, wifi capsule, divider, clock/date.
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        clockView = text("", 27, Color.WHITE, true);
        dateView = text("", 13, 0xFFD8C49A, false);
        left.addView(clockView);
        left.addView(dateView);
        header.addView(left);

        View divider = new View(this);
        divider.setBackgroundColor(0x55D8C49A);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(1), dp(38));
        dlp.setMarginStart(dp(18));
        dlp.setMarginEnd(dp(18));
        header.addView(divider, dlp);

        wifiView = text("الواي فاي", 14, Color.WHITE, true);
        wifiView.setGravity(Gravity.CENTER);
        wifiView.setPadding(dp(18), dp(9), dp(18), dp(9));
        wifiView.setBackground(shape(0x99101D36, 0x66D8C49A, 1, 28));
        wifiView.setContentDescription("الواي فاي، اضغط لتغيير الشبكة");
        makeRemoteFocusable(wifiView);
        wifiView.setId(wifiButtonId);
        wifiView.setNextFocusLeftId(settingsButtonId);
        wifiView.setOnFocusChangeListener((v, has) -> {
            if (has) mainFocusType = FOCUS_WIFI;
            v.setBackground(has ? shape(accent(), accent(), 2, 28)
                    : shape(0x99101D36, 0x66D8C49A, 1, 28));
            v.setScaleX(has ? 1.06f : 1f);
            v.setScaleY(has ? 1.06f : 1f);
            updateWifi();
        });
        wifiView.setOnClickListener(v -> openWifiSettings());
        wifiButton = wifiView;
        header.addView(wifiView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView gear = text("⚙", 20, 0xFFD8C49A, true);
        gear.setGravity(Gravity.CENTER);
        makeRemoteFocusable(gear);
        gear.setId(settingsButtonId);
        gear.setContentDescription("الإعدادات");
        gear.setBackground(shape(0x99101D36, 0x66D8C49A, 1, 28));
        gear.setOnFocusChangeListener((v, has) -> {
            if (has) mainFocusType = FOCUS_GEAR;
            v.setBackground(has ? shape(accent(), 0, 0, 28)
                    : shape(0x99101D36, 0x66D8C49A, 1, 28));
            gear.setTextColor(has ? 0xFF0A1428 : 0xFFD8C49A);
            v.setScaleX(has ? 1.1f : 1f);
            v.setScaleY(has ? 1.1f : 1f);
        });
        gear.setNextFocusRightId(wifiButtonId);
        gear.setOnClickListener(v -> openSettings());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(44), dp(44));
        glp.setMarginStart(dp(14));
        header.addView(gear, glp);
        settingsButton = gear;
        return header;
    }

    private View fillRow(LinearLayout row, List<AppEntry> apps, boolean favRowFlag) {
        View first = null;
        Set<String> hidden = stringSet("hidden");
        int index = 0;
        for (AppEntry e : apps) {
            View card = appCard(e, hidden.contains(e.pkg), !favRowFlag, favRowFlag, index);
            (favRowFlag ? favCards : appCards).put(e.pkg, card);
            (favRowFlag ? favRowPkgs : appsRowPkgs).add(e.pkg);
            index++;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tileWidth(), tileHeight());
            lp.setMarginEnd(dp(12));
            row.addView(card, lp);
            if (first == null) first = card;
        }
        if (apps.isEmpty() && !favRowFlag) {
            TextView empty = text("ما لقيت تطبيقات تلفزيون مثبتة.", 16, muted(), false);
            row.addView(empty);
        }
        return first;
    }

    private View appCard(AppEntry e, boolean isHidden, boolean topRow,
                         boolean favRowFlag, int index) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        makeRemoteFocusable(card);
        card.setPadding(dp(8), dp(10), dp(8), dp(6));
        card.setBackground(cardBg(false));
        if (isHidden) card.setAlpha(0.45f);

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(e.icon);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

        TextView label = text(e.label + (isHidden ? " (مخفي)" : ""), 13, Color.WHITE, false);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setPadding(0, dp(6), 0, 0);
        card.addView(label);

        if (topRow) card.setNextFocusUpId(settingsButtonId);
        card.setOnFocusChangeListener((v, has) -> {
            if (has) {
                mainFocusType = FOCUS_CARD;
                focusPkg = e.pkg;
                focusFavRow = favRowFlag;
                focusIndex = index;
            }
            v.setBackground(cardBg(has));
            v.setElevation(has ? dp(10) : 0);
            v.animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f)
                    .setDuration(160).start();
        });
        card.setOnClickListener(v -> launch(e));
        card.setOnLongClickListener(v -> { showAppOptions(e); return true; });
        // Remote long-press is handled in dispatchKeyEvent (v12); the tag
        // carries the options action for the focused tile.
        card.setTag((Runnable) () -> showAppOptions(e));
        return card;
    }

    private android.graphics.drawable.Drawable cardBg(boolean focused) {
        GradientDrawable inner = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                focused ? new int[]{0xF21B2C4C, 0xF20A1628}
                        : new int[]{0xD9122242, 0xD90A1628});
        inner.setCornerRadius(dp(14));
        inner.setStroke(dp(focused ? 2 : 1), focused ? accent() : 0x40FFFFFF);
        if (!focused) return inner;
        // Soft gold glow halo around the focused tile, like the design.
        GradientDrawable halo = new GradientDrawable();
        halo.setColor(0x2AF5B82E);
        halo.setCornerRadius(dp(17));
        halo.setStroke(dp(2), 0x99F5B82E);
        LayerDrawable layers = new LayerDrawable(
                new android.graphics.drawable.Drawable[]{halo, inner});
        layers.setLayerInset(1, dp(4), dp(4), dp(4), dp(4));
        return layers;
    }

    private void showAppOptions(AppEntry e) {
        Set<String> favs = stringSet("favorites");
        Set<String> hidden = stringSet("hidden");
        boolean isFav = favs.contains(e.pkg);
        boolean isHidden = hidden.contains(e.pkg);
        List<String> opts = new ArrayList<>();
        opts.add("فتح");
        opts.add(isFav ? "إزالة من المفضلة" : "إضافة للمفضلة");
        opts.add(isHidden ? "إظهار في الواجهة" : "إخفاء من الواجهة");
        opts.add("تقديم في الترتيب");
        opts.add("تأخير في الترتيب");
        opts.add(e.system ? "حذف التطبيق (مدمج)" : "حذف التطبيق");
        opts.add("معلومات التطبيق");
        String[] options = opts.toArray(new String[0]);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(e.label)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        launch(e);
                    } else if (which == 1) {
                        if (isFav) favs.remove(e.pkg); else favs.add(e.pkg);
                        prefs.edit().putStringSet("favorites", favs).apply();
                        buildUi();
                    } else if (which == 2) {
                        if (isHidden) hidden.remove(e.pkg); else hidden.add(e.pkg);
                        prefs.edit().putStringSet("hidden", hidden).apply();
                        buildUi();
                    } else if (which == 3 || which == 4) {
                        moveApp(e, which == 3 ? -1 : 1);
                    } else if (which == 5) {
                        requestDelete(e);
                    } else if (which == 6) {
                        showAppInfo(e);
                    }
                })
                .create();
        restoreOnDismiss(dialog);
        showDialog(dialog);
    }

    private void requestDelete(AppEntry e) {
        if (e.system) {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("حذف " + e.label)
                    .setMessage("هذا تطبيق مدمج مع نظام الرسيفر، فما ينحذف من هنا. "
                            + "تقدر تخفيه من الواجهة، أو تعطّله من تطبيق الحربي TV Manager بالجوال "
                            + "(قسم التنظيف) مع إمكانية التراجع.")
                    .setPositiveButton("إخفاء من الواجهة", (d, w) -> {
                        Set<String> hidden = stringSet("hidden");
                        hidden.add(e.pkg);
                        prefs.edit().putStringSet("hidden", hidden).apply();
                        buildUi();
                        Toast.makeText(this, "أُخفي " + e.label + " من الواجهة", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("إلغاء", null)
                    .create();
            restoreOnDismiss(dialog);
            showDialog(dialog);
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + e.pkg));
            startActivity(intent);
        } catch (Exception ex) {
            try {
                Intent intent = new Intent(Intent.ACTION_UNINSTALL_PACKAGE,
                        Uri.parse("package:" + e.pkg));
                startActivity(intent);
            } catch (Exception ignored) {
                Toast.makeText(this, "ما قدرت أفتح حذف " + e.label, Toast.LENGTH_LONG).show();
            }
        }
    }

    private void showAppInfo(AppEntry e) {
        String version = "";
        long sizeMb = -1;
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(e.pkg, 0);
            version = pi.versionName == null ? "" : pi.versionName;
            if (pi.applicationInfo != null && pi.applicationInfo.sourceDir != null) {
                sizeMb = new java.io.File(pi.applicationInfo.sourceDir).length() / (1024 * 1024);
            }
        } catch (Exception ignored) {}
        String msg = "الحزمة: " + e.pkg
                + (version.isEmpty() ? "" : "\nالإصدار: " + version)
                + (sizeMb >= 0 ? "\nالحجم التقريبي: " + sizeMb + " م.ب" : "")
                + "\nالنوع: " + (e.system ? "مدمج مع النظام" : "مثبّت من المستخدم");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(e.label)
                .setMessage(msg)
                .setPositiveButton("إعدادات النظام", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + e.pkg)));
                    } catch (Exception ignored) {
                        Toast.makeText(this, "ما قدرت أفتح إعدادات التطبيق", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("إغلاق", null)
                .create();
        restoreOnDismiss(dialog);
        showDialog(dialog);
    }

    private void moveApp(AppEntry e, int delta) {
        List<String> order = new ArrayList<>();
        for (AppEntry a : allApps) order.add(a.pkg);
        int i = order.indexOf(e.pkg);
        int j = i + delta;
        if (i < 0 || j < 0 || j >= order.size()) return;
        Collections.swap(order, i, j);
        prefs.edit().putString("order", String.join(",", order)).apply();
        loadApps();
        buildUi();
    }

    // ---------------------------------------------------------------- prayer

    private LinearLayout buildPrayerCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(8), dp(14), dp(8));
        card.setBackground(shape(0xCC071426, 0x66C9A44A, 1, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        card.setLayoutParams(lp);

        // Line icons like the design: mosque, sunrise, sun, cloud, sunset, mosque.
        int[] kinds = {0, 1, 2, 3, 4, 0};
        for (int i = 0; i < PrayerTimes.KEYS.length; i++) {
            if (i > 0) card.addView(prayerDivider());
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER);
            box.setPadding(dp(6), dp(6), dp(6), dp(5));
            box.setBackground(shape(0x00000000, 0, 0, 14));
            prayerBoxes[i] = box;
            prayerIconViews[i] = new PrayerIconView(this, kinds[i]);
            box.addView(prayerIconViews[i],
                    new LinearLayout.LayoutParams(dp(32), dp(25)));
            prayerNameViews[i] = text(PrayerTimes.NAMES[i], 14, 0xFFE8EDF5, false);
            prayerNameViews[i].setGravity(Gravity.CENTER);
            prayerNameViews[i].setPadding(0, dp(3), 0, 0);
            prayerTimeViews[i] = text("—", 16, Color.WHITE, true);
            prayerTimeViews[i].setGravity(Gravity.CENTER);
            prayerMarkViews[i] = text("", 11, accent(), true);
            prayerMarkViews[i].setGravity(Gravity.CENTER);
            box.addView(prayerNameViews[i]);
            box.addView(prayerTimeViews[i]);
            box.addView(prayerMarkViews[i]);
            card.addView(box, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        // City at the far end (left in RTL), like the design. No invented
        // weather: city name only, with a small caption.
        card.addView(prayerDivider());
        LinearLayout cityBox = new LinearLayout(this);
        cityBox.setOrientation(LinearLayout.VERTICAL);
        cityBox.setGravity(Gravity.CENTER);
        cityBox.setPadding(dp(10), dp(8), dp(10), dp(8));
        prayerCityView = text("", 16, Color.WHITE, true);
        prayerCityView.setGravity(Gravity.CENTER);
        nextPrayerBadge = text("مواقيت الصلاة", 12, muted(), false);
        nextPrayerBadge.setGravity(Gravity.CENTER);
        cityBox.addView(prayerCityView);
        cityBox.addView(nextPrayerBadge);
        card.addView(cityBox, new LinearLayout.LayoutParams(
                dp(132), ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private View prayerDivider() {
        View d = new View(this);
        d.setBackgroundColor(0x33D8C49A);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(1), dp(56));
        lp.setMarginStart(dp(2));
        lp.setMarginEnd(dp(2));
        d.setLayoutParams(lp);
        return d;
    }

    /** Remaining time to a prayer as HH:MM:SS, like the design pill. */
    private String remainingClock(String hhmm) {
        int target = PrayerTimes.toMinutes(hhmm);
        if (target < 0) return "";
        Calendar now = Calendar.getInstance();
        int nowSec = now.get(Calendar.HOUR_OF_DAY) * 3600
                + now.get(Calendar.MINUTE) * 60 + now.get(Calendar.SECOND);
        int diff = target * 60 - nowSec;
        if (diff < 0) diff += 24 * 3600;
        return String.format(Locale.US, "%02d:%02d:%02d",
                diff / 3600, (diff % 3600) / 60, diff % 60);
    }

    private void loadPrayer() {
        int city = prefs.getInt("city", 0);
        int method = prefs.getInt("method", 0);
        PrayerTimes.load(this, city, method, (times, fromCache) -> runOnUiThread(() -> {
            if (times != null) prayerTimes = times;
            updatePrayerViews();
        }));
    }

    private void updatePrayerViews() {
        if (nextPrayerBadge == null) return;
        int city = prefs.getInt("city", 0);
        prayerCityView.setText("📍 " + PrayerTimes.CITY_AR[city]);
        if (prayerTimes == null) {
            nextPrayerBadge.setText("غير متاحة حاليًا");
            return;
        }
        nextPrayerBadge.setText("مواقيت الصلاة");
        int[] left = new int[1];
        int next = PrayerTimes.nextPrayer(prayerTimes, left);
        int current = PrayerTimes.currentPrayer(prayerTimes);
        for (int i = 0; i < PrayerTimes.KEYS.length; i++) {
            if (prayerTimeViews[i] == null) continue;
            prayerTimeViews[i].setText(PrayerTimes.format12(prayerTimes[i]));
            if (i == next) {
                // Next prayer: solid gold card with remaining-time pill.
                GradientDrawable gold = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0xFFF7D488, 0xFFE3A93C});
                gold.setCornerRadius(dp(14));
                prayerBoxes[i].setBackground(gold);
                prayerIconViews[i].setIconColor(0xFF5A3E08);
                prayerNameViews[i].setTextColor(0xFF2A1D05);
                prayerNameViews[i].setTypeface(Typeface.DEFAULT_BOLD);
                prayerTimeViews[i].setTextColor(0xFF2A1D05);
                prayerMarkViews[i].setText("◷ المتبقي " + remainingClock(prayerTimes[i]));
                prayerMarkViews[i].setTextColor(0xFF2A1D05);
                prayerMarkViews[i].setBackground(shape(0x33000000, 0, 0, 10));
                prayerMarkViews[i].setPadding(dp(8), dp(1), dp(8), dp(1));
            } else if (i == current) {
                prayerBoxes[i].setBackground(shape(0x00000000, 0, 0, 14));
                prayerIconViews[i].setIconColor(0xFFF5C15C);
                prayerNameViews[i].setTextColor(Color.WHITE);
                prayerNameViews[i].setTypeface(Typeface.DEFAULT_BOLD);
                prayerTimeViews[i].setTextColor(Color.WHITE);
                prayerMarkViews[i].setText("✓ الآن");
                prayerMarkViews[i].setTextColor(0xFF35D07F);
                prayerMarkViews[i].setBackground(null);
                prayerMarkViews[i].setPadding(0, 0, 0, 0);
            } else {
                prayerBoxes[i].setBackground(shape(0x00000000, 0, 0, 14));
                prayerIconViews[i].setIconColor(0xFFF5C15C);
                prayerNameViews[i].setTextColor(0xFFE8EDF5);
                prayerNameViews[i].setTypeface(Typeface.DEFAULT);
                prayerTimeViews[i].setTextColor(Color.WHITE);
                prayerMarkViews[i].setText("");
                prayerMarkViews[i].setBackground(null);
                prayerMarkViews[i].setPadding(0, 0, 0, 0);
            }
        }
    }

    // ------------------------------------------------- app management (v6)
    // Hidden apps stay reachable: settings -> التطبيقات المخفية / إدارة كل
    // التطبيقات. Every row can be shown/hidden, opened, favorited, deleted
    // (system confirmation) or inspected, even while hidden from home.

    private void openManageApps(boolean hiddenOnly) {
        boolean wasVisible = overlayVisible(manageOverlay);
        if (manageHiddenOnly != hiddenOnly) {
            manageHiddenOnly = hiddenOnly;
            // Tab switch keeps the cursor on the tab; opening fresh from
            // settings lands on the first row (manageFocusKey == null).
            if (wasVisible) {
                manageFocusKey = hiddenOnly ? "tab_hidden" : "tab_all";
                manageFocusIndex = 0;
            }
            // Rebuild the overlay for the other tab in place.
            if (root != null && manageOverlay != null) {
                root.removeView(manageOverlay);
                manageOverlay = buildManageApps();
                root.addView(manageOverlay, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }
        if (manageOverlay == null) return;
        manageOverlay.setVisibility(View.VISIBLE);
        updateOverlayFocusBlock();
        restoreManageFocus();
    }

    private void closeManageApps() {
        if (manageOverlay != null) manageOverlay.setVisibility(View.GONE);
        updateOverlayFocusBlock();
        openSettings();
    }

    private void restoreManageFocus() {
        if (manageOverlay == null) return;
        handler.post(() -> {
            if (manageOverlay.getVisibility() != View.VISIBLE) return;
            View target = null;
            if ("tab_hidden".equals(manageFocusKey)) target = manageTabHidden;
            else if ("tab_all".equals(manageFocusKey)) target = manageTabAll;
            else if ("close".equals(manageFocusKey)) target = manageClose;
            else if (manageFocusKey != null) {
                int i = manageRowPkgs.indexOf(manageFocusKey);
                if (i >= 0) target = manageRowViews.get(i);
            }
            if (target == null && !manageRowViews.isEmpty()) {
                // The app left this list (shown/deleted): nearest row, same spot.
                int idx = Math.max(0, Math.min(manageFocusIndex, manageRowViews.size() - 1));
                target = manageRowViews.get(idx);
            }
            if (target == null) target = manageTabHidden;
            focusView(target);
        });
    }

    private FrameLayout buildManageApps() {
        manageRowViews.clear();
        manageRowPkgs.clear();
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xE605070A);
        overlay.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout panelBox = new LinearLayout(this);
        panelBox.setOrientation(LinearLayout.VERTICAL);
        panelBox.setPadding(dp(32), dp(26), dp(32), dp(26));
        panelBox.setBackground(shape(panel(), accent(), 1, 22));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(980), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.CENTER;
        lp.topMargin = dp(30);
        lp.bottomMargin = dp(30);
        overlay.addView(panelBox, lp);

        panelBox.addView(text(manageHiddenOnly ? "👁 التطبيقات المخفية" : "🗂 إدارة كل التطبيقات",
                28, Color.WHITE, true));
        TextView sub = text(manageHiddenOnly
                ? "هذي التطبيقات مخفية من الشاشة الرئيسية. اضغط على أي واحد للإظهار أو الفتح أو الحذف."
                : "كل التطبيقات المثبتة، حتى المخفية منها. اضغط على أي واحد للإظهار أو الإخفاء أو الحذف.",
                15, muted(), false);
        sub.setPadding(0, dp(6), 0, dp(16));
        panelBox.addView(sub);

        // Tabs: المخفية | الكل
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int hiddenCount = 0;
        Set<String> hiddenSet = stringSet("hidden");
        for (AppEntry e : allApps) if (hiddenSet.contains(e.pkg)) hiddenCount++;
        manageTabHidden = manageTabButton("التطبيقات المخفية (" + hiddenCount + ")",
                manageHiddenOnly, "tab_hidden", () -> openManageApps(true));
        manageTabAll = manageTabButton("كل التطبيقات (" + allApps.size() + ")",
                !manageHiddenOnly, "tab_all", () -> openManageApps(false));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, dp(56), 1f);
        tlp.setMarginEnd(dp(12));
        tabs.addView(manageTabHidden, tlp);
        tabs.addView(manageTabAll, new LinearLayout.LayoutParams(0, dp(56), 1f));
        panelBox.addView(tabs);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scrollContainerNoFocus(scroll);
        LinearLayout list = new LinearLayout(this);
        scrollContainerNoFocus(list);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(14), 0, dp(6));
        scroll.addView(list);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        panelBox.addView(scroll, slp);

        Set<String> favs = stringSet("favorites");
        int index = 0;
        for (AppEntry e : allApps) {
            boolean isHidden = hiddenSet.contains(e.pkg);
            if (manageHiddenOnly && !isHidden) continue;
            list.addView(manageRow(e, isHidden, favs.contains(e.pkg), index));
            index++;
        }
        if (index == 0) {
            TextView empty = text("ما فيه تطبيقات مخفية الحين ✅\n"
                    + "إذا أخفيت تطبيق من الشاشة الرئيسية بالضغط المطول، بتلقاه هنا "
                    + "وتقدر تظهره أو تفتحه أو تحذفه.", 18, Color.WHITE, false);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(dp(6), 1f);
            empty.setPadding(dp(20), dp(48), dp(20), dp(48));
            list.addView(empty);
        }

        Button close = new Button(this);
        close.setText("رجوع للإعدادات");
        close.setTextSize(18);
        close.setTextColor(0xFF0A1428);
        close.setBackground(shape(accent(), 0, 0, 14));
        manageClose = close;
        makeRemoteFocusable(close);
        close.setOnFocusChangeListener((v, has) -> {
            if (has) manageFocusKey = "close";
            v.setBackground(has ? shape(accent(), 0xFF0A1428, 3, 14)
                    : shape(accent(), 0, 0, 14));
            v.setScaleX(has ? 1.02f : 1f);
            v.setScaleY(has ? 1.02f : 1f);
        });
        close.setOnClickListener(v -> closeManageApps());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        clp.topMargin = dp(14);
        panelBox.addView(close, clp);
        scrollContainerNoFocus(panelBox);
        scrollContainerNoFocus(tabs);
        wireManageFocus();
        return overlay;
    }

    private Button manageTabButton(String label, boolean selected, String key, Runnable action) {
        Button b = new Button(this);
        makeRemoteFocusable(b);
        b.setText(label);
        b.setTextSize(18);
        b.setTextColor(selected ? 0xFF0A1428 : Color.WHITE);
        b.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        b.setBackground(selected ? shape(accent(), accent(), 1, 14)
                : shape(0xFF0D1830, 0xFF2C3E5E, 1, 14));
        b.setOnFocusChangeListener((v, has) -> {
            if (has) manageFocusKey = key;
            v.setBackground(has ? shape(selected ? accent() : 0xFF0D1830,
                            selected ? 0xFF0A1428 : accent(), 3, 14)
                    : selected ? shape(accent(), accent(), 1, 14)
                    : shape(0xFF0D1830, 0xFF2C3E5E, 1, 14));
            v.setScaleX(has ? 1.02f : 1f);
            v.setScaleY(has ? 1.02f : 1f);
        });
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private View manageRow(AppEntry e, boolean isHidden, boolean isFav, int index) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        makeRemoteFocusable(row);
        row.setPadding(dp(18), dp(12), dp(18), dp(12));
        row.setBackground(shape(0xFF0D1830, 0xFF2C3E5E, 1, 16));
        manageRowViews.add(row);
        manageRowPkgs.add(e.pkg);

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(e.icon);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(52), dp(52));
        ilp.setMarginEnd(dp(18));
        row.addView(icon, ilp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = text(e.label, 20, Color.WHITE, true);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(label);
        TextView pkg = text(e.pkg, 13, muted(), false);
        pkg.setSingleLine(true);
        pkg.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(pkg);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        StringBuilder badges = new StringBuilder();
        badges.append(isHidden ? "🙈 مخفي" : "👁 ظاهر");
        if (isFav) badges.append("  •  ★ مفضلة");
        if (e.system) badges.append("  •  مدمج");
        TextView badge = text(badges.toString(), 15,
                isHidden ? accent() : 0xFF2DD4BF, true);
        row.addView(badge);

        row.setOnFocusChangeListener((v, has) -> {
            if (has) {
                manageFocusKey = e.pkg;
                manageFocusIndex = index;
            }
            v.setBackground(has ? shape(0xFF14264A, accent(), 3, 16)
                    : shape(0xFF0D1830, 0xFF2C3E5E, 1, 16));
            v.animate().scaleX(has ? 1.015f : 1f).scaleY(has ? 1.015f : 1f)
                    .setDuration(120).start();
        });
        row.setOnClickListener(v -> showManageOptions(e));
        row.setOnLongClickListener(v -> { showManageOptions(e); return true; });
        row.setTag((Runnable) () -> showManageOptions(e));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(82));
        rlp.bottomMargin = dp(10);
        row.setLayoutParams(rlp);
        return row;
    }

    private void showManageOptions(AppEntry e) {
        Set<String> favs = stringSet("favorites");
        Set<String> hidden = stringSet("hidden");
        boolean isFav = favs.contains(e.pkg);
        boolean isHidden = hidden.contains(e.pkg);
        List<String> opts = new ArrayList<>();
        opts.add("فتح");
        opts.add(isHidden ? "إظهار في الشاشة الرئيسية" : "إخفاء من الشاشة الرئيسية");
        opts.add(isFav ? "إزالة من المفضلة" : "إضافة للمفضلة");
        opts.add(e.system ? "حذف التطبيق (مدمج)" : "حذف التطبيق");
        opts.add("معلومات التطبيق");
        String[] options = opts.toArray(new String[0]);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(e.label + (isHidden ? "  (مخفي)" : ""))
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        launch(e);
                    } else if (which == 1) {
                        if (isHidden) hidden.remove(e.pkg); else hidden.add(e.pkg);
                        prefs.edit().putStringSet("hidden", hidden).apply();
                        Toast.makeText(this, isHidden
                                ? "صار " + e.label + " ظاهرًا بالشاشة الرئيسية"
                                : "أُخفي " + e.label + "، وتلقاه هنا بالإعدادات",
                                Toast.LENGTH_SHORT).show();
                        buildUi();
                    } else if (which == 2) {
                        if (isFav) favs.remove(e.pkg); else favs.add(e.pkg);
                        prefs.edit().putStringSet("favorites", favs).apply();
                        buildUi();
                    } else if (which == 3) {
                        requestDelete(e);
                    } else if (which == 4) {
                        showAppInfo(e);
                    }
                })
                .create();
        restoreOnDismiss(dialog);
        showDialog(dialog);
    }

    /** v15: confirm, then truly clear the slot back to the original. */
    private void confirmResetOriginal(boolean saver) {
        boolean has = saver ? !listImages(saverDir()).isEmpty()
                || PhoneImages.sharedFile(true) != null
                : currentWallpaperFile() != null
                || PhoneImages.sharedFile(false) != null;
        if (!has) {
            Toast.makeText(this, saver
                    ? "شاشة التوقف أصلية أصلًا 🌙"
                    : "الخلفية أصلية أصلًا 🖼", Toast.LENGTH_SHORT).show();
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(saver ? "الرجوع لشاشة التوقف الأصلية؟"
                        : "الرجوع للخلفية الأصلية؟")
                .setMessage(saver
                        ? "بتنحذف صور شاشة التوقف المحفوظة بالتطبيق والصورة المرسلة من الجوال، وترجع الخلفية الصحراوية الليلية الأصلية على طول. صور معرض الرسيفر ما تنمس."
                        : "بتنحذف صور الخلفية المحفوظة بالتطبيق والصورة المرسلة من الجوال، وترجع الخلفية الصحراوية الليلية الأصلية على طول. صور معرض الرسيفر ما تنمس.")
                .setPositiveButton("نعم، رجوع للأصلية", (d, w) -> {
                    PhoneImages.resetToOriginal(this, saver);
                    hideScreensaver(false);
                    buildUi();
                    openSettings();
                    Toast.makeText(this, saver
                            ? "رجعت شاشة التوقف الأصلية ✅ عاينها من «معاينة شاشة التوقف الآن»"
                            : "رجعت الخلفية الأصلية ✅", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("إلغاء", null)
                .create();
        restoreOnDismiss(dialog);
        showDialog(dialog);
    }

    // -------------------------------------------------------------- settings

    private FrameLayout buildSettings() {
        settingButtons.clear();
        nextSettingIndex = 0;
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xCC05070A);
        overlay.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout panelBox = new LinearLayout(this);
        panelBox.setOrientation(LinearLayout.VERTICAL);
        panelBox.setPadding(dp(32), dp(28), dp(32), dp(28));
        panelBox.setBackground(shape(panel(), accent(), 1, 22));
        ScrollView panelScroll = new ScrollView(this);
        scrollContainerNoFocus(panelScroll);
        scrollContainerNoFocus(panelBox);
        panelScroll.setVerticalScrollBarEnabled(false);
        panelScroll.addView(panelBox);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(760), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        overlay.addView(panelScroll, lp);

        panelBox.addView(text("الإعدادات", 28, Color.WHITE, true));
        TextView sub = text("كل الإعدادات محفوظة على الرسيفر بس.", 15, muted(), false);
        sub.setPadding(0, dp(6), 0, dp(18));
        panelBox.addView(sub);

        panelBox.addView(settingButton("👁 التطبيقات المخفية", () -> {
            int n = 0;
            Set<String> h = stringSet("hidden");
            for (AppEntry e : allApps) if (h.contains(e.pkg)) n++;
            return n == 0 ? "لا يوجد مخفي" : n + " تطبيق";
        }, () -> { manageFocusKey = null; manageFocusIndex = 0; openManageApps(true); }));
        panelBox.addView(settingButton("🗂 إدارة كل التطبيقات", () ->
                allApps.size() + " تطبيق",
                () -> { manageFocusKey = null; manageFocusIndex = 0; openManageApps(false); }));
        panelBox.addView(settingButton("مدينة مواقيت الصلاة", () ->
                PrayerTimes.CITY_AR[prefs.getInt("city", 0)], () -> {
            int next = (prefs.getInt("city", 0) + 1) % PrayerTimes.CITY_AR.length;
            prefs.edit().putInt("city", next).apply();
            loadPrayer();
        }));
        panelBox.addView(settingButton("طريقة الحساب", () ->
                PrayerTimes.METHOD_AR[prefs.getInt("method", 0)], () -> {
            int next = (prefs.getInt("method", 0) + 1) % PrayerTimes.METHOD_AR.length;
            prefs.edit().putInt("method", next).apply();
            loadPrayer();
        }));
        panelBox.addView(settingButton("لون التمييز", () ->
                ACCENT_NAMES[prefs.getInt("accent", 0)], () -> {
            int next = (prefs.getInt("accent", 0) + 1) % ACCENTS.length;
            prefs.edit().putInt("accent", next).apply();
            buildUi();
            openSettings();
        }));
        panelBox.addView(settingButton("الخلفية", () ->
                BG_NAMES[prefs.getInt("bg", 0)], () -> {
            int next = (prefs.getInt("bg", 0) + 1) % BGS.length;
            prefs.edit().putInt("bg", next).apply();
            buildUi();
            openSettings();
        }));
        TextView bgHeader = text("🖼 خلفية الشاشة", 20, accent(), true);
        bgHeader.setPadding(dp(4), dp(10), dp(4), dp(10));
        panelBox.addView(bgHeader);
        panelBox.addView(settingButton("إضافة صور من الاستوديو", () ->
                listImages(wallpaperDir()).size() + " صورة محفوظة",
                () -> pickImages(false)));
        panelBox.addView(settingButton("اختيار الخلفية الحالية", () ->
                currentWallpaperFile() != null ? "صورة مخصصة" : "افتراضية",
                () -> { imageFocusKey = null; imageFocusIndex = 0; openImageGallery(false); }));
        panelBox.addView(settingButton("الرجوع للخلفية الأصلية", () ->
                currentWallpaperFile() != null ? "صورة مخصصة" : "أصلية",
                () -> confirmResetOriginal(false)));
        TextView phoneHint = text("📱 تقدر تعيّن الخلفية وصورة شاشة التوقف من جوالك: "
                + "تطبيق المدير ← الإرسال للتلفزيون ← تعيين كخلفية، وبتتطبق هنا على طول.",
                14, muted(), false);
        phoneHint.setPadding(dp(4), dp(2), dp(4), dp(8));
        phoneHint.setLineSpacing(dp(4), 1f);
        panelBox.addView(phoneHint);
        panelBox.addView(settingButton("طريقة عرض الصور", () ->
                prefs.getBoolean(PhotoFitView.PREF_FILL, false)
                        ? "ملء الشاشة (قد يقصّ أطراف الصورة)"
                        : "عرض الصورة كاملة دون قصّ", () -> {
            prefs.edit().putBoolean(PhotoFitView.PREF_FILL,
                    !prefs.getBoolean(PhotoFitView.PREF_FILL, false)).apply();
            buildUi();
            openSettings();
        }));
        if (!hasStoragePermission()) {
            panelBox.addView(settingButton("السماح بقراءة صور الجوال", () -> "مطلوب",
                    () -> {
                        try {
                            requestPermissions(new String[]{
                                    Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE);
                        } catch (Exception ignored) {}
                    }));
        }
        TextView saverHeader = text("🌙 شاشة التوقف", 20, accent(), true);
        saverHeader.setPadding(dp(4), dp(10), dp(4), dp(10));
        panelBox.addView(saverHeader);
        panelBox.addView(settingButton("إضافة صور لشاشة التوقف", () ->
                listImages(saverDir()).size() + " صورة محفوظة",
                () -> pickImages(true)));
        panelBox.addView(settingButton("إدارة صور شاشة التوقف", () -> "",
                () -> { imageFocusKey = null; imageFocusIndex = 0; openImageGallery(true); }));
        panelBox.addView(settingButton("الرجوع لشاشة التوقف الأصلية", () ->
                listImages(saverDir()).isEmpty() ? "أصلية" : "صورة مخصصة",
                () -> confirmResetOriginal(true)));
        panelBox.addView(settingButton("شاشة التوقف عند الخمول", () ->
                prefs.getBoolean("screensaver_idle", true) ? "مشغّلة" : "مطفية", () -> {
            prefs.edit().putBoolean("screensaver_idle",
                    !prefs.getBoolean("screensaver_idle", true)).apply();
            resetIdleTimer();
        }));
        panelBox.addView(settingButton("مدة الخمول قبل شاشة التوقف", () ->
                IDLE_MINUTES[Math.min(IDLE_MINUTES.length - 1,
                        Math.max(0, prefs.getInt("screensaver_minutes", 2)))] + " دقائق", () -> {
            int next = (prefs.getInt("screensaver_minutes", 2) + 1) % IDLE_MINUTES.length;
            prefs.edit().putInt("screensaver_minutes", next).apply();
            resetIdleTimer();
        }));
        panelBox.addView(settingButton("معاينة شاشة التوقف الآن", () -> "", () -> {
            screensaverFromSettings = true;
            settingsOverlay.setVisibility(View.GONE);
            updateOverlayFocusBlock();
            showScreensaver();
        }));
        TextView saverHint = text("شاشة التوقف تظهر هنا بعد مدة الخمول، وتقدر بعد تختارها "
                + "شاشة توقف للرسيفر كله من إعدادات الرسيفر: تفضيلات الجهاز ← شاشة التوقف "
                + "← «الحربي TV — شاشة التوقف» (قد يختلف مكانها حسب الجهاز). "
                + "أي زر بالريموت يرجّعك للواجهة.", 14, muted(), false);
        saverHint.setPadding(dp(4), dp(2), dp(4), dp(14));
        saverHint.setLineSpacing(dp(4), 1f);
        panelBox.addView(saverHint);
        panelBox.addView(settingButton("إظهار التطبيقات المخفية", () ->
                prefs.getBoolean("show_hidden", false) ? "نعم" : "لا", () -> {
            prefs.edit().putBoolean("show_hidden", !prefs.getBoolean("show_hidden", false)).apply();
            buildUi();
            openSettings();
        }));
        panelBox.addView(settingButton("تحديث مواقيت الصلاة الآن", () -> "", this::loadPrayer));
        panelBox.addView(settingButton("إعادة تعيين التخصيص", () -> "", () -> {
            prefs.edit().remove("favorites").remove("hidden").remove("order").apply();
            loadApps();
            buildUi();
            Toast.makeText(this, "تمت إعادة التعيين", Toast.LENGTH_SHORT).show();
        }));

        Button close = new Button(this);
        close.setText("إغلاق");
        close.setTextSize(18);
        close.setTextColor(0xFF0A1428);
        close.setBackground(shape(accent(), 0, 0, 14));
        final int closeIndex = nextSettingIndex++;
        settingButtons.add(close);
        makeRemoteFocusable(close);
        close.setOnFocusChangeListener((v, has) -> {
            if (has) settingFocusIndex = closeIndex;
            v.setBackground(has ? shape(accent(), 0xFF0A1428, 3, 14)
                    : shape(accent(), 0, 0, 14));
            v.setScaleX(has ? 1.02f : 1f);
            v.setScaleY(has ? 1.02f : 1f);
        });
        close.setOnClickListener(v -> {
            settingsOverlay.setVisibility(View.GONE);
            updateOverlayFocusBlock();
            restoreMainFocus();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        clp.topMargin = dp(18);
        panelBox.addView(close, clp);
        wireVertical(new ArrayList<>(settingButtons));
        return overlay;
    }

    private interface ValueSupplier { String get(); }

    private Button settingButton(String label, ValueSupplier value, Runnable action) {
        Button b = new Button(this);
        makeRemoteFocusable(b);
        final int index = nextSettingIndex++;
        settingButtons.add(b);
        b.setTextSize(18);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(20), dp(12), dp(20), dp(12));
        b.setBackground(shape(0xFF0D1830, 0xFF2C3E5E, 1, 14));
        Runnable refresh = () -> {
            String v = value.get();
            b.setText(v == null || v.isEmpty() ? label : label + ":  " + v);
        };
        refresh.run();
        b.setOnFocusChangeListener((v, has) -> {
            if (has) settingFocusIndex = index;
            v.setBackground(has ? shape(0xFF14264A, accent(), 3, 14)
                    : shape(0xFF0D1830, 0xFF2C3E5E, 1, 14));
            v.setScaleX(has ? 1.015f : 1f);
            v.setScaleY(has ? 1.015f : 1f);
        });
        b.setOnClickListener(v -> {
            action.run();
            refresh.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(60));
        lp.bottomMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private void openSettings() {
        if (settingsOverlay == null) return;
        settingsOverlay.setVisibility(View.VISIBLE);
        updateOverlayFocusBlock();
        // Restore the setting that was focused before any rebuild, not the top.
        if (!settingButtons.isEmpty()) {
            int idx = Math.max(0, Math.min(settingFocusIndex, settingButtons.size() - 1));
            focusView(settingButtons.get(idx));
        }
    }

    private View findFirstFocusable(View v) {
        if (v instanceof Button) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findFirstFocusable(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ tick

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            updateWifi();
            updatePrayerViews();
            handler.postDelayed(this, 20000);
        }
    };

    private void updateClock() {
        if (clockView == null) return;
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        greetingView.setText("واجهة التلفاز الرئيسية");
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        clockView.setText(String.format(Locale.US, "%02d:%02d %s",
                h12, now.get(Calendar.MINUTE), h < 12 ? "ص" : "م"));
        String[] days = {"الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};
        String[] months = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
                "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};
        dateView.setText(days[now.get(Calendar.DAY_OF_WEEK) - 1] + " "
                + now.get(Calendar.DAY_OF_MONTH) + " " + months[now.get(Calendar.MONTH)]
                + " " + now.get(Calendar.YEAR) + "  •");
    }
}
package com.harbi.tvlauncher;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * Receives the phone manager's "set as wallpaper / screensaver" broadcast
 * after it pushes the image to /sdcard/HarbiTV/... over ADB. Registered
 * both in the manifest and dynamically in MainActivity (implicit custom
 * broadcasts only reach dynamic receivers on Android 8+); PhoneImages
 * deduplicates a double delivery.
 */
public class PhoneImageReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        final boolean saver = PhoneImages.ACTION_SET_SCREENSAVER.equals(intent.getAction());
        if (!saver && !PhoneImages.ACTION_SET_WALLPAPER.equals(intent.getAction())) return;

        final Context app = context.getApplicationContext();
        if (app.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            toast(app, "وصلتني صورة من الجوال، بس أحتاج إذن قراءة التخزين: "
                    + "افتح إعدادات الواجهة ⚙ واسمح بقراءة صور الجوال");
            MainActivity.requestStoragePermissionIfAlive();
            return;
        }

        final PendingResult pending = goAsync();
        new Thread(() -> {
            PhoneImages.Result result = PhoneImages.apply(app, saver, true);
            new Handler(Looper.getMainLooper()).post(() -> {
                switch (result) {
                    case APPLIED:
                        toast(app, saver
                                ? "🌙 صارت صورة شاشة التوقف من جوالك ✅"
                                : "🖼 صارت خلفية الشاشة من جوالك ✅");
                        MainActivity.refreshAfterPhoneImage(saver);
                        break;
                    case UNCHANGED:
                        break; // duplicate delivery; already applied and toasted
                    case NOT_FOUND:
                        toast(app, "ما لقيت الصورة المرسلة من الجوال، جرّب ترسلها من جديد");
                        break;
                    default:
                        toast(app, "ما قدرت أقرأ الصورة المرسلة من الجوال، جرّب صورة ثانية");
                        break;
                }
                pending.finish();
            });
        }).start();
    }

    private static void toast(Context ctx, String msg) {
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show());
    }
}

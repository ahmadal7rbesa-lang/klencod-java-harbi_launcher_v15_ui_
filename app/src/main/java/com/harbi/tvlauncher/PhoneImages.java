package com.harbi.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Images pushed from the phone manager over ADB into shared storage:
 *   /sdcard/HarbiTV/Wallpaper/current.jpg|png
 *   /sdcard/HarbiTV/Screensaver/current.jpg|png
 * Applying copies the image inside the app (downscaled) and makes it the
 * current wallpaper / next screensaver photo, so it keeps working even if
 * the shared file is later removed.
 */
final class PhoneImages {

    static final String ACTION_SET_WALLPAPER = "com.harbi.tvlauncher.SET_WALLPAPER";
    static final String ACTION_SET_SCREENSAVER = "com.harbi.tvlauncher.SET_SCREENSAVER_IMAGE";

    enum Result { APPLIED, UNCHANGED, NOT_FOUND, FAILED }

    private PhoneImages() {}

    /** Newest current.jpg / current.png in the shared folder, or null. */
    static File sharedFile(boolean saver) {
        try {
            File dir = new File(Environment.getExternalStorageDirectory(),
                    "HarbiTV/" + (saver ? "Screensaver" : "Wallpaper"));
            File best = null;
            for (String name : new String[]{"current.jpg", "current.png"}) {
                File f = new File(dir, name);
                if (f.isFile() && f.length() > 0
                        && (best == null || f.lastModified() > best.lastModified())) {
                    best = f;
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Applies the shared image if present. With force=false (the onResume
     * fallback check) it only applies when the shared file changed since
     * the last applied one, so a wallpaper picked manually in settings is
     * never overridden by an old shared file.
     */
    static synchronized Result apply(Context ctx, boolean saver, boolean force) {
        File src = sharedFile(saver);
        if (src == null) return Result.NOT_FOUND;
        SharedPreferences prefs = ctx.getSharedPreferences(
                MainActivity.PREFS, Context.MODE_PRIVATE);
        String stampKey = saver ? "phone_saver_stamp" : "phone_wall_stamp";
        String stamp = src.getAbsolutePath() + "|" + src.lastModified() + "|" + src.length();
        boolean same = stamp.equals(prefs.getString(stampKey, ""));
        if (same && !force) return Result.UNCHANGED;
        // The broadcast can arrive twice (dynamic + manifest receiver);
        // ignore an identical forced apply within a few seconds.
        if (same && force
                && System.currentTimeMillis() - prefs.getLong(stampKey + "_at", 0) < 3000) {
            return Result.UNCHANGED;
        }

        File dir = new File(ctx.getFilesDir(), saver ? "screensaver" : "wallpapers");
        if (!dir.exists() && !dir.mkdirs()) return Result.FAILED;
        String destName = saver ? "phone_screensaver.jpg" : "phone_wallpaper.jpg";
        File dest = new File(dir, destName);
        if (!saveDownscaled(() -> new FileInputStream(src), dest)) return Result.FAILED;

        SharedPreferences.Editor edit = prefs.edit()
                .putString(stampKey, stamp)
                .putLong(stampKey + "_at", System.currentTimeMillis());
        if (saver) {
            // Make it the photo the screensaver shows next: ScreensaverView
            // picks saver_next as an index into the name-sorted gallery.
            File[] files = dir.listFiles((d, name) -> name.endsWith(".jpg"));
            if (files != null) {
                Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
                for (int i = 0; i < files.length; i++) {
                    if (files[i].getName().equals(destName)) {
                        edit.putInt("saver_next", i);
                        break;
                    }
                }
            }
        } else {
            edit.putString("wallpaper_current", destName);
        }
        edit.apply();
        return Result.APPLIED;
    }

    /**
     * Returns wallpaper/screensaver to the built-in desert night (v15):
     * deletes every image this app saved for that slot (gallery copies,
     * phone copy, .tmp leftovers), deletes the shared current.* the phone
     * pushed, and clears the slot's preferences. If the shared file cannot
     * be deleted (shell-owned, read-only permission), its stamp is kept as
     * "already seen" so the onResume check never re-applies it; only a new
     * phone send (changed stamp / forced broadcast) applies again.
     * Nothing outside HarbiTV folders and this app's files is touched.
     */
    static synchronized void resetToOriginal(Context ctx, boolean saver) {
        SharedPreferences prefs = ctx.getSharedPreferences(
                MainActivity.PREFS, Context.MODE_PRIVATE);
        String stampKey = saver ? "phone_saver_stamp" : "phone_wall_stamp";
        File shared = sharedFile(saver);
        String sharedStamp = shared == null ? null
                : shared.getAbsolutePath() + "|" + shared.lastModified()
                + "|" + shared.length();
        // Shared phone file(s): current.jpg/png plus temp variants.
        try {
            File dir = new File(Environment.getExternalStorageDirectory(),
                    "HarbiTV/" + (saver ? "Screensaver" : "Wallpaper"));
            for (String name : new String[]{"current.jpg", "current.png",
                    "current.jpg.tmp", "current.png.tmp", "current.tmp"}) {
                File f = new File(dir, name);
                if (f.exists()) f.delete();
            }
        } catch (Exception ignored) {}
        // Internal copies: gallery, phone copy and any .tmp leftovers.
        File dir = new File(ctx.getFilesDir(), saver ? "screensaver" : "wallpapers");
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (f.isFile()) f.delete();
        if (!saver) {
            File legacy = new File(ctx.getFilesDir(), MainActivity.CUSTOM_BG_FILE);
            if (legacy.exists()) legacy.delete();
        }
        SharedPreferences.Editor edit = prefs.edit()
                .remove(stampKey + "_at")
                .remove(saver ? "saver_next" : "wallpaper_current");
        // Shared file still there (could not delete): mark it seen so it is
        // not silently re-applied on the next onResume.
        if (shared != null && shared.exists() && sharedStamp != null) {
            edit.putString(stampKey, sharedStamp);
        } else {
            edit.remove(stampKey);
        }
        edit.apply();
    }

    interface StreamSource { InputStream open() throws Exception; }

    /** Copies an image stream to dest as JPEG, downscaled to at most 1920px
     *  on either side, keeping the exact aspect ratio (portrait photos stay
     *  tall and sharp; display fits them whole, see PhotoFitView). */
    static boolean saveDownscaled(StreamSource source, File dest) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = source.open()) {
                if (in == null) return false;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1920) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = source.open()) {
                if (in == null) return false;
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return false;
            if (bmp.getWidth() > 1920 || bmp.getHeight() > 1920) {
                float scale = Math.min(1920f / bmp.getWidth(), 1920f / bmp.getHeight());
                Bitmap scaled = Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(bmp.getWidth() * scale)),
                        Math.max(1, Math.round(bmp.getHeight() * scale)), true);
                if (scaled != bmp) bmp.recycle();
                bmp = scaled;
            }
            File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                if (!bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)) return false;
            } finally {
                bmp.recycle();
            }
            if (dest.exists() && !dest.delete()) return false;
            return tmp.renameTo(dest);
        } catch (Exception e) {
            return false;
        }
    }
}

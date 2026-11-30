package org.franklinfumc.classroomtv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Pulls updates from the shared update address (Setup.updates) so changes don't need a visit to
 * every TV: the four seasonal backgrounds (bg_autumn.jpg, bg_winter.jpg, bg_spring.jpg,
 * bg_summer.jpg) and classroom.conf. A background missing there falls back to the one built into
 * the app. A file that can't be read as a picture or a settings file is ignored, and the last good
 * copy stays. Only plain downloads: nothing about the TV is sent.
 */
final class Remote {
    private Remote() {}

    static final String[] SEASONS = {"autumn", "winter", "spring", "summer"};

    /** The downloaded background for a season, or null to use the built-in one. */
    static File background(Context c, int season) {
        File f = new File(c.getFilesDir(), "bg_" + SEASONS[season] + ".jpg");
        return f.isFile() ? f : null;
    }

    /** Blocking; call off the main thread. Returns true when anything on screen should change. */
    static boolean sync(Context c, String base, String room) {
        if (base == null || base.isEmpty()) return false;
        SharedPreferences tags = c.getSharedPreferences("remote", Context.MODE_PRIVATE);
        boolean changed = false;
        for (String s : SEASONS) {
            String name = "bg_" + s + ".jpg";
            Got g = get(base + name, tags.getString(name, null));
            if (g == null) continue; // offline or not changed
            File dest = new File(c.getFilesDir(), name);
            if (g.code == 404) {
                if (dest.delete()) changed = true;
                tags.edit().remove(name).apply();
                continue;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(g.body, 0, g.body.length, o);
            if (o.outWidth < 640 || o.outHeight < 360) continue; // not a usable picture
            if (write(dest, g.body)) {
                tags.edit().putString(name, g.tag).apply();
                changed = true;
            }
        }
        Got conf = get(base + Setup.FILE, tags.getString(Setup.FILE, null));
        if (conf != null && conf.code == 200) {
            if (Setup.storeShared(c, new String(conf.body, StandardCharsets.UTF_8), room)) changed = true;
            tags.edit().putString(Setup.FILE, conf.tag).apply();
        }
        Log.i("ffumc", "update check done, changed=" + changed);
        return changed;
    }

    private static final class Got {
        final int code;
        final byte[] body;
        final String tag;

        Got(int code, byte[] body, String tag) {
            this.code = code;
            this.body = body;
            this.tag = tag;
        }
    }

    /** 200 with the file, 404, or null when offline, unchanged or anything else. */
    private static Got get(String url, String etag) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            if (etag != null) c.setRequestProperty("If-None-Match", etag);
            int code = c.getResponseCode();
            if (code == 404) return new Got(404, null, null);
            if (code != 200) return null;
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 12 * 1024 * 1024) return null; // far too big for a background
                }
                return new Got(200, out.toByteArray(), c.getHeaderField("ETag"));
            }
        } catch (Exception e) {
            Log.w("ffumc", "update check failed for " + url, e);
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static boolean write(File dest, byte[] data) {
        File tmp = new File(dest.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
        } catch (Exception e) {
            return false;
        }
        return tmp.renameTo(dest);
    }
}

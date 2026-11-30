package org.franklinfumc.classroomtv;

import android.content.Context;
import android.graphics.Color;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Everything that differs between rooms or changes during the year, read from one text file in the
 * app's private storage. install.sh delivers it inside the intent that opens the home screen
 * (extra "conf64", base64), because Fire OS 8 lets no other app or adb write into this app's folders.
 *
 *   room=B144
 *   email=tech@franklinfumc.org
 *   weather=35.9251,-86.8689|Franklin, TN   (where the weather card reports from)
 *   wifi=FFUMC_Guest|Guest123   (guest network shown with a QR code; leave out to hide the card)
 *   desk=Media Room        (where someone waits to help while Sunday classes meet)
 *   button=1|iPad or Laptop|Lessons, videos, slides and Zoom|#7A2426
 *   button=2|DVD Player|Plays DVDs and Blu-ray discs|#1F4A7C
 *   class=B144|Sun|08:30|Voyagers
 *   updates=https://raw.githubusercontent.com/jonwhoward/ffumc-classroom-tv-content/main/
 *        (where the TV checks every few hours for new backgrounds and a new copy of this file;
 *         "updates=off" stops it)
 *
 * A button's first field is its HDMI port number. When the file is missing, the defaults below apply.
 * A room can list its own buttons with "button@ROOM="; they replace the default buttons there.
 * Two buttons may share a port, e.g. one zoomed for iPads (fifth field) and one normal for laptops:
 *   button@B135=1|iPad|Zoomed to fill the screen|#7A2426|1.33
 *   button@B135=1|Laptop|Normal size|#1F4A7C
 */
final class Setup {
    static final String FILE = "classroom.conf";

    static final class Button {
        final int port;
        final String name, what;
        final int color;
        final float zoom; // 1 = as the input sends it; above 1 enlarges the picture (crops the edges)

        Button(int port, String name, String what, int color, float zoom) {
            this.port = port;
            this.name = name;
            this.what = what;
            this.color = color;
            this.zoom = zoom;
        }
    }

    static final class Meeting {
        final String room, name;
        final int day, start; // day is Calendar.SUNDAY..SATURDAY, start is minutes after midnight

        Meeting(String room, int day, int start, String name) {
            this.room = room;
            this.day = day;
            this.start = start;
            this.name = name;
        }
    }

    String room = "";
    String email = "tech@franklinfumc.org";
    String desk = "Media Room";
    String wifiName = "", wifiPass = "";
    double lat = 35.9251, lon = -86.8689; // Franklin, TN
    String place = "Franklin, TN";
    static final String UPDATES = "https://raw.githubusercontent.com/jonwhoward/ffumc-classroom-tv-content/main/";
    String updates = UPDATES;
    final List<Button> buttons = new ArrayList<>();
    final List<Meeting> classes = new ArrayList<>();
    private long stamp = -1;
    private final List<String[]> roomButtons = new ArrayList<>(); // {room, line value}

    private static final String[] DEFAULTS = {
        "button=1|iPad or Laptop|Phones work too, with an adapter from the Media Room|#7A2426",
        "button=2|DVD Player|Plays DVDs and Blu-ray discs|#1F4A7C",
        "class=B144|Sun|08:30|Voyagers",
        "class=B136|Sun|08:30|Good News",
        "class=B135|Sun|08:30|Weekly Readers",
        "class=A213|Sun|08:30|Parents of Young Children",
        "class=B132-133|Sun|10:00|Common Ground",
        "class=B138|Sun|10:00|Still Waters",
        "class=B134|Sun|10:00|McSwiney",
        "class=B136|Sun|10:00|Seekers",
        "class=A113|Sun|10:00|Thirty-Somethings",
        "class=A114|Sun|10:00|Koinonia",
        "class=A115|Sun|10:00|New Horizons",
        "class=A214|Sun|10:00|Kindred Spirits",
        "class=B135|Sun|10:00|Amanda Young",
        "class=B144|Sun|10:00|Women in Christ",
        "class=A139|Sun|10:00|Garfield's Friends",
        "class=A113|Sun|11:15|Connections",
    };

    /** Rereads the file when it changed since the last call. Returns true when anything was reloaded. */
    boolean refresh(Context c) {
        File f = new File(c.getFilesDir(), FILE);
        long now = f.isFile() ? f.lastModified() + f.length() : 0;
        if (now == stamp) return false;
        stamp = now;
        room = "";
        email = "tech@franklinfumc.org";
        desk = "Media Room";
        wifiName = "";
        wifiPass = "";
        lat = 35.9251;
        lon = -86.8689;
        place = "Franklin, TN";
        updates = UPDATES;
        buttons.clear();
        roomButtons.clear();
        classes.clear();
        List<String> lines = new ArrayList<>();
        if (now != 0) {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) lines.add(line);
            } catch (IOException e) {
                Log.w("ffumc", "could not read " + f, e);
            }
        }
        boolean anyButton = false, anyClass = false;
        for (String line : lines) {
            String t = line.trim();
            anyButton |= t.startsWith("button=");
            anyClass |= t.startsWith("class=");
        }
        if (!anyButton || !anyClass) {
            for (String d : DEFAULTS) {
                if (!anyButton && d.startsWith("button=")) lines.add(d);
                if (!anyClass && d.startsWith("class=")) lines.add(d);
            }
        }
        for (String line : lines) parse(line.trim());
        // A room that lists its own buttons ("button@ROOM=") uses exactly those, in that order.
        List<Button> mine = new ArrayList<>();
        for (String[] rb : roomButtons) {
            if (!rb[0].equalsIgnoreCase(room)) continue;
            try {
                mine.add(button(rb[1].split("\\|", -1)));
            } catch (RuntimeException e) {
                Log.w("ffumc", "skipped room button: " + rb[1], e);
            }
        }
        if (!mine.isEmpty()) {
            buttons.clear();
            buttons.addAll(mine);
        }
        return true;
    }

    private void parse(String line) {
        if (line.isEmpty() || line.startsWith("#")) return;
        int eq = line.indexOf('=');
        if (eq < 0) return;
        String key = line.substring(0, eq).trim(), value = line.substring(eq + 1).trim();
        String[] f = value.split("\\|", -1);
        try {
            if (key.startsWith("button@")) {
                roomButtons.add(new String[] {key.substring(7).trim(), value});
                return;
            }
            switch (key) {
                case "room":
                    room = value;
                    break;
                case "email":
                    email = value;
                    break;
                case "desk":
                    desk = value;
                    break;
                case "updates":
                    updates = value.equalsIgnoreCase("off") ? ""
                            : value.endsWith("/") ? value : value + "/";
                    break;
                case "weather": {
                    String[] ll = f[0].split(",");
                    lat = Double.parseDouble(ll[0].trim());
                    lon = Double.parseDouble(ll[1].trim());
                    if (f.length >= 2) place = f[1].trim();
                    break;
                }
                case "wifi":
                    wifiName = f[0].trim();
                    wifiPass = f.length >= 2 ? f[1].trim() : "";
                    break;
                case "button":
                    if (f.length >= 3) buttons.add(button(f));
                    break;
                case "class":
                    if (f.length >= 4) {
                        String[] hm = f[2].trim().split(":");
                        int start = Integer.parseInt(hm[0]) * 60 + Integer.parseInt(hm[1]);
                        classes.add(new Meeting(f[0].trim(), day(f[1].trim()), start, f[3].trim()));
                    }
                    break;
                default:
                    break;
            }
        } catch (RuntimeException e) {
            Log.w("ffumc", "skipped line: " + line, e);
        }
    }

    /**
     * True while someone is at the help desk: on a day with classes, from an hour before the first
     * one starts until two hours after the last one starts, anywhere in the building.
     */
    /** The help desk is staffed building-wide: an hour before the first class until two hours after the last starts. */
    boolean deskOpen(Calendar now) {
        if (desk.isEmpty()) return false;
        int[] span = span(now.get(Calendar.DAY_OF_WEEK));
        int mins = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return span != null && mins >= span[0] && mins < span[1];
    }

    /**
     * True while this room's screen should stay on: from an hour before the room's first class of
     * the day until 15 minutes after its last class ends (classes are taken to last an hour).
     */
    boolean classHours(Calendar now) {
        int[] span = roomSpan(now.get(Calendar.DAY_OF_WEEK));
        int mins = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return span != null && mins >= span[0] && mins < span[1];
    }

    /** When this room's next class hours begin (epoch millis), or -1 when it has no classes. */
    long nextClassHours(Calendar now) {
        for (int d = 0; d <= 7; d++) {
            Calendar c = (Calendar) now.clone();
            c.add(Calendar.DAY_OF_YEAR, d);
            int[] span = roomSpan(c.get(Calendar.DAY_OF_WEEK));
            if (span == null) continue;
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            c.add(Calendar.MINUTE, span[0]);
            if (c.after(now)) return c.getTimeInMillis();
        }
        return -1;
    }

    /**
     * True when a class booked in {@code classRoom} meets where this TV is. A room with two TVs is
     * installed as "B136-Left" and "B136-Right"; both share B136's classes.
     */
    boolean inRoom(String classRoom) {
        return room.equalsIgnoreCase(classRoom)
                || room.toUpperCase(java.util.Locale.US).startsWith(classRoom.toUpperCase(java.util.Locale.US) + "-");
    }

    /** "B136-Left" shows as "Room B136 · Left TV"; a plain room shows as "Room B138". */
    String roomLabel() {
        if (room.isEmpty()) return "Franklin First";
        int dash = room.lastIndexOf('-');
        String tail = dash > 0 ? room.substring(dash + 1) : "";
        if (!tail.isEmpty() && tail.matches("[A-Za-z]+")) {
            return "Room " + room.substring(0, dash) + " \u00B7 " + tail + " TV";
        }
        return "Room " + room;
    }

    /** {start, end} in minutes for this room's screen-on hours on a weekday, or null. */
    private int[] roomSpan(int day) {
        if (room.isEmpty()) return null;
        int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE;
        for (Meeting k : classes) {
            if (k.day != day || !inRoom(k.room)) continue;
            first = Math.min(first, k.start);
            last = Math.max(last, k.start);
        }
        return first == Integer.MAX_VALUE ? null : new int[] {first - 60, last + 75};
    }

    /** {start, end} in minutes after midnight for a weekday's class hours, or null. */
    private int[] span(int day) {
        int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE;
        for (Meeting k : classes) {
            if (k.day != day) continue;
            first = Math.min(first, k.start);
            last = Math.max(last, k.start);
        }
        return first == Integer.MAX_VALUE ? null : new int[] {first - 60, last + 120};
    }

    /** Saves a settings file handed over by install.sh. Returns true when it was stored. */
    static boolean store(Context c, String base64) {
        try {
            byte[] data = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
            File tmp = new File(c.getFilesDir(), FILE + ".new");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                out.write(data);
            }
            return tmp.renameTo(new File(c.getFilesDir(), FILE));
        } catch (IOException | IllegalArgumentException e) {
            Log.w("ffumc", "could not store settings", e);
            return false;
        }
    }

    /**
     * Saves a settings file fetched from the update address, keeping this TV's own room line (the
     * shared file can't know which room it is in). Returns true when the stored file changed.
     */
    static boolean storeShared(Context c, String shared, String room) {
        if (!shared.contains("class=") || !shared.contains("button")) return false; // not a settings file
        StringBuilder out = new StringBuilder("room=").append(room).append('\n');
        for (String line : shared.split("\r?\n")) {
            if (!line.trim().startsWith("room=")) out.append(line).append('\n');
        }
        String next = out.toString();
        File f = new File(c.getFilesDir(), FILE);
        try {
            if (f.isFile() && new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).equals(next)) {
                return false;
            }
            File tmp = new File(c.getFilesDir(), FILE + ".new");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
                o.write(next.getBytes(StandardCharsets.UTF_8));
            }
            return tmp.renameTo(f);
        } catch (IOException e) {
            Log.w("ffumc", "could not store shared settings", e);
            return false;
        }
    }

    /** Forgets what was loaded, so the next refresh rereads the file. */
    void reset() {
        stamp = -1;
    }

    /** port|label|small line|color|zoom  (color and zoom optional; zoom like "1.33" or "zoom=1.33") */
    private static Button button(String[] f) {
        int color = f.length >= 4 && !f[3].trim().isEmpty() ? Color.parseColor(f[3].trim()) : 0xFF1F4A7C;
        float zoom = 1f;
        if (f.length >= 5 && !f[4].trim().isEmpty()) {
            zoom = Float.parseFloat(f[4].trim().replace("zoom=", "").replace("x", ""));
            zoom = Math.max(1f, Math.min(2f, zoom));
        }
        return new Button(Integer.parseInt(f[0].trim()), f[1].trim(), f.length >= 3 ? f[2].trim() : "", color, zoom);
    }

    private static int day(String s) {
        String d = s.toLowerCase();
        if (d.startsWith("mon")) return Calendar.MONDAY;
        if (d.startsWith("tue")) return Calendar.TUESDAY;
        if (d.startsWith("wed")) return Calendar.WEDNESDAY;
        if (d.startsWith("thu")) return Calendar.THURSDAY;
        if (d.startsWith("fri")) return Calendar.FRIDAY;
        if (d.startsWith("sat")) return Calendar.SATURDAY;
        return Calendar.SUNDAY;
    }

    /**
     * The class meeting in this room right now, or null. A class shows from 10 minutes before it
     * starts (an hour for the first time slot of that day) until 10 minutes before the room's next
     * class, or one hour after it starts.
     */
    String classNow(Calendar now) {
        if (room.isEmpty()) return null;
        int day = now.get(Calendar.DAY_OF_WEEK);
        int mins = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int firstSlot = Integer.MAX_VALUE;
        List<Meeting> here = new ArrayList<>();
        for (Meeting k : classes) {
            if (k.day != day) continue;
            firstSlot = Math.min(firstSlot, k.start);
            if (inRoom(k.room)) here.add(k);
        }
        java.util.Collections.sort(here, (a, b) -> Integer.compare(a.start, b.start));
        for (int i = 0; i < here.size(); i++) {
            Meeting k = here.get(i);
            int from = k.start - (k.start == firstSlot ? 60 : 10);
            int to = i + 1 < here.size() ? here.get(i + 1).start - 10 : k.start + 60;
            if (mins >= from && mins < to) return k.name;
        }
        return null;
    }
}

// GymSheets workout timer notification and rest alarm. SPDX-License-Identifier: GPL-3.0-or-later
package com.ar52015.gymsheet;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Vibrator;
import java.lang.reflect.Method;
import java.text.DateFormat;
import java.util.Date;
import org.json.JSONArray;
import org.json.JSONObject;

/** Keeps the "workout running" notification in step with the app, and rings when rest is over,
 *  even with the screen off. The app's own data stays in the web page; this only mirrors the timer. */
final class TimerKit {
    static final String ACT_TOGGLE = "com.ar52015.gymsheet.TOGGLE", ACT_SET = "com.ar52015.gymsheet.SET", ACT_ALL = "com.ar52015.gymsheet.ALL", ACT_ALARM = "com.ar52015.gymsheet.ALARM";
    static final String CH_TIMER = "workout", CH_ALERT = "alerts";
    static final int ID_TIMER = 1, ID_ALERT = 2;
    private static final int FLAG_IMMUTABLE = 0x04000000;

    private TimerKit() { }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("gs_timer", Context.MODE_PRIVATE); }

    static JSONObject state(Context c) {
        try { return new JSONObject(prefs(c).getString("st", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** Called from the page whenever the timer changes. */
    static synchronized void apply(Context c, String json) {
        JSONObject st;
        try { st = new JSONObject(json); } catch (Exception e) { return; }
        prefs(c).edit().putString("st", st.toString()).apply();
        refresh(c, st);
    }

    static void refresh(Context c, JSONObject st) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (!st.optBoolean("on")) {
            nm.cancel(ID_TIMER);
            nm.cancel(ID_ALERT);
            cancelAlarm(c);
            return;
        }
        channels(c);
        boolean rest = "rest".equals(st.optString("mode"));
        long since = st.optLong("since"), target = st.optLong("target");
        boolean over = rest && prefs(c).getLong("fired", 0) == since;
        if (!rest) nm.cancel(ID_ALERT);
        String[] v = TimerLogic.view(st, over);
        String title = v[0], text = v[1];
        String sub = "Workout from " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(st.optLong("start")));

        Notification.Builder b = builder(c, CH_TIMER)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(sub)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setWhen(since)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory("stopwatch") // Notification.CATEGORY_STOPWATCH, Android 9+
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFFE5302A)
            .setContentIntent(openApp(c));
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_LOW);
        for (String[] a : TimerLogic.actions(st)) {
            boolean set = TimerLogic.SET.equals(a[1]), all = TimerLogic.ALL.equals(a[1]);
            Intent t = new Intent(c, TimerReceiver.class).setAction(all ? ACT_ALL : set ? ACT_SET : ACT_TOGGLE);
            PendingIntent tp = PendingIntent.getBroadcast(c, all ? 14 : set ? 13 : 10, t, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_stat), a[0], tp).build());
        }
        b.addAction(new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_stat), "Open", openApp(c)).build());
        // Same notification as the lock-screen ("public") version, so a "hide sensitive content" lock screen still shows it.
        try { b.setPublicVersion(b.build()); nm.notify(ID_TIMER, b.build()); } catch (Exception ignored) { }

        if (rest && target > 0 && !over && st.optBoolean("alert", true)) schedule(c, since + target * 1000L, since);
        else cancelAlarm(c);
    }

    /** Called by the alarm when rest time is reached. */
    static synchronized void ring(Context c, long forSince) {
        JSONObject st = state(c);
        if (!st.optBoolean("on") || !"rest".equals(st.optString("mode")) || st.optLong("since") != forSince) return;
        prefs(c).edit().putLong("fired", forSince).apply();
        refresh(c, st);
        buzz(c, st.optBoolean("vib", true), st.optBoolean("snd", true), st.optBoolean("ear", false));
        if (MainActivity.isInFront()) return; // the app is open: the sound and buzz are enough
        String label = TimerLogic.view(st, true)[1];
        Notification.Builder b = builder(c, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Rest's up")
            .setContentText(mmss(st.optLong("target")) + " rest done" + (label.isEmpty() ? "" : " · " + label))
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFFE5302A)
            .setContentIntent(openApp(c));
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH).setVibrate(new long[0]);
        call(b, "setTimeoutAfter", long.class, 120000L);
        try { ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(ID_ALERT, b.build()); } catch (Exception ignored) { }
    }

    /** Notification button (works from the lock screen): switch Exercise / Rest, or log the next set.
     *  The page applies the recorded events to the log when it next runs. */
    static synchronized void button(Context c, String act) {
        JSONObject st = state(c);
        if (!st.optBoolean("on")) return;
        try {
            JSONArray ev = new JSONArray(prefs(c).getString("ev", "[]"));
            TimerLogic.step(st, act, System.currentTimeMillis(), ev);
            prefs(c).edit().putString("ev", ev.toString()).putString("st", st.toString()).apply();
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(ID_ALERT);
            refresh(c, st);
        } catch (Exception ignored) { }
        MainActivity.ping();
    }

    static synchronized String takeEvents(Context c) {
        String s = prefs(c).getString("ev", "[]");
        prefs(c).edit().putString("ev", "[]").apply();
        return s;
    }

    /** True when wired, USB or Bluetooth earphones/headphones are connected. */
    static boolean earphones(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                // wired headset/headphones, Bluetooth audio, USB headset (22), BLE headset (26)
                if (t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        || t == 22 || t == 26) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    static void buzz(Context c, boolean vib, boolean snd, boolean earOnly) {
        if (vib) {
            try {
                Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null && v.hasVibrator()) v.vibrate(new long[]{0, 250, 120, 250, 120, 400}, -1);
            } catch (Exception ignored) { }
        }
        if (snd && earOnly && !earphones(c)) snd = false; // earphones only: stay silent on the speaker
        if (snd) {
            try {
                Ringtone r = RingtoneManager.getRingtone(c, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
                if (r != null) {
                    // Media audio goes only to earphones when they're in; notification audio may also use the speaker.
                    r.setAudioAttributes(new AudioAttributes.Builder().setUsage(earOnly ? AudioAttributes.USAGE_MEDIA : AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                    r.play();
                }
            } catch (Exception ignored) { }
        }
    }

    private static void schedule(Context c, long at, long since) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = alarmIntent(c, since);
        boolean exact = true;
        if (Build.VERSION.SDK_INT >= 31) {
            try { exact = (Boolean) AlarmManager.class.getMethod("canScheduleExactAlarms").invoke(am); } catch (Exception e) { exact = false; }
        }
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    private static void cancelAlarm(Context c) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(alarmIntent(c, 0));
    }

    private static PendingIntent alarmIntent(Context c, long since) {
        Intent i = new Intent(c, TimerReceiver.class).setAction(ACT_ALARM).putExtra("since", since);
        return PendingIntent.getBroadcast(c, 11, i, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    }

    private static PendingIntent openApp(Context c) {
        Intent i = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 12, i, PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    }

    private static Notification.Builder builder(Context c, String channel) {
        if (Build.VERSION.SDK_INT >= 26) {
            try { return Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, channel); } catch (Exception ignored) { }
        }
        return new Notification.Builder(c);
    }

    /** Channels exist from Android 8; this app builds against an older SDK, so they're made by reflection. */
    private static void channels(Context c) {
        if (Build.VERSION.SDK_INT < 26 || prefs(c).getBoolean("ch3", false)) return;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Class<?> ch = Class.forName("android.app.NotificationChannel");
            // Normal importance (3) but silent: a "low" (silent) channel gets folded into "1 notification" on
            // Samsung lock screens (One UI 7+ filtering), which hides the text and the buttons.
            Object timer = ch.getConstructor(String.class, CharSequence.class, int.class).newInstance(CH_TIMER, "Workout timer", 3);
            ch.getMethod("setSound", android.net.Uri.class, AudioAttributes.class).invoke(timer, null, null);
            ch.getMethod("enableVibration", boolean.class).invoke(timer, false);
            ch.getMethod("setLockscreenVisibility", int.class).invoke(timer, Notification.VISIBILITY_PUBLIC);
            ch.getMethod("setDescription", String.class).invoke(timer, "Shows the running workout timer");
            ch.getMethod("setShowBadge", boolean.class).invoke(timer, false);
            Object alert = ch.getConstructor(String.class, CharSequence.class, int.class).newInstance(CH_ALERT, "Rest alerts", 4); // IMPORTANCE_HIGH
            ch.getMethod("setDescription", String.class).invoke(alert, "Tells you when your rest time is up");
            ch.getMethod("setSound", android.net.Uri.class, AudioAttributes.class).invoke(alert, null, null); // the app plays its own sound so the in-app setting works
            ch.getMethod("enableVibration", boolean.class).invoke(alert, false);
            Method create = NotificationManager.class.getMethod("createNotificationChannel", ch);
            create.invoke(nm, timer);
            create.invoke(nm, alert);
            ch.getMethod("setLockscreenVisibility", int.class).invoke(alert, Notification.VISIBILITY_PUBLIC);
            try { NotificationManager.class.getMethod("deleteNotificationChannel", String.class).invoke(nm, "timer"); } catch (Exception ignored) { } // old silent channel
            prefs(c).edit().putBoolean("ch3", true).apply();
        } catch (Exception ignored) { }
    }

    private static void call(Object o, String name, Class<?> type, Object arg) {
        try { o.getClass().getMethod(name, type).invoke(o, arg); } catch (Exception ignored) { }
    }

    static String mmss(long s) { return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60); }
}

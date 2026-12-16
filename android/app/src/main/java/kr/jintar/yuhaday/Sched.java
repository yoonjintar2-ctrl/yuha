package kr.jintar.yuhaday;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** 일정 데이터(schedule.json)를 받아 오고, 시작 10분 전 알림을 예약한다. */
public final class Sched {
    static final String SITE = "https://yoonjintar2-ctrl.github.io/yuha/day/";
    static final String DATA = SITE + "schedule.json";
    static final String CH = "yuha_alert";
    static final String ACT_ALARM = "kr.jintar.yuhaday.ALARM";
    static final String ACT_SYNC = "kr.jintar.yuhaday.SYNC";
    static final int LEAD_MIN = 10;

    static final class Item {
        int m; String n; List<String> s = new ArrayList<>(); boolean alert = true;
    }

    private Sched() {}

    /** 최신 일정을 받아 저장한다. 실패하면 저장해 둔 것, 그것도 없으면 앱에 든 기본 일정을 쓴다. */
    static String fetch(Context c) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(DATA + "?t=" + System.currentTimeMillis()).openConnection();
            h.setConnectTimeout(6000);
            h.setReadTimeout(6000);
            h.setUseCaches(false);
            if (h.getResponseCode() == 200) {
                String body = read(h.getInputStream());
                parse(body);
                prefs(c).edit().putString("json", body).apply();
                return body;
            }
        } catch (Exception ignored) {
        } finally {
            if (h != null) h.disconnect();
        }
        return cached(c);
    }

    static String cached(Context c) {
        String s = prefs(c).getString("json", null);
        if (s != null) return s;
        try {
            return read(c.getAssets().open("schedule.json"));
        } catch (Exception e) {
            return "{\"items\":[]}";
        }
    }

    static List<Item> parse(String json) throws Exception {
        JSONArray a = new JSONObject(json).getJSONArray("items");
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String[] t = o.getString("t").split(":");
            Item it = new Item();
            it.m = Integer.parseInt(t[0].trim()) * 60 + Integer.parseInt(t[1].trim());
            it.n = o.optString("n", "");
            it.alert = o.optBoolean("alert", true);
            JSONArray s = o.optJSONArray("s");
            if (s != null) for (int j = 0; j < s.length(); j++) it.s.add(s.getString(j));
            out.add(it);
        }
        return out;
    }

    static List<Item> safeParse(String json) {
        try { return parse(json); } catch (Exception e) { return new ArrayList<>(); }
    }

    /** 다음 알림 하나와, 한 시간마다 일정을 다시 받아 오는 동기화를 예약한다. */
    static void reschedule(Context c, String json) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        long now = System.currentTimeMillis();
        long best = Long.MAX_VALUE;
        int bestM = -1;
        for (Item it : safeParse(json)) {
            if (!it.alert) continue;
            for (int day = -1; day <= 1; day++) {
                Calendar cal = Calendar.getInstance();
                cal.set(Calendar.HOUR_OF_DAY, 0);
                cal.set(Calendar.MINUTE, 0);
                cal.set(Calendar.SECOND, 0);
                cal.set(Calendar.MILLISECOND, 0);
                cal.add(Calendar.DAY_OF_MONTH, day);
                cal.add(Calendar.MINUTE, it.m - LEAD_MIN);
                long t = cal.getTimeInMillis();
                if (t > now + 3000 && t < best) { best = t; bestM = it.m; }
            }
        }
        PendingIntent alarm = pi(c, ACT_ALARM, 1, bestM);
        am.cancel(alarm);
        if (bestM >= 0) {
            boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, best, alarm);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, best, alarm);
        }
        PendingIntent sync = pi(c, ACT_SYNC, 2, -1);
        am.cancel(sync);
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, now + AlarmManager.INTERVAL_HOUR,
                AlarmManager.INTERVAL_HOUR, sync);
    }

    static void notifyItem(Context c, Item it) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        ensureChannel(nm);
        StringBuilder sb = new StringBuilder(ampm(it.m));
        for (String s : it.s) sb.append("\n").append(s);
        String body = sb.toString();
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent tap = PendingIntent.getActivity(c, 3, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_noti)
                .setColor(0xFFFF6B4A)
                .setContentTitle("10분 뒤 " + it.n)
                .setContentText(body.replace("\n", " · "))
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setShowWhen(true)
                .build();
        nm.notify(1000 + it.m, n);
    }

    static void ensureChannel(NotificationManager nm) {
        if (nm.getNotificationChannel(CH) != null) return;
        NotificationChannel ch = new NotificationChannel(CH, "일과 알림", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("일정 시작 10분 전 알림");
        ch.enableVibration(true);
        nm.createNotificationChannel(ch);
    }

    static String ampm(int m) {
        int h = m / 60, mm = m % 60, hh = h % 12;
        if (hh == 0) hh = 12;
        return (h < 12 ? "오전 " : "오후 ") + hh + ":" + (mm < 10 ? "0" : "") + mm;
    }

    private static PendingIntent pi(Context c, String action, int code, int m) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(action).putExtra("m", m);
        return PendingIntent.getBroadcast(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("yuha", Context.MODE_PRIVATE);
    }

    private static String read(InputStream in) throws Exception {
        try (InputStream is = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = is.read(b)) > 0) bo.write(b, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}

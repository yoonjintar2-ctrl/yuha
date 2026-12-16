package kr.jintar.yuhaday;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;
import java.util.List;

/** 알림 시각, 한 시간마다의 동기화, 재부팅·시간 변경 때 불린다. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context c = context.getApplicationContext();
        final String action = intent.getAction();
        final int target = intent.getIntExtra("m", -1);
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                String json = Sched.fetch(c);
                if (Sched.ACT_ALARM.equals(action)) {
                    Calendar now = Calendar.getInstance();
                    int nowM = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
                    List<Sched.Item> items = Sched.safeParse(json);
                    Sched.Item hit = null;
                    for (Sched.Item it : items) {
                        if (!it.alert) continue;
                        int diff = ((it.m - nowM) % 1440 + 1440) % 1440;
                        if (it.m == target && diff <= 15) { hit = it; break; }
                        if (hit == null && diff >= 5 && diff <= 15) hit = it;
                    }
                    if (hit != null) Sched.notifyItem(c, hit);
                }
                Sched.reschedule(c, json);
            } finally {
                pr.finish();
            }
        }).start();
    }
}

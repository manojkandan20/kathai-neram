package com.manojkandan.kathaineram;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.Calendar;

/** One quiet reminder a day, at the hour a parent chose. Nothing is sent from or to a server. */
public class Daily extends BroadcastReceiver {
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("daily", Context.MODE_PRIVATE); }

    static void set(Context c, int hour, String title, String text) {
        prefs(c).edit().putInt("hour", hour).putString("title", title).putString("text", text).apply();
        plan(c);
    }

    private static void plan(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent p = PendingIntent.getBroadcast(c, 1, new Intent(c, Daily.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(p);
        int hour = prefs(c).getInt("hour", -1);
        if (hour < 0) return;
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, hour);
        t.set(Calendar.MINUTE, 0);
        t.set(Calendar.SECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(Calendar.DATE, 1);
        am.setInexactRepeating(AlarmManager.RTC, t.getTimeInMillis(), AlarmManager.INTERVAL_DAY, p);
    }

    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) { plan(c); return; }
        SharedPreferences s = prefs(c);
        if (s.getInt("hour", -1) < 0) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        String title = s.getString("title", "");
        nm.createNotificationChannel(new NotificationChannel("daily", title, NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(1, new Notification.Builder(c, "daily").setSmallIcon(R.drawable.ic_mono).setContentTitle(title)
                .setContentText(s.getString("text", "")).setContentIntent(open).setAutoCancel(true).build());
    }
}

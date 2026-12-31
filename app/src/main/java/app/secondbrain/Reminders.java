package app.secondbrain;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;

/** Fires task notifications, and re-arms them after a reboot or app update. */
public class Reminders extends BroadcastReceiver {
    private static final String FILE = "reminders.bin";

    private static PendingIntent pending(Context c, int id, String title, String heading) {
        Intent i = new Intent(c, Reminders.class).setAction("app.secondbrain.REMIND").putExtra("id", id).putExtra("title", title).putExtra("heading", heading);
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static synchronized void replace(Context c, String json) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        try {
            String old = Vault.read(c, FILE);
            if (!old.isEmpty()) {
                JSONArray a = new JSONArray(old);
                for (int n = 0; n < a.length(); n++) am.cancel(pending(c, a.getJSONObject(n).getInt("id"), "", ""));
            }
        } catch (Exception ignored) { }
        try {
            Vault.write(c, FILE, json);
            arm(c, json);
        } catch (Exception e) {
            android.util.Log.e("SecondBrain", "Could not schedule reminders", e);
        }
    }

    private static void arm(Context c, String json) throws Exception {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        JSONArray a = new JSONArray(json);
        for (int n = 0; n < a.length(); n++) {
            JSONObject o = a.getJSONObject(n);
            long at = o.getLong("at");
            if (at <= System.currentTimeMillis()) continue;
            PendingIntent p = pending(c, o.getInt("id"), o.getString("title"), o.getString("heading"));
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        }
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (!"app.secondbrain.REMIND".equals(intent.getAction())) {
            try {
                String saved = Vault.read(c, FILE);
                if (!saved.isEmpty()) arm(c, saved);
            } catch (Exception e) {
                android.util.Log.e("SecondBrain", "Could not restore reminders", e);
            }
            TelegramService.start(c);
            return;
        }
        String title = intent.getStringExtra("title"), heading = intent.getStringExtra("heading");
        PendingResult result = goAsync();
        new Thread(() -> {
            try { Telegram.notifyOwner(c, heading + ": " + title); }
            catch (Exception e) { android.util.Log.w("SecondBrain", "Telegram notification not sent"); }
            finally { result.finish(); }
        }).start();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(intent.getIntExtra("id", 0), new Notification.Builder(c, "reminders")
                .setSmallIcon(R.drawable.icon).setContentTitle(heading)
                .setContentText(title).setStyle(new Notification.BigTextStyle().bigText(title))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(open).setAutoCancel(true).build());
    }
}

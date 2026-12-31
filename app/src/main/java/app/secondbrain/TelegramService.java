package app.secondbrain;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/** Long-polls the bot. The open app handles messages; otherwise a hidden page does. */
public class TelegramService extends Service {
    private static final ConcurrentHashMap<Long, CountDownLatch> waiting = new ConcurrentHashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Thread worker;
    private WebView hidden;
    private boolean hiddenReady;

    static void start(Context c) {
        if (Telegram.token(c).isEmpty()) return;
        try { c.startForegroundService(new Intent(c, TelegramService.class)); }
        catch (Exception e) { android.util.Log.w("SecondBrain", "Telegram service not started", e); }
    }

    static void restart(Context c) {
        c.stopService(new Intent(c, TelegramService.class));
        start(c);
    }

    /** Called once the change is safely stored. */
    static void done(Context c, long updateId, String reply) {
        CountDownLatch latch = waiting.remove(updateId);
        if (latch == null) return;
        Telegram.prefs(c).edit().putLong("offset", updateId + 1).putString("reply", reply).apply();
        latch.countDown();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("telegram", "Telegram connection", NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, "telegram").setSmallIcon(R.drawable.icon)
                .setContentTitle("Telegram connected").build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
        if (worker == null) {
            worker = new Thread(this::poll);
            worker.start();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        Thread t = worker;
        worker = null;
        if (t != null) t.interrupt();
        if (hidden != null) hidden.destroy();
        super.onDestroy();
    }

    private void poll() {
        String token = Telegram.token(this);
        int failedPairs = 0;
        while (worker == Thread.currentThread() && !token.isEmpty()) {
            try {
                Http.Reply r = Telegram.call(token, "getUpdates", new JSONObject()
                        .put("offset", Telegram.prefs(this).getLong("offset", 0)).put("timeout", 50)
                        .put("allowed_updates", new JSONArray().put("message")));
                if (worker != Thread.currentThread()) return;
                if (r.code != 200) {
                    Telegram.prefs(this).edit().putString("error", r.code == 401 || r.code == 404 ? "token rejected" : "Telegram error " + r.code).apply();
                    Thread.sleep(30000);
                    continue;
                }
                Telegram.prefs(this).edit().remove("error").apply();
                JSONArray updates = new JSONObject(r.body).getJSONArray("result");
                for (int i = 0; i < updates.length() && worker == Thread.currentThread(); i++) {
                    JSONObject u = updates.getJSONObject(i);
                    long id = u.getLong("update_id");
                    JSONObject m = u.optJSONObject("message");
                    String text = m == null ? "" : m.optString("text");
                    JSONObject chat = m == null ? null : m.optJSONObject("chat");
                    long owner = Telegram.prefs(this).getLong("chat", 0);
                    if (chat != null && owner == 0 && "private".equals(chat.optString("type"))) {
                        if (text.equals("/pair " + Telegram.prefs(this).getString("code", ""))) {
                            Telegram.prefs(this).edit().putLong("chat", chat.getLong("id")).apply();
                            Telegram.send(this, chat.getLong("id"), "Paired. Send /help to see commands.");
                        } else if (text.startsWith("/pair") && ++failedPairs >= 5) {
                            failedPairs = 0;
                            Telegram.prefs(this).edit().putString("code", Telegram.newCode()).apply();
                        }
                    } else if (chat != null && chat.getLong("id") == owner && !text.isEmpty()) {
                        if (!process(id, text)) break; // try again on the next poll
                        Telegram.send(this, owner, Telegram.prefs(this).getString("reply", "Saved."));
                    }
                    Telegram.prefs(this).edit().putLong("offset", id + 1).apply();
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                try { Thread.sleep(15000); } catch (InterruptedException stop) { return; }
            }
        }
    }

    private boolean process(long id, String text) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        waiting.put(id, latch);
        main.post(() -> {
            if (MainActivity.live != null) {
                if (hidden != null) { hidden.destroy(); hidden = null; hiddenReady = false; }
                MainActivity.live.telegram(id, text);
            } else {
                runHidden("run(" + id + "," + JSONObject.quote(text) + ")");
            }
        });
        boolean ok = latch.await(20, TimeUnit.SECONDS);
        waiting.remove(id);
        return ok;
    }

    private void runHidden(String call) {
        if (hidden != null && hiddenReady) { hidden.evaluateJavascript(call, null); return; }
        if (hidden != null) hidden.destroy();
        hidden = new WebView(this);
        hidden.getSettings().setJavaScriptEnabled(true);
        hidden.addJavascriptInterface(new Object() {
            @JavascriptInterface public String load() throws Exception { return Vault.read(TelegramService.this, "state.bin"); }

            @JavascriptInterface public boolean save(String json) {
                try { Vault.write(TelegramService.this, "state.bin", json); return true; }
                catch (Exception e) { return false; }
            }

            @JavascriptInterface public void schedule(String json) { Reminders.replace(TelegramService.this, json); }

            @JavascriptInterface public void telegramDone(String updateId, String reply) {
                TelegramService.done(TelegramService.this, Long.parseLong(updateId), reply);
            }
        }, "Native");
        hidden.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                hiddenReady = true;
                v.evaluateJavascript(call, null);
            }
        });
        hidden.loadUrl("file:///android_asset/headless.html");
    }
}

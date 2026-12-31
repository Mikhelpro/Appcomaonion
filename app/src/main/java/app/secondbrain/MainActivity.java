package app.secondbrain;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.speech.tts.TextToSpeech;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final int VOICE = 1, EXPORT = 2, IMPORT = 3;
    private WebView web;
    private String passphrase;
    private TextToSpeech tts;
    private boolean ttsReady;
    static MainActivity live; // main thread only; while set, this screen owns the data

    void telegram(long updateId, String text) {
        web.evaluateJavascript("window.onTelegram&&window.onTelegram(" + updateId + "," + JSONObject.quote(text) + ")", null);
    }

    @Override
    protected void onDestroy() {
        if (live == this) live = null;
        if (tts != null) tts.shutdown();
        web.destroy();
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        js("window.onRefresh&&window.onRefresh()");
        TelegramService.start(this);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        js("window.onRefresh&&window.onRefresh()");
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#111315"));
        web.getSettings().setJavaScriptEnabled(true);
        web.setWebChromeClient(new WebChromeClient()); // enables alert() and confirm()
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        web.addJavascriptInterface(new Bridge(), "Native");
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.parseColor("#111315"));
        frame.addView(web);
        if (Build.VERSION.SDK_INT >= 30) {
            frame.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        setContentView(frame);
        live = this;
        tts = new TextToSpeech(this, status -> ttsReady = status == TextToSpeech.SUCCESS);
        web.loadUrl("file:///android_asset/index.html");
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9);
        }
    }

    private void js(String call) {
        runOnUiThread(() -> web.evaluateJavascript(call, null));
    }

    private void toast(String text) {
        runOnUiThread(() -> Toast.makeText(this, text, Toast.LENGTH_LONG).show());
    }

    private final class Bridge {
        @JavascriptInterface public String load() throws Exception { return Vault.read(MainActivity.this, "state.bin"); }

        @JavascriptInterface public boolean save(String json) {
            try { Vault.write(MainActivity.this, "state.bin", json); return true; }
            catch (Exception e) { return false; }
        }

        @JavascriptInterface public void schedule(String json) { Reminders.replace(MainActivity.this, json); }

        @JavascriptInterface public boolean hasKey() {
            try { return !Vault.read(MainActivity.this, "key.bin").isEmpty(); }
            catch (Exception e) { return false; }
        }

        @JavascriptInterface public void setKey(String key) {
            try { Vault.write(MainActivity.this, "key.bin", key); }
            catch (Exception e) { toast("Could not store the key"); }
        }

        @JavascriptInterface public void voice(String lang) {
            runOnUiThread(() -> {
                try {
                    startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang), VOICE);
                } catch (Exception e) { toast("No speech service on this phone"); }
            });
        }

        @JavascriptInterface public void speak(String text) {
            runOnUiThread(() -> {
                if (!ttsReady) return;
                Locale locale = text.matches("(?s).*[\\u1200-\\u137F].*") ? new Locale("am", "ET") : Locale.US;
                if (tts.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) { toast("This phone has no voice for that language"); return; }
                tts.speak(text.substring(0, Math.min(text.length(), 3500)), TextToSpeech.QUEUE_FLUSH, null, "reply");
            });
        }

        @JavascriptInterface public String calendar() {
            if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return "null";
            long now = System.currentTimeMillis();
            Uri.Builder uri = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(uri, now);
            ContentUris.appendId(uri, now + 7 * 86_400_000L);
            JSONArray out = new JSONArray();
            try (Cursor c = getContentResolver().query(uri.build(),
                    new String[]{CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY},
                    null, null, CalendarContract.Instances.BEGIN + " ASC")) {
                while (c != null && c.moveToNext() && out.length() < 50) {
                    out.put(new JSONObject().put("title", c.getString(0) == null ? "(no title)" : c.getString(0))
                            .put("at", c.getLong(1)).put("allDay", c.getInt(2) == 1));
                }
            } catch (Exception e) { toast("Could not read the calendar"); }
            return out.toString();
        }

        @JavascriptInterface public void allowCalendar() {
            runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 10));
        }

        @JavascriptInterface public void addToCalendar(String title, String at) {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                            .putExtra(CalendarContract.Events.TITLE, title)
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, Long.parseLong(at))
                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, Long.parseLong(at) + 3_600_000L));
                } catch (Exception e) { toast("No calendar app found"); }
            });
        }

        @JavascriptInterface public String telegramStatus() { return Telegram.status(MainActivity.this); }

        @JavascriptInterface public void telegramConnect(String token) {
            try {
                Telegram.connect(MainActivity.this, token);
                runOnUiThread(() -> TelegramService.restart(MainActivity.this));
            } catch (Exception e) { toast("Could not store the token"); }
        }

        @JavascriptInterface public void telegramStop() {
            Telegram.disconnect(MainActivity.this);
            runOnUiThread(() -> stopService(new Intent(MainActivity.this, TelegramService.class)));
        }

        @JavascriptInterface public void telegramDone(String updateId, String reply) {
            TelegramService.done(MainActivity.this, Long.parseLong(updateId), reply);
        }

        @JavascriptInterface public void exportData(String pass) {
            passphrase = pass;
            runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                    .putExtra(Intent.EXTRA_TITLE, "secondbrain.sbbackup"), EXPORT));
        }

        @JavascriptInterface public void importData(String pass) {
            passphrase = pass;
            runOnUiThread(() -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT));
        }

        @JavascriptInterface public void ask(int id, String system, String messages, boolean json) {
            new Thread(() -> {
                boolean ok = false;
                String text;
                try {
                    text = Gemini.ask(Vault.read(MainActivity.this, "key.bin"), system, new JSONArray(messages), json);
                    ok = true;
                } catch (Gemini.Failure e) {
                    text = e.getMessage();
                } catch (Exception e) {
                    text = "No connection to Gemini. Your message is saved.";
                }
                js("window.onReply(" + id + "," + ok + "," + JSONObject.quote(text) + ")");
            }).start();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = s.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                if (out.size() > 20_000_000) throw new Exception("File too large");
            }
            return out.toByteArray();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        try {
            if (request == VOICE) {
                js("window.onVoice(" + JSONObject.quote(data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).get(0)) + ")");
            } else if (passphrase == null) {
                toast("Enter the passphrase and try again");
            } else if (request == EXPORT) {
                try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    out.write(Backup.seal(Vault.read(this, "state.bin"), passphrase));
                }
                toast("Encrypted backup saved");
            } else if (request == IMPORT) {
                String json = Backup.open(readAll(getContentResolver().openInputStream(data.getData())), passphrase);
                js("window.onImport(" + JSONObject.quote(json) + ")");
            }
        } catch (Exception e) {
            toast(request == IMPORT ? "Wrong passphrase or not a backup file" : "That did not work");
        }
    }
}

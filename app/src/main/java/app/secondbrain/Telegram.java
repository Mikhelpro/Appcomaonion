package app.secondbrain;

import android.content.Context;
import android.content.SharedPreferences;
import java.security.SecureRandom;
import org.json.JSONObject;

/** Bot token (encrypted), pairing with exactly one chat, and API calls. */
final class Telegram {
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("telegram", Context.MODE_PRIVATE); }

    static String token(Context c) {
        try { return Vault.read(c, "telegram.bin"); }
        catch (Exception e) { return ""; }
    }

    static String newCode() { return String.valueOf(100000 + new SecureRandom().nextInt(900000)); }

    static void connect(Context c, String token) throws Exception {
        Vault.write(c, "telegram.bin", token);
        prefs(c).edit().clear().putString("code", newCode()).apply();
    }

    static void disconnect(Context c) {
        try { Vault.write(c, "telegram.bin", ""); }
        catch (Exception e) { c.deleteFile("telegram.bin"); }
        prefs(c).edit().clear().apply();
    }

    static String status(Context c) {
        if (token(c).isEmpty()) return "not connected";
        SharedPreferences p = prefs(c);
        String error = p.getString("error", "");
        if (!error.isEmpty()) return error;
        return p.getLong("chat", 0) != 0 ? "paired and listening" : "send /pair " + p.getString("code", "") + " to your bot";
    }

    static Http.Reply call(String token, String method, JSONObject body) throws Exception {
        return Http.post("https://api.telegram.org/bot" + token + "/" + method, body, null, 65000);
    }

    static void send(Context c, long chat, String text) throws Exception {
        // Short timeout: this also runs inside a broadcast receiver.
        Http.post("https://api.telegram.org/bot" + token(c) + "/sendMessage", new JSONObject().put("chat_id", chat)
                .put("text", text.substring(0, Math.min(text.length(), 4000))), null, 8000);
    }

    static void notifyOwner(Context c, String text) throws Exception {
        long chat = prefs(c).getLong("chat", 0);
        if (chat != 0 && !token(c).isEmpty()) send(c, chat, text);
    }
}

package app.secondbrain;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

final class Http {
    static final class Reply {
        final int code;
        final String body;
        Reply(int code, String body) { this.code = code; this.body = body; }
    }

    static Reply post(String url, JSONObject json, String googleKey, int readTimeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(Math.min(readTimeout, 15000));
            c.setReadTimeout(readTimeout);
            c.setDoOutput(true);
            c.setRequestProperty("content-type", "application/json; charset=utf-8");
            if (googleKey != null) c.setRequestProperty("x-goog-api-key", googleKey);
            try (OutputStream out = c.getOutputStream()) { out.write(json.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            if (in != null) {
                try (InputStream s = in) {
                    byte[] buf = new byte[8192];
                    for (int n; (n = s.read(buf)) > 0; ) body.write(buf, 0, n);
                }
            }
            return new Reply(code, body.toString("UTF-8"));
        } finally {
            c.disconnect();
        }
    }
}

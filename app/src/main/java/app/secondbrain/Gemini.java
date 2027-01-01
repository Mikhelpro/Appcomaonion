package app.secondbrain;

import org.json.JSONArray;
import org.json.JSONObject;

final class Gemini {
    /** Tried in order; the lighter model covers for the main one when it is overloaded. */
    private static final String[] MODELS = {"gemini-3.8-flash", "gemini-3.8-flash", "gemini-3.5-flash-lite"};

    static final class Failure extends Exception {
        Failure(String message) { super(message); }
    }

    static String ask(String key, String system, JSONArray messages, boolean json) throws Exception {
        JSONArray contents = new JSONArray();
        for (int n = 0; n < messages.length(); n++) {
            JSONObject m = messages.getJSONObject(n);
            contents.put(new JSONObject().put("role", "assistant".equals(m.getString("role")) ? "model" : "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", m.getString("content")))));
        }
        JSONObject body = new JSONObject().put("contents", contents)
                .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", system))));
        if (json) body.put("generationConfig", new JSONObject().put("responseMimeType", "application/json"));
        Http.Reply r = null;
        java.io.IOException network = null;
        for (int attempt = 0; attempt < MODELS.length; attempt++) {
            if (attempt > 0) Thread.sleep(1500L * attempt);
            try {
                r = Http.post("https://generativelanguage.googleapis.com/v1beta/models/" + MODELS[attempt] + ":generateContent", body, key, 45000);
                if (r.code != 429 && r.code < 500) break;
            } catch (java.io.IOException e) {
                network = e;
                if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException) break;
            }
        }
        if (r == null) {
            // "OFFLINE" tells the screen to carry on with its own reply.
            if (network instanceof java.net.UnknownHostException || network instanceof java.net.ConnectException) throw new Failure("OFFLINE");
            throw new Failure("The connection dropped (" + network.getClass().getSimpleName() + "). Your message is saved.");
        }
        if (r.code == 429) throw new Failure("Gemini's usage limit is reached. Try later. Your message is saved.");
        if (r.code == 400 || r.code == 401 || r.code == 403) throw new Failure("Gemini rejected the request (error " + r.code + "). Check the API key in Settings. Your message is saved.");
        if (r.code != 200) throw new Failure("Gemini is busy (error " + r.code + "). Tap Try again. Your message is saved.");
        JSONObject first = new JSONObject(r.body).optJSONArray("candidates") == null ? null
                : new JSONObject(r.body).getJSONArray("candidates").optJSONObject(0);
        JSONObject content = first == null ? null : first.optJSONObject("content");
        JSONArray parts = content == null ? null : content.optJSONArray("parts");
        StringBuilder text = new StringBuilder();
        for (int n = 0; parts != null && n < parts.length(); n++) {
            JSONObject p = parts.getJSONObject(n);
            if (!p.optBoolean("thought")) text.append(p.optString("text"));
        }
        if (text.length() == 0) throw new Failure("Gemini gave no answer to that.");
        return text.toString();
    }
}

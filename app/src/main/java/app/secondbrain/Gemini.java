package app.secondbrain;

import org.json.JSONArray;
import org.json.JSONObject;

final class Gemini {
    static final String MODEL = "gemini-3.8-flash";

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
        Http.Reply r = Http.post("https://generativelanguage.googleapis.com/v1beta/models/" + MODEL + ":generateContent", body, key, 60000);
        if (r.code == 429) throw new Failure("Gemini's usage limit is reached. Try later. Your message is saved.");
        if (r.code != 200) throw new Failure("Gemini is unavailable (error " + r.code + "). Your message is saved.");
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

package com.example.cpre388proj2;

import android.util.Log;

import androidx.annotation.Nullable;

import com.example.cpre388proj2.notes.FlashcardsNote;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Gemini client for generating flashcards from text.
 * NOTE: Direct client usage exposes API key; move server-side for production.
 */
public class GeminiClient {
    private static final String TAG = "GeminiClient";
    // Use a lighter-weight model suitable for free tier usage
    private static final String ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final int MAX_LOG_CHARS = 1000;

    private final OkHttpClient http = new OkHttpClient();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final String apiKey;

    public interface FlashcardCallback {
        void onSuccess(List<FlashcardsNote.Flashcard> cards);
        void onError(Exception e);
    }

    public GeminiClient(String apiKey) { this.apiKey = apiKey; }

    public void generateFlashcards(String sourceText, int maxCards, FlashcardCallback cb) {
        io.execute(() -> {
            final String text = sourceText != null ? sourceText : "";
            final long startMs = System.currentTimeMillis();
            try {
                final String prompt = buildPrompt(text, maxCards);
                Log.d(TAG, "generateFlashcards start length=" + text.length() + " maxCards=" + maxCards);

                // Also log which model + API version we're about to call.
                try {
                    String apiVersion = "v1beta"; // derived from ENDPOINT
                    String model = "";
                    int modelsIdx = ENDPOINT.indexOf("models/");
                    int colonIdx = ENDPOINT.indexOf(":", modelsIdx >= 0 ? modelsIdx : 0);
                    if (modelsIdx >= 0 && colonIdx > modelsIdx) {
                        model = ENDPOINT.substring(modelsIdx + "models/".length(), colonIdx);
                    }
                    Log.d(TAG, "Attempt model=" + model + " apiVersion=" + apiVersion);
                } catch (Exception ignore) { /* best-effort logging only */ }

                JSONObject body = new JSONObject();
                JSONArray contents = new JSONArray();
                JSONObject content = new JSONObject();
                JSONArray parts = new JSONArray();
                JSONObject part = new JSONObject();
                part.put("text", prompt);
                parts.put(part);
                content.put("parts", parts);
                contents.put(content);
                body.put("contents", contents);

                final String bodyStr = body.toString();
                Log.d(TAG, "Request body chars=" + bodyStr.length());
                Request req = new Request.Builder()
                        .url(ENDPOINT + "?key=" + apiKey)
                        .post(RequestBody.create(bodyStr, JSON))
                        .build();

                try (Response resp = http.newCall(req).execute()) {
                    final int code = resp.code();
                    final String respStr = resp.body() != null ? resp.body().string() : "";
                    Log.d(TAG, "HTTP code=" + code + " bodyLen=" + respStr.length());
                    if (respStr.length() > MAX_LOG_CHARS) {
                        Log.d(TAG, "Body(first " + MAX_LOG_CHARS + "):" + respStr.substring(0, MAX_LOG_CHARS));
                    } else {
                        Log.d(TAG, "Body(full):" + respStr);
                    }
                    if (!resp.isSuccessful()) {
                        cb.onError(new IOException("Gemini HTTP " + code));
                        return;
                    }
                    List<FlashcardsNote.Flashcard> cards = parseResponse(respStr);
                    final long dur = System.currentTimeMillis() - startMs;
                    if (cards == null || cards.isEmpty()) {
                        Log.w(TAG, "Parsed 0 cards durMs=" + dur);
                        cb.onError(new IOException("No cards generated"));
                    } else {
                        Log.d(TAG, "Parsed " + cards.size() + " cards durMs=" + dur);
                        for (int i = 0; i < cards.size(); i++) {
                            FlashcardsNote.Flashcard c = cards.get(i);
                            String q = c.question != null && c.question.length() > 120 ? c.question.substring(0, 120) + "…" : c.question;
                            Log.d(TAG, "Card[" + i + "] opts=" + c.options.size() + " correct=" + c.correctIndex + " q=" + q);
                        }
                        cb.onSuccess(cards);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "generateFlashcards error", e);
                cb.onError(e);
            }
        });
    }

    private String buildPrompt(String text, int maxCards) {
        return "From the study text below, identify distinct facts or concepts and create multiple-choice flashcards. " +
                "Rules:" +
                "\n- Create at most one question per distinct fact (no rephrasings of the same fact)." +
                "\n- If the text only contains a few distinct facts, output fewer than " + maxCards + "." +
                "\n- Aim for clear, non-trivial questions directly supported by the text." +
                "\n- Each card must have 3–5 plausible options with exactly one correct answer." +
                "\n- Return STRICT JSON only (no markdown, no commentary): {\"cards\":[{\"question\":\"...\",\"options\":[\"A\",\"B\",\"C\"],\"correctIndex\":0}]}" +
                "\n- Let N = number of distinct facts. Produce min(N, " + maxCards + ") cards." +
                "\nText:\n" + text;
    }

    @Nullable
    private List<FlashcardsNote.Flashcard> parseResponse(String raw) {
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray candidates = root.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) {
                Log.w(TAG, "No candidates returned");
                return null;
            }
            JSONObject first = candidates.optJSONObject(0);
            if (first == null) {
                Log.w(TAG, "First candidate null");
                return null;
            }
            JSONObject content = first.optJSONObject("content");
            if (content == null) {
                Log.w(TAG, "Candidate content missing");
                return null;
            }
            JSONArray parts = content.optJSONArray("parts");
            if (parts == null || parts.length() == 0) {
                Log.w(TAG, "Candidate parts empty");
                return null;
            }
            JSONObject part0 = parts.optJSONObject(0);
            if (part0 == null) {
                Log.w(TAG, "First part null");
                return null;
            }
            String text = part0.optString("text", null);
            if (text == null) {
                Log.w(TAG, "Part text null");
                return null;
            }
            Log.d(TAG, "Raw card JSON text len=" + text.length());
            if (text.length() > MAX_LOG_CHARS)
                Log.d(TAG, "Card text(first " + MAX_LOG_CHARS + ")=" + text.substring(0, MAX_LOG_CHARS));

            JSONObject cardsJson;
            try {
                cardsJson = new JSONObject(text);
            } catch (Exception parse) {
                Log.e(TAG, "Failed to parse generated text as JSON", parse);
                return null;
            }
            JSONArray arr = cardsJson.optJSONArray("cards");
            if (arr == null) {
                Log.w(TAG, "'cards' array missing");
                return null;
            }

            List<FlashcardsNote.Flashcard> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject cObj = arr.optJSONObject(i);
                if (cObj == null) continue;
                FlashcardsNote.Flashcard c = new FlashcardsNote.Flashcard();
                c.id = java.util.UUID.randomUUID().toString();
                c.question = cObj.optString("question", null);
                JSONArray optsArr = cObj.optJSONArray("options");
                if (optsArr != null) {
                    for (int j = 0; j < optsArr.length(); j++)
                        c.options.add(optsArr.optString(j, null));
                }
                c.correctIndex = cObj.optInt("correctIndex", -1);
                if (c.question != null && !c.options.isEmpty() && c.correctIndex >= 0 && c.correctIndex < c.options.size()) {
                    out.add(c);
                } else {
                    Log.w(TAG, "Discarding invalid card idx=" + i + " q=" + c.question + " opts=" + c.options.size() + " correct=" + c.correctIndex);
                }
            }
            return out;
        } catch (Exception e) {
            Log.e(TAG, "parseResponse fatal", e);
            return null;
        }
    }
}

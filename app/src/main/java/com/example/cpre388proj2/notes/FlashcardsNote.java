package com.example.cpre388proj2.notes;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Note type representing a deck of flashcards.
 * Each flashcard has a question, a list of multiple-choice options, and the index of the correct option.
 */
public class FlashcardsNote extends Note {

    public static class Flashcard {
        public String id; // stable per card
        public String question;
        public List<String> options = new ArrayList<>(); // multiple choice options
        public int correctIndex = -1; // -1 if not set

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("question", question != null ? question : JSONObject.NULL);
            JSONArray arr = new JSONArray();
            for (String opt : options) arr.put(opt);
            o.put("options", arr);
            o.put("correctIndex", correctIndex);
            return o;
        }

        public static Flashcard fromJson(JSONObject o) {
            Flashcard c = new Flashcard();
            c.id = o.optString("id", null);
            c.question = o.optString("question", null);
            JSONArray arr = o.optJSONArray("options");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    c.options.add(arr.optString(i, null));
                }
            }
            c.correctIndex = o.optInt("correctIndex", -1);
            return c;
        }
    }

    private final List<Flashcard> cards = new ArrayList<>();

    public FlashcardsNote(String id, String ownerUid) {
        super(id, ownerUid, NoteType.FLASHCARDS);
    }

    public List<Flashcard> getCards() { return cards; }
    public void replaceCards(List<Flashcard> newCards) {
        cards.clear();
        if (newCards != null) cards.addAll(newCards);
        touch();
    }
    public void addCard(Flashcard c) { if (c != null) { cards.add(c); touch(); } }
    public void removeCardById(String id) { cards.removeIf(c -> c.id != null && c.id.equals(id)); touch(); }

    @Override
    public JSONObject toJson() throws JSONException {
        JSONObject o = baseToJson();
        JSONArray arr = new JSONArray();
        for (Flashcard c : cards) arr.put(c.toJson());
        o.put("cards", arr);
        return o;
    }

    static FlashcardsNote fromJsonInternal(String id, String ownerUid, JSONObject o) throws JSONException {
        FlashcardsNote note = new FlashcardsNote(id, ownerUid);
        note.applyBaseFromJson(o);
        JSONArray arr = o.optJSONArray("cards");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject cardObj = arr.optJSONObject(i);
                if (cardObj != null) note.cards.add(Flashcard.fromJson(cardObj));
            }
        }
        return note;
    }
}


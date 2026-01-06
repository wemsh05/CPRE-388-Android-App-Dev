package com.example.cpre388proj2.notes;

import org.json.JSONException;
import org.json.JSONObject;

public class TextNote extends Note {
    private String content;

    public TextNote(String id, String ownerUid) {
        super(id, ownerUid, NoteType.TEXT);
    }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; touch(); }

    @Override
    public JSONObject toJson() throws JSONException {
        JSONObject o = baseToJson();
        o.put("content", content != null ? content : JSONObject.NULL);
        return o;
    }

    static TextNote fromJsonInternal(String id, String ownerUid, JSONObject o) throws JSONException {
        TextNote n = new TextNote(id, ownerUid);
        n.applyBaseFromJson(o);
        n.content = o.optString("content", null);
        return n;
    }
}


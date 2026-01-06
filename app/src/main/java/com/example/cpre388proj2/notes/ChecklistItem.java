package com.example.cpre388proj2.notes;

import org.json.JSONException;
import org.json.JSONObject;

public class ChecklistItem {
    private String id;
    private String text;
    private boolean checked;

    public ChecklistItem(String id, String text, boolean checked) {
        this.id = id;
        this.text = text;
        this.checked = checked;
    }

    public String getId() { return id; }
    public String getText() { return text; }
    public boolean isChecked() { return checked; }
    public void setText(String text) { this.text = text; }
    public void setChecked(boolean checked) { this.checked = checked; }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("text", text);
        o.put("checked", checked);
        return o;
    }

    public static ChecklistItem fromJson(JSONObject o) {
        String id = o.optString("id");
        String text = o.optString("text");
        boolean checked = o.optBoolean("checked", false);
        return new ChecklistItem(id, text, checked);

    }
}


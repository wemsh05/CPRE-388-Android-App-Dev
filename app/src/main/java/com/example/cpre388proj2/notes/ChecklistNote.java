package com.example.cpre388proj2.notes;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class ChecklistNote extends Note {
    private final List<ChecklistItem> items = new ArrayList<>();

    public ChecklistNote(String id, String ownerUid) {
        super(id, ownerUid, NoteType.CHECKLIST);
    }

    public List<ChecklistItem> getItems() { return items; }

    public void addItem(ChecklistItem item) { items.add(item); touch(); }
    public void removeItemById(String id) {
        items.removeIf(i -> i.getId().equals(id));
        touch();
    }

    public void replaceItems(List<ChecklistItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        touch();
    }

    @Override
    public JSONObject toJson() throws JSONException {
        JSONObject o = baseToJson();
        JSONArray arr = new JSONArray();
        for (ChecklistItem i : items) {
            arr.put(i.toJson());
        }
        o.put("items", arr);
        return o;
    }

    static ChecklistNote fromJsonInternal(String id, String ownerUid, JSONObject o) throws JSONException {
        ChecklistNote note = new ChecklistNote(id, ownerUid);
        note.applyBaseFromJson(o);
        JSONArray arr = o.optJSONArray("items");
        if (arr != null) {
            for (int idx = 0; idx < arr.length(); idx++) {
                JSONObject itemObj = arr.optJSONObject(idx);
                if (itemObj != null) {
                    note.items.add(ChecklistItem.fromJson(itemObj));
                }
            }
        }
        return note;
    }
}


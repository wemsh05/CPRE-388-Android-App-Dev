package com.example.cpre388proj2.notes;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Simple Tag model: id, ownerUid, name (string), color (ARGB hex string or named).
 */
public class Tag {
    private final String id;
    private final String ownerUid;
    private String name;
    private String color; // e.g. "#FF4081"
    private boolean isDeleted = false;
    private long deletedAt = 0L;

    public Tag(String id, String ownerUid) {
        this.id = id;
        this.ownerUid = ownerUid;
    }

    public String getId() { return id; }
    public String getOwnerUid() { return ownerUid; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("ownerUid", ownerUid);
        o.put("name", name);
        o.put("color", color);
        // tombstone
        o.put("isDeleted", isDeleted);
        o.put("deletedAt", deletedAt);
        return o;
    }

    public static Tag fromJson(JSONObject o) throws JSONException {
        String id = o.getString("id");
        String uid = o.getString("ownerUid");
        Tag t = new Tag(id, uid);
        t.setName(o.optString("name", ""));
        t.setColor(o.optString("color", "#FF000000"));
        // tombstone
        t.isDeleted = o.optBoolean("isDeleted", false);
        t.deletedAt = o.optLong("deletedAt", 0L);
        return t;
    }

    public boolean isDeleted() { return isDeleted; }
    public long getDeletedAt() { return deletedAt; }
    public void markDeleted() { this.isDeleted = true; this.deletedAt = System.currentTimeMillis(); }
    public void clearDeleted() { this.isDeleted = false; this.deletedAt = 0L; }
}

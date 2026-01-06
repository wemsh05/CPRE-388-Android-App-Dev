package com.example.cpre388proj2.notes;

import org.json.JSONException;
import org.json.JSONObject;

public abstract class Note {
    private final String id; // unique per note
    private final String ownerUid; // Firebase Auth UID of creator
    private final NoteType type;
    private String title;
    private long createdAt;
    private long updatedAt;
    private String folderPath = ""; // empty string indicates root
    // Optional reference to a Tag by ID
    private String tagId; // nullable
    private boolean isDeleted = false;
    private long deletedAt = 0L;

    protected Note(String id, String ownerUid, NoteType type) {
        this.id = id;
        this.ownerUid = ownerUid;
        this.type = type;
        long now = System.currentTimeMillis();
        this.createdAt = now;
        this.updatedAt = now;
    }

    // Getters/setters
    public String getId() { return id; }
    public String getOwnerUid() { return ownerUid; }
    public NoteType getType() { return type; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; touch(); }
    public long getCreatedAt() { return createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setTimestamps(long createdAt, long updatedAt) { this.createdAt = createdAt; this.updatedAt = updatedAt; }
    protected void touch() { this.updatedAt = System.currentTimeMillis(); }
    public String getFolderPath() { return folderPath; }
    public void setFolderPath(String folderPath) { this.folderPath = normalizeFolderPath(folderPath); touch(); }
    public String getTagId() { return tagId; }
    public void setTagId(String tagId) { this.tagId = tagId; touch(); }
    public boolean isDeleted() { return isDeleted; }
    public long getDeletedAt() { return deletedAt; }
    public void markDeleted() { this.isDeleted = true; this.deletedAt = System.currentTimeMillis(); touch(); }
    public void clearDeleted() { this.isDeleted = false; this.deletedAt = 0L; touch(); }
    private static String normalizeFolderPath(String p) {
        if (p == null) return "";
        p = p.trim();
        if (p.equals("/") || p.equals("")) return "";
        // Remove leading/trailing slashes, collapse multiple slashes
        p = p.replaceAll("/+", "/");
        if (p.startsWith("/")) p = p.substring(1);
        if (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    // JSON contract common fields
    protected JSONObject baseToJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("ownerUid", ownerUid);
        o.put("type", type.name());
        o.put("title", title != null ? title : JSONObject.NULL);
        o.put("createdAt", createdAt);
        o.put("updatedAt", updatedAt);
        o.put("folderPath", folderPath);
        // include tagId if present
        o.put("tagId", tagId != null ? tagId : JSONObject.NULL);
        // tombstone fields
        o.put("isDeleted", isDeleted);
        o.put("deletedAt", deletedAt);
        return o;
    }

    protected void applyBaseFromJson(JSONObject o) {
        this.setTitle(o.optString("title", null));
        this.createdAt = o.optLong("createdAt", System.currentTimeMillis());
        this.updatedAt = o.optLong("updatedAt", this.createdAt);
        this.folderPath = normalizeFolderPath(o.optString("folderPath", ""));
        // read tagId
        String t = o.optString("tagId", null);
        this.tagId = (t != null && !"".equals(t)) ? t : null;
        // tombstone fields
        this.isDeleted = o.optBoolean("isDeleted", false);
        this.deletedAt = o.optLong("deletedAt", 0L);
    }

    public abstract JSONObject toJson() throws JSONException;

    public static Note fromJson(JSONObject o) throws JSONException {
        String id = o.getString("id");
        String ownerUid = o.getString("ownerUid");
        NoteType type = NoteType.valueOf(o.getString("type"));
        switch (type) {
            case TEXT:
                return TextNote.fromJsonInternal(id, ownerUid, o);
            case CHECKLIST:
                return ChecklistNote.fromJsonInternal(id, ownerUid, o);
            case CALENDAR:
                return CalendarNote.fromJsonInternal(id, ownerUid, o);
            case FLASHCARDS:
                return com.example.cpre388proj2.notes.FlashcardsNote.fromJsonInternal(id, ownerUid, o);
            default:
                throw new JSONException("Unknown note type: " + type);
        }
    }
}

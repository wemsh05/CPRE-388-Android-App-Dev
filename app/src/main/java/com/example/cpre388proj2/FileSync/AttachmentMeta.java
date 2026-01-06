package com.example.cpre388proj2.FileSync;

public class AttachmentMeta {
    public final String id;           // unique per attachment
    public final String noteId;       // owning note id
    public final String ownerUid;     // owner uid
    public final String storagePath;  // gs path or storage path
    public final String mimeType;     // e.g. image/jpeg
    public final long sizeBytes;      // optional known size
    public final Integer width;       // optional
    public final Integer height;      // optional
    public final long createdAt;      // epoch ms

    public AttachmentMeta(String id, String noteId, String ownerUid, String storagePath,
                          String mimeType, long sizeBytes, Integer width, Integer height, long createdAt) {
        this.id = id;
        this.noteId = noteId;
        this.ownerUid = ownerUid;
        this.storagePath = storagePath;
        this.mimeType = mimeType;
        this.sizeBytes = sizeBytes;
        this.width = width;
        this.height = height;
        this.createdAt = createdAt;
    }

    public java.util.Map<String, Object> toMap() {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", id);
        m.put("noteId", noteId);
        m.put("ownerUid", ownerUid);
        m.put("storagePath", storagePath);
        m.put("mimeType", mimeType);
        m.put("sizeBytes", sizeBytes);
        if (width != null) m.put("width", width);
        if (height != null) m.put("height", height);
        m.put("createdAt", createdAt);
        return m;
    }

    public static AttachmentMeta fromMap(java.util.Map<String, Object> m) {
        String id = (String) m.get("id");
        String noteId = (String) m.get("noteId");
        String ownerUid = (String) m.get("ownerUid");
        String storagePath = (String) m.get("storagePath");
        String mimeType = (String) m.get("mimeType");
        Number sizeNum = (Number) m.get("sizeBytes");
        long sizeBytes = sizeNum != null ? sizeNum.longValue() : -1L;
        Number w = (Number) m.get("width");
        Number h = (Number) m.get("height");
        Number c = (Number) m.get("createdAt");
        long createdAt = c != null ? c.longValue() : System.currentTimeMillis();
        return new AttachmentMeta(id, noteId, ownerUid, storagePath, mimeType, sizeBytes,
                w != null ? w.intValue() : null, h != null ? h.intValue() : null, createdAt);
    }
}


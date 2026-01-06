package com.example.cpre388proj2.FileSync;

import android.content.Context;

import com.example.cpre388proj2.notes.Note;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Cloud backup using Cloud Firestore under users/{uid}/notes/{noteId}
 * Data is stored as a map mirroring Note.toJson().
 */
public class FirestoreNoteStore {
    private static final String TAG = "FirestoreNoteStore";
    private final Context appContext;
    private final FirebaseFirestore db;
    private final Executor io = Executors.newSingleThreadExecutor();

    public FirestoreNoteStore(Context context) {
        this.appContext = context.getApplicationContext();
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext);
        }
        this.db = FirebaseFirestore.getInstance();
    }

    private String currentUidOrThrow() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) throw new IllegalStateException("Not authenticated");
        return user.getUid();
    }

    private DocumentReference noteDoc(String uid, String noteId) {
        return db.collection("users").document(uid)
                .collection("notes").document(noteId);
    }

    private static String normalizeFolderPath(String p) {
        if (p == null) return "";
        p = p.trim();
        if (p.equals("/") || p.equals("")) return "";
        p = p.replaceAll("/+", "/");
        if (p.startsWith("/")) p = p.substring(1);
        if (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    public void backup(Note note, ResultCallback<Note> cb) {
        io.execute(() -> {
            try {
                JSONObject json = note.toJson();
                Map<String, Object> map = jsonToMap(json);
                noteDoc(note.getOwnerUid(), note.getId()).set(map)
                        .addOnSuccessListener(v -> cb.onSuccess(note))
                        .addOnFailureListener(cb::onError);
            } catch (JSONException e) {
                cb.onError(e);
            }
        });
    }

    public void download(String noteId, ResultCallback<Note> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            noteDoc(uid, noteId).get()
                    .addOnSuccessListener(snap -> {
                        if (!snap.exists()) { cb.onError(new IllegalStateException("Note not found")); return; }
                        Map<String, Object> data = snap.getData();
                        try {
                            JSONObject json = new JSONObject(data);
                            Note note = Note.fromJson(json);
                            cb.onSuccess(note);
                        } catch (Exception ex) {
                            cb.onError(ex);
                        }
                    })
                    .addOnFailureListener(cb::onError);
        });
    }

    public void listAll(ResultCallback<List<String>> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            db.collection("users").document(uid).collection("notes")
                    .whereEqualTo("isDeleted", false)
                    .get()
                    .addOnSuccessListener((QuerySnapshot qs) -> {
                        List<String> ids = new ArrayList<>();
                        qs.getDocuments().forEach(doc -> ids.add(doc.getId()));
                        cb.onSuccess(ids);
                    })
                    .addOnFailureListener(cb::onError);
        });
    }

    public void listFolder(String folderPath, ResultCallback<List<Note>> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            String fp = normalizeFolderPath(folderPath);
            db.collection("users").document(uid).collection("notes")
                    .whereEqualTo("folderPath", fp)
                    .whereEqualTo("isDeleted", false)
                    .get()
                    .addOnSuccessListener(qs -> {
                        List<Note> out = new ArrayList<>();
                        qs.getDocuments().forEach(doc -> {
                            Map<String, Object> data = doc.getData();
                            try {
                                JSONObject json = new JSONObject(data);
                                out.add(Note.fromJson(json));
                            } catch (Exception ignore) {}
                        });
                        cb.onSuccess(out);
                    })
                    .addOnFailureListener(cb::onError);
        });
    }

    public void listChildFolders(String folderPath, ResultCallback<Set<String>> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            String fp = normalizeFolderPath(folderPath);
            String prefix = fp.isEmpty() ? "" : fp + "/";
            Query q = db.collection("users").document(uid).collection("notes")
                    .orderBy("folderPath")
                    .startAt(prefix)
                    .endAt(prefix + "\uf8ff");
            q.get().addOnSuccessListener(qs -> {
                Set<String> names = new HashSet<>();
                for (var doc : qs.getDocuments()) {
                    Object val = doc.get("folderPath");
                    if (!(val instanceof String)) continue;
                    String path = (String) val;
                    if (!prefix.isEmpty()) {
                        if (!path.startsWith(prefix)) continue;
                        String rest = path.substring(prefix.length());
                        if (rest.isEmpty()) continue;
                        int slash = rest.indexOf('/');
                        names.add(slash >= 0 ? rest.substring(0, slash) : rest);
                    } else {
                        if (path == null || path.isEmpty()) continue;
                        int slash = path.indexOf('/');
                        names.add(slash >= 0 ? path.substring(0, slash) : path);
                    }
                }
                cb.onSuccess(names);
            }).addOnFailureListener(cb::onError);
        });
    }

    public void delete(String noteId, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            noteDoc(uid, noteId).delete()
                    .addOnSuccessListener(v -> cb.onSuccess(true))
                    .addOnFailureListener(cb::onError);
        });
    }

    public void deleteFolder(String folderPath, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            String fp = normalizeFolderPath(folderPath);
            if (fp.isEmpty()) { cb.onError(new IllegalArgumentException("Refusing to delete root folder")); return; }
            String prefix = fp + "/";
            Query q = db.collection("users").document(uid).collection("notes")
                    .orderBy("folderPath")
                    .startAt(fp)
                    .endAt(fp + "\uf8ff");
            q.get().addOnSuccessListener(qs -> {
                var docs = qs.getDocuments();
                List<DocumentReference> toDelete = new ArrayList<>();
                for (var doc : docs) {
                    Object val = doc.get("folderPath");
                    if (!(val instanceof String)) continue;
                    String path = (String) val;
                    if (path.equals(fp) || path.startsWith(prefix)) {
                        toDelete.add(doc.getReference());
                    }
                }
                if (toDelete.isEmpty()) { cb.onSuccess(true); return; }
                final int total = toDelete.size();
                final int[] done = {0};
                final boolean[] failed = {false};
                for (DocumentReference ref : toDelete) {
                    ref.delete().addOnSuccessListener(v -> {
                        if (failed[0]) return; // already failed
                        done[0]++;
                        if (done[0] == total) cb.onSuccess(true);
                    }).addOnFailureListener(err -> {
                        if (!failed[0]) { failed[0] = true; cb.onError(err); }
                    });
                }
            }).addOnFailureListener(cb::onError);
        });
    }

    public void renameFolder(String folderPath, String newName, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            String fp = normalizeFolderPath(folderPath);
            if (fp.isEmpty()) { cb.onError(new IllegalArgumentException("Refusing to rename root folder")); return; }
            if (newName == null || newName.trim().isEmpty() || newName.contains("/") || newName.contains("\\")) {
                cb.onError(new IllegalArgumentException("Invalid folder name")); return; }
            String parent = "";
            int idx = fp.lastIndexOf('/');
            if (idx >= 0) parent = fp.substring(0, idx);
            String newPath = parent.isEmpty() ? newName.trim() : parent + "/" + newName.trim();
            if (newPath.equals(fp)) { cb.onSuccess(true); return; }
            String prefix = fp + "/";
            Query q = db.collection("users").document(uid).collection("notes")
                    .orderBy("folderPath")
                    .startAt(fp)
                    .endAt(fp + "\uf8ff");
            q.get().addOnSuccessListener(qs -> {
                var docs = qs.getDocuments();
                if (docs.isEmpty()) { cb.onSuccess(true); return; }
                List<com.google.firebase.firestore.DocumentSnapshot> affected = new ArrayList<>();
                for (var doc : docs) {
                    Object val = doc.get("folderPath");
                    if (!(val instanceof String)) continue;
                    String path = (String) val;
                    if (path.equals(fp) || path.startsWith(prefix)) {
                        affected.add(doc);
                    }
                }
                if (affected.isEmpty()) { cb.onSuccess(true); return; }
                // Batch updates (limit 500 ops per batch)
                final int BATCH_LIMIT = 450; // some headroom
                int index = 0;
                runRenameBatches(uid, affected, fp, newPath, BATCH_LIMIT, index, cb);
            }).addOnFailureListener(cb::onError);
        });
    }

    private void runRenameBatches(String uid, List<com.google.firebase.firestore.DocumentSnapshot> docs, String oldPath, String newPath, int limit, int startIndex, ResultCallback<Boolean> cb) {
        if (startIndex >= docs.size()) { cb.onSuccess(true); return; }
        com.google.firebase.firestore.WriteBatch batch = db.batch();
        String oldPrefix = oldPath + "/";
        String newPrefix = newPath + "/";
        int end = Math.min(docs.size(), startIndex + limit);
        for (int i = startIndex; i < end; i++) {
            var doc = docs.get(i);
            Object val = doc.get("folderPath");
            if (!(val instanceof String)) continue;
            String path = (String) val;
            String updated;
            if (path.equals(oldPath)) updated = newPath; else if (path.startsWith(oldPrefix)) updated = newPrefix + path.substring(oldPrefix.length()); else continue;
            batch.update(doc.getReference(), "folderPath", updated);
        }
        batch.commit().addOnSuccessListener(v -> runRenameBatches(uid, docs, oldPath, newPath, limit, end, cb))
                .addOnFailureListener(cb::onError);
    }

    // Helpers
    private static Map<String, Object> jsonToMap(JSONObject json) throws JSONException {
        Map<String, Object> map = new HashMap<>();
        var it = json.keys();
        while (it.hasNext()) {
            String key = it.next();
            Object val = json.get(key);
            map.put(key, jsonToJava(val));
        }
        return map;
    }

    private static Object jsonToJava(Object val) throws JSONException {
        if (val == JSONObject.NULL) return null;
        if (val instanceof JSONObject) {
            return jsonToMap((JSONObject) val);
        }
        if (val instanceof org.json.JSONArray) {
            org.json.JSONArray arr = (org.json.JSONArray) val;
            List<Object> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                list.add(jsonToJava(arr.get(i)));
            }
            return list;
        }
        return val; // String, Integer, Long, Double, Boolean
    }
}

package com.example.cpre388proj2.FileSync;

import android.content.Context;

import com.example.cpre388proj2.notes.Tag;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Cloud storage for tags under users/{uid}/tags/{tagId}
 */
public class FirestoreTagStore {
    private final Context appContext;
    private final FirebaseFirestore db;
    private final Executor io = Executors.newSingleThreadExecutor();

    public FirestoreTagStore(Context context) {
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

    private com.google.firebase.firestore.DocumentReference tagDoc(String uid, String tagId) {
        return db.collection("users").document(uid)
                .collection("tags").document(tagId);
    }

    public void save(Tag tag, ResultCallback<Tag> cb) {
        io.execute(() -> {
            try {
                JSONObject json = tag.toJson();
                Map<String, Object> map = new HashMap<>();
                var it = json.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    Object v = json.get(k);
                    map.put(k, v == JSONObject.NULL ? null : v);
                }
                tagDoc(tag.getOwnerUid(), tag.getId()).set(map)
                        .addOnSuccessListener(v -> cb.onSuccess(tag))
                        .addOnFailureListener(cb::onError);
            } catch (Exception e) { cb.onError(e); }
        });
    }

    public void list(ResultCallback<List<Tag>> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            db.collection("users").document(uid).collection("tags")
                    .whereEqualTo("isDeleted", false)
                    .get()
                    .addOnSuccessListener(qs -> {
                        List<Tag> out = new ArrayList<>();
                        qs.getDocuments().forEach(doc -> {
                            try {
                                Map<String, Object> data = doc.getData();
                                Tag t = Tag.fromJson(new JSONObject(data));
                                out.add(t);
                            } catch (Exception ignore) {}
                        });
                        cb.onSuccess(out);
                    })
                    .addOnFailureListener(cb::onError);
        });
    }

    public void delete(String tagId, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            String uid;
            try { uid = currentUidOrThrow(); } catch (IllegalStateException e) { cb.onError(e); return; }
            // Soft delete: set isDeleted=true and deletedAt=now
            db.collection("users").document(uid).collection("tags").document(tagId)
                    .update("isDeleted", true, "deletedAt", System.currentTimeMillis())
                    .addOnSuccessListener(v -> cb.onSuccess(true))
                    .addOnFailureListener(cb::onError);
        });
    }
}

package com.example.cpre388proj2.FileSync;

import android.content.Context;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.List;

class FirestoreAttachmentStore {
    private final FirebaseFirestore db;

    FirestoreAttachmentStore(Context ctx) {
        if (FirebaseApp.getApps(ctx).isEmpty()) FirebaseApp.initializeApp(ctx);
        db = FirebaseFirestore.getInstance();
    }

    private String uidOrThrow() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        if (u == null) throw new IllegalStateException("Not authenticated");
        return u.getUid();
    }

    private DocumentReference noteDoc(String uid, String noteId) {
        return db.collection("users").document(uid)
                .collection("notes").document(noteId);
    }

    private com.google.firebase.firestore.CollectionReference attCol(String uid, String noteId) {
        return noteDoc(uid, noteId).collection("attachments");
    }

    void upsertMeta(AttachmentMeta meta, ResultCallback<AttachmentMeta> cb) {
        try {
            attCol(meta.ownerUid, meta.noteId).document(meta.id).set(meta.toMap())
                    .addOnSuccessListener(v -> cb.onSuccess(meta))
                    .addOnFailureListener(cb::onError);
        } catch (Exception e) { cb.onError(e); }
    }

    void getMeta(String noteId, String attId, ResultCallback<AttachmentMeta> cb) {
        String uid;
        try { uid = uidOrThrow(); } catch (Exception e) { cb.onError(e); return; }
        attCol(uid, noteId).document(attId).get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) { cb.onError(new IllegalStateException("Attachment not found")); return; }
                    AttachmentMeta meta = AttachmentMeta.fromMap(doc.getData());
                    cb.onSuccess(meta);
                })
                .addOnFailureListener(cb::onError);
    }

    void listMeta(String noteId, ResultCallback<List<AttachmentMeta>> cb) {
        String uid;
        try { uid = uidOrThrow(); } catch (Exception e) { cb.onError(e); return; }
        attCol(uid, noteId).get()
                .addOnSuccessListener(qs -> {
                    List<AttachmentMeta> out = new ArrayList<>();
                    qs.getDocuments().forEach(doc -> {
                        try { out.add(AttachmentMeta.fromMap(doc.getData())); } catch (Exception ignore) {}
                    });
                    cb.onSuccess(out);
                })
                .addOnFailureListener(cb::onError);
    }

    void deleteMeta(String noteId, String attId, ResultCallback<Boolean> cb) {
        String uid;
        try { uid = uidOrThrow(); } catch (Exception e) { cb.onError(e); return; }
        attCol(uid, noteId).document(attId).delete()
                .addOnSuccessListener(v -> cb.onSuccess(true))
                .addOnFailureListener(cb::onError);
    }
}


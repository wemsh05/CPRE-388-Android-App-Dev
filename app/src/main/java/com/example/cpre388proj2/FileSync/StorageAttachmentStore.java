package com.example.cpre388proj2.FileSync;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageMetadata;
import com.google.firebase.storage.StorageReference;

class StorageAttachmentStore {
    private static final String TAG = "StorageAttach";
    private final FirebaseStorage storage;

    StorageAttachmentStore(Context ctx) {
        if (FirebaseApp.getApps(ctx).isEmpty()) FirebaseApp.initializeApp(ctx);
        // Use the default bucket from google-services.json / FirebaseOptions.
        this.storage = FirebaseStorage.getInstance();
        try { Log.d(TAG, "Bucket=" + this.storage.getReference().getBucket()); } catch (Exception ignore) {}
    }

    private String uidOrThrow() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        if (u == null) throw new IllegalStateException("Not authenticated");
        return u.getUid();
    }

    private StorageReference attRef(String uid, String noteId, String attId, String ext) {
        String safeExt = (ext != null && !ext.isEmpty()) ? ext : "bin";
        StorageReference ref = storage.getReference().child("users").child(uid).child("notes").child(noteId)
                .child("attachments").child(attId + "." + safeExt);
        try { Log.d(TAG, "Upload path=" + ref.getPath()); } catch (Exception ignore) {}
        return ref;
    }

    void uploadBytes(String noteId, String attId, byte[] data, String mimeType, String ext, ResultCallback<String> cb) {
        String uid;
        try { uid = uidOrThrow(); } catch (Exception e) { cb.onError(e); return; }
        StorageReference ref = attRef(uid, noteId, attId, ext);
        StorageMetadata meta = new StorageMetadata.Builder().setContentType(mimeType).build();
        ref.putBytes(data, meta).addOnSuccessListener(t -> cb.onSuccess(ref.toString()))
                .addOnFailureListener(cb::onError);
    }

    void uploadFileUri(String noteId, String attId, Uri uri, String mimeType, String ext, ResultCallback<String> cb) {
        String uid;
        try { uid = uidOrThrow(); } catch (Exception e) { cb.onError(e); return; }
        StorageReference ref = attRef(uid, noteId, attId, ext);
        StorageMetadata meta = new StorageMetadata.Builder().setContentType(mimeType).build();
        ref.putFile(uri, meta).addOnSuccessListener(t -> cb.onSuccess(ref.toString()))
                .addOnFailureListener(cb::onError);
    }

    void delete(String storagePathOrUrl, ResultCallback<Boolean> cb) {
        StorageReference ref = resolveRef(storagePathOrUrl);
        ref.delete().addOnSuccessListener(v -> cb.onSuccess(true)).addOnFailureListener(cb::onError);
    }

    void getDownloadUrl(String storagePathOrUrl, ResultCallback<Uri> cb) {
        StorageReference ref = resolveRef(storagePathOrUrl);
        ref.getDownloadUrl().addOnSuccessListener(cb::onSuccess).addOnFailureListener(cb::onError);
    }

    private StorageReference resolveRef(String storagePathOrUrl) {
        if (storagePathOrUrl != null && storagePathOrUrl.startsWith("gs://")) {
            return FirebaseStorage.getInstance().getReferenceFromUrl(storagePathOrUrl);
        }
        String path = stripLeadingSlash(storagePathOrUrl);
        return storage.getReference().child(path);
    }

    private static String stripLeadingSlash(String p) {
        if (p == null) return "";
        return p.startsWith("/") ? p.substring(1) : p;
    }
}

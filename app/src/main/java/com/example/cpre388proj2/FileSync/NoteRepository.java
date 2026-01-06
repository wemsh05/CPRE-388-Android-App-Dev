package com.example.cpre388proj2.FileSync;

import android.content.Context;
import android.net.Uri;

import com.example.cpre388proj2.notes.CalendarNote;
import com.example.cpre388proj2.notes.ChecklistItem;
import com.example.cpre388proj2.notes.ChecklistNote;
import com.example.cpre388proj2.notes.FlashcardsNote;
import com.example.cpre388proj2.notes.Note;
import com.example.cpre388proj2.notes.Tag;
import com.example.cpre388proj2.notes.TextNote;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * High-level API for creating, loading, saving and deleting notes.
 * Ensures notes are scoped to authenticated user's UID.
 */
public class NoteRepository {
    private final LocalNoteStore local;
    private final FirestoreNoteStore remote;
    // Attachment stores: Cloud Storage for bytes, Firestore subcollection for metadata
    private final StorageAttachmentStore storageAttachments;
    private final FirestoreAttachmentStore metaAttachments;
    private final FirestoreTagStore tagStore;

    public NoteRepository(Context context) {
        this.local = new LocalNoteStore(context);
        this.remote = new FirestoreNoteStore(context);
        this.storageAttachments = new StorageAttachmentStore(context);
        this.metaAttachments = new FirestoreAttachmentStore(context);
        this.tagStore = new FirestoreTagStore(context);
    }

    private String currentUidOrNull() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        return u != null ? u.getUid() : null;
    }

    public String newNoteId() { return LocalNoteStore.newId(); }
    public String newAttachmentId() { return LocalNoteStore.newId(); }
    public String newTagId() { return LocalNoteStore.newId(); }

    private static String normalizeFolderPath(String p) {
        if (p == null) return "";
        p = p.trim();
        if (p.equals("/") || p.equals("")) return "";
        p = p.replaceAll("/+", "/");
        if (p.startsWith("/")) p = p.substring(1);
        if (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    public TextNote createTextNote(String title, String content) {
        String uid = currentUidOrNull();
        if (uid == null) throw new IllegalStateException("Not authenticated");
        TextNote n = new TextNote(newNoteId(), uid);
        n.setTitle(title);
        n.setContent(content);
        return n;
    }

    public TextNote createTextNote(String title, String content, String folderPath) {
        TextNote n = createTextNote(title, content);
        n.setFolderPath(normalizeFolderPath(folderPath));
        return n;
    }

    public ChecklistNote createChecklistNote(String title, List<ChecklistItem> items) {
        String uid = currentUidOrNull();
        if (uid == null) throw new IllegalStateException("Not authenticated");
        ChecklistNote n = new ChecklistNote(newNoteId(), uid);
        n.setTitle(title);
        if (items != null) for (ChecklistItem i : items) n.addItem(i);
        return n;
    }

    public ChecklistNote createChecklistNote(String title, List<ChecklistItem> items, String folderPath) {
        ChecklistNote n = createChecklistNote(title, items);
        n.setFolderPath(normalizeFolderPath(folderPath));
        return n;
    }

    public CalendarNote createCalendarNote(String title, List<CalendarNote.Event> events) {
        String uid = currentUidOrNull();
        if (uid == null) throw new IllegalStateException("Not authenticated");
        CalendarNote n = new CalendarNote(newNoteId(), uid);
        n.setTitle(title);
        if (events != null) for (CalendarNote.Event e : events) n.addEvent(e);
        return n;
    }

    public CalendarNote createCalendarNote(String title, List<CalendarNote.Event> events, String folderPath) {
        CalendarNote n = createCalendarNote(title, events);
        n.setFolderPath(normalizeFolderPath(folderPath));
        return n;
    }

    public FlashcardsNote createFlashcardsNote(String title, List<FlashcardsNote.Flashcard> cards) {
        String uid = currentUidOrNull();
        if (uid == null) throw new IllegalStateException("Not authenticated");
        FlashcardsNote n = new FlashcardsNote(newNoteId(), uid);
        n.setTitle(title);
        if (cards != null) n.replaceCards(cards);
        return n;
    }

    public FlashcardsNote createFlashcardsNote(String title, List<FlashcardsNote.Flashcard> cards, String folderPath) {
        FlashcardsNote n = createFlashcardsNote(title, cards);
        n.setFolderPath(normalizeFolderPath(folderPath));
        return n;
    }

    /** Create a Tag for current user. */
    public Tag createTag(String name, String color) {
        String uid = currentUidOrNull();
        if (uid == null) throw new IllegalStateException("Not authenticated");
        Tag t = new Tag(newTagId(), uid);
        t.setName(name);
        t.setColor(color);
        return t;
    }

    /** Save tag to cloud for current user. */
    public void saveTag(Tag tag, ResultCallback<Tag> cb) {
        if (tag == null) { cb.onError(new IllegalArgumentException("tag is null")); return; }
        if (tag.getOwnerUid() == null || tag.getOwnerUid().isEmpty()) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        tagStore.save(tag, cb);
    }

    /** List all tags for current user from cloud. */
    public void listTags(ResultCallback<java.util.List<Tag>> cb) { tagStore.list(cb); }

    /** Delete a tag by id for current user from cloud. */
    public void deleteTag(String tagId, ResultCallback<Boolean> cb) { tagStore.delete(tagId, cb); }

    public void saveNote(Note note, boolean backupToCloud, ResultCallback<Note> cb) {
        local.save(note, new ResultCallback<Note>() {
            @Override public void onSuccess(Note result) {
                if (!backupToCloud) { cb.onSuccess(result); return; }
                remote.backup(result, new ResultCallback<Note>() {
                    @Override public void onSuccess(Note r) { cb.onSuccess(r); }
                    @Override public void onError(Exception e) { cb.onError(e); }
                });
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    public void listLocalNotes(ResultCallback<List<Note>> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        local.listAll(uid, cb);
    }

    public void listLocalFolder(String folderPath, ResultCallback<List<Note>> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        local.listFolder(uid, normalizeFolderPath(folderPath), cb);
    }

    public void listLocalChildFolders(String folderPath, ResultCallback<Set<String>> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        local.listChildFolders(uid, normalizeFolderPath(folderPath), cb);
    }

    public void listCloudNoteIds(ResultCallback<List<String>> cb) { remote.listAll(cb); }

    public void listCloudFolder(String folderPath, ResultCallback<List<Note>> cb) {
        remote.listFolder(normalizeFolderPath(folderPath), cb);
    }

    public void listCloudChildFolders(String folderPath, ResultCallback<Set<String>> cb) {
        remote.listChildFolders(normalizeFolderPath(folderPath), cb);
    }

    /**
     * Returns true if the note matches the query in title or content.
     * - TextNote: title or content contains query
     * - ChecklistNote: title or any item text contains query
     * - CalendarNote: title or any event title contains query
     */
    private boolean matchesQuery(Note note, String qLower) {
        if (note == null || qLower == null || qLower.isEmpty()) return false;
        try {
            String title = note.getTitle();
            if (title != null && title.toLowerCase().contains(qLower)) return true;
            switch (note.getType()) {
                case TEXT: {
                    TextNote tn = (TextNote) note;
                    String content = tn.getContent();
                    return content != null && content.toLowerCase().contains(qLower);
                }
                case CHECKLIST: {
                    ChecklistNote cn = (ChecklistNote) note;
                    for (ChecklistItem it : cn.getItems()) {
                        String t = it != null ? it.getText() : null;
                        if (t != null && t.toLowerCase().contains(qLower)) return true;
                    }
                    return false;
                }
                case CALENDAR: {
                    CalendarNote cal = (CalendarNote) note;
                    for (CalendarNote.Event e : cal.getEvents()) {
                        String t = e != null ? e.title : null;
                        if (t != null && t.toLowerCase().contains(qLower)) return true;
                    }
                    return false;
                }
                default:
                    return false;
            }
        } catch (Exception ignore) {
            return false;
        }
    }

    /**
     * Search for notes by title across both local and cloud storage.
     * Returns all notes whose title contains the search query (case-insensitive).
     * Results are merged and deduplicated by note ID.
     */
    public void searchNotes(String query, boolean includeCloud, ResultCallback<List<Note>> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        if (query == null || query.trim().isEmpty()) {
            // Empty query returns all notes
            listLocalNotes(cb);
            return;
        }
        String searchQuery = query.trim().toLowerCase();
        
        // Search local notes
        local.listAll(uid, new ResultCallback<List<Note>>() {
            @Override
            public void onSuccess(List<Note> localNotes) {
                List<Note> localResults = new ArrayList<>();
                for (Note note : localNotes) {
                    if (matchesQuery(note, searchQuery)) {
                        localResults.add(note);
                    }
                }
                
                if (!includeCloud) {
                    cb.onSuccess(localResults);
                    return;
                }
                
                // Search cloud notes
                remote.listAll(new ResultCallback<List<String>>() {
                    @Override
                    public void onSuccess(List<String> cloudNoteIds) {
                        if (cloudNoteIds == null || cloudNoteIds.isEmpty()) {
                            cb.onSuccess(localResults);
                            return;
                        }
                        
                        // Download and filter cloud notes
                        final List<Note> cloudResults = new ArrayList<>();
                        final int[] completed = {0};
                        final int total = cloudNoteIds.size();
                        final boolean[] hasError = {false};
                        
                        if (total == 0) {
                            cb.onSuccess(localResults);
                            return;
                        }
                        
                        for (String noteId : cloudNoteIds) {
                            remote.download(noteId, new ResultCallback<Note>() {
                                @Override
                                public void onSuccess(Note note) {
                                    if (!hasError[0]) {
                                        if (matchesQuery(note, searchQuery)) {
                                            cloudResults.add(note);
                                        }
                                    }
                                    completed[0]++;
                                    if (completed[0] == total) {
                                        if (!hasError[0]) {
                                            // Merge local and cloud results, deduplicate by note ID
                                            java.util.Map<String, Note> merged = new java.util.HashMap<>();
                                            for (Note n : localResults) merged.put(n.getId(), n);
                                            for (Note n : cloudResults) merged.put(n.getId(), n);
                                            cb.onSuccess(new ArrayList<>(merged.values()));
                                        }
                                    }
                                }
                                
                                @Override
                                public void onError(Exception e) {
                                    // Ignore individual download errors, continue with others
                                    completed[0]++;
                                    if (completed[0] == total && !hasError[0]) {
                                        // Merge what we have
                                        java.util.Map<String, Note> merged = new java.util.HashMap<>();
                                        for (Note n : localResults) merged.put(n.getId(), n);
                                        for (Note n : cloudResults) merged.put(n.getId(), n);
                                        cb.onSuccess(new ArrayList<>(merged.values()));
                                    }
                                }
                            });
                        }
                    }
                    
                    @Override
                    public void onError(Exception e) {
                        // If cloud search fails, return local results only
                        cb.onSuccess(localResults);
                    }
                });
            }
            
            @Override
            public void onError(Exception e) {
                cb.onError(e);
            }
        });
    }

    public void loadLocalNote(String noteId, ResultCallback<Note> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        local.load(uid, noteId, cb);
    }

    public void downloadCloudNote(String noteId, ResultCallback<Note> cb) { remote.download(noteId, cb); }

    public void deleteNote(String noteId, boolean deleteCloud, ResultCallback<Boolean> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        // Load note so we can write a tombstone remotely
        local.load(uid, noteId, new ResultCallback<Note>() {
            @Override public void onSuccess(Note note) {
                if (deleteCloud && note != null) {
                    note.markDeleted();
                    // Write tombstone to cloud first
                    remote.backup(note, new ResultCallback<Note>() {
                        @Override public void onSuccess(Note ignored) {
                            // Then remove local copy
                            local.delete(uid, noteId, new ResultCallback<Boolean>() {
                                @Override public void onSuccess(Boolean localDeleted) { cb.onSuccess(true); }
                                @Override public void onError(Exception e) { cb.onError(e); }
                            });
                        }
                        @Override public void onError(Exception e) { cb.onError(e); }
                    });
                } else {
                    // Only local delete
                    local.delete(uid, noteId, new ResultCallback<Boolean>() {
                        @Override public void onSuccess(Boolean localDeleted) { cb.onSuccess(true); }
                        @Override public void onError(Exception e) { cb.onError(e); }
                    });
                }
            }
            @Override public void onError(Exception e) {
                // If loading fails, still attempt local delete and optional cloud tombstone by creating a minimal stub
                if (deleteCloud) {
                    // Create minimal stub tombstone
                    Note stub;
                    try {
                        // Try downloading from cloud to get ownerUid/type; if not found, abort cloud step
                        remote.download(noteId, new ResultCallback<Note>() {
                            @Override public void onSuccess(Note remoteNote) {
                                remoteNote.markDeleted();
                                remote.backup(remoteNote, new ResultCallback<Note>() {
                                    @Override public void onSuccess(Note ignored) {
                                        local.delete(uid, noteId, new ResultCallback<Boolean>() {
                                            @Override public void onSuccess(Boolean ok) { cb.onSuccess(true); }
                                            @Override public void onError(Exception ex) { cb.onError(ex); }
                                        });
                                    }
                                    @Override public void onError(Exception ex) { cb.onError(ex); }
                                });
                            }
                            @Override public void onError(Exception ex) {
                                // Fallback to local delete only
                                local.delete(uid, noteId, new ResultCallback<Boolean>() {
                                    @Override public void onSuccess(Boolean ok) { cb.onSuccess(true); }
                                    @Override public void onError(Exception ex2) { cb.onError(ex2); }
                                });
                            }
                        });
                    } catch (Exception ex) {
                        cb.onError(ex);
                    }
                } else {
                    local.delete(uid, noteId, new ResultCallback<Boolean>() {
                        @Override public void onSuccess(Boolean ok) { cb.onSuccess(true); }
                        @Override public void onError(Exception ex2) { cb.onError(ex2); }
                    });
                }
            }
        });
    }

    public void moveNote(String noteId, String newFolderPath, boolean backupToCloud, ResultCallback<Note> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        local.load(uid, noteId, new ResultCallback<Note>() {
            @Override public void onSuccess(Note note) {
                String oldFolder = note.getFolderPath();
                String normalized = normalizeFolderPath(newFolderPath);
                if (oldFolder.equals(normalized)) {
                    cb.onSuccess(note); return; // no-op
                }
                note.setFolderPath(normalized);
                local.save(note, new ResultCallback<Note>() {
                    @Override public void onSuccess(Note updated) {
                        // Delete old file if folder changed
                        local.delete(uid, oldFolder, noteId, new ResultCallback<Boolean>() {
                            @Override public void onSuccess(Boolean ignored) {
                                if (!backupToCloud) { cb.onSuccess(updated); return; }
                                remote.backup(updated, new ResultCallback<Note>() {
                                    @Override public void onSuccess(Note r) { cb.onSuccess(r); }
                                    @Override public void onError(Exception e) { cb.onError(e); }
                                });
                            }
                            @Override public void onError(Exception e) { cb.onError(e); }
                        });
                    }
                    @Override public void onError(Exception e) { cb.onError(e); }
                });
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    public void createFolder(String parentFolderPath, String name, ResultCallback<Boolean> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        local.createFolder(uid, normalizeFolderPath(parentFolderPath), name, cb);
    }

    public void deleteFolder(String folderPath, boolean deleteCloud, ResultCallback<Boolean> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        String fp = normalizeFolderPath(folderPath);
        if (fp.isEmpty()) { cb.onError(new IllegalArgumentException("Refusing to delete root folder")); return; }
        local.deleteFolder(uid, fp, new ResultCallback<Boolean>() {
            @Override public void onSuccess(Boolean localOk) {
                if (!deleteCloud) { cb.onSuccess(true); return; }
                // Best-effort: delete notes in this folder individually to also remove attachments
                listCloudFolder(fp, new ResultCallback<List<Note>>() {
                    @Override public void onSuccess(List<Note> notes) {
                        if (notes == null || notes.isEmpty()) {
                            // Fallback to remote folder delete (also handles subfolders)
                            remote.deleteFolder(fp, new ResultCallback<Boolean>() {
                                @Override public void onSuccess(Boolean cloudOk) { cb.onSuccess(true); }
                                @Override public void onError(Exception e) { cb.onError(e); }
                            });
                            return;
                        }
                        final int total = notes.size();
                        final int[] done = {0};
                        final boolean[] failed = {false};
                        for (Note n : notes) {
                            deleteNote(n.getId(), true, new ResultCallback<Boolean>() {
                                @Override public void onSuccess(Boolean ok) {
                                    if (failed[0]) return;
                                    done[0]++;
                                    if (done[0] == total) {
                                        // Attempt remote delete for any remaining nested docs
                                        remote.deleteFolder(fp, new ResultCallback<Boolean>() {
                                            @Override public void onSuccess(Boolean cloudOk) { cb.onSuccess(true); }
                                            @Override public void onError(Exception e) { cb.onError(e); }
                                        });
                                    }
                                }
                                @Override public void onError(Exception e) { if (!failed[0]) { failed[0] = true; cb.onError(e); } }
                            });
                        }
                    }
                    @Override public void onError(Exception e) {
                        // If listing fails, fallback to remote delete
                        remote.deleteFolder(fp, new ResultCallback<Boolean>() {
                            @Override public void onSuccess(Boolean cloudOk) { cb.onSuccess(true); }
                            @Override public void onError(Exception err) { cb.onError(err); }
                        });
                    }
                });
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    public void renameFolder(String folderPath, String newName, boolean renameCloud, ResultCallback<Boolean> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        String fp = normalizeFolderPath(folderPath);
        if (fp.isEmpty()) { cb.onError(new IllegalArgumentException("Refusing to rename root folder")); return; }
        local.renameFolder(uid, fp, newName, new ResultCallback<Boolean>() {
            @Override public void onSuccess(Boolean localOk) {
                if (!renameCloud) { cb.onSuccess(true); return; }
                remote.renameFolder(fp, newName, new ResultCallback<Boolean>() {
                    @Override public void onSuccess(Boolean cloudOk) { cb.onSuccess(true); }
                    @Override public void onError(Exception e) { cb.onError(e); }
                });
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    // Simple helper to convert checklist strings to items
    public static List<ChecklistItem> checklistFromStrings(List<String> lines) {
        List<ChecklistItem> list = new ArrayList<>();
        if (lines != null) {
            for (String s : lines) list.add(new ChecklistItem(LocalNoteStore.newId(), s, false));
        }
        return list;
    }

    // Attachments API (photos)
    public void uploadAttachmentBytes(String noteId, byte[] data, String mimeType, String fileExt,
                                      Integer width, Integer height, ResultCallback<AttachmentMeta> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        String attId = newAttachmentId();
        storageAttachments.uploadBytes(noteId, attId, data, mimeType, fileExt, new ResultCallback<String>() {
            @Override public void onSuccess(String storagePath) {
                AttachmentMeta meta = new AttachmentMeta(attId, noteId, uid, storagePath, mimeType,
                        data != null ? data.length : -1L, width, height, System.currentTimeMillis());
                metaAttachments.upsertMeta(meta, cb);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    public void uploadAttachmentFile(String noteId, Uri fileUri, String mimeType, String fileExt,
                                     long sizeBytes, Integer width, Integer height, ResultCallback<AttachmentMeta> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        String attId = newAttachmentId();
        storageAttachments.uploadFileUri(noteId, attId, fileUri, mimeType, fileExt, new ResultCallback<String>() {
            @Override public void onSuccess(String storagePath) {
                AttachmentMeta meta = new AttachmentMeta(attId, noteId, uid, storagePath, mimeType,
                        sizeBytes, width, height, System.currentTimeMillis());
                metaAttachments.upsertMeta(meta, cb);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    public void listAttachments(String noteId, ResultCallback<List<AttachmentMeta>> cb) {
        metaAttachments.listMeta(noteId, cb);
    }

    public void getAttachmentDownloadUrl(String storagePath, ResultCallback<Uri> cb) {
        storageAttachments.getDownloadUrl(storagePath, cb);
    }

    public void deleteAttachment(String noteId, String attachmentId, String storagePath, ResultCallback<Boolean> cb) {
        storageAttachments.delete(storagePath, new ResultCallback<Boolean>() {
            @Override public void onSuccess(Boolean ok) {
                metaAttachments.deleteMeta(noteId, attachmentId, cb);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    /**
     * Reconcile a local folder with cloud state:
     * - For each local note in folder, download remote doc.
     *   - If remote.isDeleted==true, delete local note.
     *   - If remote.folderPath != local.folderPath, update local note's folder and remove old file.
     */
    public void reconcileFolder(String folderPath, ResultCallback<Boolean> cb) {
        String uid = currentUidOrNull();
        if (uid == null) { cb.onError(new IllegalStateException("Not authenticated")); return; }
        String fp = normalizeFolderPath(folderPath);
        local.listFolder(uid, fp, new ResultCallback<List<Note>>() {
            @Override public void onSuccess(List<Note> localNotes) {
                if (localNotes == null || localNotes.isEmpty()) { cb.onSuccess(true); return; }
                final int total = localNotes.size();
                final int[] done = {0};
                final boolean[] failed = {false};
                for (Note ln : localNotes) {
                    remote.download(ln.getId(), new ResultCallback<Note>() {
                        @Override public void onSuccess(Note remoteNote) {
                            if (failed[0]) return;
                            // If remote tombstone, delete local
                            if (remoteNote.isDeleted()) {
                                local.delete(uid, ln.getId(), new ResultCallback<Boolean>() {
                                    @Override public void onSuccess(Boolean ok) { advance(); }
                                    @Override public void onError(Exception e) { fail(e); }
                                });
                                return;
                            }
                            // If moved folders, update locally
                            String rfp = normalizeFolderPath(remoteNote.getFolderPath());
                            String lfp = normalizeFolderPath(ln.getFolderPath());
                            if (!rfp.equals(lfp)) {
                                // Save remote note (with updated folder) locally, then delete old file
                                local.save(remoteNote, new ResultCallback<Note>() {
                                    @Override public void onSuccess(Note saved) {
                                        local.delete(uid, lfp, saved.getId(), new ResultCallback<Boolean>() {
                                            @Override public void onSuccess(Boolean ignored) { advance(); }
                                            @Override public void onError(Exception e) { fail(e); }
                                        });
                                    }
                                    @Override public void onError(Exception e) { fail(e); }
                                });
                                return;
                            }
                            advance();
                        }

                        @Override public void onError(Exception e) {
                            // If remote missing, treat as deleted and remove local
                            local.delete(uid, ln.getId(), new ResultCallback<Boolean>() {
                                @Override public void onSuccess(Boolean ok) { advance(); }
                                @Override public void onError(Exception ex) { fail(ex); }
                            });
                        }

                        private void advance() {
                            done[0]++;
                            if (done[0] == total && !failed[0]) cb.onSuccess(true);
                        }

                        private void fail(Exception e) {
                            if (!failed[0]) { failed[0] = true; cb.onError(e); }
                        }
                    });
                }
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }
}

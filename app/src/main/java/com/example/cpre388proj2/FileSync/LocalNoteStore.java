package com.example.cpre388proj2.FileSync;

import android.content.Context;

import com.example.cpre388proj2.notes.Note;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Local storage for notes in app-internal storage under files/notes/{uid}/
 * Supports hierarchical folders via Note.folderPath.
 * All methods run off the main thread and return via callback.
 */
public class LocalNoteStore {
    private final Context appContext;
    private final Executor io;

    public LocalNoteStore(Context context) {
        this.appContext = context.getApplicationContext();
        this.io = Executors.newSingleThreadExecutor();
    }

    public void save(Note note, ResultCallback<Note> cb) {
        io.execute(() -> {
            try {
                NoteIo.writeNoteToFile(appContext, note);
                cb.onSuccess(note);
            } catch (IOException | JSONException e) {
                cb.onError(e);
            }
        });
    }

    // Load by id across any folder (UUID ids are unique, so this is OK)
    public void load(String uid, String noteId, ResultCallback<Note> cb) {
        io.execute(() -> {
            try {
                Note note = NoteIo.readNoteByIdAnyFolder(appContext, uid, noteId);
                cb.onSuccess(note);
            } catch (IOException | JSONException e) {
                cb.onError(e);
            }
        });
    }

    // Load from a specific folder
    public void load(String uid, String folderPath, String noteId, ResultCallback<Note> cb) {
        io.execute(() -> {
            try {
                Note note = NoteIo.readNoteFromFile(appContext, uid, folderPath, noteId);
                cb.onSuccess(note);
            } catch (IOException | JSONException e) {
                cb.onError(e);
            }
        });
    }

    // Delete by id (search any folder)
    public void delete(String uid, String noteId, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            try {
                // Find the file by searching
                boolean deleted = false;
                for (File f : NoteIo.listAllNoteFiles(appContext, uid)) {
                    if (f.getName().equals(noteId + ".json")) {
                        deleted = f.delete();
                        break;
                    }
                }
                if (deleted) cb.onSuccess(true); else cb.onError(new IOException("Note not found: " + noteId));
            } catch (Exception e) {
                cb.onError(new IOException("Failed to delete note: " + noteId, e));
            }
        });
    }

    // Delete from a specific folder
    public void delete(String uid, String folderPath, String noteId, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            File f = NoteIo.noteFile(appContext, uid, folderPath, noteId);
            boolean ok = f.exists() && f.delete();
            if (ok) cb.onSuccess(true); else cb.onError(new IOException("Failed to delete " + f.getAbsolutePath()));
        });
    }

    // List all notes recursively under the user's directory
    public void listAll(String uid, ResultCallback<List<Note>> cb) {
        io.execute(() -> cb.onSuccess(NoteIo.listAllRecursive(appContext, uid)));
    }

    // List notes within a specific folder
    public void listFolder(String uid, String folderPath, ResultCallback<List<Note>> cb) {
        io.execute(() -> cb.onSuccess(NoteIo.listFolder(appContext, uid, folderPath)));
    }

    // List immediate child folder names under a given folder
    public void listChildFolders(String uid, String folderPath, ResultCallback<Set<String>> cb) {
        io.execute(() -> cb.onSuccess(NoteIo.listChildFolders(appContext, uid, folderPath)));
    }

    public void createFolder(String uid, String parentFolderPath, String name, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            try {
                if (name == null || name.trim().isEmpty() || name.contains("/") || name.contains("\\")) {
                    cb.onError(new IllegalArgumentException("Invalid folder name"));
                    return;
                }
                String normalizedParent = parentFolderPath == null ? "" : parentFolderPath.trim();
                if (normalizedParent.equals("/") || normalizedParent.equals("")) normalizedParent = "";
                File dir = NoteIo.userFolderDir(appContext, uid, normalizedParent);
                File newFolder = new File(dir, name);
                boolean ok = newFolder.exists() || newFolder.mkdirs();
                if (ok) cb.onSuccess(true); else cb.onError(new IOException("Failed to create folder"));
            } catch (Exception e) {
                cb.onError(e);
            }
        });
    }

    public void deleteFolder(String uid, String folderPath, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            try {
                String fp = folderPath == null ? "" : folderPath.trim();
                if (fp.equals("/") || fp.isEmpty()) {
                    cb.onError(new IllegalArgumentException("Refusing to delete root folder"));
                    return;
                }
                File base = NoteIo.userNotesDir(appContext, uid);
                File dir = new File(base, fp.replace('/', File.separatorChar));
                if (!dir.exists()) { cb.onSuccess(true); return; }
                boolean ok = deleteRecursively(dir);
                if (ok) cb.onSuccess(true); else cb.onError(new IOException("Failed to delete folder: " + dir.getAbsolutePath()));
            } catch (Exception e) {
                cb.onError(e);
            }
        });
    }

    public void renameFolder(String uid, String folderPath, String newName, ResultCallback<Boolean> cb) {
        io.execute(() -> {
            try {
                String fp = folderPath == null ? "" : folderPath.trim();
                if (fp.equals("/") || fp.isEmpty()) { cb.onError(new IllegalArgumentException("Refusing to rename root folder")); return; }
                if (newName == null || newName.trim().isEmpty() || newName.contains("/") || newName.contains("\\")) {
                    cb.onError(new IllegalArgumentException("Invalid folder name")); return;
                }
                String parent = "";
                int idx = fp.lastIndexOf('/');
                if (idx >= 0) parent = fp.substring(0, idx);
                String toPath = parent.isEmpty() ? newName.trim() : parent + "/" + newName.trim();

                File base = NoteIo.userNotesDir(appContext, uid);
                File fromDir = new File(base, fp.replace('/', File.separatorChar));
                File toDir = new File(base, toPath.replace('/', File.separatorChar));
                if (!fromDir.exists() || !fromDir.isDirectory()) { cb.onError(new IOException("Folder not found")); return; }
                if (toDir.exists()) { cb.onError(new IOException("Destination already exists")); return; }

                boolean moved = fromDir.renameTo(toDir);
                if (!moved) {
                    // Fallback: manual move
                    if (!toDir.mkdirs()) { cb.onError(new IOException("Failed to create destination")); return; }
                    if (!moveRecursively(fromDir, toDir)) { cb.onError(new IOException("Failed to move folder")); return; }
                    if (!fromDir.delete()) { /* best-effort; ignore if not empty */ }
                }

                // Update folderPath inside all notes under the new directory
                updateFolderPathsUnder(base, toDir, uid);
                cb.onSuccess(true);
            } catch (Exception e) {
                cb.onError(e);
            }
        });
    }

    private static boolean moveRecursively(File src, File dst) {
        File[] children = src.listFiles();
        if (children != null) {
            for (File c : children) {
                File target = new File(dst, c.getName());
                if (c.isDirectory()) {
                    if (!target.exists() && !target.mkdirs()) return false;
                    if (!moveRecursively(c, target)) return false;
                    // try to delete source dir if empty
                    if (!c.delete()) { /* ignore */ }
                } else {
                    if (!c.renameTo(target)) return false;
                }
            }
        }
        return true;
    }

    private void updateFolderPathsUnder(File base, File dir, String uid) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File c : children) {
            if (c.isDirectory()) {
                updateFolderPathsUnder(base, c, uid);
            } else if (c.getName().endsWith(".json")) {
                try {
                    // compute folderPath relative to base
                    String parentAbs = c.getParentFile().getAbsolutePath();
                    String baseAbs = base.getAbsolutePath();
                    String rel = parentAbs.length() > baseAbs.length()
                            ? parentAbs.substring(baseAbs.length() + 1).replace(File.separatorChar, '/')
                            : "";
                    // read, update, and write back
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(c), StandardCharsets.UTF_8))) {
                        String line; while ((line = br.readLine()) != null) sb.append(line);
                    }
                    JSONObject json = new JSONObject(sb.toString());
                    Note note = Note.fromJson(json);
                    note.setFolderPath(rel);
                    NoteIo.writeNoteToFile(appContext, note);
                } catch (Exception ignore) {}
            }
        }
    }

    private static boolean deleteRecursively(File f) {
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                if (c.isDirectory()) {
                    if (!deleteRecursively(c)) return false;
                } else {
                    if (!c.delete()) return false;
                }
            }
        }
        return f.delete();
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }
}

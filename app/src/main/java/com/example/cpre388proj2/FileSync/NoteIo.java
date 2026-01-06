package com.example.cpre388proj2.FileSync;

import android.content.Context;

import com.example.cpre388proj2.notes.Note;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Utilities to serialize/deserialize Note objects to JSON files in app-internal storage.
 */
public final class NoteIo {
    private NoteIo() {}

    public static File userNotesDir(Context context, String uid) {
        File dir = new File(context.getFilesDir(), "notes" + File.separator + uid);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File userFolderDir(Context context, String uid, String folderPath) {
        File base = userNotesDir(context, uid);
        if (folderPath == null || folderPath.isEmpty()) return base;
        File dir = new File(base, folderPath.replace('/', File.separatorChar));
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File noteFile(Context context, String uid, String folderPath, String noteId) {
        return new File(userFolderDir(context, uid, folderPath), noteId + ".json");
    }

    public static void writeNoteToFile(Context context, Note note) throws IOException, JSONException {
        File f = noteFile(context, note.getOwnerUid(), note.getFolderPath(), note.getId());
        JSONObject json = note.toJson();
        try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8))) {
            bw.write(json.toString());
        }
    }

    public static Note readNoteFromFile(Context context, String uid, String folderPath, String noteId) throws IOException, JSONException {
        File f = noteFile(context, uid, folderPath, noteId);
        if (!f.exists()) throw new IOException("Note file not found: " + f.getAbsolutePath());
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }
        JSONObject json = new JSONObject(sb.toString());
        return Note.fromJson(json);
    }

    // Back-compat: search any subfolder for a note id (O(n)).
    public static Note readNoteByIdAnyFolder(Context context, String uid, String noteId) throws IOException, JSONException {
        List<File> files = listAllNoteFiles(context, uid);
        for (File f : files) {
            if (f.getName().equals(noteId + ".json")) {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                }
                JSONObject json = new JSONObject(sb.toString());
                return Note.fromJson(json);
            }
        }
        throw new IOException("Note id not found in any folder: " + noteId);
    }

    public static List<File> listAllNoteFiles(Context context, String uid) {
        List<File> out = new ArrayList<>();
        walk(userNotesDir(context, uid), out);
        return out;
    }

    private static void walk(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File c : children) {
            if (c.isDirectory()) {
                walk(c, out);
            } else if (c.getName().endsWith(".json")) {
                out.add(c);
            }
        }
    }

    public static List<Note> listAllRecursive(Context context, String uid) {
        List<Note> notes = new ArrayList<>();
        for (File f : listAllNoteFiles(context, uid)) {
            try {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                }
                JSONObject json = new JSONObject(sb.toString());
                notes.add(Note.fromJson(json));
            } catch (Exception ignore) {
            }
        }
        return notes;
    }

    public static List<Note> listFolder(Context context, String uid, String folderPath) {
        File dir = userFolderDir(context, uid, folderPath);
        File[] files = dir.listFiles((d, name) -> name.endsWith(".json"));
        List<Note> out = new ArrayList<>();
        if (files != null) {
            for (File f : files) {
                try {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                    JSONObject json = new JSONObject(sb.toString());
                    out.add(Note.fromJson(json));
                } catch (Exception ignore) {}
            }
        }
        return out;
    }

    public static Set<String> listChildFolders(Context context, String uid, String folderPath) {
        File dir = userFolderDir(context, uid, folderPath);
        File[] children = dir.listFiles(File::isDirectory);
        Set<String> names = new HashSet<>();
        if (children != null) {
            for (File c : children) names.add(c.getName());
        }
        return names;
    }
}

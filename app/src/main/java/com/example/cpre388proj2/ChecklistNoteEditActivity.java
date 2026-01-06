package com.example.cpre388proj2;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.cpre388proj2.notes.ChecklistItem;
import com.example.cpre388proj2.notes.ChecklistNote;
import com.example.cpre388proj2.FileSync.LocalNoteStore;
import com.example.cpre388proj2.notes.Note;
import com.example.cpre388proj2.FileSync.NoteRepository;
import com.example.cpre388proj2.notes.NoteType;
import com.example.cpre388proj2.FileSync.ResultCallback;
import com.example.cpre388proj2.notes.Tag;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.List;

public class ChecklistNoteEditActivity extends AppCompatActivity {

    private NoteRepository repo;
    private ChecklistNote note;
    private TextView titleText;
    private LinearLayout itemsContainer;
    private Button addItemButton;
    private LayoutInflater inflater;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_checklist_note_edit);

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(this, "Please sign in first", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        repo = new NoteRepository(getApplicationContext());
        inflater = LayoutInflater.from(this);

        titleText = findViewById(R.id.title_text);
        itemsContainer = findViewById(R.id.items_container);
        addItemButton = findViewById(R.id.add_item_button);

        // Handle back: auto-save
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { attemptSaveAndFinish(); }
        });

        String noteId = getIntent().getStringExtra("noteId");
        if (noteId == null || noteId.trim().isEmpty()) {
            Toast.makeText(this, "Missing note id", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        repo.loadLocalNote(noteId, new ResultCallback<Note>() {
            @Override public void onSuccess(Note n) {
                runOnUiThread(() -> {
                    if (n.getType() != NoteType.CHECKLIST) {
                        Toast.makeText(ChecklistNoteEditActivity.this, "Not a checklist note", Toast.LENGTH_LONG).show();
                        finish();
                        return;
                    }
                    note = (ChecklistNote) n;
                    titleText.setText(note.getTitle() != null ? note.getTitle() : "(untitled)");
                    // Apply tag color to header
                    applyTagColorToHeader(n);
                    populateItems(note.getItems());
                });
            }

            @Override public void onError(Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(ChecklistNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        });

        addItemButton.setOnClickListener(v -> addItemRow(null, true));
    }

    private void attemptSaveAndFinish() {
        if (note == null) { finish(); return; }
        List<ChecklistItem> items = collectItems();
        note.replaceItems(items);
        boolean cloud = isCloudAvailable();
        repo.saveNote(note, cloud, new ResultCallback<Note>() {
            @Override public void onSuccess(Note result) { runOnUiThread(() -> finish()); }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> { Toast.makeText(ChecklistNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show(); finish(); });
            }
        });
    }

    private void populateItems(List<ChecklistItem> items) {
        itemsContainer.removeAllViews();
        if (items == null || items.isEmpty()) {
            addItemRow(null, false);
            return;
        }
        for (ChecklistItem item : items) {
            addItemRow(item, false);
        }
    }

    private void addItemRow(@Nullable ChecklistItem existing, boolean requestFocus) {
        ChecklistItem item = existing != null
                ? new ChecklistItem(existing.getId(), existing.getText(), existing.isChecked())
                : new ChecklistItem(LocalNoteStore.newId(), "", false);

        View row = inflater.inflate(R.layout.view_checklist_item, itemsContainer, false);
        CheckBox check = row.findViewById(R.id.item_check);
        EditText text = row.findViewById(R.id.item_text);
        ImageButton delete = row.findViewById(R.id.item_delete_button);

        check.setChecked(item.isChecked());
        text.setText(item.getText());

        delete.setOnClickListener(v -> itemsContainer.removeView(row));

        ChecklistRowHolder holder = new ChecklistRowHolder(item, check, text);
        row.setTag(holder);
        itemsContainer.addView(row);

        if (requestFocus) {
            text.requestFocus();
        }
    }

    private List<ChecklistItem> collectItems() {
        List<ChecklistItem> items = new ArrayList<>();
        for (int i = 0; i < itemsContainer.getChildCount(); i++) {
            View child = itemsContainer.getChildAt(i);
            Object tag = child.getTag();
            if (!(tag instanceof ChecklistRowHolder)) continue;
            ChecklistRowHolder holder = (ChecklistRowHolder) tag;
            holder.item.setText(holder.text.getText().toString().trim());
            holder.item.setChecked(holder.check.isChecked());
            if (holder.item.getText() == null || holder.item.getText().isEmpty()) continue;
            items.add(holder.item);
        }
        return items;
    }

    private boolean isCloudAvailable() {
        int status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this);
        return status == ConnectionResult.SUCCESS;
    }

    private void applyTagColorToHeader(Note n) {
        String tagId = n.getTagId();
        if (tagId == null || tagId.isEmpty() || titleText == null) {
            if (titleText != null) titleText.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            return;
        }
        repo.listTags(new ResultCallback<java.util.List<Tag>>() {
            @Override public void onSuccess(java.util.List<Tag> tags) {
                Integer color = null;
                if (tags != null) {
                    for (Tag t : tags) {
                        if (tagId.equals(t.getId())) {
                            String c = t.getColor();
                            try { if (c != null && !c.isEmpty()) color = android.graphics.Color.parseColor(c); }
                            catch (IllegalArgumentException ignore) {}
                            break;
                        }
                    }
                }
                final Integer finalColor = color;
                runOnUiThread(() -> {
                    if (titleText == null) return;
                    if (finalColor != null) titleText.setBackgroundColor(finalColor);
                    else titleText.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> { if (titleText != null) titleText.setBackgroundColor(android.graphics.Color.TRANSPARENT); });
            }
        });
    }

    private static class ChecklistRowHolder {
        final ChecklistItem item;
        final CheckBox check;
        final EditText text;

        ChecklistRowHolder(ChecklistItem item, CheckBox check, EditText text) {
            this.item = item;
            this.check = check;
            this.text = text;
        }
    }
}

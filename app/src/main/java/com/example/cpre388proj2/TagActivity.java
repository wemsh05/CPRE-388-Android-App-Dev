package com.example.cpre388proj2;

import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.cpre388proj2.FileSync.NoteRepository;
import com.example.cpre388proj2.FileSync.ResultCallback;
import com.example.cpre388proj2.notes.Tag;

import java.util.ArrayList;
import java.util.List;

import yuku.ambilwarna.AmbilWarnaDialog;

/** Activity for managing user tags (add/remove), synced to cloud. */
public class TagActivity extends AppCompatActivity {
    private NoteRepository repo;
    private EditText nameInput;
    private View colorBox;
    private Button addButton;
    private ListView listView;
    private ArrayAdapter<Tag> adapter;
    private final List<Tag> tags = new ArrayList<>();

    private int selectedColor = Color.parseColor("#FF4081"); // default
    private final android.os.Handler autoSyncHandler = new android.os.Handler();
    private final long AUTO_SYNC_INTERVAL_MS = 5_000; // 5 seconds
    private final Runnable autoSyncRunnable = new Runnable() {
        @Override public void run() {
            // Periodically refresh tags from cloud
            refreshTags();
            autoSyncHandler.postDelayed(this, AUTO_SYNC_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tag);
        repo = new NoteRepository(this);
        nameInput = findViewById(R.id.tag_name_input);
        colorBox = findViewById(R.id.tag_color_picker_box);
        addButton = findViewById(R.id.add_tag_button);
        listView = findViewById(R.id.tag_list);

        adapter = new ArrayAdapter<Tag>(this, R.layout.item_tag, R.id.tag_title, tags) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                Tag t = getItem(position);
                TextView title = v.findViewById(R.id.tag_title);
                View colorSwatch = v.findViewById(R.id.tag_color_swatch);
                if (t != null) {
                    title.setText(t.getName());
                    try { colorSwatch.setBackgroundColor(Color.parseColor(t.getColor())); }
                    catch (Exception e) { colorSwatch.setBackgroundColor(Color.LTGRAY); }
                }
                return v;
            }
        };
        listView.setAdapter(adapter);

        // Item click opens options dialog
        listView.setOnItemClickListener((parent, view, position, id) -> {
            Tag t = adapter.getItem(position);
            if (t != null) showTagOptionsDialog(t);
        });

        // Initialize color box with default
        try { colorBox.setBackgroundColor(selectedColor); } catch (Exception ignore) {}
        colorBox.setOnClickListener(v -> openColorPickerForBox());

        addButton.setOnClickListener(v -> addTag());
    }

    @Override
    protected void onStart() {
        super.onStart();
        autoSyncHandler.removeCallbacks(autoSyncRunnable);
        autoSyncHandler.postDelayed(autoSyncRunnable, AUTO_SYNC_INTERVAL_MS);
    }

    @Override
    protected void onStop() {
        super.onStop();
        autoSyncHandler.removeCallbacks(autoSyncRunnable);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshTags();
    }

    private void refreshTags() {
        repo.listTags(new ResultCallback<List<Tag>>() {
            @Override public void onSuccess(List<Tag> result) {
                runOnUiThread(() -> {
                    tags.clear();
                    if (result != null) tags.addAll(result);
                    adapter.notifyDataSetChanged();
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> Toast.makeText(TagActivity.this, "Failed to load tags", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void openColorPickerForBox() {
        AmbilWarnaDialog dialog = new AmbilWarnaDialog(this, selectedColor, new AmbilWarnaDialog.OnAmbilWarnaListener() {
            @Override public void onCancel(AmbilWarnaDialog dialog) { }
            @Override public void onOk(AmbilWarnaDialog dialog, int color) {
                selectedColor = color;
                try { colorBox.setBackgroundColor(color); } catch (Exception ignore) {}
            }
        });
        dialog.show();
    }

    private void showTagOptionsDialog(Tag t) {
        String[] options = new String[]{"Edit name", "Edit color", "Delete"};
        new AlertDialog.Builder(this)
                .setTitle(t.getName())
                .setItems(options, (dialog, which) -> {
                    switch (which) {
                        case 0: showEditNameDialog(t); break;
                        case 1: showEditColorDialog(t); break;
                        case 2: confirmDeleteTag(t); break;
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showEditNameDialog(Tag t) {
        final EditText input = new EditText(this);
        input.setText(t.getName());
        new AlertDialog.Builder(this)
                .setTitle("Edit name")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String newName = input.getText().toString().trim();
                    if (TextUtils.isEmpty(newName)) { Toast.makeText(this, "Name cannot be empty", Toast.LENGTH_SHORT).show(); return; }
                    t.setName(newName);
                    repo.saveTag(t, new ResultCallback<Tag>() {
                        @Override public void onSuccess(Tag result) { runOnUiThread(TagActivity.this::refreshTags); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(TagActivity.this, "Update failed", Toast.LENGTH_SHORT).show()); }
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showEditColorDialog(Tag t) {
        int current;
        try { current = Color.parseColor(t.getColor()); }
        catch (Exception e) { current = Color.parseColor("#FF4081"); }
        AmbilWarnaDialog dialog = new AmbilWarnaDialog(this, current, new AmbilWarnaDialog.OnAmbilWarnaListener() {
            @Override public void onCancel(AmbilWarnaDialog dialog) { }
            @Override public void onOk(AmbilWarnaDialog dialog, int color) {
                String hex = String.format("#%06X", (0xFFFFFF & color));
                t.setColor(hex);
                repo.saveTag(t, new ResultCallback<Tag>() {
                    @Override public void onSuccess(Tag result) { runOnUiThread(TagActivity.this::refreshTags); }
                    @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(TagActivity.this, "Update failed", Toast.LENGTH_SHORT).show()); }
                });
            }
        });
        dialog.show();
    }

    private void confirmDeleteTag(Tag t) {
        new AlertDialog.Builder(this)
                .setTitle("Delete tag")
                .setMessage("Are you sure you want to delete '" + t.getName() + "'?")
                .setPositiveButton("Delete", (d, w) -> deleteTag(t))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void addTag() {
        String name = nameInput.getText().toString().trim();
        if (TextUtils.isEmpty(name)) { Toast.makeText(this, "Enter a name", Toast.LENGTH_SHORT).show(); return; }
        String hex = String.format("#%06X", (0xFFFFFF & selectedColor));
        Tag tag;
        try { tag = repo.createTag(name, hex); }
        catch (Exception e) { Toast.makeText(this, e.getMessage(), Toast.LENGTH_SHORT).show(); return; }
        repo.saveTag(tag, new ResultCallback<Tag>() {
            @Override public void onSuccess(Tag result) {
                runOnUiThread(() -> {
                    nameInput.setText("");
                    refreshTags();
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> Toast.makeText(TagActivity.this, "Failed to save tag", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void deleteTag(Tag t) {
        repo.deleteTag(t.getId(), new ResultCallback<Boolean>() {
            @Override public void onSuccess(Boolean ok) { runOnUiThread(TagActivity.this::refreshTags); }
            @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(TagActivity.this, "Delete failed", Toast.LENGTH_SHORT).show()); }
        });
    }
}

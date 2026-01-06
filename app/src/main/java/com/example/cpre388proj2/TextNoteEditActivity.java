package com.example.cpre388proj2;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.example.cpre388proj2.FileSync.AttachmentMeta;
import com.example.cpre388proj2.notes.Note;
import com.example.cpre388proj2.FileSync.NoteRepository;
import com.example.cpre388proj2.notes.NoteType;
import com.example.cpre388proj2.FileSync.ResultCallback;
import com.example.cpre388proj2.notes.TextNote;
import com.example.cpre388proj2.notes.Tag;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.storage.StorageException;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

public class
TextNoteEditActivity extends AppCompatActivity {

    private NoteRepository repo;
    private TextNote note;

    private TextView titleText;
    private EditText contentEdit;
    private Button addPhotoButton;
    private Button generateFlashcardsButton;
    private LinearLayout attachmentsContainer;

    // Undo/Redo
    private Button undoButton;
    private Button redoButton;
    private final Deque<String> undoStack = new ArrayDeque<>();
    private final Deque<String> redoStack = new ArrayDeque<>();
    private static final int MAX_HISTORY = 100;
    private boolean isProgrammaticChange = false;
    private String beforeChangeText = null;

    // Image overlay
    private View imageOverlay;
    private ImageView imageOverlayView;
    private Button imageOverlayDeleteButton;
    private AttachmentMeta currentPreviewMeta;

    private ActivityResultLauncher<String[]> pickImageLauncher;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_text_note_edit);

        // Auth guard
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(this, "Please sign in first", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        repo = new NoteRepository(getApplicationContext());

        titleText = findViewById(R.id.title_text);
        contentEdit = findViewById(R.id.content_edit);
        addPhotoButton = findViewById(R.id.add_photo_button);
        generateFlashcardsButton = findViewById(R.id.generate_flashcards_button);
        attachmentsContainer = findViewById(R.id.attachments_container);
        undoButton = findViewById(R.id.undo_button);
        redoButton = findViewById(R.id.redo_button);
        imageOverlay = findViewById(R.id.image_overlay);
        imageOverlayView = findViewById(R.id.image_overlay_view);
        imageOverlayDeleteButton = findViewById(R.id.image_overlay_delete);

        // Handle system back: dismiss overlay first, else auto-save then finish
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (imageOverlay != null && imageOverlay.getVisibility() == View.VISIBLE) {
                    hideImageOverlay();
                    return;
                }
                // Auto-save
                attemptSaveAndFinish();
            }
        });

        // Dismiss overlay on tap anywhere
        if (imageOverlay != null) imageOverlay.setOnClickListener(v -> hideImageOverlay());
        if (imageOverlayDeleteButton != null) {
            imageOverlayDeleteButton.setOnClickListener(v -> {
                if (currentPreviewMeta != null) {
                    deleteAttachment(currentPreviewMeta);
                    hideImageOverlay();
                }
            });
        }

        // Setup undo/redo listeners
        setupUndoRedo();

        pickImageLauncher = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null) onImagePicked(uri);
        });

        String noteId = getIntent().getStringExtra("noteId");
        if (noteId == null || noteId.trim().isEmpty()) {
            Toast.makeText(this, "Missing note id", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        // Load the note
        repo.loadLocalNote(noteId, new ResultCallback<Note>() {
            @Override public void onSuccess(Note n) {
                runOnUiThread(() -> {
                    if (n.getType() != NoteType.TEXT) {
                        Toast.makeText(TextNoteEditActivity.this, "Not a text note", Toast.LENGTH_LONG).show();
                        finish();
                        return;
                    }
                    note = (TextNote) n;
                    titleText.setText(note.getTitle() != null ? note.getTitle() : "(untitled)");
                    // Apply tag color to header
                    applyTagColorToHeader(n);
                    isProgrammaticChange = true;
                    contentEdit.setText(note.getContent() != null ? note.getContent() : "");
                    isProgrammaticChange = false;
                    resetHistory();
                    // show attachments
                    refreshAttachments();
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(TextNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        });

        addPhotoButton.setOnClickListener(v -> {
            if (note == null) {
                Toast.makeText(TextNoteEditActivity.this, "Note not loaded yet", Toast.LENGTH_SHORT).show();
                return;
            }
            pickImageLauncher.launch(new String[]{"image/*"});
        });

        generateFlashcardsButton.setOnClickListener(v -> {
            if (note == null) { Toast.makeText(TextNoteEditActivity.this, "Note not loaded yet", Toast.LENGTH_SHORT).show(); return; }
            String text = contentEdit.getText().toString().trim();
            if (text.length() < 20) { Toast.makeText(this, "Add more content before generating", Toast.LENGTH_SHORT).show(); return; }
            generateFlashcardsButton.setEnabled(false);
            generateFlashcardsButton.setText(R.string.flashcards_generating_short);
            GeminiClient client = new GeminiClient(BuildConfig.GEMINI_API_KEY);
            client.generateFlashcards(text, 100, new GeminiClient.FlashcardCallback() {
                @Override public void onSuccess(List<com.example.cpre388proj2.notes.FlashcardsNote.Flashcard> cards) {
                    runOnUiThread(() -> {
                        generateFlashcardsButton.setEnabled(true);
                        generateFlashcardsButton.setText(R.string.flashcards_generate_from_text);
                        if (cards.isEmpty()) { Toast.makeText(TextNoteEditActivity.this, R.string.flashcards_generation_failed, Toast.LENGTH_LONG).show(); return; }

                        // Overwrite existing deck for this note if it exists (same folder and title pattern), else create new
                        String deckTitle = note.getTitle() + " Deck"; // match existing naming
                        repo.listLocalFolder(note.getFolderPath(), new ResultCallback<List<Note>>() {
                            @Override public void onSuccess(List<Note> notes) {
                                com.example.cpre388proj2.notes.FlashcardsNote deckToSave = null;
                                if (notes != null) {
                                    for (Note n : notes) {
                                        if (n.getType() == com.example.cpre388proj2.notes.NoteType.FLASHCARDS) {
                                            if (deckTitle != null && deckTitle.equals(n.getTitle())) {
                                                deckToSave = (com.example.cpre388proj2.notes.FlashcardsNote) n;
                                                break;
                                            }
                                        }
                                    }
                                }

                                if (deckToSave == null) {
                                    deckToSave = repo.createFlashcardsNote(deckTitle, cards, note.getFolderPath());
                                } else {
                                    deckToSave.replaceCards(cards);
                                }

                                final com.example.cpre388proj2.notes.FlashcardsNote finalDeck = deckToSave;
                                boolean cloud = isCloudAvailable();
                                repo.saveNote(finalDeck, cloud, new ResultCallback<Note>() {
                                    @Override public void onSuccess(Note result) {
                                        runOnUiThread(() -> {
                                            Intent intent = new Intent(TextNoteEditActivity.this, FlashcardsQuizActivity.class);
                                            intent.putExtra("noteId", finalDeck.getId());
                                            startActivity(intent);
                                        });
                                    }
                                    @Override public void onError(Exception e) {
                                        runOnUiThread(() -> Toast.makeText(TextNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show());
                                    }
                                });
                            }
                            @Override public void onError(Exception e) {
                                runOnUiThread(() -> Toast.makeText(TextNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show());
                            }
                        });
                    });
                }
                @Override public void onError(Exception e) {
                    runOnUiThread(() -> {
                        generateFlashcardsButton.setEnabled(true);
                        generateFlashcardsButton.setText(R.string.flashcards_generate_from_text);
                        Toast.makeText(TextNoteEditActivity.this, R.string.flashcards_generation_failed, Toast.LENGTH_LONG).show();
                    });
                }
            });
        });
    }

    // Resolve tag color and set it as background for titleText
    private void applyTagColorToHeader(Note n) {
        String tagId = n.getTagId();
        if (tagId == null || tagId.isEmpty() || titleText == null) {
            // reset background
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
                            try {
                                if (c != null && !c.isEmpty()) color = android.graphics.Color.parseColor(c);
                            } catch (IllegalArgumentException ignore) {}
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
                runOnUiThread(() -> {
                    if (titleText != null) titleText.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                });
            }
        });
    }

    private void setupUndoRedo() {
        // Buttons may be null if layout not updated; guard
        if (contentEdit == null) return;
        if (undoButton != null) undoButton.setEnabled(false);
        if (redoButton != null) redoButton.setEnabled(false);

        contentEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (!isProgrammaticChange) {
                    beforeChangeText = s.toString();
                }
            }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (isProgrammaticChange) return;
                String afterText = s.toString();
                if (beforeChangeText != null && !beforeChangeText.equals(afterText)) {
                    pushUndo(beforeChangeText);
                    redoStack.clear();
                    updateHistoryButtons();
                }
                beforeChangeText = null;
            }
        });

        if (undoButton != null) {
            undoButton.setOnClickListener(v -> {
                if (undoStack.isEmpty()) return;
                String prev = undoStack.pop();
                String curr = contentEdit.getText().toString();
                pushRedo(curr);
                isProgrammaticChange = true;
                contentEdit.setText(prev);
                contentEdit.setSelection(prev.length());
                isProgrammaticChange = false;
                updateHistoryButtons();
            });
        }
        if (redoButton != null) {
            redoButton.setOnClickListener(v -> {
                if (redoStack.isEmpty()) return;
                String next = redoStack.pop();
                String curr = contentEdit.getText().toString();
                pushUndo(curr);
                isProgrammaticChange = true;
                contentEdit.setText(next);
                contentEdit.setSelection(next.length());
                isProgrammaticChange = false;
                updateHistoryButtons();
            });
        }
    }

    private void pushUndo(String value) {
        if (value == null) value = "";
        if (!undoStack.isEmpty() && value.equals(undoStack.peek())) return;
        undoStack.push(value);
        trimStack(undoStack);
    }

    private void pushRedo(String value) {
        if (value == null) value = "";
        if (!redoStack.isEmpty() && value.equals(redoStack.peek())) return;
        redoStack.push(value);
        trimStack(redoStack);
    }

    private void trimStack(Deque<String> stack) {
        while (stack.size() > MAX_HISTORY) {
            stack.removeLast();
        }
    }

    private void resetHistory() {
        undoStack.clear();
        redoStack.clear();
        updateHistoryButtons();
    }

    private void updateHistoryButtons() {
        if (undoButton != null) undoButton.setEnabled(!undoStack.isEmpty());
        if (redoButton != null) redoButton.setEnabled(!redoStack.isEmpty());
    }

    private void showImageOverlay(AttachmentMeta meta, Uri url) {
        if (imageOverlay == null || imageOverlayView == null) return;
        if (isFinishing() || isDestroyed()) return;
        currentPreviewMeta = meta;
        imageOverlay.setVisibility(View.VISIBLE);
        // Use View-targeted Glide to avoid destroyed-activity issues
        Glide.with(imageOverlayView).load(url).into(imageOverlayView);
    }

    private void hideImageOverlay() {
        if (imageOverlay == null || imageOverlayView == null) return;
        imageOverlay.setVisibility(View.GONE);
        imageOverlayView.setImageDrawable(null);
        currentPreviewMeta = null;
    }

    private void onImagePicked(Uri uri) {
        if (note == null) return;
        // Persist URI permission for future access
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignore) {}
        String mime = getContentResolver().getType(uri);
        String ext = guessFileExtFromMime(mime);
        long size = queryFileSize(uri);
        // Upload via repository
        repo.uploadAttachmentFile(note.getId(), uri, mime != null ? mime : "application/octet-stream", ext, size, null, null,
                new ResultCallback<AttachmentMeta>() {
                    @Override public void onSuccess(AttachmentMeta result) {
                        runOnUiThread(() -> {
                            Toast.makeText(TextNoteEditActivity.this, "Photo added", Toast.LENGTH_SHORT).show();
                            refreshAttachments();
                        });
                    }
                    @Override public void onError(Exception e) {
                        runOnUiThread(() -> {
                            String msg = e.getMessage();
                            if (e instanceof StorageException) {
                                StorageException se = (StorageException) e;
                                int code = se.getErrorCode();
                                if (code == StorageException.ERROR_OBJECT_NOT_FOUND
                                        || code == StorageException.ERROR_BUCKET_NOT_FOUND
                                        || code == StorageException.ERROR_PROJECT_NOT_FOUND) {
                                    msg = "Cloud Storage not set up. In Firebase Console > Storage, create the default bucket, then try again.";
                                } else if (code == StorageException.ERROR_NOT_AUTHENTICATED) {
                                    msg = "Please sign in to upload. (Auth required by Storage rules)";
                                } else if (code == StorageException.ERROR_NOT_AUTHORIZED) {
                                    msg = "Upload blocked by Storage rules or App Check. Ensure rules allow users/{uid}/notes/... and App Check is disabled or configured.";
                                }
                            }
                            Toast.makeText(TextNoteEditActivity.this, msg, Toast.LENGTH_LONG).show();
                        });
                    }
                });
    }

    private void refreshAttachments() {
        if (note == null) return;
        repo.listAttachments(note.getId(), new ResultCallback<List<AttachmentMeta>>() {
            @Override public void onSuccess(List<AttachmentMeta> metas) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    attachmentsContainer.removeAllViews();
                    if (metas == null || metas.isEmpty()) return;
                    for (AttachmentMeta m : metas) {
                        repo.getAttachmentDownloadUrl(m.storagePath, new ResultCallback<Uri>() {
                            @Override public void onSuccess(Uri url) {
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    addThumbView(m, url);
                                });
                            }
                            @Override public void onError(Exception e) {
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    addFailedThumbView(m);
                                });
                            }
                        });
                    }
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(TextNoteEditActivity.this, "Failed to list attachments", Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void addThumbView(AttachmentMeta meta, Uri url) {
        if (isFinishing() || isDestroyed()) return;
        int sizePx = (int) (getResources().getDisplayMetrics().density * 96); // ~96dp square
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.rightMargin = (int) (getResources().getDisplayMetrics().density * 8);
        row.setLayoutParams(rowLp);
        ImageView iv = new ImageView(this);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(sizePx, sizePx);
        ivLp.rightMargin = (int) (getResources().getDisplayMetrics().density * 4);
        iv.setLayoutParams(ivLp);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        // Use View-targeted Glide
        Glide.with(iv).load(url).centerCrop().into(iv);
        iv.setOnClickListener(v -> showImageOverlay(meta, url));
        iv.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Remove photo?")
                    .setMessage(meta.mimeType)
                    .setPositiveButton(R.string.delete, (d, w) -> deleteAttachment(meta))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return true;
        });
        // Remove inline delete button; delete is now in overlay
        row.addView(iv);
        attachmentsContainer.addView(row); // add row to container
    }

    private void addFailedThumbView(AttachmentMeta meta) {
        if (isFinishing() || isDestroyed()) return;
        int sizePx = (int) (getResources().getDisplayMetrics().density * 96);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(sizePx, sizePx);
        rowLp.rightMargin = (int) (getResources().getDisplayMetrics().density * 8);
        row.setLayoutParams(rowLp);
        TextView tv = new TextView(this);
        tv.setText(getString(R.string.attachment_failed, meta.mimeType));
        tv.setTextSize(10f);
        tv.setPadding(4,4,4,4);
        Button delBtn = new Button(this);
        delBtn.setText(R.string.delete);
        delBtn.setAllCaps(false);
        delBtn.setOnClickListener(v -> deleteAttachment(meta));
        row.addView(tv);
        row.addView(delBtn);
        attachmentsContainer.addView(row);
    }

    private void deleteAttachment(AttachmentMeta meta) {
        repo.deleteAttachment(meta.noteId, meta.id, meta.storagePath, new ResultCallback<Boolean>() {
            @Override public void onSuccess(Boolean result) {
                runOnUiThread(() -> {
                    Toast.makeText(TextNoteEditActivity.this, "Deleted", Toast.LENGTH_SHORT).show();
                    refreshAttachments();
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> Toast.makeText(TextNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private String guessFileExtFromMime(String mime) {
        if (mime == null) return "jpg";
        String ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        return ext != null ? ext : "jpg";
    }

    private long queryFileSize(Uri uri) {
        long size = -1L;
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0) size = c.getLong(idx);
            }
        } catch (Exception ignore) {}
        return size;
    }

    private boolean isCloudAvailable() {
        int status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this);
        return status == ConnectionResult.SUCCESS;
    }

    private void attemptSaveAndFinish() {
        if (note == null) {
            // If note isn't loaded yet, just finish
            finish();
            return;
        }
        note.setContent(contentEdit != null ? contentEdit.getText().toString() : "");
        boolean cloud = isCloudAvailable();
        repo.saveNote(note, cloud, new ResultCallback<Note>() {
            @Override public void onSuccess(Note result) {
                runOnUiThread(() -> finish());
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(TextNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                    // Finish anyway to respect back gesture
                    finish();
                });
            }
        });
    }
}

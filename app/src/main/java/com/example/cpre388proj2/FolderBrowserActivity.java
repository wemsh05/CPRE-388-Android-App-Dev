package com.example.cpre388proj2;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.Nullable;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.cpre388proj2.notes.Note;
import com.example.cpre388proj2.FileSync.NoteRepository;
import com.example.cpre388proj2.FileSync.ResultCallback;
import com.example.cpre388proj2.notes.TextNote;
import com.example.cpre388proj2.notes.NoteType;
import com.example.cpre388proj2.notes.Tag;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class FolderBrowserActivity extends AppCompatActivity {

    private ListView listView;
    private SearchView searchView;
    private ImageButton backButton;
    private Button addButton; // removed refreshButton
    private Button addFolderButton;
    private Button navAll, navFolders, navText, navChecklist, navCalendar;
    // Auto-sync handler
    private final android.os.Handler autoSyncHandler = new android.os.Handler();
    private final long AUTO_SYNC_INTERVAL_MS = 5_000; // 5 seconds
    private final Runnable autoSyncRunnable = new Runnable() {
        @Override public void run() {
            // Perform background reconciliation for current view
            if (!isSearchMode && isCloudAvailable()) {
                repo.reconcileFolder(currentFolder, new ResultCallback<Boolean>() {
                    @Override public void onSuccess(Boolean ok) { /* no-op; UI will refresh in loadFolder */ }
                    @Override public void onError(Exception e) { /* ignore */ }
                });
                // Optionally pull missing notes/folders by reloading folder silently
                loadFolder(currentFolder, true);
            }
            // Re-schedule
            autoSyncHandler.postDelayed(this, AUTO_SYNC_INTERVAL_MS);
        }
    };

    private final List<Item> items = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    // Track last rendered labels to avoid unnecessary redraws
    private final java.util.List<String> lastRenderedLabels = new java.util.ArrayList<>();
    // Map of noteId -> ARGB color int parsed from tag color
    private final java.util.Map<String, Integer> noteColors = new java.util.HashMap<>();
    private String currentFolder = ""; // normalized relative path
    private boolean isSearchMode = false;
    private String currentSearchQuery = "";
    private NavigationMode currentNavMode = NavigationMode.ALL;

    private NoteRepository repo;

    private enum NavigationMode {
        ALL, FOLDERS, TEXT, CHECKLIST, CALENDAR
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Enable edge-to-edge display
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_folder_browser);

        // Handle system bars and camera notch
        View mainContainer = findViewById(R.id.main_container);
        ViewCompat.setOnApplyWindowInsetsListener(mainContainer, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets displayCutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            // Apply padding to avoid camera notch and system bars
            v.setPadding(
                systemBars.left,
                Math.max(systemBars.top, displayCutout.top), // Use larger of system bar or cutout
                systemBars.right,
                systemBars.bottom
            );
            return insets;
        });

        // Auth guard
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(this, "Please sign in first", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        repo = new NoteRepository(getApplicationContext());

        listView = findViewById(R.id.list);
        searchView = findViewById(R.id.search_view);
        backButton = findViewById(R.id.back_button);
        addButton = findViewById(R.id.add_button);
        addFolderButton = findViewById(R.id.add_folder_button);
        navAll = findViewById(R.id.nav_all);
        navFolders = findViewById(R.id.nav_folders);
        navText = findViewById(R.id.nav_text);
        navChecklist = findViewById(R.id.nav_checklist);
        navCalendar = findViewById(R.id.nav_calendar);
        // Removed deleteFolderButton to eliminate the top-of-screen delete control

        // Create adapter with bigger font
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override
            public @NonNull View getView(int position, @Nullable View convertView, @NonNull android.view.ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                TextView textView = view.findViewById(android.R.id.text1);
                textView.setTextSize(18); // Bigger font for mobile
                // Apply background color for notes based on their tag color
                if (position >= 0 && position < items.size()) {
                    Item item = items.get(position);
                    if (item.type == ItemType.NOTE) {
                        Integer c = noteColors.get(item.noteId);
                        if (c != null) {
                            view.setBackgroundColor(c);
                        } else {
                            // Reset to default background when no color
                            view.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                        }
                    } else {
                        // Folders: use default background
                        view.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                    }
                }
                return view;
            }
        };
        listView.setAdapter(adapter);

        // Restore state if available, otherwise default to ALL
        if (savedInstanceState != null) {
            currentFolder = savedInstanceState.getString("currentFolder", "");
            isSearchMode = savedInstanceState.getBoolean("isSearchMode", false);
            currentSearchQuery = savedInstanceState.getString("currentSearchQuery", "");
            String navModeStr = savedInstanceState.getString("navMode", "ALL");
            try {
                currentNavMode = NavigationMode.valueOf(navModeStr);
            } catch (Exception e) {
                currentNavMode = NavigationMode.ALL;
            }
        } else {
            // Default to ALL mode on first launch
            currentNavMode = NavigationMode.ALL;
        }

        // Setup search functionality
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                performSearch(query);
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                if (newText == null || newText.trim().isEmpty()) {
                    // Clear search and return to folder view
                    exitSearchMode();
                } else {
                    performSearch(newText);
                }
                return true;
            }
        });

        searchView.setOnCloseListener(() -> {
            exitSearchMode();
            return false;
        });

        backButton.setOnClickListener(v -> {
            if (isSearchMode) {
                // Clear search when in search mode
                searchView.setQuery("", false);
                searchView.clearFocus();
                exitSearchMode();
            } else {
                navigateUp();
            }
        });
        addButton.setOnClickListener(v -> promptAddNoteType());
        addFolderButton.setOnClickListener(v -> promptAddFolder());

        // Bottom navigation buttons
        navAll.setOnClickListener(v -> switchNavigationMode(NavigationMode.ALL));
        navFolders.setOnClickListener(v -> switchNavigationMode(NavigationMode.FOLDERS));
        navText.setOnClickListener(v -> switchNavigationMode(NavigationMode.TEXT));
        navChecklist.setOnClickListener(v -> switchNavigationMode(NavigationMode.CHECKLIST));
        navCalendar.setOnClickListener(v -> switchNavigationMode(NavigationMode.CALENDAR));
        updateNavigationButtons();

        listView.setOnItemClickListener(this::onItemClick);
        listView.setOnItemLongClickListener(this::onItemLongClick);

        // Restore search state or load folder
        if (isSearchMode && !currentSearchQuery.isEmpty()) {
            // Restore search results
            searchView.setQuery(currentSearchQuery, false);
            performSearch(currentSearchQuery);
        } else {
            // Load the saved folder or root
            refreshCurrentView();
        }
        // Preload note colors once at startup
        updateNoteColors();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Start background auto-sync when activity becomes visible
        autoSyncHandler.removeCallbacks(autoSyncRunnable);
        autoSyncHandler.postDelayed(autoSyncRunnable, AUTO_SYNC_INTERVAL_MS);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Stop background auto-sync when activity is no longer visible
        autoSyncHandler.removeCallbacks(autoSyncRunnable);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("currentFolder", currentFolder);
        outState.putBoolean("isSearchMode", isSearchMode);
        outState.putString("currentSearchQuery", currentSearchQuery);
        outState.putString("navMode", currentNavMode.name());
    }

    private void switchNavigationMode(NavigationMode mode) {
        if (currentNavMode == mode && !isSearchMode) return;
        currentNavMode = mode;
        updateNavigationButtons();
        exitSearchMode(); // Clear search when switching modes
        refreshCurrentView();
    }

    private void updateNavigationButtons() {
        // Reset all buttons - use both setSelected and setActivated for better compatibility
        navAll.setSelected(false);
        navAll.setActivated(false);
        navFolders.setSelected(false);
        navFolders.setActivated(false);
        navText.setSelected(false);
        navText.setActivated(false);
        navChecklist.setSelected(false);
        navChecklist.setActivated(false);
        navCalendar.setSelected(false);
        navCalendar.setActivated(false);
        
        // Highlight current mode - use both setSelected and setActivated
        switch (currentNavMode) {
            case ALL:
                navAll.setSelected(true);
                navAll.setActivated(true);
                break;
            case FOLDERS:
                navFolders.setSelected(true);
                navFolders.setActivated(true);
                break;
            case TEXT:
                navText.setSelected(true);
                navText.setActivated(true);
                break;
            case CHECKLIST:
                navChecklist.setSelected(true);
                navChecklist.setActivated(true);
                break;
            case CALENDAR:
                navCalendar.setSelected(true);
                navCalendar.setActivated(true);
                break;
        }
    }

    private void refreshCurrentView() {
        if (isSearchMode) {
            performSearch(currentSearchQuery);
            return;
        }
        // Show delete folder button only when not at root and in folder browsing context
        switch (currentNavMode) {
            case ALL:
                // Display directory like before - show current folder contents
                loadFolder(currentFolder, isCloudAvailable());
                break;
            case FOLDERS:
                loadAllFoldersView();
                // Hide button when not directly browsing a single folder
                break;
            case TEXT:
                loadNotesByType(NoteType.TEXT);
                break;
            case CHECKLIST:
                loadNotesByType(NoteType.CHECKLIST);
                break;
            case CALENDAR:
                loadNotesByType(NoteType.CALENDAR);
                break;
        }
    }

    /**
     * Exits search mode and restores the folder view to the folder that was active before search.
     */
    private void exitSearchMode() {
        isSearchMode = false;
        currentSearchQuery = "";
        refreshCurrentView();
    }

    private boolean isCloudAvailable() {
        int status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this);
        return status == ConnectionResult.SUCCESS;
    }

    private void performSearch(String query) {
        if (query == null || query.trim().isEmpty()) {
            exitSearchMode();
            return;
        }
        
        isSearchMode = true;
        currentSearchQuery = query.trim();
        
        boolean includeCloud = isCloudAvailable();
        // Search for notes by name - this supports all 3 note types (TEXT, CHECKLIST, CALENDAR)
        // since all notes have a title field that is searched
        repo.searchNotes(currentSearchQuery, includeCloud, new ResultCallback<List<Note>>() {
            @Override
            public void onSuccess(List<Note> notes) {
                runOnUiThread(() -> {
                    items.clear();
                    for (Note note : notes) {
                        // Add all note types (TEXT, CHECKLIST, CALENDAR) to search results
                        items.add(Item.note(note.getId(), note.getTitle(), note.getFolderPath()));
                    }
                    refreshAdapter();
                });
            }
            
            @Override
            public void onError(Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(FolderBrowserActivity.this, "Search error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    items.clear();
                    refreshAdapter();
                });
            }
        });
    }

    private void navigateUp() {
        if (currentFolder.isEmpty()) {
            // If at root, switch to ALL view
            currentNavMode = NavigationMode.ALL;
            updateNavigationButtons();
            refreshCurrentView();
            return;
        }
        int idx = currentFolder.lastIndexOf('/');
        currentFolder = idx >= 0 ? currentFolder.substring(0, idx) : "";
        loadFolder(currentFolder, isCloudAvailable());
    }

    private void promptDeleteCurrentFolder() {
        if (currentFolder == null || currentFolder.isEmpty()) {
            Toast.makeText(this, "Cannot delete root folder", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Delete folder?")
                .setMessage(currentFolder)
                .setPositiveButton("Delete", (d, w) -> {
                    repo.deleteFolder(currentFolder, true, new ResultCallback<Boolean>() {
                        @Override public void onSuccess(Boolean result) {
                            runOnUiThread(() -> {
                                // After deletion, navigate up and refresh
                                int idx = currentFolder.lastIndexOf('/');
                                currentFolder = idx >= 0 ? currentFolder.substring(0, idx) : "";
                                refreshCurrentView();
                            });
                        }
                        @Override public void onError(Exception e) {
                            runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void onItemClick(AdapterView<?> parent, View view, int position, long id) {
        Item item = items.get(position);
        if (item.type == ItemType.FOLDER) {
            // When clicking a folder, navigate into it
            // Switch to ALL mode to show folder contents (directory view)
            currentFolder = item.fullPath;
            currentNavMode = NavigationMode.ALL;
            updateNavigationButtons(); // Update highlight to reflect ALL mode
            loadFolder(currentFolder, isCloudAvailable());
        } else {
            // open quick actions for note
            showNoteActions(item);
        }
    }

    private boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
        Item item = items.get(position);
        if (item.type == ItemType.NOTE) {
            showNoteActions(item);
            return true;
        }
        if (item.type == ItemType.FOLDER) {
            showFolderActions(item);
            return true;
        }
        return false;
    }

    private void showNoteActions(Item noteItem) {
        String[] actions = new String[]{"Open", "Move", "Rename", "Delete", "Set tag"};
        new AlertDialog.Builder(this)
                .setTitle("Note: " + noteItem.title)
                .setItems(actions, (d, which) -> {
                    if (which == 0) openNote(noteItem);
                    else if (which == 1) promptMoveNote(noteItem);
                    else if (which == 2) promptRenameNote(noteItem);
                    else if (which == 3) deleteNote(noteItem);
                    else if (which == 4) promptSetTag(noteItem);
                }).show();
    }

    private void promptSetTag(Item noteItem) {
        // Load existing tags from cloud for current user
        repo.listTags(new ResultCallback<java.util.List<Tag>>() {
            @Override public void onSuccess(java.util.List<Tag> tags) {
                runOnUiThread(() -> {
                    if (tags == null || tags.isEmpty()) {
                        Toast.makeText(FolderBrowserActivity.this, "No tags found. Create tags first.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // Build display names
                    String[] names = new String[tags.size()];
                    for (int i = 0; i < tags.size(); i++) names[i] = tags.get(i).getName();

                    new AlertDialog.Builder(FolderBrowserActivity.this)
                            .setTitle("Set tag")
                            .setItems(names, (dialog, which) -> {
                                Tag chosen = tags.get(which);
                                // Load note, set tagId, save
                                boolean cloud = isCloudAvailable();
                                repo.loadLocalNote(noteItem.noteId, new ResultCallback<Note>() {
                                    @Override public void onSuccess(Note note) {
                                        note.setTagId(chosen.getId());
                                        repo.saveNote(note, cloud, new ResultCallback<Note>() {
                                            @Override public void onSuccess(Note result) {
                                                runOnUiThread(() -> {
                                                    // Update colors then refresh view
                                                    updateNoteColors();
                                                    refreshCurrentView();
                                                });
                                            }
                                            @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                                        });
                                    }
                                    @Override public void onError(Exception e) {
                                        runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show());
                                    }
                                });
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, "Failed to load tags", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void showFolderActions(Item folderItem) {
        String[] actions = new String[]{"Open", "Delete"};
        new AlertDialog.Builder(this)
                .setTitle("Folder: " + (folderItem.fullPath.isEmpty() ? "User" : leaf(folderItem.fullPath)))
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        // Navigate into folder
                        currentFolder = folderItem.fullPath;
                        currentNavMode = NavigationMode.ALL;
                        updateNavigationButtons();
                        loadFolder(currentFolder, isCloudAvailable());
                    } else if (which == 1) {
                        deleteFolder(folderItem);
                    }
                }).show();
    }

    private void openNote(Item noteItem) {
        repo.loadLocalNote(noteItem.noteId, new ResultCallback<Note>() {
            @Override public void onSuccess(Note note) {
                runOnUiThread(() -> {
                    Intent intent = null;
                    if (note.getType() == NoteType.TEXT) {
                        intent = new Intent(FolderBrowserActivity.this, TextNoteEditActivity.class);
                    } else if (note.getType() == NoteType.CHECKLIST) {
                        intent = new Intent(FolderBrowserActivity.this, ChecklistNoteEditActivity.class);
                    } else if (note.getType() == NoteType.CALENDAR) {
                        intent = new Intent(FolderBrowserActivity.this, CalendarNoteEditActivity.class);
                    } else if (note.getType() == NoteType.FLASHCARDS) {
                        intent = new Intent(FolderBrowserActivity.this, FlashcardsQuizActivity.class);
                    }

                    if (intent == null) {
                        Toast.makeText(FolderBrowserActivity.this, "Open not supported for this note type", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    intent.putExtra("noteId", note.getId());
                    startActivity(intent);
                });
            }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void promptRenameNote(Item noteItem) {
        final EditText input = new EditText(this);
        input.setHint("New title");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(noteItem.title);
        new AlertDialog.Builder(this)
                .setTitle("Rename note")
                .setView(input)
                .setPositiveButton("Rename", (d, w) -> {
                    String newTitle = input.getText().toString().trim();
                    if (newTitle.isEmpty()) {
                        Toast.makeText(this, "Title required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    boolean cloud = isCloudAvailable();
                    repo.loadLocalNote(noteItem.noteId, new ResultCallback<Note>() {
                        @Override public void onSuccess(Note note) {
                            note.setTitle(newTitle);
                    repo.saveNote(note, cloud, new ResultCallback<Note>() {
                        @Override public void onSuccess(Note result) { runOnUiThread(() -> refreshCurrentView()); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                    });
                        }
                        @Override public void onError(Exception e) {
                            runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptAddNote() {
        // title input
        final EditText input = new EditText(this);
        input.setHint("Title");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("New text note")
                .setView(input)
                .setPositiveButton("Create", (d, w) -> {
                    String title = input.getText().toString().trim();
                    if (title.isEmpty()) {
                        Toast.makeText(this, "Title required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // Use currentFolder, or empty string for "User" folder
                    String targetFolder = (currentNavMode == NavigationMode.ALL && currentFolder.isEmpty()) ? "" : currentFolder;
                    TextNote n = repo.createTextNote(title, "", targetFolder);
                    boolean cloud = isCloudAvailable();
                    repo.saveNote(n, cloud, new ResultCallback<Note>() {
                        @Override public void onSuccess(Note result) { runOnUiThread(() -> refreshCurrentView()); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptAddChecklistNote() {
        final EditText input = new EditText(this);
        input.setHint("Title");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("New checklist note")
                .setView(input)
                .setPositiveButton("Create", (d, w) -> {
                    String title = input.getText().toString().trim();
                    if (title.isEmpty()) {
                        Toast.makeText(this, "Title required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    boolean cloud = isCloudAvailable();
                    String targetFolder = (currentNavMode == NavigationMode.ALL && currentFolder.isEmpty()) ? "" : currentFolder;
                    Note n = repo.createChecklistNote(title, new ArrayList<>(), targetFolder);
                    repo.saveNote(n, cloud, new ResultCallback<Note>() {
                        @Override public void onSuccess(Note result) { runOnUiThread(() -> refreshCurrentView()); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptAddCalendarNote() {
        final EditText input = new EditText(this);
        input.setHint("Title");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("New calendar note")
                .setView(input)
                .setPositiveButton("Create", (d, w) -> {
                    String title = input.getText().toString().trim();
                    if (title.isEmpty()) {
                        Toast.makeText(this, "Title required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    boolean cloud = isCloudAvailable();
                    String targetFolder = (currentNavMode == NavigationMode.ALL && currentFolder.isEmpty()) ? "" : currentFolder;
                    Note n = repo.createCalendarNote(title, null, targetFolder);
                    repo.saveNote(n, cloud, new ResultCallback<Note>() {
                        @Override public void onSuccess(Note result) { runOnUiThread(() -> refreshCurrentView()); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptAddNoteType() {
        String[] types = new String[]{"Text", "Checklist", "Calendar"}; // removed Flashcards creation
        new AlertDialog.Builder(this)
                .setTitle("Select note type")
                .setItems(types, (d, which) -> {
                    if (which == 0) promptAddNote();
                    else if (which == 1) promptAddChecklistNote();
                    else if (which == 2) promptAddCalendarNote();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptAddFolder() {
        final EditText input = new EditText(this);
        input.setHint("Folder name");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("New folder")
                .setView(input)
                .setPositiveButton("Create", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty() || name.contains("/") || name.contains("\\")) {
                        Toast.makeText(this, "Invalid folder name", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String targetFolder = (currentNavMode == NavigationMode.ALL && currentFolder.isEmpty()) ? "" : currentFolder;
                    repo.createFolder(targetFolder, name, new ResultCallback<Boolean>() {
                        @Override public void onSuccess(Boolean result) { runOnUiThread(() -> refreshCurrentView()); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptMoveNote(Item noteItem) {
        // Folder picker dialog allowing browsing instead of manual path typing
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_folder_picker, null);
        TextView pickerPath = dialogView.findViewById(R.id.picker_path_text);
        Button pickerUp = dialogView.findViewById(R.id.picker_up_button);
        ListView pickerList = dialogView.findViewById(R.id.picker_list);
        ArrayAdapter<String> pickerAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        pickerList.setAdapter(pickerAdapter);

        final String[] browsePath = { currentFolder }; // mutable holder

        Runnable refresh = () -> {
            String display = browsePath[0].isEmpty() ? "/" : "/" + browsePath[0];
            pickerPath.setText(display);
            pickerAdapter.clear();
            // Async load child folders (local only for simplicity)
            repo.listLocalChildFolders(browsePath[0], new ResultCallback<Set<String>>() {
                @Override public void onSuccess(Set<String> folders) {
                    runOnUiThread(() -> {
                        List<String> sorted = new ArrayList<>(folders);
                        sorted.sort(String::compareToIgnoreCase);
                        pickerAdapter.addAll(sorted);
                        pickerAdapter.notifyDataSetChanged();
                    });
                }
                @Override public void onError(Exception e) {
                    runOnUiThread(() -> {
                        pickerAdapter.clear();
                        pickerAdapter.notifyDataSetChanged();
                    });
                }
            });
        };

        pickerUp.setOnClickListener(v -> {
            if (!browsePath[0].isEmpty()) {
                int idx = browsePath[0].lastIndexOf('/');
                browsePath[0] = idx >= 0 ? browsePath[0].substring(0, idx) : "";
                refresh.run();
            }
        });

        pickerList.setOnItemClickListener((parent, view, position, id) -> {
            String name = pickerAdapter.getItem(position);
            if (name != null) {
                browsePath[0] = browsePath[0].isEmpty() ? name : browsePath[0] + "/" + name;
                refresh.run();
            }
        });

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Move note")
                .setView(dialogView)
                .setPositiveButton("Move Here", (d, w) -> {
                    boolean cloud = isCloudAvailable();
                    String dest = browsePath[0];
                    repo.moveNote(noteItem.noteId, dest, cloud, new ResultCallback<Note>() {
                        @Override public void onSuccess(Note result) { runOnUiThread(() -> refreshCurrentView()); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                    });
                })
                .setNegativeButton("Cancel", null)
                .create();

        dlg.show();
        refresh.run();
    }

    private void deleteNote(Item noteItem) {
        new AlertDialog.Builder(this)
                .setTitle("Delete note?")
                .setMessage(noteItem.title)
                .setPositiveButton("Delete", (d, w) -> {
                    // Always attempt to delete from cloud as well as local
                    repo.deleteNote(noteItem.noteId, true, new ResultCallback<Boolean>() {
                        @Override public void onSuccess(Boolean result) { runOnUiThread(() -> refreshCurrentView()); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteFolder(Item folderItem) {
        String displayName = folderItem.fullPath.isEmpty() ? "User" : folderItem.fullPath;
        new AlertDialog.Builder(this)
                .setTitle("Delete folder?")
                .setMessage(displayName)
                .setPositiveButton("Delete", (d, w) -> {
                    // Always attempt to delete from cloud as well as local
                    repo.deleteFolder(folderItem.fullPath, true, new ResultCallback<Boolean>() {
                        @Override public void onSuccess(Boolean result) { runOnUiThread(() -> refreshCurrentView()); }
                        @Override public void onError(Exception e) { runOnUiThread(() -> Toast.makeText(FolderBrowserActivity.this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // Removed promptRenameCurrentFolder - not needed in mobile UI
    // Users can rename folders through long-press if needed in future

    private void loadFolder(String folder, boolean syncCloud) {
        currentFolder = normalize(folder);
        
        items.clear();
        // Do not clear adapter here; let refreshAdapter handle minimal updates
        // adapter.clear();

        // First load local notes/folders
        repo.listLocalFolder(currentFolder, new ResultCallback<List<Note>>() {
            @Override public void onSuccess(List<Note> notes) {
                for (Note n : notes) {
                    items.add(Item.note(n.getId(), n.getTitle(), n.getFolderPath()));
                }
                repo.listLocalChildFolders(currentFolder, new ResultCallback<Set<String>>() {
                    @Override public void onSuccess(Set<String> folders) {
                        for (String name : folders) items.add(Item.folder(join(currentFolder, name)));
                        refreshAdapter();
                    }
                    @Override public void onError(Exception e) { refreshAdapter(); }
                });
            }
            @Override public void onError(Exception e) {
                refreshAdapter();
            }
        });

        if (syncCloud && isCloudAvailable()) {
            // Reconcile local state against cloud tombstones and moves
            repo.reconcileFolder(currentFolder, new ResultCallback<Boolean>() {
                @Override public void onSuccess(Boolean ok) {
                    runOnUiThread(() -> {
                        // Reload local after reconciliation
                        repo.listLocalFolder(currentFolder, new ResultCallback<List<Note>>() {
                            @Override public void onSuccess(List<Note> notes) {
                                items.clear();
                                for (Note n : notes) items.add(Item.note(n.getId(), n.getTitle(), n.getFolderPath()));
                                repo.listLocalChildFolders(currentFolder, new ResultCallback<Set<String>>() {
                                    @Override public void onSuccess(Set<String> folders) {
                                        for (String name : folders) items.add(Item.folder(join(currentFolder, name)));
                                        refreshAdapter();
                                    }
                                    @Override public void onError(Exception e) { refreshAdapter(); }
                                });
                            }
                            @Override public void onError(Exception e) { refreshAdapter(); }
                        });
                    });
                }
                @Override public void onError(Exception e) {
                    // Proceed with cloud pull even if reconciliation fails
                }
            });

            // Pull any cloud notes in this folder that are missing locally
            repo.listCloudFolder(currentFolder, new ResultCallback<List<Note>>() {
                @Override public void onSuccess(List<Note> cloudNotes) {
                    Set<String> localIds = new HashSet<>();
                    for (Item it : items) if (it.type == ItemType.NOTE) localIds.add(it.noteId);
                    // download missing notes
                    for (Note n : cloudNotes) {
                        if (!localIds.contains(n.getId())) {
                            repo.saveNote(n, false, new ResultCallback<Note>() {
                                @Override public void onSuccess(Note result) { runOnUiThread(FolderBrowserActivity.this::refreshAdapter); }
                                @Override public void onError(Exception e) { /* ignore single failures */ }
                            });
                        }
                    }
                    // merge cloud folders
                    repo.listCloudChildFolders(currentFolder, new ResultCallback<Set<String>>() {
                        @Override public void onSuccess(Set<String> cloudFolders) {
                            for (String name : cloudFolders) {
                                String full = join(currentFolder, name);
                                boolean present = false;
                                for (Item it : items) if (it.type == ItemType.FOLDER && it.fullPath.equals(full)) { present = true; break; }
                                if (!present) items.add(Item.folder(full));
                            }
                            runOnUiThread(FolderBrowserActivity.this::refreshAdapter);
                        }
                        @Override public void onError(Exception e) { runOnUiThread(FolderBrowserActivity.this::refreshAdapter); }
                    });
                }
                @Override public void onError(Exception e) {
                    // ignore; show local only
                }
            });
        }
    }

    /**
     * Loads all notes and folders, sorted by creation time.
     * Notes without a folder path are shown under "User" folder.
     */
    private void loadAllView() {
        items.clear();
        // adapter.clear(); // avoid clearing to reduce flash; refreshAdapter will update minimally

        // Load all notes
        repo.listLocalNotes(new ResultCallback<List<Note>>() {
            @Override
            public void onSuccess(List<Note> notes) {
                for (Note note : notes) {
                    items.add(Item.note(note.getId(), note.getTitle(), note.getFolderPath()));
                }
                // Load all folders recursively
                loadAllFoldersRecursive("", new ResultCallback<Set<String>>() {
                    @Override
                    public void onSuccess(Set<String> allFolders) {
                        for (String folderPath : allFolders) {
                            items.add(Item.folder(folderPath));
                        }
                        // Sort by creation time (notes first, then folders)
                        refreshAdapter();
                    }
                    
                    @Override
                    public void onError(Exception e) {
                        refreshAdapter();
                    }
                });
            }
            
            @Override
            public void onError(Exception e) {
                refreshAdapter();
            }
        });
        
        // Sync cloud if available
        if (isCloudAvailable()) {
            syncCloudForAllView();
        }
    }

    /**
     * Loads all folders recursively, regardless of nesting level.
     */
    private void loadAllFoldersView() {
        items.clear();
        // adapter.clear(); // avoid clearing here as well

        loadAllFoldersRecursive("", new ResultCallback<Set<String>>() {
            @Override
            public void onSuccess(Set<String> allFolders) {
                for (String folderPath : allFolders) {
                    items.add(Item.folder(folderPath));
                }
                refreshAdapter();
            }
            
            @Override
            public void onError(Exception e) {
                refreshAdapter();
            }
        });
        
        // Sync cloud folders if available
        if (isCloudAvailable()) {
            loadAllCloudFoldersRecursive("", new ResultCallback<Set<String>>() {
                @Override
                public void onSuccess(Set<String> cloudFolders) {
                    Set<String> localPaths = new HashSet<>();
                    for (Item it : items) {
                        if (it.type == ItemType.FOLDER) {
                            localPaths.add(it.fullPath);
                        }
                    }
                    for (String folderPath : cloudFolders) {
                        if (!localPaths.contains(folderPath)) {
                            items.add(Item.folder(folderPath));
                        }
                    }
                    refreshAdapter();
                }
                
                @Override
                public void onError(Exception e) {
                    refreshAdapter();
                }
            });
        }
    }

    /**
     * Loads all notes of a specific type, regardless of folder.
     */
    private void loadNotesByType(NoteType type) {
        items.clear();
        // adapter.clear(); // avoid clearing; rely on refreshAdapter

        repo.listLocalNotes(new ResultCallback<List<Note>>() {
            @Override
            public void onSuccess(List<Note> allNotes) {
                for (Note note : allNotes) {
                    if (note.getType() == type) {
                        items.add(Item.note(note.getId(), note.getTitle(), note.getFolderPath()));
                    }
                }
                refreshAdapter();
            }
            
            @Override
            public void onError(Exception e) {
                refreshAdapter();
            }
        });
        
        // Sync cloud if available
        if (isCloudAvailable()) {
            syncCloudNotesByType(type);
        }
    }

    /**
     * Recursively loads all folders starting from a base path.
     */
    private void loadAllFoldersRecursive(String basePath, ResultCallback<Set<String>> callback) {
        final Set<String> allFolders = new HashSet<>();
        final int[] pendingCalls = {1}; // Track pending async calls
        
        loadFoldersRecursive(basePath, allFolders, pendingCalls, callback);
    }

    private void loadFoldersRecursive(String basePath, Set<String> accumulator, int[] pendingCalls, ResultCallback<Set<String>> finalCallback) {
        repo.listLocalChildFolders(basePath, new ResultCallback<Set<String>>() {
            @Override
            public void onSuccess(Set<String> folders) {
                if (folders.isEmpty()) {
                    pendingCalls[0]--;
                    if (pendingCalls[0] == 0) {
                        finalCallback.onSuccess(accumulator);
                    }
                    return;
                }
                
                for (String folderName : folders) {
                    String fullPath = basePath.isEmpty() ? folderName : basePath + "/" + folderName;
                    if (!accumulator.contains(fullPath)) {
                        accumulator.add(fullPath);
                        pendingCalls[0]++; // Increment for each recursive call
                        loadFoldersRecursive(fullPath, accumulator, pendingCalls, finalCallback);
                    }
                }
                
                pendingCalls[0]--; // Decrement for current call completion
                if (pendingCalls[0] == 0) {
                    finalCallback.onSuccess(accumulator);
                }
            }
            
            @Override
            public void onError(Exception e) {
                pendingCalls[0]--;
                if (pendingCalls[0] == 0) {
                    finalCallback.onSuccess(accumulator);
                }
            }
        });
    }

    private void loadAllCloudFoldersRecursive(String basePath, ResultCallback<Set<String>> callback) {
        final Set<String> allFolders = new HashSet<>();
        final int[] pendingCalls = {1};
        
        loadCloudFoldersRecursive(basePath, allFolders, pendingCalls, callback);
    }

    private void loadCloudFoldersRecursive(String basePath, Set<String> accumulator, int[] pendingCalls, ResultCallback<Set<String>> finalCallback) {
        repo.listCloudChildFolders(basePath, new ResultCallback<Set<String>>() {
            @Override
            public void onSuccess(Set<String> folders) {
                if (folders.isEmpty()) {
                    pendingCalls[0]--;
                    if (pendingCalls[0] == 0) {
                        finalCallback.onSuccess(accumulator);
                    }
                    return;
                }
                
                for (String folderName : folders) {
                    String fullPath = basePath.isEmpty() ? folderName : basePath + "/" + folderName;
                    if (!accumulator.contains(fullPath)) {
                        accumulator.add(fullPath);
                        pendingCalls[0]++;
                        loadCloudFoldersRecursive(fullPath, accumulator, pendingCalls, finalCallback);
                    }
                }
                
                pendingCalls[0]--;
                if (pendingCalls[0] == 0) {
                    finalCallback.onSuccess(accumulator);
                }
            }
            
            @Override
            public void onError(Exception e) {
                pendingCalls[0]--;
                if (pendingCalls[0] == 0) {
                    finalCallback.onSuccess(accumulator);
                }
            }
        });
    }

    private void syncCloudForAllView() {
        // This would sync all cloud notes - simplified for now
        // In production, you'd want to merge cloud notes with local ones
    }

    private void syncCloudNotesByType(NoteType type) {
        // Sync cloud notes of specific type
        // Simplified - would need to download and filter cloud notes
    }

    private void refreshAdapter() {
        // Always perform UI updates on the main thread to avoid CalledFromWrongThreadException
        runOnUiThread(() -> {
            // Deduplicate items first
            List<Item> uniqueItems = new ArrayList<>();
            Set<String> seenFolders = new HashSet<>();
            Set<String> seenNotes = new HashSet<>();
            
            for (Item it : items) {
                if (it.type == ItemType.FOLDER) {
                    String key = it.fullPath != null ? it.fullPath : "";
                    if (!seenFolders.contains(key)) {
                        seenFolders.add(key);
                        uniqueItems.add(it);
                    }
                } else {
                    String key = it.noteId != null ? it.noteId : "";
                    if (!seenNotes.contains(key)) {
                        seenNotes.add(key);
                        uniqueItems.add(it);
                    }
                }
            }
            
            items.clear();
            items.addAll(uniqueItems);
            
            if (currentNavMode == NavigationMode.ALL) {
                items.sort((a, b) -> {
                    if (a.type != b.type) return a.type == ItemType.FOLDER ? -1 : 1;
                    return a.title.compareToIgnoreCase(b.title);
                });
            } else {
                items.sort((a, b) -> {
                    if (a.type != b.type) return a.type == ItemType.FOLDER ? -1 : 1;
                    return a.title.compareToIgnoreCase(b.title);
                });
            }
            
            List<String> labels = new ArrayList<>();
            for (Item it : items) {
                if (it.type == ItemType.FOLDER) {
                    String folderName = leaf(it.fullPath);
                    if (it.fullPath.isEmpty()) {
                        folderName = "User";
                    }
                    labels.add("📁 " + folderName);
                } else {
                    String label = it.title != null ? it.title : "(untitled)";
                    // Remove folder suffixes from note labels per requirement
                    labels.add(label);
                }
            }

            // If labels unchanged, skip adapter updates to prevent flashing
            if (labels.size() == lastRenderedLabels.size()) {
                boolean same = true;
                for (int i = 0; i < labels.size(); i++) {
                    if (!labels.get(i).equals(lastRenderedLabels.get(i))) { same = false; break; }
                }
                if (same) {
                    // Still update colors without relabeling
                    adapter.notifyDataSetChanged();
                    return;
                }
            }

            // Apply updated labels
            adapter.clear();
            adapter.addAll(labels);
            adapter.notifyDataSetChanged();

            // Cache last rendered labels for next diff
            lastRenderedLabels.clear();
            lastRenderedLabels.addAll(labels);

            // Update colors whenever the list is refreshed
            updateNoteColors();
        });
    }

    // Build or refresh the noteId->color map using local notes and tags
    private void updateNoteColors() {
        // Load all local notes and tags, then map noteId to tag color
        repo.listLocalNotes(new ResultCallback<List<Note>>() {
            @Override public void onSuccess(List<Note> allNotes) {
                // Build a temporary map of noteId -> tagId
                final java.util.Map<String, String> noteToTag = new java.util.HashMap<>();
                for (Note n : allNotes) {
                    String tid = n.getTagId();
                    if (tid != null && !tid.isEmpty()) {
                        noteToTag.put(n.getId(), tid);
                    }
                }
                repo.listTags(new ResultCallback<java.util.List<Tag>>() {
                    @Override public void onSuccess(java.util.List<Tag> tags) {
                        // Build tagId -> color int map
                        final java.util.Map<String, Integer> tagColors = new java.util.HashMap<>();
                        if (tags != null) {
                            for (Tag t : tags) {
                                String colorStr = t.getColor();
                                try {
                                    if (colorStr != null && !colorStr.isEmpty()) {
                                        int parsed = android.graphics.Color.parseColor(colorStr);
                                        tagColors.put(t.getId(), parsed);
                                    }
                                } catch (IllegalArgumentException iae) {
                                    // Ignore invalid color strings
                                }
                            }
                        }
                        // Merge into noteColors
                        noteColors.clear();
                        for (java.util.Map.Entry<String, String> e : noteToTag.entrySet()) {
                            Integer c = tagColors.get(e.getValue());
                            if (c != null) noteColors.put(e.getKey(), c);
                        }
                        // Notify adapter to re-render with colors
                        runOnUiThread(() -> adapter.notifyDataSetChanged());
                    }
                    @Override public void onError(Exception e) {
                        // If tags failed to load, keep existing colors
                    }
                });
            }
            @Override public void onError(Exception e) {
                // If notes failed to load, do nothing
            }
        });
    }

    private static String leaf(String path) {
        if (path == null || path.isEmpty()) return "/";
        int idx = path.lastIndexOf('/');
        return idx >= 0 ? path.substring(idx + 1) : path;
    }

    private static String join(String base, String child) {
        base = normalize(base);
        child = normalize(child);
        if (base.isEmpty()) return child;
        if (child.isEmpty()) return base;
        return base + "/" + child;
    }

    private static String normalize(String p) {
        if (p == null) return "";
        p = p.trim();
        if (p.equals("/") || p.isEmpty()) return "";
        p = p.replaceAll("/+", "/");
        if (p.startsWith("/")) p = p.substring(1);
        if (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    private enum ItemType { FOLDER, NOTE }

    private static class Item {
        final ItemType type;
        final String title;
        final String fullPath; // for folders
        final String noteId;   // for notes

        private Item(ItemType type, String title, String fullPath, String noteId) {
            this.type = type; this.title = title; this.fullPath = fullPath; this.noteId = noteId;
        }
        static Item folder(String fullPath) { return new Item(ItemType.FOLDER, fullPath, fullPath, null); }
        static Item note(String id, String title, String folderPath) { return new Item(ItemType.NOTE, title != null ? title : id, folderPath, id); }
    }
}

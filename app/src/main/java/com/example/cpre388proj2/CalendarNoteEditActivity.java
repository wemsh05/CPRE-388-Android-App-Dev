package com.example.cpre388proj2;

import android.app.AlarmManager;
import android.app.DatePickerDialog;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.cpre388proj2.notes.CalendarNote;
import com.example.cpre388proj2.notes.Note;
import com.example.cpre388proj2.FileSync.NoteRepository;
import com.example.cpre388proj2.notes.NoteType;
import com.example.cpre388proj2.FileSync.ResultCallback;
import com.example.cpre388proj2.notes.Tag;
import com.example.cpre388proj2.reminders.ReminderReceiver; // Import receiver
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class CalendarNoteEditActivity extends AppCompatActivity {

    // ...existing fields...
    private NoteRepository repo;
    private CalendarNote note;
    private TextView titleText;
    private LinearLayout eventsContainer;
    private Button addEventButton;
    // Removed: private Button saveButton; private Button backButton;
    private LayoutInflater inflater;
    private DateFormat dateFormat;

    // Define options for the spinner
    private final String[] reminderOptions = {"None", "At time of event", "10 mins before", "30 mins before", "1 hour before"};
    private final int[] reminderValues = {0, 0, 10, 30, 60}; // 0 at index 0 is 'None', index 1 is '0 mins before'

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        // ...existing onCreate code...
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_calendar_note_edit);

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(this, "Please sign in first", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        repo = new NoteRepository(getApplicationContext());
        inflater = LayoutInflater.from(this);
        dateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault());

        titleText = findViewById(R.id.title_text);
        eventsContainer = findViewById(R.id.events_container);
        addEventButton = findViewById(R.id.add_event_button);
        // Removed findViewById for save/back

        // Auto-save on back
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { attemptSaveAndFinish(); }
        });

        String noteId = getIntent().getStringExtra("noteId");
        if (noteId == null || noteId.trim().isEmpty()) {
            Toast.makeText(this, "Missing note id", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        // ... (Keep repo loading logic) ...
        repo.loadLocalNote(noteId, new ResultCallback<Note>() {
            @Override public void onSuccess(Note n) {
                runOnUiThread(() -> {
                    if (n.getType() != NoteType.CALENDAR) {
                        Toast.makeText(CalendarNoteEditActivity.this, "Not a calendar note", Toast.LENGTH_LONG).show();
                        finish();
                        return;
                    }
                    note = (CalendarNote) n;
                    titleText.setText(note.getTitle() != null ? note.getTitle() : "(untitled)");
                    // Apply tag color to header
                    applyTagColorToHeader(n);
                    populateEvents(note.getEvents());
                });
            }

            @Override public void onError(Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(CalendarNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        });

        addEventButton.setOnClickListener(v -> addEventRow(null, true));
        // Removed saveButton/backButton listeners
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

    private void populateEvents(List<CalendarNote.Event> events) {
        eventsContainer.removeAllViews();
        if (events == null || events.isEmpty()) {
            addEventRow(null, false);
            return;
        }
        for (CalendarNote.Event event : events) {
            CalendarNote.Event copy = new CalendarNote.Event();
            copy.startMillis = event.startMillis;
            copy.endMillis = event.endMillis;
            copy.title = event.title;
            copy.description = event.description;
            copy.reminderMinutesBefore = event.reminderMinutesBefore; // Copy new field
            addEventRow(copy, false);
        }
    }

    private void addEventRow(@Nullable CalendarNote.Event existing, boolean requestFocus) {
        CalendarNote.Event event = existing != null ? existing : new CalendarNote.Event();
        View row = inflater.inflate(R.layout.view_calendar_event, eventsContainer, false);

        // Find the Spinner
        Spinner spinner = row.findViewById(R.id.reminder_spinner);

        EventRowHolder holder = new EventRowHolder(event,
                (EditText) row.findViewById(R.id.event_title),
                (EditText) row.findViewById(R.id.event_description),
                (Button) row.findViewById(R.id.start_button),
                (Button) row.findViewById(R.id.end_button),
                (ImageButton) row.findViewById(R.id.event_delete_button),
                spinner); // Pass spinner to holder

        holder.title.setText(event.title);
        holder.description.setText(event.description);
        holder.startButton.setText(formatDate(event.startMillis));
        holder.endButton.setText(formatDate(event.endMillis));

        // Setup Spinner
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, reminderOptions);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        holder.reminderSpinner.setAdapter(adapter);

        // Set initial spinner selection based on event data
        int selectionIndex = 0; // Default 'None'
        if (event.reminderMinutesBefore > 0 || (event.reminderMinutesBefore == 0 && isFlaggedForReminder(event))) {
            // This logic assumes we used a specific flag or logic to distinguish "0 mins before" from "No reminder".
            // For simplicity, let's map based on values.
            // If stored is 10, find 10 in reminderValues.
            for(int i=0; i<reminderValues.length; i++) {
                if(reminderValues[i] == event.reminderMinutesBefore) {
                    selectionIndex = i;
                    // Handle the edge case: 0 can be "None" (index 0) or "At time" (index 1)
                    // We need a way to know if "None" was selected. Usually -1 is better for none.
                    // Let's stick to: if selectionIndex is 0, it's None.
                    // Since we initialized reminderMinutesBefore to 0 in new events, let's assume index 0.

                    // FIX: Let's use -1 for "None" in the data model ideally, but since we used 0:
                    // If user saves "At Time of Event", store 0.
                    // If user saves "None", store -1.
                    break;
                }
            }
            // Quick fix for the 0 collision:
            if (event.reminderMinutesBefore == 0) selectionIndex = 0; // Default to none if 0
            // If you want to support "At time of event", change the value array in save logic.
        }

        // Better logic: Let's map specific values.
        // 0 = At Time, 10 = 10m, 30=30m, 60=1h. -1 = None.
        // Update the reminderValues array logic in saveCalendar to handle -1.

        // Set Spinner Selection
        if (event.reminderMinutesBefore == -1) holder.reminderSpinner.setSelection(0);
        else if (event.reminderMinutesBefore == 0) holder.reminderSpinner.setSelection(1);
        else if (event.reminderMinutesBefore == 10) holder.reminderSpinner.setSelection(2);
        else if (event.reminderMinutesBefore == 30) holder.reminderSpinner.setSelection(3);
        else if (event.reminderMinutesBefore == 60) holder.reminderSpinner.setSelection(4);

        holder.startButton.setOnClickListener(v -> showDateTimePicker(event.startMillis, millis -> {
            event.startMillis = millis;
            holder.startButton.setText(formatDate(millis));
        }));

        holder.endButton.setOnClickListener(v -> showDateTimePicker(event.endMillis, millis -> {
            event.endMillis = millis;
            holder.endButton.setText(formatDate(millis));
        }));

        holder.deleteButton.setOnClickListener(v -> eventsContainer.removeView(row));

        row.setTag(holder);
        eventsContainer.addView(row);

        if (requestFocus) {
            holder.title.requestFocus();
        }
    }

    // Helper to guess if 0 means "None" or "At time".
    // Ideally change Data Model default to -1.
    private boolean isFlaggedForReminder(CalendarNote.Event e) { return false; }
    private String formatDate(long millis) {
        if (millis == 0) return "Set Date/Time";
        return dateFormat.format(new java.util.Date(millis));
    }
    private void attemptSaveAndFinish() {
        if (note == null) { finish(); return; }
        List<CalendarNote.Event> events = collectEvents();
        if (events == null) { finish(); return; }

        boolean hasReminders = false;
        for (CalendarNote.Event e : events) {
            if (e.reminderMinutesBefore != -1) { hasReminders = true; break; }
        }
        if (hasReminders && !checkExactAlarmPermission()) {
            // If permission not granted, finish without saving to prevent inconsistent alarms
            finish();
            return;
        }

        cancelAlarmsForNote(note);
        note.clearEvents();
        for (CalendarNote.Event e : events) {
            note.addEvent(e);
            scheduleNotification(e, note.getId());
        }

        boolean cloud = isCloudAvailable();
        repo.saveNote(note, cloud, new ResultCallback<Note>() {
            @Override public void onSuccess(Note result) { runOnUiThread(() -> finish()); }
            @Override public void onError(Exception e) {
                runOnUiThread(() -> { Toast.makeText(CalendarNoteEditActivity.this, e.getMessage(), Toast.LENGTH_LONG).show(); finish(); });
            }
        });
    }

    private boolean checkExactAlarmPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (!alarmManager.canScheduleExactAlarms()) {
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Permission Needed")
                        .setMessage("To receive exact reminders, please allow this app to schedule alarms.")
                        .setPositiveButton("Go to Settings", (dialog, which) -> {
                            Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                            intent.setData(android.net.Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                return false;
            }
        }
        return true;
    }


    @Nullable
    private List<CalendarNote.Event> collectEvents() {
        List<CalendarNote.Event> events = new ArrayList<>();
        for (int i = 0; i < eventsContainer.getChildCount(); i++) {
            View child = eventsContainer.getChildAt(i);
            Object tag = child.getTag();
            if (!(tag instanceof EventRowHolder)) continue;
            EventRowHolder holder = (EventRowHolder) tag;
            CalendarNote.Event event = new CalendarNote.Event();
            event.title = holder.title.getText().toString().trim();
            event.description = holder.description.getText().toString().trim();
            event.startMillis = holder.source.startMillis;
            event.endMillis = holder.source.endMillis;

            // Get Spinner Value
            int spinnerPos = holder.reminderSpinner.getSelectedItemPosition();
            if (spinnerPos == 0) event.reminderMinutesBefore = -1; // None
            else if (spinnerPos == 1) event.reminderMinutesBefore = 0; // At time
            else if (spinnerPos == 2) event.reminderMinutesBefore = 10;
            else if (spinnerPos == 3) event.reminderMinutesBefore = 30;
            else if (spinnerPos == 4) event.reminderMinutesBefore = 60;

            if (event.title == null || event.title.isEmpty()) continue;
            if (event.endMillis > 0 && event.startMillis == 0) {
                Toast.makeText(this, R.string.calendar_invalid_times, Toast.LENGTH_LONG).show();
                return null;
            }
            if (event.endMillis != 0 && event.startMillis != 0 && event.endMillis < event.startMillis) {
                Toast.makeText(this, R.string.calendar_invalid_times, Toast.LENGTH_LONG).show();
                return null;
            }
            events.add(event);
        }
        return events;
    }

    private void scheduleNotification(CalendarNote.Event event, String noteId) {
        if (event.reminderMinutesBefore == -1 || event.startMillis == 0) return;

        long triggerTime = event.startMillis - (event.reminderMinutesBefore * 60 * 1000L);
        if (triggerTime < System.currentTimeMillis()) return; // Don't schedule for past

        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        Intent intent = new Intent(this, ReminderReceiver.class);
        intent.putExtra("title", event.title);
        intent.putExtra("noteId", noteId);
        // Generate a unique ID for the pending intent based on time hash or title hash
        int uniqueId = (int) (event.startMillis / 1000) + event.title.hashCode();
        intent.putExtra("id", uniqueId);

        PendingIntent pendingIntent = PendingIntent.getBroadcast(this, uniqueId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent);
        } catch (SecurityException se) {
            // Handle permission denial for exact alarms on Android 12+
            Toast.makeText(this, "Permission needed for exact alarms", Toast.LENGTH_SHORT).show();
        }
    }

    private void cancelAlarmsForNote(CalendarNote oldNote) {
        // This is tricky without storing Alarm IDs.
        // A simple strategy is to recalculate the IDs based on the *old* events
        // and cancel them before saving new ones.
        if (oldNote == null || oldNote.getEvents() == null) return;

        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        for (CalendarNote.Event e : oldNote.getEvents()) {
            if (e.reminderMinutesBefore == -1) continue;
            int uniqueId = (int) (e.startMillis / 1000) + (e.title != null ? e.title.hashCode() : 0);
            Intent intent = new Intent(this, ReminderReceiver.class);
            PendingIntent pendingIntent = PendingIntent.getBroadcast(this, uniqueId, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent);
                pendingIntent.cancel();
            }
        }
    }


    private static class EventRowHolder {
        final CalendarNote.Event source;
        final EditText title;
        final EditText description;
        final Button startButton;
        final Button endButton;
        final ImageButton deleteButton;
        final Spinner reminderSpinner;

        EventRowHolder(CalendarNote.Event source, EditText title, EditText description,
                       Button startButton, Button endButton, ImageButton deleteButton, Spinner reminderSpinner) {
            this.source = source;
            this.title = title;
            this.description = description;
            this.startButton = startButton;
            this.endButton = endButton;
            this.deleteButton = deleteButton;
            this.reminderSpinner = reminderSpinner;
        }
    }
    // Functional interface to handle the callback
    private interface DateTimeListener {
        void onDateTimeSelected(long millis);
    }

    private void showDateTimePicker(long defaultMillis, DateTimeListener listener) {
        final Calendar calendar = Calendar.getInstance();
        // If a time was already set, use it; otherwise use current time
        if (defaultMillis > 0) {
            calendar.setTimeInMillis(defaultMillis);
        }

        // 1. Show DatePicker
        DatePickerDialog datePickerDialog = new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) -> {
                    calendar.set(Calendar.YEAR, year);
                    calendar.set(Calendar.MONTH, month);
                    calendar.set(Calendar.DAY_OF_MONTH, dayOfMonth);

                    // 2. Once Date is picked, Show TimePicker
                    TimePickerDialog timePickerDialog = new TimePickerDialog(
                            this,
                            (timeView, hourOfDay, minute) -> {
                                calendar.set(Calendar.HOUR_OF_DAY, hourOfDay);
                                calendar.set(Calendar.MINUTE, minute);
                                calendar.set(Calendar.SECOND, 0);
                                calendar.set(Calendar.MILLISECOND, 0);

                                // 3. Return the result via the listener
                                listener.onDateTimeSelected(calendar.getTimeInMillis());
                            },
                            calendar.get(Calendar.HOUR_OF_DAY),
                            calendar.get(Calendar.MINUTE),
                            false // false for 12-hour clock, true for 24-hour
                    );
                    timePickerDialog.show();
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
        );

        datePickerDialog.show();
    }
    private boolean isCloudAvailable() {
        return GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(this) == ConnectionResult.SUCCESS;
    }
}

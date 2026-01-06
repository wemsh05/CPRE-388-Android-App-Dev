package com.example.cpre388proj2;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.cpre388proj2.FileSync.ResultCallback;
import com.example.cpre388proj2.notes.CalendarNote;
import com.example.cpre388proj2.notes.Note;
import com.example.cpre388proj2.notes.NoteType;
import com.example.cpre388proj2.reminders.ReminderReceiver;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.List;

public class MainActivity extends AppCompatActivity {
    private com.example.cpre388proj2.FileSync.NoteRepository repo;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        TextView welcomeText = findViewById(R.id.welcome_text);
        Button signOutButton = findViewById(R.id.sign_out_button);
        Button browseButton = findViewById(R.id.browse_button);
        Button tagsButton = findViewById(R.id.tags_button);
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            startActivity(new Intent(MainActivity.this, LoginActivity.class));
            finish();
            return;
        }

        repo = new com.example.cpre388proj2.FileSync.NoteRepository(getApplicationContext());
        syncNotifications();//checks for any notifications that arent put onto the device

        String email = user.getEmail();
//        welcomeText.setText(email != null && !email.isEmpty() ? "Welcome, " + email : getString(R.string.welcome));

        signOutButton.setOnClickListener(v -> {
            FirebaseAuth.getInstance().signOut();
            startActivity(new Intent(MainActivity.this, LoginActivity.class));
            finish();
        });

        browseButton.setOnClickListener(v -> {
            Intent i = new Intent(MainActivity.this, FolderBrowserActivity.class);
            startActivity(i);
        });
        tagsButton.setOnClickListener(v -> {
            Intent i = new Intent(MainActivity.this, TagActivity.class);
            startActivity(i);
        });

    }
    private void syncNotifications() {
        // 1. Check Permissions (Android 12+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (!am.canScheduleExactAlarms()) return;
        }

        // 2. List ALL notes (this includes notes inside folders)
        repo.listLocalNotes(new ResultCallback<List<Note>>() {
            @Override
            public void onSuccess(List<Note> notes) {
                long now = System.currentTimeMillis();

                for (Note note : notes) {
                    // Only look at Calendar Notes
                    if (note.getType() == NoteType.CALENDAR) {
                        CalendarNote calNote = (CalendarNote) note;
                        if (calNote.getEvents() != null) {
                            for (CalendarNote.Event event : calNote.getEvents()) {

                                // Skip if no reminder set
                                if (event.reminderMinutesBefore == -1) continue;

                                long triggerTime = event.startMillis - (event.reminderMinutesBefore * 60 * 1000L);

                                // Skip if the time has already passed
                                if (triggerTime < now) continue;

                                // 3. Generate the ID exactly how we do in EditActivity
                                int uniqueId = (int) (event.startMillis / 1000) + (event.title != null ? event.title.hashCode() : 0);

                                // 4. Check if this alarm ALREADY exists
                                boolean alarmExists = (PendingIntent.getBroadcast(
                                        MainActivity.this,
                                        uniqueId,
                                        new Intent(MainActivity.this, ReminderReceiver.class),
                                        PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
                                ) != null);

                                // 5. Only schedule if it doesn't exist
                                if (!alarmExists) {
                                    scheduleNotification(event, calNote.getId(), uniqueId, triggerTime);
                                }
                            }
                        }
                    }
                }
            }

            @Override
            public void onError(Exception e) {
                // Log error silently
                e.printStackTrace();
            }
        });
    }

    private void scheduleNotification(CalendarNote.Event event, String noteId, int uniqueId, long triggerTime) {
        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        Intent intent = new Intent(this, ReminderReceiver.class);
        intent.putExtra("title", event.title);
        intent.putExtra("noteId", noteId);
        intent.putExtra("id", uniqueId);

        PendingIntent pendingIntent = PendingIntent.getBroadcast(this, uniqueId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent);
        } catch (SecurityException se) {
            // Permission denied
            android.widget.Toast.makeText(this, "notification permission denied notification sync failed", android.widget.Toast.LENGTH_SHORT).show();

        }
    }
}

package com.example.cpre388proj2.notes;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class CalendarNote extends Note {

    public static class Event {
        public long startMillis;
        public long endMillis;
        public String title;
        public String description;
        // New field: 0 means no reminder, otherwise it's minutes before
        public int reminderMinutesBefore = 0;

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("startMillis", startMillis);
            o.put("endMillis", endMillis);
            o.put("title", title);
            o.put("description", description);
            o.put("reminderMinutesBefore", reminderMinutesBefore); // Save field
            return o;
        }

        public static Event fromJson(JSONObject o) {
            Event e = new Event();
            e.startMillis = o.optLong("startMillis", 0);
            e.endMillis = o.optLong("endMillis", 0);
            e.title = o.optString("title", null);
            e.description = o.optString("description", null);
            e.reminderMinutesBefore = o.optInt("reminderMinutesBefore", 0); // Load field
            return e;
        }
    }

    // ... (Rest of the file remains the same) ...
    private final List<Event> events = new ArrayList<>();

    public CalendarNote(String id, String ownerUid) {
        super(id, ownerUid, NoteType.CALENDAR);
    }

    public List<Event> getEvents() { return events; }
    public void addEvent(Event e) { events.add(e); touch(); }
    public void clearEvents() { events.clear(); touch(); }

    @Override
    public JSONObject toJson() throws JSONException {
        JSONObject o = baseToJson();
        JSONArray arr = new JSONArray();
        for (Event e : events) {
            arr.put(e.toJson());
        }
        o.put("events", arr);
        return o;
    }

    static CalendarNote fromJsonInternal(String id, String ownerUid, JSONObject o) throws JSONException {
        CalendarNote note = new CalendarNote(id, ownerUid);
        note.applyBaseFromJson(o);
        JSONArray arr = o.optJSONArray("events");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject ev = arr.optJSONObject(i);
                if (ev != null) note.events.add(Event.fromJson(ev));
            }
        }
        return note;
    }
}

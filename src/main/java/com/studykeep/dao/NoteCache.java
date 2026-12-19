package com.studykeep.dao;

import com.studykeep.model.Category;
import com.studykeep.model.Note;

import java.util.*;

/** Everything kept on this computer for one account. Plain data, saved as one JSON file. */
public class NoteCache {
    public List<Note> notes = new ArrayList<>();
    public List<Category> categories = new ArrayList<>();
    public Set<String> dirtyNotes = new HashSet<>();        // changed here, not yet in Supabase
    public Set<String> dirtyCategories = new HashSet<>();
    public long lastSeq;                                    // last sequence number seen from Supabase
    public String theme = "LAVENDER";
    public boolean themeDirty;                              // theme changed here, not yet saved to the profile
    /** Reminders already shown on THIS computer, as "noteId:millis". Local only, never synced. */
    public Set<String> firedReminders = new HashSet<>();

    /** Fills in anything missing from an older or damaged file. */
    public void normalize() {
        if (notes == null) notes = new ArrayList<>();
        if (categories == null) categories = new ArrayList<>();
        if (dirtyNotes == null) dirtyNotes = new HashSet<>();
        if (dirtyCategories == null) dirtyCategories = new HashSet<>();
        if (firedReminders == null) firedReminders = new HashSet<>();
        if (theme == null) theme = "LAVENDER";
        notes.removeIf(n -> n == null || n.getId() == null);
        categories.removeIf(c -> c == null || c.getId() == null);
    }
}

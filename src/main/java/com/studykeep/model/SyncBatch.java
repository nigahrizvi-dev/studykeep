package com.studykeep.model;

import java.util.ArrayList;
import java.util.List;

/** What a computer uploads: the last sequence number it has seen and every change it has not uploaded yet. */
public class SyncBatch {
    private final long since;
    private final List<Note> notes;
    private final List<Category> categories;

    public SyncBatch(long since, List<Note> notes, List<Category> categories) {
        this.since = since;
        this.notes = notes == null ? new ArrayList<>() : notes;
        this.categories = categories == null ? new ArrayList<>() : categories;
    }

    public long getSince() { return since; }
    public List<Note> getNotes() { return notes; }
    public List<Category> getCategories() { return categories; }
}

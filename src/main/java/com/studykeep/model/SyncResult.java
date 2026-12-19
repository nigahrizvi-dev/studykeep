package com.studykeep.model;

import java.util.ArrayList;
import java.util.List;

/** What the database answers: everything newer than "since", plus the winning version of every pushed record. */
public class SyncResult {
    private long seq;
    private List<Note> notes = new ArrayList<>();
    private List<Category> categories = new ArrayList<>();

    public long getSeq() { return seq; }
    public List<Note> getNotes() { return notes == null ? List.of() : notes; }
    public List<Category> getCategories() { return categories == null ? List.of() : categories; }
}

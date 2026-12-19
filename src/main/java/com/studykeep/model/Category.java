package com.studykeep.model;

/** A student's folder, e.g. "Physics". */
public class Category extends SyncedRecord {
    private String name = "";

    public String getName() { return name; }
    public void setName(String name) { this.name = name == null ? "" : name; }

    public Category copy() {
        Category c = new Category();
        copySyncedFieldsTo(c);
        c.name = name;
        return c;
    }
}

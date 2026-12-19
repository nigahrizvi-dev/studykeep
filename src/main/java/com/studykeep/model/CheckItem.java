package com.studykeep.model;

import java.util.UUID;

/** One line of a checklist note. */
public class CheckItem {
    private String id;
    private String text = "";
    private boolean done;

    public CheckItem() {}

    public CheckItem(String id, String text, boolean done) {
        this.id = id;
        this.text = text;
        this.done = done;
    }

    public static CheckItem create(String text, boolean done) {
        return new CheckItem(UUID.randomUUID().toString(), text, done);
    }

    public String getId() { return id; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public boolean isDone() { return done; }
    public void setDone(boolean done) { this.done = done; }

    public CheckItem copy() { return new CheckItem(id, text, done); }
}

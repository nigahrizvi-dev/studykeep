package com.studykeep.model;

import java.util.ArrayList;
import java.util.List;

/** A note or a checklist. Deleted notes are kept as tombstones (deleted = true) so deletions can sync. */
public class Note extends SyncedRecord {
    private String title = "";
    private String text = "";                  // the body of a normal note
    private boolean checklist;                 // true = this note is a checklist; its lines are in items
    private List<CheckItem> items = new ArrayList<>();
    private boolean pinned;                    // pinned notes are listed first
    private String categoryId;                 // null = uncategorised
    private long createdAt;

    // ----- deadline and reminders (epoch millis, 0 = none) -----
    private long deadlineAt;
    private boolean deadlineTimed;
    private long reminderAt;
    private long secondReminderAt;
    private ReminderChoice reminderChoice = ReminderChoice.AUTO;
    private boolean reminderClamped;
    private ReminderState reminderState = ReminderState.NONE;

    public String getTitle() { return title == null ? "" : title; }
    public void setTitle(String title) { this.title = title == null ? "" : title; }
    public String getText() { return text == null ? "" : text; }
    public void setText(String text) { this.text = text == null ? "" : text; }
    public boolean isChecklist() { return checklist; }
    public void setChecklist(boolean checklist) { this.checklist = checklist; }
    public List<CheckItem> getItems() {
        if (items == null) items = new ArrayList<>();
        return items;
    }
    public void setItems(List<CheckItem> items) { this.items = items == null ? new ArrayList<>() : items; }
    public boolean isPinned() { return pinned; }
    public void setPinned(boolean pinned) { this.pinned = pinned; }
    public String getCategoryId() { return categoryId; }
    public void setCategoryId(String categoryId) { this.categoryId = categoryId; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getDeadlineAt() { return deadlineAt; }
    public void setDeadlineAt(long deadlineAt) { this.deadlineAt = deadlineAt; }
    public boolean isDeadlineTimed() { return deadlineTimed; }
    public void setDeadlineTimed(boolean deadlineTimed) { this.deadlineTimed = deadlineTimed; }
    public long getReminderAt() { return reminderAt; }
    public void setReminderAt(long reminderAt) { this.reminderAt = reminderAt; }
    public long getSecondReminderAt() { return secondReminderAt; }
    public void setSecondReminderAt(long secondReminderAt) { this.secondReminderAt = secondReminderAt; }
    public ReminderChoice getReminderChoice() { return reminderChoice == null ? ReminderChoice.AUTO : reminderChoice; }
    public void setReminderChoice(ReminderChoice c) { this.reminderChoice = c == null ? ReminderChoice.AUTO : c; }
    public boolean isReminderClamped() { return reminderClamped; }
    public void setReminderClamped(boolean reminderClamped) { this.reminderClamped = reminderClamped; }
    public ReminderState getReminderState() { return reminderState == null ? ReminderState.NONE : reminderState; }
    public void setReminderState(ReminderState s) { this.reminderState = s == null ? ReminderState.NONE : s; }

    /** All the words of the note: body plus checklist items. Used for search and deadline detection. */
    public String allText() {
        StringBuilder sb = new StringBuilder(getText());
        for (CheckItem i : getItems()) sb.append('\n').append(i.getText());
        return sb.toString();
    }

    /** Clears the deadline and both reminders. */
    public void clearReminder() {
        deadlineAt = 0;
        deadlineTimed = false;
        reminderAt = 0;
        secondReminderAt = 0;
        reminderChoice = ReminderChoice.AUTO;
        reminderClamped = false;
    }

    public Note copy() {
        Note n = new Note();
        copySyncedFieldsTo(n);
        n.title = title; n.text = text; n.checklist = checklist; n.pinned = pinned;
        n.items = new ArrayList<>();
        for (CheckItem i : getItems()) n.items.add(i.copy());
        n.categoryId = categoryId;
        n.createdAt = createdAt;
        n.deadlineAt = deadlineAt; n.deadlineTimed = deadlineTimed;
        n.reminderAt = reminderAt; n.secondReminderAt = secondReminderAt;
        n.reminderChoice = reminderChoice; n.reminderClamped = reminderClamped;
        n.reminderState = reminderState;
        return n;
    }
}

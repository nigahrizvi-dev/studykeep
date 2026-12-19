package com.studykeep.service;

import com.studykeep.dao.NoteCache;
import com.studykeep.dao.NoteCacheDao;
import com.studykeep.model.*;
import com.studykeep.service.reminder.DeadlineParser;
import com.studykeep.service.reminder.ReminderPlanner;
import com.studykeep.util.Validator;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * All note rules for the signed-in student. Offline first: every change is saved on this computer at once,
 * then SyncService uploads it to Supabase. Every public method is synchronized (the screen edits notes while
 * the sync thread uploads them) and hands out COPIES, so the screen never touches live objects.
 * No JavaFX here: listeners are plain Runnables and the screen decides which thread runs them.
 */
public class NoteService {
    /** A reminder is "urgent" when it is overdue or due within this many days. */
    public static final long URGENT_WINDOW_MS = 3L * 24 * 60 * 60 * 1000;

    /** A reminder older than this when the app starts is skipped silently (it was missed long ago). */
    public static final long CATCH_UP_MS = 24L * 60 * 60 * 1000;

    public static final int TITLE_MAX = 200;
    public static final int TEXT_MAX = 20000;
    public static final int ITEM_MAX = 500;
    public static final int CATEGORY_MAX = 60;

    /** One reminder that is due and must be shown as a notification. */
    public record DueReminder(String noteId, String title, String text, long deadlineAt, long at) {}

    private final NoteCacheDao store;
    private final NoteCache data;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile Runnable syncTrigger = () -> { };

    public NoteService(NoteCacheDao store) {
        this.store = store;
        this.data = store.load();
    }

    // ---------- wiring ----------
    public void addListener(Runnable r) { listeners.add(r); }
    public void setSyncTrigger(Runnable r) { syncTrigger = r == null ? () -> { } : r; }

    private void fire() {
        for (Runnable r : listeners) r.run();
    }

    private void saveAndNotify() {
        store.save(data);
        fire();
        syncTrigger.run();
    }

    // ---------- theme ----------
    public synchronized String theme() { return data.theme; }

    public synchronized void setTheme(String t) {
        if (t == null || t.equals(data.theme)) return;
        data.theme = t;
        data.themeDirty = true;
        store.save(data);
        syncTrigger.run();
    }

    /** The theme saved in the profile, used when nothing was changed on this computer. */
    public synchronized boolean adoptServerTheme(String t) {
        if (data.themeDirty || t == null || t.isBlank() || t.equals(data.theme)) return false;
        data.theme = t;
        store.save(data);
        return true;
    }

    public synchronized boolean themeDirty() { return data.themeDirty; }

    /** After the theme was saved to the profile. Only clears the flag if nothing changed meanwhile. */
    public synchronized void themeSaved(String t) {
        if (Objects.equals(t, data.theme)) {
            data.themeDirty = false;
            store.save(data);
        }
    }

    // ---------- reading ----------
    public synchronized List<Note> notes() {
        return data.notes.stream().filter(n -> !n.isDeleted()).map(Note::copy)
                .sorted(Comparator.comparing((Note n) -> !n.isPinned())
                        .thenComparing(Note::getUpdatedAt, Comparator.reverseOrder()))
                .collect(Collectors.toList());
    }

    public synchronized Note get(String id) {
        Note n = find(id);
        return n == null || n.isDeleted() ? null : n.copy();
    }

    public synchronized List<Category> categories() {
        return data.categories.stream().filter(c -> !c.isDeleted()).map(Category::copy)
                .sorted(Comparator.comparing(c -> c.getName().toLowerCase()))
                .collect(Collectors.toList());
    }

    public synchronized List<Note> urgentNotes() {
        long now = System.currentTimeMillis();
        return data.notes.stream().filter(n -> isUrgent(n, now)).map(Note::copy)
                .sorted(Comparator.comparingLong(n -> nextReminder(n, now)))
                .collect(Collectors.toList());
    }

    /** Urgent = accepted and one of its reminders is overdue or due within the window. Uses reminder times. */
    public static boolean isUrgent(Note n, long now) {
        if (n.isDeleted() || n.getReminderState() != ReminderState.ACCEPTED || n.getReminderAt() <= 0) return false;
        long limit = now + URGENT_WINDOW_MS;
        return n.getReminderAt() <= limit || (n.getSecondReminderAt() > 0 && n.getSecondReminderAt() <= limit);
    }

    /** The reminder the banner should show: the first one still ahead, else the last one that passed. */
    public static long nextReminder(Note n, long now) {
        if (n.getSecondReminderAt() > 0 && n.getReminderAt() < now) return n.getSecondReminderAt();
        return n.getReminderAt();
    }

    /** Overdue is measured from the deadline (or from the reminder, for notes that have no deadline). */
    public static boolean isOverdue(Note n, long now) {
        long due = n.getDeadlineAt() > 0 ? n.getDeadlineAt() : n.getReminderAt();
        return due > 0 && due < now;
    }

    /**
     * Returns the accepted reminders that are due now and have not been shown on this computer yet, and marks
     * them shown. Each (note, time) comes back once. Reminders missed by more than CATCH_UP_MS are marked shown
     * without being returned. The record is local only: it is not synced and does not change the note.
     */
    public synchronized List<DueReminder> takeDueReminders(long now) {
        List<DueReminder> out = new ArrayList<>();
        Set<String> existing = new HashSet<>();
        boolean changed = false;
        for (Note n : data.notes) {
            long[] times = { n.getReminderAt(), n.getSecondReminderAt() };
            for (long t : times) if (t > 0) existing.add(n.getId() + ":" + t);
            if (n.isDeleted() || n.getReminderState() != ReminderState.ACCEPTED) continue;
            for (long t : times) {
                if (t <= 0 || t > now) continue;
                String key = n.getId() + ":" + t;
                if (!data.firedReminders.add(key)) continue;       // already shown before
                changed = true;
                if (now - t <= CATCH_UP_MS)
                    out.add(new DueReminder(n.getId(), n.getTitle(), n.getText(), n.getDeadlineAt(), t));
            }
        }
        if (data.firedReminders.retainAll(existing)) changed = true;  // forget reminders of deleted notes
        if (changed) store.save(data);
        return out;
    }

    public synchronized int unsyncedCount() {
        return data.dirtyNotes.size() + data.dirtyCategories.size() + (data.themeDirty ? 1 : 0);
    }

    // ---------- editing ----------
    /** A checklist note turns each non-blank line of the text into an item. */
    public synchronized void createNote(String title, String text, String categoryId, boolean checklist) {
        Guard.requireRole(Role.STUDENT);
        String t = Validator.maxLength(title == null ? "" : title.trim(), TITLE_MAX, "The title");
        String body = text == null ? "" : text;
        if (t.isEmpty() && body.isBlank()) return;
        Note n = new Note();
        n.setId(UUID.randomUUID().toString());
        n.setTitle(t);
        n.setChecklist(checklist);
        if (checklist) {
            for (String line : body.split("\\R")) {
                if (line.isBlank()) continue;
                n.getItems().add(CheckItem.create(Validator.maxLength(line.trim(), ITEM_MAX, "A checklist item"), false));
            }
        } else {
            n.setText(Validator.maxLength(body.trim(), TEXT_MAX, "The note"));
        }
        n.setCategoryId(categoryId);
        n.setCreatedAt(System.currentTimeMillis());
        n.setUpdatedAt(n.getCreatedAt());
        detectDeadline(n);
        data.notes.add(n);
        data.dirtyNotes.add(n.getId());
        saveAndNotify();
    }

    public synchronized void updateNote(String id, String title, String text) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(id);
        if (n == null || n.isDeleted()) return;
        String t = Validator.maxLength(title == null ? "" : title.trim(), TITLE_MAX, "The title");
        String x = Validator.maxLength(text == null ? "" : text.trim(), TEXT_MAX, "The note");
        if (t.equals(n.getTitle()) && x.equals(n.getText())) return;
        n.setTitle(t);
        n.setText(x);
        detectDeadline(n);
        touch(n);
        saveAndNotify();
    }

    public synchronized void moveNote(String id, String categoryId) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(id);
        if (n == null || n.isDeleted() || Objects.equals(n.getCategoryId(), categoryId)) return;
        n.setCategoryId(categoryId);
        touch(n);
        saveAndNotify();
    }

    public synchronized void deleteNote(String id) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(id);
        if (n == null) return;
        n.setDeleted(true);
        touch(n);
        saveAndNotify();
    }

    public synchronized void setReminderState(String id, ReminderState state) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(id);
        if (n == null || n.isDeleted()) return;
        n.setReminderState(state);
        touch(n);
        saveAndNotify();
    }

    /** Changes when the student will be reminded, before accepting. Recomputes the reminder times. */
    public synchronized void setReminderChoice(String id, ReminderChoice choice) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(id);
        if (n == null || n.isDeleted() || n.getDeadlineAt() <= 0 || choice == null || n.getReminderChoice() == choice) return;
        n.setReminderChoice(choice);
        applyPlan(n);
        touch(n);
        saveAndNotify();
    }

    public synchronized void addCategory(String name) {
        Guard.requireRole(Role.STUDENT);
        String nm = Validator.maxLength(Validator.required(name, "The category name"), CATEGORY_MAX, "The category name");
        Category c = new Category();
        c.setId(UUID.randomUUID().toString());
        c.setName(nm);
        c.setUpdatedAt(System.currentTimeMillis());
        data.categories.add(c);
        data.dirtyCategories.add(c.getId());
        saveAndNotify();
    }

    public synchronized void deleteCategory(String id) {
        Guard.requireRole(Role.STUDENT);
        for (Category c : data.categories) {
            if (c.getId().equals(id)) {
                c.setDeleted(true);
                c.touch();
                data.dirtyCategories.add(c.getId());
            }
        }
        for (Note n : data.notes) {
            if (id.equals(n.getCategoryId())) {   // its notes become uncategorised
                n.setCategoryId(null);
                touch(n);
            }
        }
        saveAndNotify();
    }

    // ---------- pin ----------
    public synchronized void setPinned(String id, boolean pinned) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(id);
        if (n == null || n.isDeleted() || n.isPinned() == pinned) return;
        n.setPinned(pinned);
        touch(n);
        saveAndNotify();
    }

    // ---------- checklist ----------
    public synchronized void setItemDone(String noteId, String itemId, boolean done) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(noteId);
        if (n == null || n.isDeleted()) return;
        for (CheckItem it : n.getItems()) {
            if (it.getId().equals(itemId) && it.isDone() != done) {
                it.setDone(done);
                touch(n);
                saveAndNotify();
                return;
            }
        }
    }

    public synchronized void addItem(String noteId, String text) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(noteId);
        if (n == null || n.isDeleted() || !n.isChecklist()) return;
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) return;
        n.getItems().add(CheckItem.create(Validator.maxLength(t, ITEM_MAX, "A checklist item"), false));
        detectDeadline(n);
        touch(n);
        saveAndNotify();
    }

    public synchronized void removeItem(String noteId, String itemId) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(noteId);
        if (n == null || n.isDeleted()) return;
        if (n.getItems().removeIf(it -> it.getId().equals(itemId))) {
            touch(n);
            saveAndNotify();
        }
    }

    /** Replaces the title and items of a checklist note (used by the edit dialog). */
    public synchronized void updateChecklist(String id, String title, List<CheckItem> items) {
        Guard.requireRole(Role.STUDENT);
        Note n = find(id);
        if (n == null || n.isDeleted()) return;
        n.setTitle(Validator.maxLength(title == null ? "" : title.trim(), TITLE_MAX, "The title"));
        for (CheckItem it : items) Validator.maxLength(it.getText(), ITEM_MAX, "A checklist item");
        n.setItems(new ArrayList<>(items));
        detectDeadline(n);
        touch(n);
        saveAndNotify();
    }

    // ---------- sync (used by SyncService) ----------
    public synchronized SyncBatch buildBatch() {
        List<Note> notes = new ArrayList<>();
        List<Category> cats = new ArrayList<>();
        for (Note n : data.notes) if (data.dirtyNotes.contains(n.getId())) notes.add(n.copy());
        for (Category c : data.categories) if (data.dirtyCategories.contains(c.getId())) cats.add(c.copy());
        return new SyncBatch(data.lastSeq, notes, cats);
    }

    /** Merges the database's answer into the local copy. Newer updatedAt wins (last save wins). */
    public synchronized void applyResult(SyncBatch sent, SyncResult result) {
        boolean changed = false;

        // 1) things we sent are clean again, unless the student edited them while the call was in flight
        for (Note s : sent.getNotes()) {
            Note cur = find(s.getId());
            if (cur != null && cur.getUpdatedAt() == s.getUpdatedAt()) data.dirtyNotes.remove(s.getId());
        }
        for (Category s : sent.getCategories()) {
            Category cur = findCategory(s.getId());
            if (cur != null && cur.getUpdatedAt() == s.getUpdatedAt()) data.dirtyCategories.remove(s.getId());
        }

        // 2) take over everything the database has that is newer than our copy
        for (Category r : result.getCategories()) {
            Category cur = findCategory(r.getId());
            if (cur == null) {
                if (!r.isDeleted()) { data.categories.add(r.copy()); changed = true; }
            } else if (r.getUpdatedAt() > cur.getUpdatedAt()) {
                data.categories.set(data.categories.indexOf(cur), r.copy());
                data.dirtyCategories.remove(r.getId());
                changed = true;
            } else if (r.getUpdatedAt() == cur.getUpdatedAt()) {
                data.dirtyCategories.remove(r.getId());
            }
        }
        for (Note r : result.getNotes()) {
            Note cur = find(r.getId());
            if (cur == null) {
                if (!r.isDeleted()) { data.notes.add(r.copy()); changed = true; }
            } else if (r.getUpdatedAt() > cur.getUpdatedAt()) {
                data.notes.set(data.notes.indexOf(cur), r.copy());
                data.dirtyNotes.remove(r.getId());
                changed = true;
            } else if (r.getUpdatedAt() == cur.getUpdatedAt()) {
                data.dirtyNotes.remove(r.getId());
            }
        }

        // 3) deleted records that the database already has can go from this computer
        data.notes.removeIf(n -> n.isDeleted() && !data.dirtyNotes.contains(n.getId()));
        data.categories.removeIf(c -> c.isDeleted() && !data.dirtyCategories.contains(c.getId()));

        data.lastSeq = Math.max(data.lastSeq, result.getSeq());
        store.save(data);
        if (changed) fire();
    }

    // ---------- helpers ----------
    private Note find(String id) {
        for (Note n : data.notes) if (n.getId().equals(id)) return n;
        return null;
    }

    private Category findCategory(String id) {
        for (Category c : data.categories) if (c.getId().equals(id)) return c;
        return null;
    }

    private void touch(Note n) {
        n.touch();
        data.dirtyNotes.add(n.getId());
    }

    /**
     * Looks for a deadline in the text and suggests reminders (the student still has to accept them).
     * A changed deadline resets the choice to the automatic rules and needs accepting again.
     * An unchanged deadline keeps whatever the student already chose.
     */
    private void detectDeadline(Note n) {
        Optional<DeadlineParser.Found> found = DeadlineParser.find(n.getTitle() + "\n" + n.allText(), LocalDateTime.now());
        if (found.isPresent()) {
            long dl = ReminderPlanner.toMillis(found.get().when());
            boolean timed = found.get().hasTime();
            if (n.getDeadlineAt() != dl || n.isDeadlineTimed() != timed) {
                n.setDeadlineAt(dl);
                n.setDeadlineTimed(timed);
                n.setReminderChoice(ReminderChoice.AUTO);
                applyPlan(n);
                n.setReminderState(ReminderState.SUGGESTED);
            }
        } else if (n.getReminderState() == ReminderState.SUGGESTED) {
            n.clearReminder();
            n.setReminderState(ReminderState.NONE);
        }
    }

    /** Recomputes the reminder times from the deadline and the chosen option. */
    private static void applyPlan(Note n) {
        ReminderPlanner.Plan p = ReminderPlanner.plan(n.getDeadlineAt(), n.isDeadlineTimed(), n.getReminderChoice(),
                System.currentTimeMillis());
        n.setReminderAt(p.firstAt());
        n.setSecondReminderAt(p.secondAt());
        n.setReminderClamped(p.clamped());
    }
}

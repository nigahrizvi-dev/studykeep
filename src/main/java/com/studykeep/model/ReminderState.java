package com.studykeep.model;

/** Life cycle of a deadline reminder attached to a note. Same spelling as the CHECK on notes.reminder_state. */
public enum ReminderState {
    NONE,       // no deadline found
    SUGGESTED,  // deadline found in the text, waiting for the student to accept
    ACCEPTED,   // active reminder (shown in the banner / Urgent view when close)
    DISMISSED,  // student said no
    DONE        // student finished the task
}

package com.studykeep.model;

/**
 * When to remind the student, chosen on the card before pressing Accept.
 * AUTO follows the default rules (see ReminderPlanner); the others give one reminder at a fixed offset.
 * Same spelling as the CHECK on notes.reminder_choice.
 */
public enum ReminderChoice {
    AUTO("Automatic (recommended)"),
    AT_DEADLINE("At the deadline"),
    ONE_HOUR_BEFORE("1 hour before"),
    THREE_HOURS_BEFORE("3 hours before"),
    MORNING_OF_DAY("Morning of the day"),
    ONE_DAY_BEFORE("1 day before");

    private final String label;

    ReminderChoice(String label) { this.label = label; }

    public String getLabel() { return label; }

    @Override public String toString() { return label; }
}

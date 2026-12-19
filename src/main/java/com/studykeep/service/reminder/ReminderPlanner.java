package com.studykeep.service.reminder;

import java.time.Instant;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.studykeep.model.ReminderChoice;

/**
 * Turns a deadline into reminder times and makes sure none of them are in the past.
 * The rule itself (automatic, or a fixed offset) is a {@link ReminderRule}; this class applies the shared
 * past-time check, so every rule gets it for free.
 *
 * Past reminders: if a computed reminder is already in the past but the deadline is not, it is moved to "now"
 * and flagged as clamped, so the student still gets told. Reminders that have already passed are dropped.
 */
public final class ReminderPlanner {
    private ReminderPlanner() {}

    /** The morning reminder time. One constant so every rule uses the same value. */
    public static final LocalTime MORNING = LocalTime.of(9, 0);
    /** A deadline further away than this many days gets two reminders. */
    public static final int FAR_DAYS = 3;

    /** firstAt / secondAt in epoch millis (secondAt = 0 means none); clamped = firstAt was moved to now. */
    public record Plan(long firstAt, long secondAt, boolean clamped) {}

    public static Plan plan(long deadlineMillis, boolean timed, ReminderChoice choice, long nowMillis) {
        LocalDateTime deadline = toLocal(deadlineMillis);
        LocalDateTime now = toLocal(nowMillis);
        ReminderRule.Times t = ReminderRule.forChoice(choice).times(deadline, timed, now);
        return applyPastCheck(t.first(), t.second(), now);
    }

    private static Plan applyPastCheck(LocalDateTime first, LocalDateTime second, LocalDateTime now) {
        if (second != null && !second.isAfter(now)) second = null;          // already passed
        boolean clamped = false;
        if (!first.isAfter(now)) {                                          // already passed: remind now
            first = now;
            clamped = true;
        }
        if (second != null && !second.isAfter(first)) second = null;        // same moment twice: keep one
        return new Plan(toMillis(first), second == null ? 0 : toMillis(second), clamped);
    }

    public static long toMillis(LocalDateTime t) {
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    public static LocalDateTime toLocal(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault());
    }
}

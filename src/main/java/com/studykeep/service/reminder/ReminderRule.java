package com.studykeep.service.reminder;

import com.studykeep.model.ReminderChoice;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * One way of turning a deadline into reminder times. Each rule answers the same question, so the rest of the
 * app can use any of them without knowing which one it is. Past times are handled by {@link ReminderPlanner}.
 */
public interface ReminderRule {

    /** The reminder times. second is null when there is only one reminder. */
    record Times(LocalDateTime first, LocalDateTime second) {}

    /**
     * @param deadline the due date and time
     * @param timed    true if the student wrote a time, false if only a date
     * @param now      the current time, used to decide whether the deadline is far away
     */
    Times times(LocalDateTime deadline, boolean timed, LocalDateTime now);

    /** The rule for a choice from the card's dropdown. AUTO (or no choice) gives the default rule. */
    static ReminderRule forChoice(ReminderChoice choice) {
        return (choice == null || choice == ReminderChoice.AUTO) ? new Automatic() : new Fixed(choice);
    }

    /**
     * The default rule.
     *   Within 3 days: one reminder, 2 hours before a timed deadline, or 09:00 on the day for a date-only deadline.
     *   More than 3 days away: two reminders, 09:00 the day before, and the same time as above on the day itself.
     */
    final class Automatic implements ReminderRule {
        @Override
        public Times times(LocalDateTime deadline, boolean timed, LocalDateTime now) {
            LocalDate dDate = deadline.toLocalDate();
            LocalDateTime onDay = timed ? deadline.minusHours(2) : dDate.atTime(ReminderPlanner.MORNING);
            if (dDate.isAfter(now.toLocalDate().plusDays(ReminderPlanner.FAR_DAYS))) {
                return new Times(dDate.minusDays(1).atTime(ReminderPlanner.MORNING), onDay);
            }
            return new Times(onDay, null);
        }
    }

    /** One reminder at a fixed offset from the deadline, chosen on the card. */
    final class Fixed implements ReminderRule {
        private final ReminderChoice choice;

        public Fixed(ReminderChoice choice) {
            this.choice = choice;
        }

        @Override
        public Times times(LocalDateTime deadline, boolean timed, LocalDateTime now) {
            LocalDate dDate = deadline.toLocalDate();
            LocalDateTime at = switch (choice) {
                case AT_DEADLINE -> deadline;
                case ONE_HOUR_BEFORE -> deadline.minusHours(1);
                case THREE_HOURS_BEFORE -> deadline.minusHours(3);
                case MORNING_OF_DAY -> dDate.atTime(ReminderPlanner.MORNING);
                case ONE_DAY_BEFORE -> dDate.minusDays(1).atTime(ReminderPlanner.MORNING);
                case AUTO -> new Automatic().times(deadline, timed, now).first();   // not reached: AUTO uses Automatic
            };
            return new Times(at, null);
        }
    }
}

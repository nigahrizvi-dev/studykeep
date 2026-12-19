package com.studykeep.service.reminder;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds deadlines written in plain text, e.g.
 *   "submit by Friday", "essay due 25/12 at 5pm", "report on 3 March", "quiz tomorrow 9am",
 *   "deadline: 2026-12-20", "in 3 days", "submit in 30 mins", "in 2 hours", "by end of week".
 * Returns the earliest-written deadline that is still in the future, and whether it has an explicit time.
 * If no time is written, the deadline is 23:59 on that day (the reminder rules then use the morning).
 */
public final class DeadlineParser {
    private DeadlineParser() {}

    /** A deadline and whether the student actually wrote a time for it (false = date only). */
    public record Found(LocalDateTime when, boolean hasTime) {}

    /** exact != null for relative times like "in 30 mins", which are not tied to a date. */
    private record Cand(int start, int end, LocalDate date, LocalTime defaultTime, LocalDateTime exact) {}

    private static final int CI = Pattern.CASE_INSENSITIVE;
    private static final String MONTHS =
            "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?";

    // group 1 = whole phrase, group 2 = number (for "in N ..."), group 3 = unit
    private static final Pattern REL = Pattern.compile(
            "\\b(today|tonight|tomorrow|next\\s+week|end\\s+of\\s+(?:the\\s+)?week"
                    + "|in\\s+(\\d{1,3})\\s*(minutes?|mins?|hours?|hrs?|days?|weeks?))\\b", CI);
    private static final Pattern WEEKDAY = Pattern.compile(
            "\\b(next\\s+|this\\s+|coming\\s+)?(mon(?:day)?|tue(?:s(?:day)?)?|wed(?:nesday)?|thu(?:r(?:s(?:day)?)?)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)\\b", CI);
    private static final Pattern ISO = Pattern.compile("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b");
    private static final Pattern SLASH = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b");
    private static final Pattern DOT = Pattern.compile("\\b(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})\\b");
    private static final Pattern DAY_MONTH = Pattern.compile(
            "\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?(" + MONTHS + ")\\b(?:,?\\s+(\\d{4}))?", CI);
    private static final Pattern MONTH_DAY = Pattern.compile(
            "\\b(" + MONTHS + ")\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?:,?\\s+(\\d{4}))?", CI);

    /** "by", "due", "on", ... directly before the date (optionally with a time in between, "by 5pm on Friday"). */
    private static final Pattern KEYWORD_TAIL = Pattern.compile(
            "\\b(?:by|due|on|before|until|till|deadline|submit|submission|submitted)\\b[\\s:,\\-]*"
                    + "(?:\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)\\s*(?:on\\s+)?)?$", CI);

    private static final String TIME =
            "(?:(\\d{1,2})(?::(\\d{2}))?\\s*([ap])\\.?m\\b\\.?|(\\d{1,2}):(\\d{2}))";
    private static final Pattern TIME_AFTER = Pattern.compile("^[\\s,@\\-]*(?:(?:at|by)\\s+)?" + TIME, CI);
    private static final Pattern TIME_BEFORE = Pattern.compile(TIME + "\\s*(?:on\\s+|,\\s*)?$", CI);

    public static Optional<Found> find(String text, LocalDateTime now) {
        if (text == null || text.isBlank()) return Optional.empty();
        LocalDate today = now.toLocalDate();
        List<Cand> cands = new ArrayList<>();

        Matcher m = REL.matcher(text);
        while (m.find()) {
            String w = m.group(1).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            LocalDate d;
            LocalTime def = LocalTime.of(23, 59);
            if (m.group(2) != null) {                                   // "in N mins / hours / days / weeks"
                int n = Integer.parseInt(m.group(2));
                String unit = m.group(3).toLowerCase(Locale.ROOT);
                if (unit.startsWith("min")) {
                    cands.add(new Cand(m.start(), m.end(), null, null, now.plusMinutes(n)));
                    continue;
                }
                if (unit.startsWith("h")) {
                    cands.add(new Cand(m.start(), m.end(), null, null, now.plusHours(n)));
                    continue;
                }
                d = today.plusDays(unit.startsWith("week") ? n * 7L : n);
            } else if (w.equals("tomorrow")) {
                d = today.plusDays(1);
            } else if (w.equals("next week")) {
                d = today.plusDays(7);
            } else if (w.startsWith("end of")) {                        // "end of week" = Friday
                d = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY));
            } else {
                d = today;
                if (w.equals("tonight")) def = LocalTime.of(21, 0);
            }
            cands.add(new Cand(m.start(), m.end(), d, def, null));
        }

        m = WEEKDAY.matcher(text);
        while (m.find()) {
            if (!keywordBefore(text, m.start())) continue;
            DayOfWeek target = switch (m.group(2).toLowerCase(Locale.ROOT).substring(0, 3)) {
                case "mon" -> DayOfWeek.MONDAY;
                case "tue" -> DayOfWeek.TUESDAY;
                case "wed" -> DayOfWeek.WEDNESDAY;
                case "thu" -> DayOfWeek.THURSDAY;
                case "fri" -> DayOfWeek.FRIDAY;
                case "sat" -> DayOfWeek.SATURDAY;
                default -> DayOfWeek.SUNDAY;
            };
            int delta = (target.getValue() - today.getDayOfWeek().getValue() + 7) % 7;
            boolean next = m.group(1) != null && m.group(1).trim().equalsIgnoreCase("next");
            if (next && delta == 0) delta = 7;
            cands.add(new Cand(m.start(), m.end(), today.plusDays(delta), LocalTime.of(23, 59), null));
        }

        m = ISO.matcher(text);
        while (m.find()) addDate(cands, m, resolve(num(m, 3), num(m, 2), num(m, 1), today));
        m = SLASH.matcher(text);
        while (m.find()) {
            boolean hasYear = m.group(3) != null;
            if (!hasYear && !keywordBefore(text, m.start())) continue;   // avoid "1/2 cup"
            addDate(cands, m, resolve(num(m, 1), num(m, 2), hasYear ? num(m, 3) : null, today));
        }
        m = DOT.matcher(text);
        while (m.find()) addDate(cands, m, resolve(num(m, 1), num(m, 2), num(m, 3), today));
        m = DAY_MONTH.matcher(text);
        while (m.find()) {
            addDate(cands, m, resolve(num(m, 1), monthNumber(m.group(2)), m.group(3) == null ? null : num(m, 3), today));
        }
        m = MONTH_DAY.matcher(text);
        while (m.find()) {
            addDate(cands, m, resolve(num(m, 2), monthNumber(m.group(1)), m.group(3) == null ? null : num(m, 3), today));
        }

        cands.sort(Comparator.comparingInt(Cand::start));
        for (Cand c : cands) {
            if (c.exact() != null) {
                if (c.exact().isAfter(now)) return Optional.of(new Found(c.exact(), true));
                continue;
            }
            LocalTime t = timeNear(text, c.start(), c.end());
            LocalDateTime dt = c.date().atTime(t != null ? t : c.defaultTime());
            if (dt.isAfter(now)) return Optional.of(new Found(dt, t != null));
        }
        return Optional.empty();
    }

    private static void addDate(List<Cand> list, Matcher m, LocalDate d) {
        if (d != null) list.add(new Cand(m.start(), m.end(), d, LocalTime.of(23, 59), null));
    }

    private static Integer num(Matcher m, int g) {
        return Integer.valueOf(m.group(g));
    }

    private static int monthNumber(String name) {
        String s = name.toLowerCase(Locale.ROOT).substring(0, 3);
        return List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(s) + 1;
    }

    /** Builds a date; with no year it picks this year, or next year if the date has already passed. */
    private static LocalDate resolve(Integer day, Integer month, Integer year, LocalDate today) {
        try {
            if (year != null) return LocalDate.of(year < 100 ? 2000 + year : year, month, day);
            LocalDate d = LocalDate.of(today.getYear(), month, day);
            if (d.isBefore(today)) {
                d = d.plusYears(1);
                if (d.isAfter(today.plusDays(200))) return null;   // an old date, not a deadline
            }
            return d;
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static boolean keywordBefore(String text, int start) {
        String prefix = text.substring(Math.max(0, start - 30), start);
        return KEYWORD_TAIL.matcher(prefix).find();
    }

    private static LocalTime timeNear(String text, int start, int end) {
        Matcher m = TIME_AFTER.matcher(text.substring(end, Math.min(text.length(), end + 25)));
        if (m.find()) {
            LocalTime t = toTime(m);
            if (t != null) return t;
        }
        m = TIME_BEFORE.matcher(text.substring(Math.max(0, start - 25), start));
        if (m.find()) return toTime(m);
        return null;
    }

    private static LocalTime toTime(Matcher m) {
        int h, min;
        if (m.group(1) != null) {                       // 5pm, 5:30 pm
            h = Integer.parseInt(m.group(1));
            min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            if (h < 1 || h > 12 || min > 59) return null;
            h = h % 12 + (Character.toLowerCase(m.group(3).charAt(0)) == 'p' ? 12 : 0);
        } else {                                        // 17:30
            h = Integer.parseInt(m.group(4));
            min = Integer.parseInt(m.group(5));
            if (h > 23 || min > 59) return null;
        }
        return LocalTime.of(h, min);
    }
}

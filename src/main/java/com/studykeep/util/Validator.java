package com.studykeep.util;

import com.studykeep.exception.ValidationException;

import java.util.regex.Pattern;

/** Input checks. Each one throws a ValidationException with a message for the user. */
public final class Validator {
    private Validator() {}

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    private static final Pattern CODE = Pattern.compile("^\\d{6,10}$");

    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX = 72;   // Supabase Auth (bcrypt) ignores anything longer

    public static String required(String value, String field) {
        if (value == null || value.isBlank()) throw new ValidationException(field + " is required.");
        return value.trim();
    }

    public static String maxLength(String value, int max, String field) {
        if (value != null && value.length() > max)
            throw new ValidationException(field + " can be at most " + max + " characters.");
        return value;
    }

    public static String email(String value) {
        String v = required(value, "Email").toLowerCase();
        if (v.length() > 254 || !EMAIL.matcher(v).matches())
            throw new ValidationException("Please enter a real email address, like name@university.edu.");
        return v;
    }

    public static String password(String value) {
        if (value == null || value.length() < PASSWORD_MIN)
            throw new ValidationException("The password must be at least " + PASSWORD_MIN + " characters.");
        if (value.length() > PASSWORD_MAX) throw new ValidationException("The password is too long.");
        return value;
    }

    public static String code(String value) {
        String v = value == null ? "" : value.replaceAll("\\s", "");
        if (!CODE.matcher(v).matches()) throw new ValidationException("Type the code from the email (numbers only).");
        return v;
    }
}

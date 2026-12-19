package com.studykeep.ui;

import javafx.util.StringConverter;

import java.util.function.Function;

/** Readable names in drop-downs: new EnumConverter<>(ReminderChoice.class, ReminderChoice::getLabel). */
public class EnumConverter<E extends Enum<E>> extends StringConverter<E> {
    private final Class<E> type;
    private final Function<E, String> label;

    public EnumConverter(Class<E> type, Function<E, String> label) {
        this.type = type;
        this.label = label;
    }

    @Override
    public String toString(E value) {
        return value == null ? "" : label.apply(value);
    }

    @Override
    public E fromString(String text) {
        for (E e : type.getEnumConstants()) if (label.apply(e).equals(text)) return e;
        return null;
    }
}

package com.studykeep.util;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** The two JSON shapes the app uses, and safe file writing. */
public final class Json {
    private Json() {}

    /** Files on this computer (camelCase, readable). */
    public static final Gson FILE = new GsonBuilder().setPrettyPrinting().create();

    /** Supabase (snake_case, the same names as the database columns: categoryId -> category_id). */
    public static final Gson DB = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();

    /** Plain Gson for Supabase Auth bodies, which we build by hand. */
    public static final Gson PLAIN = new Gson();

    public static <T> T readFile(Path path, Class<T> type) throws IOException {
        try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return FILE.fromJson(r, type);
        }
    }

    /** Writes to a temp file first, then moves it into place, so a crash never leaves half a file. */
    public static void writeFile(Path path, Object value) throws IOException {
        Path dir = path.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Path tmp = dir.resolve(path.getFileName() + ".tmp");
        Files.writeString(tmp, FILE.toJson(value), StandardCharsets.UTF_8);
        try {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

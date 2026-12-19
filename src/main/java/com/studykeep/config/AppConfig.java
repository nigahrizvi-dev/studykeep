package com.studykeep.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Properties;

/** Reads supabase.properties once, and knows where StudyKeep keeps its files on this computer. */
public final class AppConfig {

    private static final AppConfig INSTANCE = new AppConfig();

    private final String supabaseUrl;
    private final String anonKey;
    private final int timeoutSeconds;
    private final Path dataDir = Path.of(System.getProperty("user.home"), ".studykeep");

    private AppConfig() {
        Properties p = new Properties();
        try (InputStream in = AppConfig.class.getResourceAsStream("/supabase.properties")) {
            if (in != null) p.load(in);
        } catch (IOException ignored) {
            // isConfigured() reports the problem
        }
        String url = p.getProperty("supabase.url", "").trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        supabaseUrl = url;
        anonKey = p.getProperty("supabase.anonKey", "").trim();
        int t;
        try {
            t = Integer.parseInt(p.getProperty("http.timeoutSeconds", "10").trim());
        } catch (NumberFormatException e) {
            t = 10;
        }
        timeoutSeconds = Math.max(3, t);
    }

    public static AppConfig get() { return INSTANCE; }

    public String supabaseUrl() { return supabaseUrl; }
    public String anonKey() { return anonKey; }
    public int timeoutSeconds() { return timeoutSeconds; }

    /** ~/.studykeep : the saved sign-in, each account's offline notes, and the logs. */
    public Path dataDir() { return dataDir; }

    /**
     * False while supabase.properties still has the placeholder values.
     * http:// is only accepted for a local Supabase on this computer (supabase start, port 54321).
     */
    public boolean isConfigured() {
        boolean urlOk = supabaseUrl.startsWith("https://")
                || supabaseUrl.startsWith("http://127.0.0.1") || supabaseUrl.startsWith("http://localhost");
        return urlOk && !supabaseUrl.contains("YOUR-PROJECT") && !anonKey.isEmpty() && !anonKey.startsWith("YOUR-");
    }
}

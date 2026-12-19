package com.studykeep.util;

import com.studykeep.config.AppConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.*;

/** Full error details go to ~/.studykeep/logs/studykeep.log (the user only sees a calm message). */
public final class AppLog {
    private AppLog() {}

    private static final Logger LOG = Logger.getLogger("studykeep");
    private static boolean ready;

    public static synchronized void init() {
        if (ready) return;
        ready = true;
        try {
            Path dir = AppConfig.get().dataDir().resolve("logs");
            Files.createDirectories(dir);
            FileHandler fh = new FileHandler(dir.resolve("studykeep.%g.log").toString(), 1_000_000, 3, true);
            fh.setFormatter(new SimpleFormatter());
            LOG.addHandler(fh);
        } catch (IOException e) {
            System.err.println("Could not open the log file: " + e.getMessage());
        }
    }

    public static void info(String msg) { LOG.info(msg); }
    public static void warn(String msg) { LOG.warning(msg); }
    public static void error(String msg, Throwable t) { LOG.log(Level.SEVERE, msg, t); }
}

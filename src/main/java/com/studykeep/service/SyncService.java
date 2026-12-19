package com.studykeep.service;

import com.studykeep.dao.ProfileDao;
import com.studykeep.dao.SyncDao;
import com.studykeep.exception.AppException;
import com.studykeep.exception.NetworkException;
import com.studykeep.exception.SessionExpiredException;
import com.studykeep.model.SyncBatch;
import com.studykeep.model.SyncResult;
import com.studykeep.util.AppLog;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/**
 * Background sync for the signed-in student. Runs at start, after every change, and every 10 seconds.
 * If Supabase cannot be reached the changes stay on this computer and go out when the connection is back.
 * If the sign-in has expired, sync stops and onSignedOut is called once.
 */
public class SyncService {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm:ss a", Locale.ENGLISH);

    private final NoteService notes;
    private final SyncDao syncDao;
    private final ProfileDao profileDao;
    private final BiConsumer<Boolean, String> status;     // (online?, message)
    private final Runnable onSignedOut;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "sync");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean stopped;

    public SyncService(NoteService notes, SyncDao syncDao, ProfileDao profileDao,
                       BiConsumer<Boolean, String> status, Runnable onSignedOut) {
        this.notes = notes;
        this.syncDao = syncDao;
        this.profileDao = profileDao;
        this.status = status;
        this.onSignedOut = onSignedOut;
    }

    public void start() {
        executor.scheduleWithFixedDelay(this::syncNow, 0, 10, TimeUnit.SECONDS);
    }

    public void requestSync() {
        if (!stopped) {
            try {
                executor.execute(this::syncNow);
            } catch (RuntimeException ignored) {
                // stopped meanwhile
            }
        }
    }

    public void stop() {
        stopped = true;
        executor.shutdownNow();
    }

    private void syncNow() {
        if (stopped) return;
        try {
            SyncBatch batch = notes.buildBatch();
            SyncResult result = syncDao.sync(batch);
            notes.applyResult(batch, result);
            if (notes.themeDirty()) {
                String theme = notes.theme();
                profileDao.saveMyTheme(theme);
                notes.themeSaved(theme);
            }
            status.accept(true, "Synced " + LocalTime.now().format(CLOCK));
        } catch (SessionExpiredException e) {
            if (stopped) return;
            stopped = true;
            executor.shutdown();
            status.accept(false, "Sign in again");
            onSignedOut.run();
        } catch (NetworkException e) {
            offline();
        } catch (AppException e) {
            AppLog.warn("Sync failed: " + e.getMessage());
            offline();
        } catch (RuntimeException e) {
            AppLog.error("Sync failed", e);
            offline();
        }
    }

    private void offline() {
        if (stopped) return;
        int n = notes.unsyncedCount();
        status.accept(false, n == 0 ? "Offline" : "Offline · " + n + " unsynced");
    }
}

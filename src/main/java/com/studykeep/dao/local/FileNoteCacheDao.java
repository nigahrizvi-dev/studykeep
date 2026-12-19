package com.studykeep.dao.local;

import com.studykeep.dao.NoteCache;
import com.studykeep.dao.NoteCacheDao;
import com.studykeep.util.AppLog;
import com.studykeep.util.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Keeps the offline copy in ~/.studykeep/users/&lt;account id&gt;.json. */
public class FileNoteCacheDao implements NoteCacheDao {

    private final Path file;

    public FileNoteCacheDao(Path file) {
        this.file = file;
    }

    @Override
    public NoteCache load() {
        if (Files.exists(file)) {
            try {
                NoteCache c = Json.readFile(file, NoteCache.class);
                if (c != null) {
                    c.normalize();
                    return c;
                }
            } catch (Exception e) {
                // keep the unreadable file so nothing is lost, then start fresh (Supabase still has the notes)
                AppLog.error("Offline notes file could not be read: " + file, e);
                try {
                    Files.copy(file, file.resolveSibling(file.getFileName() + ".corrupt." + System.currentTimeMillis()),
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) { }
            }
        }
        NoteCache c = new NoteCache();
        c.normalize();
        return c;
    }

    @Override
    public void save(NoteCache cache) {
        try {
            Json.writeFile(file, cache);
        } catch (IOException e) {
            AppLog.error("Could not save notes on this computer", e);
        }
    }
}

package com.studykeep.dao;

/** The offline copy of one student's notes on this computer. Notes are always saved here first. */
public interface NoteCacheDao {
    NoteCache load();

    void save(NoteCache cache);
}

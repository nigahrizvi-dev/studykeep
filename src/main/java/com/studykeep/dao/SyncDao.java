package com.studykeep.dao;

import com.studykeep.model.SyncBatch;
import com.studykeep.model.SyncResult;

/** Sends local changes to the shared copy and gets back everything newer. */
public interface SyncDao {
    SyncResult sync(SyncBatch batch);
}

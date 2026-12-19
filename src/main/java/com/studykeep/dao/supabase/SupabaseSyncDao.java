package com.studykeep.dao.supabase;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.studykeep.api.SupabaseClient;
import com.studykeep.dao.SyncDao;
import com.studykeep.exception.ServerException;
import com.studykeep.model.SyncBatch;
import com.studykeep.model.SyncResult;
import com.studykeep.util.Json;

/** Calls sync_changes(p_since, p_notes, p_categories) in database/02_security_and_functions.sql. */
public class SupabaseSyncDao implements SyncDao {

    private final SupabaseClient api = SupabaseClient.get();

    @Override
    public SyncResult sync(SyncBatch batch) {
        JsonObject p = new JsonObject();
        p.addProperty("p_since", batch.getSince());
        p.add("p_notes", Json.DB.toJsonTree(batch.getNotes()));          // categoryId -> category_id, ...
        p.add("p_categories", Json.DB.toJsonTree(batch.getCategories()));
        JsonElement answer = api.rpc("sync_changes", p);
        SyncResult r = answer != null && answer.isJsonObject() ? Json.DB.fromJson(answer, SyncResult.class) : null;
        if (r == null) throw new ServerException("Supabase sent an unexpected reply to the sync.");
        return r;
    }
}

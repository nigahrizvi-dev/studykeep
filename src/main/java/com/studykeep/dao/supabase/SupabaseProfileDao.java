package com.studykeep.dao.supabase;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.studykeep.api.SupabaseClient;
import com.studykeep.dao.ProfileDao;
import com.studykeep.exception.ServerException;
import com.studykeep.model.User;
import com.studykeep.model.UserFactory;

/** Calls get_my_profile() and set_my_theme(p_theme). */
public class SupabaseProfileDao implements ProfileDao {

    private final SupabaseClient api = SupabaseClient.get();

    @Override
    public User findMe() {
        JsonObject o = profile();
        return UserFactory.create(s(o, "role"), s(o, "id"), s(o, "full_name"), s(o, "email"), s(o, "status"));
    }

    @Override
    public String findMyTheme() {
        return s(profile(), "theme");
    }

    @Override
    public void saveMyTheme(String theme) {
        JsonObject p = new JsonObject();
        p.addProperty("p_theme", theme);
        api.rpc("set_my_theme", p);
    }

    private JsonObject profile() {
        JsonElement e = api.rpc("get_my_profile", new JsonObject());
        if (e == null || !e.isJsonObject()) throw new ServerException("Your profile could not be loaded.");
        return e.getAsJsonObject();
    }

    private static String s(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }
}

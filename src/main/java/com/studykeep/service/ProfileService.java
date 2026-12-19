package com.studykeep.service;

import com.studykeep.dao.ProfileDao;
import com.studykeep.dao.supabase.SupabaseProfileDao;
import com.studykeep.model.Role;
import com.studykeep.model.User;
import com.studykeep.security.Session;

/** The signed-in student's profile: name, status and colour theme. */
public class ProfileService {

    private final ProfileDao dao;

    public ProfileService() { this(new SupabaseProfileDao()); }

    public ProfileService(ProfileDao dao) { this.dao = dao; }

    /** Loads the profile from the database and refreshes the saved sign-in with it. */
    public User refreshMe() {
        Guard.requireRole(Role.STUDENT);
        User me = dao.findMe();
        Session.update(me);
        return me;
    }

    public String myTheme() {
        Guard.requireRole(Role.STUDENT);
        return dao.findMyTheme();
    }

    public void saveMyTheme(String theme) {
        Guard.requireRole(Role.STUDENT);
        dao.saveMyTheme(theme);
    }
}

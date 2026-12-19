package com.studykeep.dao;

import com.studykeep.model.User;

/** The signed-in student's own profile. */
public interface ProfileDao {
    /** Who am I, according to the database. */
    User findMe();

    /** The saved colour theme name (e.g. "LAVENDER"). */
    String findMyTheme();

    void saveMyTheme(String theme);
}

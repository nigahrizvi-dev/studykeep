package com.studykeep.service;

import com.studykeep.exception.BusinessRuleException;
import com.studykeep.exception.SessionExpiredException;
import com.studykeep.model.AccountStatus;
import com.studykeep.model.Role;
import com.studykeep.model.User;
import com.studykeep.security.Session;

/**
 * A fast, clear message when the wrong person tries something. The database checks again in every
 * function (app_private.require_role), so this is for a friendly message, not the real lock.
 */
public final class Guard {
    private Guard() {}

    public static User requireRole(Role... roles) {
        User u = Session.currentUser();
        if (u == null) throw new SessionExpiredException("Please sign in again.");
        if (u.getStatus() != AccountStatus.ACTIVE)
            throw new BusinessRuleException("This account is blocked. Please contact your administrator.");
        for (Role r : roles) if (u.getRole() == r) return u;
        throw new BusinessRuleException("You do not have permission to do this.");
    }
}

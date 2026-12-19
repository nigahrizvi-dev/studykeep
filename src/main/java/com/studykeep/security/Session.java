package com.studykeep.security;

import com.studykeep.api.AuthTokens;
import com.studykeep.api.SupabaseClient;
import com.studykeep.config.AppConfig;
import com.studykeep.model.AccountStatus;
import com.studykeep.model.Role;
import com.studykeep.model.User;
import com.studykeep.model.UserFactory;
import com.studykeep.util.AppLog;
import com.studykeep.util.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Who is signed in on this computer. The sign-in (tokens, not the password) is saved in
 * ~/.studykeep/session.json, so StudyKeep opens without asking again, even offline.
 */
public final class Session {
    private Session() {}

    private static volatile User currentUser;

    /** The file shape. Passwords are never stored. */
    private static final class Saved {
        String userId, email, fullName, role, status, accessToken, refreshToken;
        long expiresAt;
    }

    public static User currentUser() { return currentUser; }

    public static boolean isSignedIn() { return currentUser != null; }

    /** After a successful sign-in: remembers the user and saves the sign-in to disk. */
    public static void start(User user) {
        currentUser = user;
        SupabaseClient.get().onTokensChanged(t -> save());
        save();
    }

    /** Replaces the user details (e.g. after the profile was loaded) without touching the tokens. */
    public static void update(User user) {
        if (currentUser != null && user != null && currentUser.getId().equals(user.getId())) {
            currentUser = user;
            save();
        }
    }

    /** At start-up: loads the saved sign-in, if there is one. */
    public static boolean restore() {
        Path f = file();
        if (!Files.exists(f)) return false;
        try {
            Saved s = Json.readFile(f, Saved.class);
            if (s == null || isBlank(s.userId) || isBlank(s.refreshToken)) return false;
            SupabaseClient.get().setTokens(new AuthTokens(s.accessToken, s.refreshToken, s.expiresAt,
                    s.userId, s.email, s.fullName));
            currentUser = UserFactory.create(s.role, s.userId, s.fullName, s.email, s.status);
            SupabaseClient.get().onTokensChanged(t -> save());
            return true;
        } catch (Exception e) {
            AppLog.warn("Saved sign-in could not be read: " + e.getMessage());
            return false;
        }
    }

    /** Forgets the sign-in on this computer. The student's offline notes file stays. */
    public static void clear() {
        currentUser = null;
        SupabaseClient.get().onTokensChanged(null);
        SupabaseClient.get().clearTokens();
        try {
            Files.deleteIfExists(file());
        } catch (IOException ignored) { }
    }

    private static synchronized void save() {
        User u = currentUser;
        AuthTokens t = SupabaseClient.get().tokens();
        if (u == null || t == null) return;
        Saved s = new Saved();
        s.userId = u.getId();
        s.email = u.getEmail();
        s.fullName = u.getFullName();
        s.role = u.getRole().name();
        s.status = u.getStatus().name();
        s.accessToken = t.getAccessToken();
        s.refreshToken = t.getRefreshToken();
        s.expiresAt = t.getExpiresAt();
        try {
            Json.writeFile(file(), s);
        } catch (IOException e) {
            AppLog.warn("Could not save the sign-in: " + e.getMessage());
        }
    }

    /** True if the signed-in user has this role. */
    public static boolean hasRole(Role role) {
        User u = currentUser;
        return u != null && u.getRole() == role && u.getStatus() == AccountStatus.ACTIVE;
    }

    private static Path file() { return AppConfig.get().dataDir().resolve("session.json"); }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}

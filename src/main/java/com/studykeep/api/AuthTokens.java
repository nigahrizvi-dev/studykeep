package com.studykeep.api;

/**
 * A Supabase sign-in: the short-lived access token (sent with every call), the refresh token
 * (used to get a new access token), and who it belongs to. Immutable.
 */
public final class AuthTokens {
    private final String accessToken;
    private final String refreshToken;
    private final long expiresAt;        // epoch seconds
    private final String userId;
    private final String email;
    private final String fullName;

    public AuthTokens(String accessToken, String refreshToken, long expiresAt,
                      String userId, String email, String fullName) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.expiresAt = expiresAt;
        this.userId = userId;
        this.email = email == null ? "" : email;
        this.fullName = fullName == null ? "" : fullName;
    }

    public String getAccessToken() { return accessToken; }
    public String getRefreshToken() { return refreshToken; }
    public long getExpiresAt() { return expiresAt; }
    public String getUserId() { return userId; }
    public String getEmail() { return email; }
    public String getFullName() { return fullName; }

    /** True if the access token runs out within the next minute. */
    public boolean expiresSoon() {
        return expiresAt - 60 <= System.currentTimeMillis() / 1000;
    }
}

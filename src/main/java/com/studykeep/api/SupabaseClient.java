package com.studykeep.api;

import com.google.gson.*;
import com.studykeep.config.AppConfig;
import com.studykeep.exception.*;
import com.studykeep.util.AppLog;
import com.studykeep.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * The ONLY class that uses the internet (Singleton).
 * Supabase Auth (/auth/v1): sign up, email codes, log in, token refresh, password reset, log out.
 * Database (/rest/v1/rpc): calls the SQL functions from database/02_security_and_functions.sql.
 * Every HTTP or network failure becomes one of the app's own exceptions, so no screen ever sees an HTTP code.
 */
public final class SupabaseClient {

    private static final SupabaseClient INSTANCE = new SupabaseClient();

    private final AppConfig config = AppConfig.get();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private volatile AuthTokens tokens;
    private volatile Consumer<AuthTokens> tokenListener = t -> { };

    private SupabaseClient() {}

    public static SupabaseClient get() { return INSTANCE; }

    // =====================================================================
    // Tokens
    // =====================================================================
    public AuthTokens tokens() { return tokens; }

    /** Used when a saved sign-in is loaded from disk. */
    public void setTokens(AuthTokens t) { tokens = t; }

    public void clearTokens() { tokens = null; }

    /** Called every time the tokens change (sign-in, refresh), so the Session can save them. */
    public void onTokensChanged(Consumer<AuthTokens> listener) {
        tokenListener = listener == null ? t -> { } : listener;
    }

    private void store(AuthTokens t) {
        tokens = t;
        tokenListener.accept(t);
    }

    // =====================================================================
    // Auth (/auth/v1)
    // =====================================================================

    /**
     * Creates the account. With "Confirm email" on (StudyKeep's setting), Supabase emails a code and
     * returns no sign-in yet: the result is null and the app asks for the code. With it off, the result
     * is the new sign-in.
     */
    public AuthTokens signUp(String email, String password, String fullName) {
        JsonObject body = new JsonObject();
        body.addProperty("email", email);
        body.addProperty("password", password);
        JsonObject data = new JsonObject();
        data.addProperty("full_name", fullName);
        body.add("data", data);
        JsonObject o = auth("POST", "/auth/v1/signup", body, null).getAsJsonObject();
        if (o.has("access_token")) {
            AuthTokens t = parseSession(o);
            store(t);
            return t;
        }
        return null;
    }

    /** Checks the code from the sign-up email. On success the student is signed in. */
    public AuthTokens verifySignUpCode(String email, String code) {
        return verify(email, code, "email");
    }

    /** Checks the code from the password-reset email. On success the student is signed in (to change the password). */
    public AuthTokens verifyRecoveryCode(String email, String code) {
        return verify(email, code, "recovery");
    }

    private AuthTokens verify(String email, String code, String type) {
        JsonObject body = new JsonObject();
        body.addProperty("email", email);
        body.addProperty("token", code);
        body.addProperty("type", type);
        AuthTokens t = parseSession(auth("POST", "/auth/v1/verify", body, null).getAsJsonObject());
        store(t);
        return t;
    }

    /** Sends a new sign-up code. */
    public void resendSignUpCode(String email) {
        JsonObject body = new JsonObject();
        body.addProperty("type", "signup");
        body.addProperty("email", email);
        auth("POST", "/auth/v1/resend", body, null);
    }

    public AuthTokens signIn(String email, String password) {
        JsonObject body = new JsonObject();
        body.addProperty("email", email);
        body.addProperty("password", password);
        AuthTokens t = parseSession(auth("POST", "/auth/v1/token?grant_type=password", body, null).getAsJsonObject());
        store(t);
        return t;
    }

    /** Gets a new access token with the refresh token. */
    public AuthTokens refresh() {
        return refresh(tokens);
    }

    /**
     * One refresh at a time. "used" is the sign-in the caller had: if another thread already replaced it,
     * the new one is returned instead of refreshing twice (Supabase refresh tokens work only once).
     */
    private synchronized AuthTokens refresh(AuthTokens used) {
        AuthTokens cur = tokens;
        if (cur == null) throw new SessionExpiredException("Please sign in again.");
        if (cur != used) return cur;
        JsonObject body = new JsonObject();
        body.addProperty("refresh_token", cur.getRefreshToken());
        try {
            AuthTokens t = parseSession(auth("POST", "/auth/v1/token?grant_type=refresh_token", body, null)
                    .getAsJsonObject());
            store(t);
            return t;
        } catch (BusinessRuleException | ValidationException e) {
            // the refresh token was refused: signed out elsewhere, password changed, or too old
            throw new SessionExpiredException("Your sign-in has expired. Please sign in again.", e);
        }
    }

    /** Emails a password-reset code. Supabase answers the same whether or not the email has an account. */
    public void sendPasswordReset(String email) {
        JsonObject body = new JsonObject();
        body.addProperty("email", email);
        auth("POST", "/auth/v1/recover", body, null);
    }

    /** Changes the password of the signed-in user. */
    public void updatePassword(String newPassword) {
        JsonObject body = new JsonObject();
        body.addProperty("password", newPassword);
        auth("PUT", "/auth/v1/user", body, freshTokens().getAccessToken());
    }

    /**
     * Ends the sign-in on Supabase. everywhere = true ends every sign-in of this account (used after a
     * password reset). Best effort: an offline computer just forgets its tokens.
     */
    public void signOut(boolean everywhere) {
        AuthTokens t = tokens;
        tokens = null;
        if (t == null) return;
        try {
            auth("POST", "/auth/v1/logout" + (everywhere ? "?scope=global" : ""), new JsonObject(), t.getAccessToken());
        } catch (AppException e) {
            AppLog.warn("Sign-out on the server did not finish: " + e.getMessage());
        }
    }

    // =====================================================================
    // Database functions (/rest/v1/rpc)
    // =====================================================================

    /** Calls a SQL function and returns its JSON answer (JsonNull for VOID functions). */
    public JsonElement rpc(String function, JsonObject params) {
        AuthTokens used = freshTokens();
        HttpResponse<String> resp = send("POST", "/rest/v1/rpc/" + function, params, used.getAccessToken());
        if (resp.statusCode() == 401) {               // token ran out between the check and the call: once more
            resp = send("POST", "/rest/v1/rpc/" + function, params, refresh(used).getAccessToken());
        }
        if (resp.statusCode() / 100 == 2) {
            String b = resp.body();
            return b == null || b.isBlank() ? JsonNull.INSTANCE : JsonParser.parseString(b);
        }
        throw restError(resp, function);
    }

    /** Calls a SQL function that returns a list. */
    public JsonArray rpcList(String function, JsonObject params) {
        JsonElement e = rpc(function, params);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    private AuthTokens freshTokens() {
        AuthTokens t = tokens;
        if (t == null) throw new SessionExpiredException("Please sign in again.");
        return t.expiresSoon() ? refresh(t) : t;
    }

    // =====================================================================
    // HTTP
    // =====================================================================
    private JsonElement auth(String method, String path, JsonObject body, String token) {
        HttpResponse<String> resp = send(method, path, body, token);
        if (resp.statusCode() / 100 == 2) {
            String b = resp.body();
            return b == null || b.isBlank() ? new JsonObject() : JsonParser.parseString(b);
        }
        throw authError(resp);
    }

    private HttpResponse<String> send(String method, String path, JsonObject body, String bearer) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(config.supabaseUrl() + path))
                .timeout(Duration.ofSeconds(config.timeoutSeconds()))
                .header("apikey", config.anonKey())
                .header("Authorization", "Bearer " + (bearer != null ? bearer : config.anonKey()))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(Json.PLAIN.toJson(body == null ? new JsonObject() : body)));
        try {
            return http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new NetworkException("You seem to be offline. StudyKeep could not reach the server.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NetworkException("Cancelled.", e);
        } catch (IllegalArgumentException e) {
            throw new ServerException("The Supabase address in supabase.properties is not valid.", e);
        }
    }

    private static AuthTokens parseSession(JsonObject o) {
        if (!o.has("access_token") || !o.has("refresh_token"))
            throw new ServerException("Supabase sent an unexpected reply.");
        JsonObject user = o.has("user") && o.get("user").isJsonObject() ? o.getAsJsonObject("user") : new JsonObject();
        String name = "";
        if (user.has("user_metadata") && user.get("user_metadata").isJsonObject()) {
            JsonObject md = user.getAsJsonObject("user_metadata");
            if (md.has("full_name") && !md.get("full_name").isJsonNull()) name = md.get("full_name").getAsString();
        }
        long expiresAt = o.has("expires_at") ? o.get("expires_at").getAsLong()
                : System.currentTimeMillis() / 1000 + (o.has("expires_in") ? o.get("expires_in").getAsLong() : 3600);
        return new AuthTokens(o.get("access_token").getAsString(), o.get("refresh_token").getAsString(), expiresAt,
                str(user, "id"), str(user, "email"), name);
    }

    /** Supabase Auth errors -> messages a student understands. */
    private static AppException authError(HttpResponse<String> resp) {
        JsonObject o = parseObject(resp.body());
        String code = str(o, "error_code");
        if (code.isEmpty()) code = str(o, "code");
        String msg = firstNonEmpty(str(o, "msg"), str(o, "message"), str(o, "error_description"), str(o, "error"));
        String lower = msg.toLowerCase();
        int status = resp.statusCode();

        if (code.equals("invalid_credentials") || lower.contains("invalid login credentials"))
            return new BusinessRuleException("Wrong email or password.");
        if (code.equals("email_not_confirmed") || lower.contains("email not confirmed"))
            return new BusinessRuleException(EMAIL_NOT_CONFIRMED);
        if (code.equals("otp_expired") || lower.contains("token has expired") || lower.contains("otp"))
            return new BusinessRuleException("That code is wrong or has expired. Ask for a new one.");
        if (code.equals("user_already_exists") || code.equals("email_exists") || lower.contains("already registered"))
            return new BusinessRuleException("An account with this email already exists. Sign in instead.");
        if (code.equals("weak_password") || lower.contains("password should"))
            return new ValidationException(msg.isEmpty() ? "Please choose a stronger password." : msg);
        if (code.equals("same_password"))
            return new ValidationException("The new password must be different from the old one.");
        if (code.startsWith("over_") || status == 429)
            return new BusinessRuleException("Too many tries. Please wait a few minutes and try again.");
        if (code.equals("refresh_token_not_found") || code.equals("refresh_token_already_used")
                || code.equals("session_not_found") || code.equals("bad_jwt") || status == 401 || status == 403)
            return new SessionExpiredException("Your sign-in has expired. Please sign in again.");
        if (status >= 500) {
            AppLog.warn("Supabase Auth " + status + ": " + resp.body());
            return new ServerException("Supabase had a problem. Please try again in a minute.");
        }
        return new BusinessRuleException(msg.isEmpty() ? "Supabase refused the request." : msg);
    }

    /** Message used when a student signs in before typing the sign-up code. The login screen looks for it. */
    public static final String EMAIL_NOT_CONFIRMED = "Please confirm your email first. We can send you a new code.";

    /** Database errors. A RAISE EXCEPTION in SQL arrives here and is shown with its own text. */
    private static AppException restError(HttpResponse<String> resp, String function) {
        JsonObject o = parseObject(resp.body());
        String code = str(o, "code");
        String msg = str(o, "message");
        int status = resp.statusCode();

        if (code.equals("P0001")) return new BusinessRuleException(msg);              // RAISE EXCEPTION '...'
        if (code.equals("28000") || code.startsWith("PGRST3") || status == 401)
            return new SessionExpiredException(msg.isEmpty() ? "Please sign in again." : msg);
        if (code.equals("PGRST202") || code.equals("42883"))
            return new ServerException("The database is not set up: function " + function
                    + " is missing. Run the files in the database folder in Supabase.");
        if (code.startsWith("23"))                                                   // a CHECK or key was broken
            return new ValidationException("Some of the details are not allowed.");
        AppLog.warn("Supabase RPC " + function + " " + status + ": " + resp.body());
        if (status >= 500 || status == 404) return new ServerException("Supabase had a problem. Please try again in a minute.");
        return new BusinessRuleException(msg.isEmpty() ? "Supabase refused the request." : msg);
    }

    private static JsonObject parseObject(String body) {
        try {
            JsonElement e = JsonParser.parseString(body == null ? "" : body);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException e) {
            return new JsonObject();
        }
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) if (v != null && !v.isEmpty()) return v;
        return "";
    }
}

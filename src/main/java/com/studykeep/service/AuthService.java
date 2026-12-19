package com.studykeep.service;

import com.studykeep.api.AuthTokens;
import com.studykeep.api.SupabaseClient;
import com.studykeep.dao.ProfileDao;
import com.studykeep.dao.supabase.SupabaseProfileDao;
import com.studykeep.exception.NetworkException;
import com.studykeep.model.AccountStatus;
import com.studykeep.model.User;
import com.studykeep.model.UserFactory;
import com.studykeep.security.Session;
import com.studykeep.util.Validator;

/**
 * Accounts: create (with an emailed code), sign in, sign out, reset a forgotten password.
 * Each method checks the input first, then calls Supabase Auth.
 */
public class AuthService {

    private final SupabaseClient api = SupabaseClient.get();
    private final ProfileDao profiles = new SupabaseProfileDao();

    /**
     * Step 1 of creating an account. Supabase emails a code to the address; no sign-in exists yet, so the
     * result is null and the app asks for the code. (If "Confirm email" is off in Supabase, the account is
     * ready straight away and the signed-in user is returned.)
     */
    public User signUp(String fullName, String email, String password) {
        String name = Validator.maxLength(fullName == null ? "" : fullName.trim(), 80, "Your name");
        String mail = Validator.email(email);
        String pass = Validator.password(password);
        AuthTokens t = api.signUp(mail, pass, name);
        return t == null ? null : startSession(t);
    }

    /** Step 2: the code from the email. On success the account exists and the student is signed in. */
    public User verifySignUp(String email, String code) {
        return startSession(api.verifySignUpCode(Validator.email(email), Validator.code(code)));
    }

    public void resendSignUpCode(String email) {
        api.resendSignUpCode(Validator.email(email));
    }

    public User logIn(String email, String password) {
        String mail = Validator.email(email);
        if (password == null || password.isEmpty()) throw new com.studykeep.exception.ValidationException("Password is required.");
        return startSession(api.signIn(mail, password));
    }

    /** Ends the sign-in on Supabase (best effort) and on this computer. */
    public void logOut() {
        api.signOut(false);
        Session.clear();
    }

    /** Forgot password, step 1: Supabase emails a code. The reply is the same whether or not the email has an account. */
    public void sendPasswordReset(String email) {
        api.sendPasswordReset(Validator.email(email));
    }

    /**
     * Forgot password, step 2: the code from the email and the new password. Every sign-in of the account
     * ends (as before), the notes stay, and the student signs in again with the new password.
     */
    public void resetPassword(String email, String code, String newPassword) {
        String mail = Validator.email(email);
        String c = Validator.code(code);
        String pass = Validator.password(newPassword);
        api.verifyRecoveryCode(mail, c);
        try {
            api.updatePassword(pass);
        } finally {
            api.signOut(true);
            Session.clear();
        }
    }

    /** Remembers the sign-in, then asks the database who this is (role, status). Offline: uses the sign-in itself. */
    private User startSession(AuthTokens t) {
        User fromToken = UserFactory.create(null, t.getUserId(), t.getFullName(), t.getEmail(), AccountStatus.ACTIVE);
        Session.start(fromToken);
        try {
            User me = profiles.findMe();
            Session.update(me);
            return me;
        } catch (NetworkException e) {
            return fromToken;
        } catch (RuntimeException e) {
            Session.clear();             // e.g. blocked account: do not keep a half sign-in
            throw e;
        }
    }
}

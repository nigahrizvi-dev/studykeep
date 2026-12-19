package com.studykeep.exception;

/** Thrown when the sign-in has expired, go back to Login. */
public class SessionExpiredException extends AppException {
    public SessionExpiredException(String userMessage) { super(userMessage); }
    public SessionExpiredException(String userMessage, Throwable cause) { super(userMessage, cause); }

    @Override public String getTitle() { return "Please sign in again"; }
}

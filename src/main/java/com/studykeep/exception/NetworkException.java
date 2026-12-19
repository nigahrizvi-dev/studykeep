package com.studykeep.exception;

/** Thrown when no internet, or Supabase could not be reached. */
public class NetworkException extends AppException {
    public NetworkException(String userMessage) { super(userMessage); }
    public NetworkException(String userMessage, Throwable cause) { super(userMessage, cause); }

    @Override public String getTitle() { return "No connection"; }
}

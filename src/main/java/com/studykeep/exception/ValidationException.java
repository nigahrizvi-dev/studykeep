package com.studykeep.exception;

/** Thrown when the user typed something wrong. */
public class ValidationException extends AppException {
    public ValidationException(String userMessage) { super(userMessage); }
    public ValidationException(String userMessage, Throwable cause) { super(userMessage, cause); }

    @Override public String getTitle() { return "Please check what you typed"; }
}

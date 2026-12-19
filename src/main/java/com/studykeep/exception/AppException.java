package com.studykeep.exception;

/**
 * Every error the app expects. The message is written for the user and can be shown as it is.
 * Each child gives its own title (polymorphism), so ErrorHandler never needs to check the type for that.
 */
public abstract class AppException extends RuntimeException {
    protected AppException(String userMessage) { super(userMessage); }
    protected AppException(String userMessage, Throwable cause) { super(userMessage, cause); }

    /** The title of the pop-up that shows this error. */
    public abstract String getTitle();
}

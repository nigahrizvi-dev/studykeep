package com.studykeep.exception;

/** Thrown when an unexpected error on the server. */
public class ServerException extends AppException {
    public ServerException(String userMessage) { super(userMessage); }
    public ServerException(String userMessage, Throwable cause) { super(userMessage, cause); }

    @Override public String getTitle() { return "Something went wrong on the server"; }
}

package com.studykeep.exception;

/** Thrown when the database or Supabase Auth refused by a rule. */
public class BusinessRuleException extends AppException {
    public BusinessRuleException(String userMessage) { super(userMessage); }
    public BusinessRuleException(String userMessage, Throwable cause) { super(userMessage, cause); }

    @Override public String getTitle() { return "That did not work"; }
}

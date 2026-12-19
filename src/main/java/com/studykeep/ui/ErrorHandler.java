package com.studykeep.ui;

import com.studykeep.exception.AppException;
import com.studykeep.exception.SessionExpiredException;
import com.studykeep.security.Session;
import com.studykeep.util.Alerts;
import com.studykeep.util.AppLog;

import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

/**
 * The one place that shows errors. Expected errors show their friendly message, an expired sign-in goes
 * back to Login, and anything else is logged with a calm message.
 */
public final class ErrorHandler {
    private ErrorHandler() {}

    public static void handle(Throwable t) {
        Throwable e = unwrap(t);
        if (e instanceof SessionExpiredException) {
            Session.clear();
            SceneRouter.goTo("Login.fxml");
            SceneRouter.toast(e.getMessage());
            return;
        }
        if (e instanceof AppException app) {
            Alerts.error(app.getTitle(), app.getMessage());
            return;
        }
        AppLog.error("Unexpected error", e);
        Alerts.error("Something went wrong",
                "Something went wrong. Please try again. The details were saved in the log file (.studykeep/logs).");
    }

    /**
     * For forms: an expected error is written in the form's own message label (as the old sign-in window did);
     * anything else goes to handle().
     */
    public static void inline(javafx.scene.control.Label label, Throwable t) {
        Throwable e = unwrap(t);
        if (e instanceof AppException && !(e instanceof SessionExpiredException)) {
            label.setText(e.getMessage());
        } else {
            label.setText("");
            handle(e);
        }
    }

    public static Throwable unwrap(Throwable t) {
        Throwable e = t;
        while ((e instanceof ExecutionException || e instanceof CompletionException
                || e.getClass() == RuntimeException.class) && e.getCause() != null) e = e.getCause();
        return e;
    }
}

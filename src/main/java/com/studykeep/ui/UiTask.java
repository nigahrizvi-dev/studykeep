package com.studykeep.ui;

import javafx.application.Platform;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Every internet call goes through here, so the window never freezes:
 * the work runs on a background thread, the result comes back on the JavaFX thread,
 * and any error goes to ErrorHandler.
 *
 *   UiTask.load(() -> authService.logIn(email, pass), user -> SceneRouter.goTo(user.getDashboardView()));
 */
public final class UiTask {
    private UiTask() {}

    @FunctionalInterface
    public interface Work { void run() throws Exception; }

    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ui-task");
        t.setDaemon(true);
        return t;
    });

    /** Shows "Please wait", runs the work, then hands the result to onSuccess. */
    public static <T> void load(Callable<T> work, Consumer<T> onSuccess) {
        start(work, onSuccess, ErrorHandler::handle, true);
    }

    /** Shows "Please wait", but errors go to onError (e.g. a red line under a form) instead of a pop-up. */
    public static <T> void load(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        start(work, onSuccess, onError, true);
    }

    /** Same, for work without a result. */
    public static void run(Work work, Runnable onSuccess) {
        start(() -> { work.run(); return null; }, r -> { if (onSuccess != null) onSuccess.run(); },
                ErrorHandler::handle, true);
    }

    /** No overlay, own error handling. For background refreshes the student did not ask for. */
    public static <T> void quiet(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        start(work, onSuccess, onError, false);
    }

    private static <T> void start(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError, boolean overlay) {
        if (overlay) SceneRouter.showLoading();
        POOL.execute(() -> {
            try {
                T result = work.call();
                Platform.runLater(() -> {
                    if (overlay) SceneRouter.hideLoading();
                    if (onSuccess != null) onSuccess.accept(result);
                });
            } catch (Throwable t) {
                Platform.runLater(() -> {
                    if (overlay) SceneRouter.hideLoading();
                    if (onError != null) onError.accept(t);
                });
            }
        });
    }
}

package com.studykeep;

import com.studykeep.config.AppConfig;
import com.studykeep.security.Session;
import com.studykeep.ui.SceneRouter;
import com.studykeep.ui.Theme;
import com.studykeep.ui.TrayNotifier;
import com.studykeep.util.AppLog;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.text.Font;
import javafx.stage.Stage;

/**
 * Start-up: safety net, window, tray icon, and the first screen.
 * A saved sign-in opens the notes straight away (it also works offline); otherwise the Login screen.
 */
public class StudyKeepApp extends Application {

    private static TrayNotifier tray = TrayNotifier.none();
    private static Stage stage;

    @Override
    public void start(Stage primaryStage) {
        stage = primaryStage;
        AppLog.init();

        // Safety net: an unexpected error is logged and shown calmly, the app keeps running.
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            AppLog.error("Uncaught error on " + t.getName(), e);
            if (Platform.isFxApplicationThread()) com.studykeep.ui.ErrorHandler.handle(e);
            else Platform.runLater(() -> com.studykeep.ui.ErrorHandler.handle(e));
        });

        loadFonts();
        SceneRouter.init(stage, 1120, 740);
        SceneRouter.applyTheme(Theme.LAVENDER);
        stage.setTitle("StudyKeep");
        stage.setMinWidth(860);
        stage.setMinHeight(560);
        var icon = StudyKeepApp.class.getResourceAsStream("/com/studykeep/images/icon.png");
        if (icon != null) stage.getIcons().add(new Image(icon));

        // Tray: closing the window hides it and the app keeps running, so reminders can still pop up.
        tray = TrayNotifier.install(() -> Platform.runLater(StudyKeepApp::showWindow),
                                    () -> Platform.runLater(StudyKeepApp::quit));
        if (tray.available()) {
            Platform.setImplicitExit(false);
            stage.setOnCloseRequest(e -> { e.consume(); stage.hide(); });
        } else {
            stage.setOnCloseRequest(e -> quit());
        }

        if (!AppConfig.get().isConfigured()) {
            SceneRouter.goTo("Login.fxml");
            stage.show();
            com.studykeep.util.Alerts.error("Supabase is not set up",
                    "Put your Supabase project URL and anon key in supabase.properties, then build the app again.");
            return;
        }

        boolean signedIn = Session.restore();
        // Started with Windows (--background): go straight to the tray, without the window, if already signed in.
        boolean startHidden = signedIn && tray.available() && getParameters().getRaw().contains("--background");
        SceneRouter.goTo(signedIn ? "StudentDashboard.fxml" : "Login.fxml");
        if (!startHidden) stage.show();
    }

    public static TrayNotifier tray() { return tray; }

    public static void showWindow() {
        stage.show();
        stage.setIconified(false);
        stage.toFront();
    }

    /** Only Quit really exits. Closing the window keeps the app in the tray. */
    public static void quit() {
        SceneRouter.leaveCurrent();
        tray.remove();
        Platform.exit();
        System.exit(0);
    }

    /** Optional: drop .ttf files into resources/com/studykeep/fonts. Missing files are skipped. */
    private static void loadFonts() {
        String[] files = {"Inter-Regular", "Inter-Bold", "Nunito-Bold", "Quicksand-Bold",
                          "Fraunces-Bold", "Poppins-Bold", "SpaceGrotesk-Bold"};
        for (String f : files) {
            var in = StudyKeepApp.class.getResourceAsStream("/com/studykeep/fonts/" + f + ".ttf");
            if (in != null) Font.loadFont(in, 13);
        }
    }

    public static void main(String[] args) {
        launch(StudyKeepApp.class, args);
    }
}

package com.studykeep.ui;

import com.studykeep.util.AppLog;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.IOException;

/**
 * Owns the window, in three layers: the current screen (from FXML), a toast area, and the
 * "Please wait" overlay. Change screens with SceneRouter.goTo("Login.fxml").
 * (The template's moving colour blobs are left out on purpose: StudyKeep keeps its own flat look.)
 */
public final class SceneRouter {
    private SceneRouter() {}

    private static final String FXML_DIR = "/com/studykeep/fxml/";
    private static final String APP_CSS = "/com/studykeep/css/app.css";

    private static Stage stage;
    private static Scene scene;
    private static final StackPane screenLayer = new StackPane();
    private static final VBox toastLayer = new VBox(8);
    private static final StackPane loadingLayer = new StackPane();
    private static Object currentController;
    private static Theme theme = Theme.LAVENDER;
    private static int loadingCount;

    public static void init(Stage s, double width, double height) {
        stage = s;
        toastLayer.setAlignment(Pos.BOTTOM_CENTER);
        toastLayer.setMouseTransparent(true);
        toastLayer.setPickOnBounds(false);
        toastLayer.setStyle("-fx-padding: 0 0 28 0;");

        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setMaxSize(46, 46);
        Label wait = new Label("Please wait…");
        wait.getStyleClass().add("loading-text");
        VBox box = new VBox(12, spinner, wait);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("loading-box");
        box.setMaxSize(200, 140);
        loadingLayer.getChildren().add(box);
        loadingLayer.getStyleClass().add("loading-overlay");
        loadingLayer.setVisible(false);

        StackPane root = new StackPane(screenLayer, toastLayer, loadingLayer);
        scene = new Scene(root, width, height);
        stage.setScene(scene);
    }

    public static Scene scene() { return scene; }
    public static Stage stage() { return stage; }

    /** Shows a screen from resources/com/studykeep/fxml and returns its controller. */
    public static <T> T goTo(String fxml) {
        leaveCurrent();
        try {
            FXMLLoader loader = new FXMLLoader(SceneRouter.class.getResource(FXML_DIR + fxml));
            Parent view = loader.load();
            screenLayer.getChildren().setAll(view);
            Animations.fadeIn(view);
            currentController = loader.getController();
            return loader.getController();
        } catch (IOException e) {
            AppLog.error("Could not open screen " + fxml, e);
            throw new IllegalStateException("Could not open screen " + fxml, e);
        }
    }

    /** Lets the current screen stop what it started (sync, timers). Called before every screen change and at Quit. */
    public static void leaveCurrent() {
        if (currentController instanceof Screen s) {
            try {
                s.onLeave();
            } catch (RuntimeException e) {
                AppLog.error("Screen did not close cleanly", e);
            }
        }
        currentController = null;
    }

    // ---------------- theme ----------------
    public static Theme theme() { return theme; }

    public static void applyTheme(Theme t) {
        theme = t == null ? Theme.LAVENDER : t;
        scene.getStylesheets().setAll(
                SceneRouter.class.getResource(APP_CSS).toExternalForm(),
                SceneRouter.class.getResource(theme.stylesheet()).toExternalForm());
    }

    // ---------------- toast ----------------
    /** A short message at the bottom of the window that fades away by itself. */
    public static void toast(String message) {
        Label l = new Label(message);
        l.getStyleClass().add("toast");
        l.setWrapText(true);
        l.setMaxWidth(460);
        l.setOpacity(0);
        toastLayer.getChildren().add(l);
        FadeTransition in = new FadeTransition(Duration.millis(180), l);
        in.setToValue(1);
        FadeTransition out = new FadeTransition(Duration.millis(400), l);
        out.setToValue(0);
        SequentialTransition seq = new SequentialTransition(in, new PauseTransition(Duration.seconds(3.2)), out);
        seq.setOnFinished(e -> toastLayer.getChildren().remove(l));
        seq.play();
    }

    // ---------------- loading overlay ----------------
    public static void showLoading() {
        loadingCount++;
        loadingLayer.setVisible(true);
    }

    public static void hideLoading() {
        loadingCount = Math.max(0, loadingCount - 1);
        if (loadingCount == 0) loadingLayer.setVisible(false);
    }
}

package com.studykeep.util;

import com.studykeep.ui.SceneRouter;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.util.Optional;

/** Pop-ups that use the current colour theme and sit on top of the StudyKeep window. */
public final class Alerts {
    private Alerts() {}

    public static void info(String title, String message) {
        show(Alert.AlertType.INFORMATION, title, message);
    }

    public static void error(String title, String message) {
        show(Alert.AlertType.ERROR, title, message);
    }

    /** OK / Cancel. True if the user pressed OK. */
    public static boolean confirm(String title, String message) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, message);
        a.setHeaderText(null);
        a.setTitle(title);
        style(a);
        return a.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }

    /** One line of text, e.g. a new category name. Empty if cancelled. */
    public static Optional<String> askText(String title, String header, String initial) {
        TextInputDialog d = new TextInputDialog(initial == null ? "" : initial);
        d.setTitle(title);
        d.setHeaderText(header);
        style(d);
        return d.showAndWait();
    }

    /** Applies the theme and the owner window to any dialog built elsewhere. */
    public static void style(Dialog<?> d) {
        if (SceneRouter.scene() != null) {
            d.getDialogPane().getStylesheets().setAll(SceneRouter.scene().getStylesheets());
            if (SceneRouter.scene().getWindow() != null && SceneRouter.scene().getWindow().isShowing())
                d.initOwner(SceneRouter.scene().getWindow());
        }
    }

    private static void show(Alert.AlertType type, String title, String message) {
        Alert a = new Alert(type);
        a.setTitle(title);
        a.setHeaderText(title);
        Label l = new Label(message);
        l.setWrapText(true);
        l.setMaxWidth(380);
        a.getDialogPane().setContent(new VBox(l));
        style(a);
        a.showAndWait();
    }
}

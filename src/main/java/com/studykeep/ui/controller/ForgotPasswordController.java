package com.studykeep.ui.controller;

import com.studykeep.service.AuthService;
import com.studykeep.ui.Animations;
import com.studykeep.ui.ErrorHandler;
import com.studykeep.ui.SceneRouter;
import com.studykeep.ui.UiTask;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

/**
 * Forgot password. Step 1: the email; Supabase emails a code. Step 2: the code and a new password.
 * Changing the password signs the account out everywhere; the notes are kept.
 */
public class ForgotPasswordController {

    @FXML private VBox emailBox;
    @FXML private TextField emailField;
    @FXML private VBox codeBox;
    @FXML private Label infoLabel;
    @FXML private TextField codeField;
    @FXML private PasswordField newPasswordField;
    @FXML private Label errorLabel;

    private final AuthService auth = new AuthService();
    private String email;

    public void prefill(String value) {
        emailField.setText(value == null ? "" : value.trim());
    }

    @FXML
    private void initialize() {
        Platform.runLater(() -> emailField.requestFocus());
    }

    @FXML
    private void handleSendCode() {
        errorLabel.setText("");
        String mail = emailField.getText();
        UiTask.load(() -> { auth.sendPasswordReset(mail); return mail.trim(); },
                sent -> {
                    email = sent;
                    infoLabel.setText("If an account exists for " + sent + ", we sent a code to it. "
                            + "Type the code and choose a new password.");
                    if (!codeBox.isVisible()) {
                        emailBox.setVisible(false);
                        emailBox.setManaged(false);
                        codeBox.setVisible(true);
                        codeBox.setManaged(true);
                        Animations.slideUp(codeBox);
                    } else {
                        SceneRouter.toast("We sent the code again.");
                    }
                    Platform.runLater(() -> codeField.requestFocus());
                },
                err -> ErrorHandler.inline(errorLabel, err));
    }

    @FXML
    private void handleReset() {
        errorLabel.setText("");
        String code = codeField.getText(), pass = newPasswordField.getText();
        UiTask.load(() -> { auth.resetPassword(email, code, pass); return email; },
                mail -> {
                    LoginController login = SceneRouter.goTo("Login.fxml");
                    login.prefill(mail);
                    SceneRouter.toast("Password changed. Sign in with your new password.");
                },
                err -> {
                    newPasswordField.clear();
                    ErrorHandler.inline(errorLabel, err);
                });
    }

    @FXML
    private void handleBack() {
        SceneRouter.goTo("Login.fxml");
    }
}

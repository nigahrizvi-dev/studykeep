package com.studykeep.ui.controller;

import com.studykeep.api.SupabaseClient;
import com.studykeep.service.AuthService;
import com.studykeep.ui.ErrorHandler;
import com.studykeep.ui.SceneRouter;
import com.studykeep.ui.UiTask;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

/** Sign in with email and password. */
public class LoginController {

    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;

    private final AuthService auth = new AuthService();

    @FXML
    private void initialize() {
        Platform.runLater(() -> emailField.requestFocus());
    }

    /** Used after a password reset, so the student only types the new password. */
    public void prefill(String email) {
        emailField.setText(email == null ? "" : email);
        Platform.runLater(() -> passwordField.requestFocus());
    }

    @FXML
    private void handleSignIn() {
        errorLabel.setText("");
        String email = emailField.getText();
        String pass = passwordField.getText();
        UiTask.load(() -> auth.logIn(email, pass),
                user -> SceneRouter.goTo(user.getDashboardView()),
                err -> {
                    passwordField.clear();
                    Throwable e = ErrorHandler.unwrap(err);
                    if (SupabaseClient.EMAIL_NOT_CONFIRMED.equals(e.getMessage())) {
                        // signed up but never typed the code: send a new one and ask for it
                        RegisterController r = SceneRouter.goTo("Register.fxml");
                        r.continueVerification(email, true);
                    } else {
                        ErrorHandler.inline(errorLabel, e);
                    }
                });
    }

    @FXML
    private void handleForgot() {
        ForgotPasswordController c = SceneRouter.goTo("ForgotPassword.fxml");
        c.prefill(emailField.getText());
    }

    @FXML
    private void handleRegister() {
        SceneRouter.goTo("Register.fxml");
    }
}

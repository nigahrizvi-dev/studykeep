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
 * Create an account. Step 1: name, email, password; Supabase emails a code.
 * Step 2: the code. Only then is the student signed in (the email address must be real).
 */
public class RegisterController {

    @FXML private Label titleLabel;
    @FXML private VBox formBox;
    @FXML private TextField nameField;
    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private VBox codeBox;
    @FXML private Label codeInfoLabel;
    @FXML private TextField codeField;
    @FXML private Label errorLabel;

    private final AuthService auth = new AuthService();
    private String pendingEmail;

    @FXML
    private void initialize() {
        Platform.runLater(() -> nameField.requestFocus());
    }

    @FXML
    private void handleCreate() {
        errorLabel.setText("");
        String name = nameField.getText(), email = emailField.getText(), pass = passwordField.getText();
        UiTask.load(() -> java.util.Optional.ofNullable(auth.signUp(name, email, pass)),
                user -> {
                    if (user.isPresent()) SceneRouter.goTo(user.get().getDashboardView());   // "Confirm email" is off
                    else showCodeStep(email.trim(), "We sent a code to " + email.trim() + ". Type it here to finish.");
                },
                err -> {
                    passwordField.clear();
                    ErrorHandler.inline(errorLabel, err);
                });
    }

    /** Opens step 2 directly, e.g. when the student signs in before typing their code. */
    public void continueVerification(String email, boolean sendNewCode) {
        String mail = email == null ? "" : email.trim();
        emailField.setText(mail);
        showCodeStep(mail, "Your email is not confirmed yet. " + (sendNewCode ? "We sent a new code to " + mail + "." : ""));
        if (sendNewCode) {
            UiTask.load(() -> { auth.resendSignUpCode(mail); return true; }, ok -> { },
                    err -> ErrorHandler.inline(errorLabel, err));
        }
    }

    private void showCodeStep(String email, String info) {
        pendingEmail = email;
        titleLabel.setText("Check your email");
        codeInfoLabel.setText(info + "\nThe code works for a limited time (set in Supabase, 1 hour by default).");
        formBox.setVisible(false);
        formBox.setManaged(false);
        codeBox.setVisible(true);
        codeBox.setManaged(true);
        Animations.slideUp(codeBox);
        Platform.runLater(() -> codeField.requestFocus());
    }

    @FXML
    private void handleVerify() {
        errorLabel.setText("");
        String code = codeField.getText();
        UiTask.load(() -> auth.verifySignUp(pendingEmail, code),
                user -> {
                    SceneRouter.goTo(user.getDashboardView());
                    SceneRouter.toast("Welcome to StudyKeep, " + user.getDisplayName() + "!");
                },
                err -> {
                    codeField.clear();
                    ErrorHandler.inline(errorLabel, err);
                });
    }

    @FXML
    private void handleResend() {
        errorLabel.setText("");
        UiTask.run(() -> auth.resendSignUpCode(pendingEmail),
                () -> SceneRouter.toast("We sent a new code to " + pendingEmail + "."));
    }

    @FXML
    private void handleBack() {
        SceneRouter.goTo("Login.fxml");
    }
}

package com.studykeep.ui.controller;

import com.studykeep.model.User;
import com.studykeep.security.Session;
import com.studykeep.service.AuthService;
import com.studykeep.ui.SceneRouter;
import com.studykeep.ui.Screen;
import com.studykeep.ui.UiTask;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

/**
 * What every dashboard shares: the signed-in name, the sync status pill and logging out.
 * One subclass per role (StudentDashboardController today).
 */
public abstract class DashboardController implements Screen {

    @FXML protected Label accountLabel;
    @FXML protected Label statusLabel;

    protected final AuthService authService = new AuthService();

    /** Called by FXMLLoader once the fields are filled. */
    @FXML
    protected void initialize() {
        showUser(Session.currentUser());
        onOpen();
    }

    /** The subclass starts its own work here (load data, timers). */
    protected abstract void onOpen();

    /** Asked before logging out. Return false to stay signed in. */
    protected boolean confirmLogout() { return true; }

    protected void showUser(User u) {
        accountLabel.setText(u == null ? "" : "👤 " + u.getDisplayName());
    }

    protected void setStatus(boolean online, String msg) {
        statusLabel.setText((online ? "● " : "○ ") + msg);
        statusLabel.getStyleClass().removeAll("online", "offline");
        statusLabel.getStyleClass().add(online ? "online" : "offline");
    }

    @FXML
    protected void handleLogout() {
        if (!confirmLogout()) return;
        onLeave();                                     // stop sync before the sign-in is gone
        UiTask.run(authService::logOut, () -> SceneRouter.goTo("Login.fxml"));
    }
}

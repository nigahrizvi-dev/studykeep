package com.studykeep;

/**
 * Starts the app. It is not a JavaFX Application on purpose: this lets a non-modular
 * JavaFX app run from a plain jar and from the jpackage installer. Don't remove it.
 */
public final class Launcher {
    private Launcher() {}

    public static void main(String[] args) {
        StudyKeepApp.main(args);
    }
}

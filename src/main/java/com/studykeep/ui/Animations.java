package com.studykeep.ui;

import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.util.Duration;

/** Small page transitions. */
public final class Animations {
    private Animations() {}

    /** Fades a new screen in. */
    public static void fadeIn(Node node) {
        node.setOpacity(0);
        FadeTransition f = new FadeTransition(Duration.millis(220), node);
        f.setToValue(1);
        f.play();
    }

    /** Fades in and slides up a little, for a page or a step that appears. */
    public static void slideUp(Node node) {
        node.setOpacity(0);
        node.setTranslateY(12);
        FadeTransition f = new FadeTransition(Duration.millis(220), node);
        f.setToValue(1);
        TranslateTransition t = new TranslateTransition(Duration.millis(220), node);
        t.setToY(0);
        new ParallelTransition(f, t).play();
    }
}

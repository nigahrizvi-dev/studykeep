package com.studykeep.ui;

/** A controller that wants to know when its screen is replaced (to stop timers, sync, ...). */
public interface Screen {
    default void onLeave() { }
}

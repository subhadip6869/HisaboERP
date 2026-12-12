package app.vercel.originsd.hisaboerp.core.navigation;

/**
 * Lifecycle contract for workspace screens mounted inside the single-view shell.
 * Ensures fresh SQLite hydration on every view show/return and guards against
 * discarding unsaved edits.
 */
public interface ViewLifecycle {

    /**
     * Invoked whenever this screen becomes the active view (initial navigation or Esc return).
     * Implementations should reload mutable data from SQLite to prevent stale UI state.
     */
    default void onShow() {
    }

    /**
     * Returns true if the screen currently holds unposted/unsaved user edits.
     */
    default boolean hasUnsavedChanges() {
        return false;
    }

    /**
     * Allows a screen to intercept Esc (e.g. closing an inline drawer or exiting Edit mode)
     * before NavigationManager pops the history stack.
     */
    default boolean handleEscapeAction() {
        return false;
    }
}

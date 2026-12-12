package app.vercel.originsd.hisaboerp.core.navigation;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Central single-screen NavigationManager maintaining the active route,
 * drill-down history stack, observable {@code currentRoute} and {@code breadcrumb}
 * properties, fresh {@link ViewLifecycle#onShow()} hooks, and unsaved-changes guard.
 */
public final class NavigationManager {

    public record NavigationEntry(
            AppRoute route,
            String breadcrumbSegment,
            Node view,
            Object controller,
            Runnable onActivate,
            Runnable onDeactivate
    ) {
    }

    private final Pane contentHost;
    private final Deque<NavigationEntry> historyStack = new ArrayDeque<>();
    private final ReadOnlyObjectWrapper<AppRoute> currentRoute = new ReadOnlyObjectWrapper<>(AppRoute.OVERVIEW);
    private final ReadOnlyStringWrapper breadcrumb = new ReadOnlyStringWrapper("HisaboERP  /  Overview");

    private BooleanSupplier unsavedDiscardConfirmer = () -> true;
    private Supplier<NavigationEntry> overviewEntrySupplier;
    private String companySuffix = "";

    public NavigationManager(Pane contentHost) {
        this.contentHost = Objects.requireNonNull(contentHost, "contentHost must not be null");
    }

    public void setUnsavedDiscardConfirmer(BooleanSupplier confirmer) {
        this.unsavedDiscardConfirmer = Objects.requireNonNull(confirmer, "confirmer must not be null");
    }

    public void setOverviewEntrySupplier(Supplier<NavigationEntry> overviewEntrySupplier) {
        this.overviewEntrySupplier = Objects.requireNonNull(overviewEntrySupplier);
    }

    public void setCompanySuffix(String companyName) {
        this.companySuffix = (companyName == null || companyName.isBlank()) ? "" : "  •  " + companyName;
        refreshBreadcrumb();
    }

    public ReadOnlyObjectProperty<AppRoute> currentRouteProperty() {
        return currentRoute.getReadOnlyProperty();
    }

    public AppRoute getCurrentRoute() {
        return currentRoute.get();
    }

    public ReadOnlyStringProperty breadcrumbProperty() {
        return breadcrumb.getReadOnlyProperty();
    }

    public String getBreadcrumb() {
        return breadcrumb.get();
    }

    public Object getCurrentController() {
        NavigationEntry top = historyStack.peek();
        return top != null ? top.controller() : null;
    }

    public int getHistoryDepth() {
        return historyStack.size();
    }

    public boolean canGoBack() {
        return historyStack.size() > 1 || currentRoute.get() != AppRoute.OVERVIEW;
    }

    /**
     * Navigates to a root screen (e.g. from sidebar or global shortcut), resetting the history stack.
     * Checks {@link ViewLifecycle#hasUnsavedChanges()} on the active screen before leaving.
     */
    public boolean navigateToRoot(NavigationEntry entry) {
        Objects.requireNonNull(entry, "entry must not be null");
        if (!confirmDiscardIfDirty()) {
            return false;
        }
        deactivateCurrent();
        historyStack.clear();
        historyStack.push(entry);
        mountEntry(entry);
        return true;
    }

    /**
     * Resets directly to Overview without prompting (used on company open/shut).
     */
    public void forceResetToOverview() {
        if (overviewEntrySupplier == null) {
            return;
        }
        deactivateCurrent();
        historyStack.clear();
        NavigationEntry overview = overviewEntrySupplier.get();
        historyStack.push(overview);
        mountEntry(overview);
    }

    /**
     * Pushes a drill-down screen onto the history stack (e.g. Trial Balance -> Ledger Statement -> Voucher Edit).
     */
    public boolean push(NavigationEntry entry) {
        Objects.requireNonNull(entry, "entry must not be null");
        if (!confirmDiscardIfDirty()) {
            return false;
        }
        deactivateCurrent();
        historyStack.push(entry);
        mountEntry(entry);
        return true;
    }

    /**
     * Pops the active drill-down screen on Esc, returning to the previous screen in the stack
     * (or to Overview if the stack only had a single non-Overview root screen) and invoking onShow().
     *
     * @return true if navigation occurred; false if already at root Overview or cancelled by user.
     */
    public boolean goBack() {
        if (!canGoBack()) {
            return false;
        }
        if (!confirmDiscardIfDirty()) {
            return false;
        }
        deactivateCurrent();
        if (historyStack.size() > 1) {
            historyStack.pop();
            mountEntry(historyStack.peek());
            return true;
        }
        if (overviewEntrySupplier != null && currentRoute.get() != AppRoute.OVERVIEW) {
            historyStack.clear();
            NavigationEntry overview = overviewEntrySupplier.get();
            historyStack.push(overview);
            mountEntry(overview);
            return true;
        }
        return false;
    }

    public boolean hasActiveUnsavedChanges() {
        NavigationEntry current = historyStack.peek();
        if (current != null && current.controller() instanceof ViewLifecycle lifecycle) {
            return lifecycle.hasUnsavedChanges();
        }
        return false;
    }

    private boolean confirmDiscardIfDirty() {
        if (!hasActiveUnsavedChanges()) {
            return true;
        }
        return unsavedDiscardConfirmer.getAsBoolean();
    }

    private void deactivateCurrent() {
        NavigationEntry current = historyStack.peek();
        if (current != null && current.onDeactivate() != null) {
            current.onDeactivate().run();
        }
    }

    private void mountEntry(NavigationEntry entry) {
        contentHost.getChildren().setAll(entry.view());
        currentRoute.set(entry.route());
        refreshBreadcrumb();
        if (entry.onActivate() != null) {
            entry.onActivate().run();
        }
        if (entry.controller() instanceof ViewLifecycle lifecycle) {
            lifecycle.onShow();
        }
        scheduleWorkspaceRootFocus();
    }

    private void scheduleWorkspaceRootFocus() {
        try {
            Platform.runLater(contentHost::requestFocus);
        } catch (IllegalStateException ignored) {
            // Headless unit test without initialized JavaFX Toolkit
        }
    }

    /**
     * Returns {@code true} if {@code node} is an editable input control
     * ({@link TextInputControl}, {@link ComboBox}, {@link DatePicker}, {@link Spinner})
     * or a descendant of one.
     */
    public static boolean isEditableInputNode(Node node) {
        Node current = node;
        while (current != null) {
            if (current instanceof TextInputControl
                    || current instanceof ComboBox<?>
                    || current instanceof DatePicker
                    || current instanceof Spinner<?>) {
                return true;
            }
            current = current.getParent();
        }
        return false;
    }

    /**
     * Creates a scene-level {@link MouseEvent#MOUSE_PRESSED} filter that clears focus to
     * {@code rootContainer} whenever an editable input currently has focus and the user
     * clicks outside any {@link TextInputControl}, {@link ComboBox}, {@link DatePicker},
     * {@link Spinner}, or descendant node.
     */
    public static EventHandler<MouseEvent> createOutsideClickFocusFilter(Scene scene, Node rootContainer) {
        Objects.requireNonNull(scene, "scene must not be null");
        Objects.requireNonNull(rootContainer, "rootContainer must not be null");
        return event -> {
            Node focusOwner = scene.getFocusOwner();
            if (!isEditableInputNode(focusOwner)) {
                return;
            }
            Node targetNode = event.getTarget() instanceof Node node ? node : null;
            if (!isEditableInputNode(targetNode)) {
                rootContainer.requestFocus();
            }
        };
    }

    private void refreshBreadcrumb() {
        if (historyStack.isEmpty()) {
            breadcrumb.set("HisaboERP  /  Overview" + companySuffix);
            return;
        }
        // Build hierarchical trail from oldest (bottom of deque) to newest (top of deque)
        java.util.List<String> segments = new java.util.ArrayList<>();
        var it = historyStack.descendingIterator();
        while (it.hasNext()) {
            String seg = it.next().breadcrumbSegment();
            if (seg != null && !seg.isBlank()) {
                segments.add(seg);
            }
        }
        String trail = segments.isEmpty() ? currentRoute.get().getTitle() : String.join("  /  ", segments);
        breadcrumb.set("HisaboERP  /  " + trail + companySuffix);
    }
}

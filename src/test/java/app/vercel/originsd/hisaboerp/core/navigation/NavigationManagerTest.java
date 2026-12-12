package app.vercel.originsd.hisaboerp.core.navigation;

import app.vercel.originsd.hisaboerp.core.navigation.NavigationManager.NavigationEntry;
import app.vercel.originsd.hisaboerp.features.gateway.presentation.MainShellController;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class NavigationManagerTest {

    @BeforeAll
    static void initToolkit() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
            latch.await(5, TimeUnit.SECONDS);
        } catch (IllegalStateException alreadyStarted) {
            // Already started
        }
    }

    private static final class StubLifecycle implements ViewLifecycle {
        final AtomicInteger onShowCount = new AtomicInteger();
        final AtomicBoolean dirty = new AtomicBoolean(false);

        @Override
        public void onShow() {
            onShowCount.incrementAndGet();
        }

        @Override
        public boolean hasUnsavedChanges() {
            return dirty.get();
        }
    }

    @Test
    void managesRootNavigationDrillDownStackOnShowRefreshAndUnsavedGuard() {
        StackPane host = new StackPane();
        NavigationManager nav = new NavigationManager(host);

        Label overviewNode = new Label("Overview");
        StubLifecycle overviewLc = new StubLifecycle();
        nav.setOverviewEntrySupplier(() -> new NavigationEntry(
                AppRoute.OVERVIEW, "Overview", overviewNode, overviewLc, null, null));

        List<AppRoute> observedRoutes = new ArrayList<>();
        nav.currentRouteProperty().addListener((obs, o, n) -> observedRoutes.add(n));

        nav.forceResetToOverview();
        assertThat(nav.getCurrentRoute()).isEqualTo(AppRoute.OVERVIEW);
        assertThat(overviewLc.onShowCount.get()).isEqualTo(1);
        assertThat(host.getChildren()).containsExactly(overviewNode);

        // Root navigation resets stack: Trial Balance
        Label tbNode = new Label("Trial Balance");
        StubLifecycle tbLc = new StubLifecycle();
        nav.navigateToRoot(new NavigationEntry(AppRoute.REPORTS, "Trial Balance", tbNode, tbLc, null, null));
        assertThat(nav.getCurrentRoute()).isEqualTo(AppRoute.REPORTS);
        assertThat(nav.getHistoryDepth()).isEqualTo(1);
        assertThat(tbLc.onShowCount.get()).isEqualTo(1);

        // Drill-down 1: Trial Balance -> Ledger Statement
        Label lsNode = new Label("Ledger Statement");
        StubLifecycle lsLc = new StubLifecycle();
        nav.push(new NavigationEntry(AppRoute.REPORTS, "Ledger Statement", lsNode, lsLc, null, null));
        assertThat(nav.getHistoryDepth()).isEqualTo(2);
        assertThat(lsLc.onShowCount.get()).isEqualTo(1);
        assertThat(nav.getBreadcrumb()).contains("Trial Balance", "Ledger Statement");

        // Drill-down 2: Ledger Statement -> Sales #10 Alter
        Label vchNode = new Label("Sales #10");
        StubLifecycle vchLc = new StubLifecycle();
        nav.push(new NavigationEntry(AppRoute.SALES, "Sales #10", vchNode, vchLc, null, null));
        assertThat(nav.getCurrentRoute()).isEqualTo(AppRoute.SALES);
        assertThat(nav.getHistoryDepth()).isEqualTo(3);
        assertThat(host.getChildren()).containsExactly(vchNode);

        // Unsaved changes guard blocks Esc and root navigation when confirmer returns false
        vchLc.dirty.set(true);
        nav.setUnsavedDiscardConfirmer(() -> false);
        assertThat(nav.goBack()).isFalse();
        assertThat(nav.getCurrentRoute()).isEqualTo(AppRoute.SALES);
        assertThat(nav.navigateToRoot(new NavigationEntry(AppRoute.PAYMENT, "Payment", new Label("Pay"), null, null, null))).isFalse();
        assertThat(nav.getCurrentRoute()).isEqualTo(AppRoute.SALES);

        // Confirmer returns true -> pops back to Ledger Statement and invokes onShow()
        nav.setUnsavedDiscardConfirmer(() -> true);
        assertThat(nav.goBack()).isTrue();
        assertThat(nav.getCurrentRoute()).isEqualTo(AppRoute.REPORTS);
        assertThat(nav.getHistoryDepth()).isEqualTo(2);
        assertThat(host.getChildren()).containsExactly(lsNode);
        assertThat(lsLc.onShowCount.get()).isEqualTo(2);

        // Esc again -> pops back to Trial Balance and invokes onShow()
        assertThat(nav.goBack()).isTrue();
        assertThat(nav.getHistoryDepth()).isEqualTo(1);
        assertThat(host.getChildren()).containsExactly(tbNode);
        assertThat(tbLc.onShowCount.get()).isEqualTo(2);

        // Esc from root non-Overview screen -> returns to Overview
        assertThat(nav.goBack()).isTrue();
        assertThat(nav.getCurrentRoute()).isEqualTo(AppRoute.OVERVIEW);
        assertThat(host.getChildren()).containsExactly(overviewNode);
        assertThat(nav.canGoBack()).isFalse();

        // New root navigation clears any prior stack
        nav.push(new NavigationEntry(AppRoute.REPORTS, "Ledger Statement", lsNode, lsLc, null, null));
        nav.navigateToRoot(new NavigationEntry(AppRoute.BANKING, "Banking & BRS", new Label("BRS"), null, null, null));
        assertThat(nav.getHistoryDepth()).isEqualTo(1);
        assertThat(nav.getCurrentRoute()).isEqualTo(AppRoute.BANKING);
        assertThat(observedRoutes).contains(AppRoute.REPORTS, AppRoute.SALES, AppRoute.OVERVIEW, AppRoute.BANKING);
    }

    @Test
    void mainShellFxmlLoadsWithSingleScreenWorkspaceSlotWithoutTabPane() throws Exception {
        FXMLLoader loader = new FXMLLoader(
                MainShellController.class.getResource("/app/vercel/originsd/hisaboerp/features/gateway/MainShell.fxml"));
        Parent root = loader.load();
        assertThat(root).isNotNull();
        assertThat(loader.<MainShellController>getController()).isNotNull();
        assertThat(root.lookup("#workspaceSlot")).isInstanceOf(StackPane.class);
        assertThat(root.lookup("#workspaceTabPane")).isNull();
    }
}

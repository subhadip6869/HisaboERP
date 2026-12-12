package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateStrategy;
import javafx.scene.Node;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Contract implemented by every specialized voucher body controller loaded dynamically
 * by {@link VoucherTemplateFactory} inside {@code VoucherShell.fxml}.
 */
public interface VoucherFormController {

    record VoucherShellContext(
            ApplicationContext appContext,
            VoucherTemplateStrategy strategy,
            Supplier<VoucherF12Config> configSupplier,
            Supplier<LocalDate> voucherDateSupplier,
            Supplier<String> voucherNumberSupplier,
            Supplier<String> referenceNoSupplier,
            Supplier<Long> editingVoucherIdSupplier,
            Supplier<Window> windowSupplier,
            Runnable notifyTotalsChanged,
            Consumer<String> statusPublisher,
            Runnable focusNarrationAction,
            Runnable stepBackToShellHeaderAction,
            Consumer<Node> quickMasterRequestHandler
    ) {
        public VoucherShellContext(
                ApplicationContext appContext,
                VoucherTemplateStrategy strategy,
                Supplier<VoucherF12Config> configSupplier,
                Supplier<LocalDate> voucherDateSupplier,
                Supplier<String> voucherNumberSupplier,
                Supplier<String> referenceNoSupplier,
                Supplier<Window> windowSupplier,
                Runnable notifyTotalsChanged,
                Consumer<String> statusPublisher,
                Runnable focusNarrationAction,
                Runnable stepBackToShellHeaderAction,
                Consumer<Node> quickMasterRequestHandler
        ) {
            this(appContext, strategy, configSupplier, voucherDateSupplier, voucherNumberSupplier,
                    referenceNoSupplier, () -> null, windowSupplier, notifyTotalsChanged, statusPublisher,
                    focusNarrationAction, stepBackToShellHeaderAction, quickMasterRequestHandler);
        }
    }

    record VoucherDraftData(
            Long partyLedgerId,
            String partyLedgerName,
            String placeOfSupplyStateCode,
            String originalInvoiceNo,
            LocalDate originalInvoiceDate,
            String noteReason,
            String statutoryAdjustmentReason,
            String dispatchDetails,
            String overrideReferenceNo,
            LocalDate overrideReferenceDate,
            List<VoucherEntry> entries,
            List<VoucherInventoryEntry> inventoryEntries,
            List<VoucherItemLine> itemLines,
            List<BillAllocation> billAllocations,
            List<BankAllocation> bankAllocations
    ) {
    }

    record VoucherTransferState(
            Ledger partyOrHeaderLedger,
            String placeOfSupplyStateCode,
            String originalInvoiceNo,
            LocalDate originalInvoiceDate,
            String noteReason,
            String statutoryAdjustmentReason,
            String dispatchDetails,
            List<VoucherEntry> entries,
            List<VoucherItemLine> itemLines,
            List<BillAllocation> billAllocations,
            List<BankAllocation> bankAllocations
    ) {
        public static VoucherTransferState empty() {
            return new VoucherTransferState(
                    null, null, null, null, null, null, null,
                    List.of(), List.of(), List.of(), List.of()
            );
        }
    }

    record VoucherTotalsSummary(
            BigDecimal debitTotal,
            BigDecimal creditTotal,
            String leftLabel,
            String rightLabel,
            String statusText,
            String extraSummaryText,
            boolean balanced
    ) {
        public static VoucherTotalsSummary zero() {
            return new VoucherTotalsSummary(
                    MoneyUtils.ZERO, MoneyUtils.ZERO,
                    "Total Dr: ₹ 0.00", "Total Cr: ₹ 0.00",
                    "Enter amounts", "", false
            );
        }
    }

    VoucherTemplateMode getMode();

    void initializeForm(VoucherShellContext shellContext);

    void applyF12Config(VoucherF12Config config);

    void refreshMasters();

    void focusFirstField();

    void focusLastField();

    void resetForm();

    VoucherTotalsSummary computeTotals();

    VoucherDraftData collectDraftData();

    void hydrateFromVoucher(Voucher voucher);

    VoucherTransferState extractTransferState();

    void hydrateFromTransfer(VoucherTransferState transferState);

    default boolean hasUnsavedChanges() {
        return false;
    }

    default void handleAltJAction() {
        // Optional per-template handler (e.g., Journal Statutory Adjustment)
    }

    default boolean handleAltCAction(Node focusOwner) {
        return false;
    }

    default void notifyMasterCreated(Ledger ledger) {
        refreshMasters();
    }
}

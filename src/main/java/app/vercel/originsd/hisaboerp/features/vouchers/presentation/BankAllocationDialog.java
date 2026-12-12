package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankTransactionType;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Keyboard-first Bank Allocation & optional Cash Denomination dialog for Contra, Payment, and Receipt vouchers.
 */
public final class BankAllocationDialog {

    private static final int[] DENOMINATIONS = {500, 200, 100, 50, 20, 10, 5, 2, 1};

    private BankAllocationDialog() {
    }

    public static Optional<BankAllocation> showAndWait(
            ApplicationContext context,
            Window owner,
            Node returnFocusTarget,
            VoucherParentType voucherType,
            Ledger bankOrCashLedger,
            BigDecimal amount,
            LocalDate defaultDate,
            boolean showCashDenomination,
            BankAllocation existing
    ) {
        if (bankOrCashLedger == null) {
            return Optional.empty();
        }
        if (returnFocusTarget != null) {
            context.getFocusStack().push(returnFocusTarget);
        }

        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("Bank / Cash Allocation — " + bankOrCashLedger.name());
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        boolean isCashLedger = "Cash-in-Hand".equalsIgnoreCase(bankOrCashLedger.groupName());

        ComboBox<BankTransactionType> cmbTxnType = new ComboBox<>();
        List<BankTransactionType> options = switch (voucherType) {
            case CONTRA -> List.of(
                    BankTransactionType.CASH_DEPOSIT,
                    BankTransactionType.CASH_WITHDRAWAL,
                    BankTransactionType.CHEQUE,
                    BankTransactionType.NEFT,
                    BankTransactionType.RTGS,
                    BankTransactionType.IMPS,
                    BankTransactionType.UPI
            );
            case PAYMENT, RECEIPT -> List.of(
                    BankTransactionType.CHEQUE,
                    BankTransactionType.UPI,
                    BankTransactionType.NEFT,
                    BankTransactionType.RTGS,
                    BankTransactionType.IMPS,
                    BankTransactionType.CARD,
                    BankTransactionType.OTHER
            );
            default -> List.of(BankTransactionType.values());
        };
        cmbTxnType.setItems(FXCollections.observableArrayList(options));
        cmbTxnType.setConverter(new StringConverter<>() {
            @Override public String toString(BankTransactionType t) { return t == null ? "" : t.getDisplayName(); }
            @Override public BankTransactionType fromString(String s) { return null; }
        });
        if (existing != null) {
            cmbTxnType.setValue(existing.transactionType());
        } else if (isCashLedger && voucherType == VoucherParentType.CONTRA) {
            cmbTxnType.setValue(BankTransactionType.CASH_WITHDRAWAL);
        } else {
            cmbTxnType.setValue(options.getFirst());
        }

        TextField txtInstNo = new TextField(existing != null && existing.instrumentNo() != null ? existing.instrumentNo() : "");
        txtInstNo.setPromptText("Cheque No / UTR / UPI Ref");

        DatePicker dpInstDate = new DatePicker(existing != null && existing.instrumentDate() != null
                ? existing.instrumentDate()
                : (defaultDate != null ? defaultDate : LocalDate.now()));

        TextField txtFavouringOrBank = new TextField(
                existing != null
                        ? (voucherType == VoucherParentType.RECEIPT
                        ? safe(existing.bankName()) : safe(existing.favouringName()))
                        : ""
        );
        txtFavouringOrBank.setPromptText(voucherType == VoucherParentType.RECEIPT ? "Drawn on Bank Name" : "Favouring / Payee");

        TextField txtUtr = new TextField(existing != null && existing.utrNo() != null ? existing.utrNo() : "");
        txtUtr.setPromptText("UTR / Transaction ID (optional)");

        Label lblAmountInfo = new Label("Allocated Amount: ₹ " + IndianCurrencyFormatter.format(amount));
        lblAmountInfo.getStyleClass().add("debit-text");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.addRow(0, new Label("Transaction Type:"), cmbTxnType);
        grid.addRow(1, new Label("Instrument / Ref No:"), txtInstNo);
        grid.addRow(2, new Label("Instrument Date:"), dpInstDate);
        grid.addRow(3, new Label(voucherType == VoucherParentType.RECEIPT ? "Bank Name:" : "Favouring:"), txtFavouringOrBank);
        grid.addRow(4, new Label("UTR / Ref ID:"), txtUtr);

        VBox content = new VBox(10, lblAmountInfo, grid);
        content.setPadding(new Insets(14));

        Map<Integer, TextField> denomFields = new LinkedHashMap<>();
        Label lblDenomTotal = new Label("Denomination Total: ₹ 0.00");
        if (showCashDenomination) {
            content.getChildren().addAll(new Separator(), new Label("Cash Denomination Breakdown (F12):"));
            GridPane denomGrid = new GridPane();
            denomGrid.setHgap(8);
            denomGrid.setVgap(5);
            int row = 0;
            for (int d : DENOMINATIONS) {
                TextField tf = new TextField("0");
                tf.setPrefWidth(65);
                denomFields.put(d, tf);
                Label lblVal = new Label("= ₹ 0.00");
                lblVal.getStyleClass().add("secondary-text");
                tf.textProperty().addListener((obs, o, n) -> updateDenomTotal(denomFields, lblDenomTotal));
                denomGrid.addRow(row++, new Label("₹ " + d + " ×"), tf, lblVal);
            }
            content.getChildren().addAll(denomGrid, lblDenomTotal);
        }

        Label lblError = new Label();
        lblError.getStyleClass().add("negative-text");

        Button btnSave = new Button("Accept (Ctrl+A)");
        btnSave.getStyleClass().add("brand-primary-btn");
        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");

        AtomicReference<BankAllocation> resultRef = new AtomicReference<>();
        Runnable acceptAction = () -> {
            BankTransactionType txnType = cmbTxnType.getValue() != null ? cmbTxnType.getValue() : BankTransactionType.OTHER;
            String instNo = trimOrNull(txtInstNo.getText());
            String utr = trimOrNull(txtUtr.getText());
            if (utr == null && (txnType == BankTransactionType.NEFT || txnType == BankTransactionType.RTGS
                    || txnType == BankTransactionType.IMPS || txnType == BankTransactionType.UPI)) {
                utr = instNo;
            }
            String fav = voucherType == VoucherParentType.RECEIPT ? null : trimOrNull(txtFavouringOrBank.getText());
            String bankName = voucherType == VoucherParentType.RECEIPT ? trimOrNull(txtFavouringOrBank.getText()) : bankOrCashLedger.bankName();
            String denomJson = showCashDenomination ? buildDenominationJson(denomFields) : null;

            resultRef.set(new BankAllocation(
                    existing != null ? existing.id() : 0L,
                    existing != null ? existing.voucherId() : 0L,
                    existing != null ? existing.voucherEntryId() : null,
                    bankOrCashLedger.id(),
                    bankOrCashLedger.name(),
                    txnType,
                    instNo,
                    dpInstDate.getValue(),
                    fav,
                    bankName,
                    null,
                    utr,
                    MoneyUtils.scaleInternal(amount),
                    denomJson
            ));
            dialog.close();
        };

        btnSave.setOnAction(e -> acceptAction.run());
        btnCancel.setOnAction(e -> dialog.close());

        content.getChildren().addAll(lblError, new HBox(8, btnCancel, btnSave));

        Scene scene = new Scene(content);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            } else if (event.isControlDown() && event.getCode() == KeyCode.A) {
                acceptAction.run();
                event.consume();
            } else if (event.getCode() == KeyCode.ENTER && !(event.getTarget() instanceof Button)) {
                if (event.getTarget() == txtUtr) {
                    acceptAction.run();
                } else {
                    if (event.getTarget() instanceof Node n) {
                        n.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, false, false, false, false));
                    }
                }
            }
        });

        dialog.setScene(scene);
        dialog.sizeToScene();
        dialog.setResizable(false);
        dialog.setOnHidden(e -> context.getFocusStack().popAndRestore());
        dialog.showAndWait();
        return Optional.ofNullable(resultRef.get());
    }

    private static void updateDenomTotal(Map<Integer, TextField> fields, Label lblTotal) {
        BigDecimal total = MoneyUtils.ZERO;
        for (Map.Entry<Integer, TextField> e : fields.entrySet()) {
            long count = parseLongSafe(e.getValue().getText());
            BigDecimal lineVal = MoneyUtils.multiply(BigDecimal.valueOf(e.getKey()), BigDecimal.valueOf(count));
            total = MoneyUtils.add(total, lineVal);
        }
        lblTotal.setText("Denomination Total: ₹ " + IndianCurrencyFormatter.format(total));
    }

    private static String buildDenominationJson(Map<Integer, TextField> fields) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<Integer, TextField> e : fields.entrySet()) {
            long count = parseLongSafe(e.getValue().getText());
            if (count > 0) {
                if (!first) sb.append(',');
                sb.append('"').append(e.getKey()).append("\":").append(count);
                first = false;
            }
        }
        sb.append('}');
        return first ? null : sb.toString();
    }

    private static long parseLongSafe(String raw) {
        if (raw == null || raw.isBlank()) return 0L;
        try {
            return Math.max(0L, Long.parseLong(raw.trim()));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String trimOrNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}

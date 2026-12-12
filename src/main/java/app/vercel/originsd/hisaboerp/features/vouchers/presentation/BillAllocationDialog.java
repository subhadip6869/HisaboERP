package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillRefType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.PendingBill;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Keyboard-driven Bill-by-Bill Allocation modal for Payment, Receipt, and Journal vouchers.
 * Displays pending unpaid invoices for Against Ref settlement, plus Advance, New Ref, and On Account.
 */
public final class BillAllocationDialog {

    private BillAllocationDialog() {
    }

    public static Optional<List<BillAllocation>> showAndWait(
            ApplicationContext context,
            Window owner,
            Node returnFocusTarget,
            Ledger partyLedger,
            DrCr entrySide,
            BigDecimal targetAmount,
            LocalDate voucherDate,
            List<PendingBill> pendingBills,
            List<BillAllocation> existingAllocations
    ) {
        if (partyLedger == null) {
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
        dialog.setTitle("Bill-wise Details — " + partyLedger.name());
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        BigDecimal totalTarget = MoneyUtils.scaleInternal(targetAmount);
        ObservableList<BillAllocation> rows = FXCollections.observableArrayList();
        if (existingAllocations != null && !existingAllocations.isEmpty()) {
            rows.addAll(existingAllocations);
        }

        Label lblTarget = new Label("Voucher Entry: ₹ " + IndianCurrencyFormatter.formatWithDrCr(totalTarget, entrySide));
        lblTarget.getStyleClass().add("debit-text");
        Label lblRemaining = new Label();
        lblRemaining.getStyleClass().add("warning-text");
        Runnable updateRemaining = () -> {
            BigDecimal allocated = rows.stream().map(BillAllocation::amount).reduce(MoneyUtils.ZERO, MoneyUtils::add);
            BigDecimal rem = MoneyUtils.subtract(totalTarget, allocated);
            lblRemaining.setText("Unallocated: ₹ " + IndianCurrencyFormatter.format(rem.max(MoneyUtils.ZERO)));
        };
        updateRemaining.run();

        // Pending Bills selector table (click or Enter to auto-fill Against Ref!)
        TableView<PendingBill> tblPending = new TableView<>(FXCollections.observableArrayList(pendingBills));
        tblPending.setPrefHeight(130);
        TableColumn<PendingBill, String> colBillName = new TableColumn<>("Pending Bill #");
        colBillName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().billName()));
        colBillName.setPrefWidth(130);
        TableColumn<PendingBill, String> colBillDate = new TableColumn<>("Date");
        colBillDate.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().billDate() == null ? "" : c.getValue().billDate().toString()));
        colBillDate.setPrefWidth(95);
        TableColumn<PendingBill, String> colOrig = new TableColumn<>("Original");
        colOrig.setCellValueFactory(c -> new SimpleStringProperty(IndianCurrencyFormatter.format(c.getValue().originalAmount())));
        colOrig.getStyleClass().add("money-cell");
        colOrig.setPrefWidth(105);
        TableColumn<PendingBill, String> colPending = new TableColumn<>("Balance Due");
        colPending.setCellValueFactory(c -> new SimpleStringProperty(
                IndianCurrencyFormatter.formatWithDrCr(c.getValue().pendingAmount(), c.getValue().originalSide())));
        colPending.getStyleClass().add("money-cell");
        colPending.setPrefWidth(130);
        tblPending.getColumns().addAll(List.of(colBillName, colBillDate, colOrig, colPending));

        // Input row for adding an allocation
        ComboBox<BillRefType> cmbMethod = new ComboBox<>(FXCollections.observableArrayList(BillRefType.values()));
        cmbMethod.setConverter(new StringConverter<>() {
            @Override public String toString(BillRefType r) { return r == null ? "" : r.getLabel(); }
            @Override public BillRefType fromString(String s) { return null; }
        });
        cmbMethod.setValue(pendingBills.isEmpty() ? BillRefType.NEW_REF : BillRefType.AGAINST_REF);
        cmbMethod.setPrefWidth(115);

        TextField txtBillName = new TextField();
        txtBillName.setPromptText("Bill / Ref Name");
        HBox.setHgrow(txtBillName, Priority.ALWAYS);

        TextField txtAmount = new TextField(MoneyUtils.scaleDisplay(totalTarget).toPlainString());
        txtAmount.setPrefWidth(115);

        AtomicReference<Long> selectedPendingId = new AtomicReference<>(null);
        tblPending.getSelectionModel().selectedItemProperty().addListener((obs, o, bill) -> {
            if (bill != null) {
                cmbMethod.setValue(BillRefType.AGAINST_REF);
                txtBillName.setText(bill.billName());
                BigDecimal alreadyAllocated = rows.stream().map(BillAllocation::amount).reduce(MoneyUtils.ZERO, MoneyUtils::add);
                BigDecimal remTarget = MoneyUtils.subtract(totalTarget, alreadyAllocated).max(MoneyUtils.ZERO);
                BigDecimal fill = remTarget.min(bill.pendingAmount());
                if (!MoneyUtils.isPositive(fill)) {
                    fill = bill.pendingAmount();
                }
                txtAmount.setText(MoneyUtils.scaleDisplay(fill).toPlainString());
                selectedPendingId.set(bill.billAllocationId());
            }
        });
        if (!pendingBills.isEmpty()) {
            tblPending.getSelectionModel().selectFirst();
        }

        cmbMethod.valueProperty().addListener((obs, o, n) -> {
            if (n == BillRefType.ON_ACCOUNT) {
                txtBillName.setText("On Account");
                selectedPendingId.set(null);
            } else if (n != BillRefType.AGAINST_REF) {
                selectedPendingId.set(null);
            }
        });

        Label lblError = new Label();
        lblError.getStyleClass().add("negative-text");

        Button btnAdd = new Button("+ Add");
        btnAdd.getStyleClass().add("top-icon-btn");
        Runnable addLineAction = () -> {
            lblError.setText("");
            try {
                BillRefType method = cmbMethod.getValue() != null ? cmbMethod.getValue() : BillRefType.ON_ACCOUNT;
                String name = txtBillName.getText() == null ? "" : txtBillName.getText().trim();
                if (method == BillRefType.ON_ACCOUNT && name.isEmpty()) {
                    name = "On Account";
                }
                if (name.isEmpty()) {
                    lblError.setText("Enter a Bill / Reference Name.");
                    txtBillName.requestFocus();
                    return;
                }
                BigDecimal amt = MoneyUtils.of(txtAmount.getText());
                if (!MoneyUtils.isPositive(amt)) {
                    lblError.setText("Amount must be greater than zero.");
                    txtAmount.requestFocus();
                    return;
                }
                BigDecimal existingSum = rows.stream().map(BillAllocation::amount).reduce(MoneyUtils.ZERO, MoneyUtils::add);
                if (MoneyUtils.add(existingSum, amt).compareTo(totalTarget) > 0) {
                    lblError.setText("Allocated total cannot exceed voucher amount.");
                    return;
                }
                LocalDate bDate = voucherDate != null ? voucherDate : LocalDate.now();
                LocalDate dDate = partyLedger.creditDays() > 0 ? bDate.plusDays(partyLedger.creditDays()) : bDate;
                rows.add(new BillAllocation(
                        0L, 0L, null, partyLedger.id(), partyLedger.name(),
                        method, name, bDate, dDate, entrySide, amt,
                        method == BillRefType.AGAINST_REF ? selectedPendingId.get() : null
                ));
                updateRemaining.run();
                BigDecimal rem = MoneyUtils.subtract(totalTarget, MoneyUtils.add(existingSum, amt));
                txtAmount.setText(MoneyUtils.scaleDisplay(rem.max(MoneyUtils.ZERO)).toPlainString());
                if (method != BillRefType.AGAINST_REF) {
                    txtBillName.clear();
                }
                selectedPendingId.set(null);
            } catch (Exception ex) {
                lblError.setText("Invalid amount: " + ex.getMessage());
            }
        };
        btnAdd.setOnAction(e -> addLineAction.run());

        // Allocated rows table
        TableView<BillAllocation> tblAllocated = new TableView<>(rows);
        tblAllocated.setPrefHeight(120);
        TableColumn<BillAllocation, String> colType = new TableColumn<>("Type of Ref");
        colType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().refType().getLabel()));
        colType.setPrefWidth(105);
        TableColumn<BillAllocation, String> colName = new TableColumn<>("Name");
        colName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().billName()));
        colName.setPrefWidth(180);
        TableColumn<BillAllocation, String> colAmt = new TableColumn<>("Amount");
        colAmt.setCellValueFactory(c -> new SimpleStringProperty(
                IndianCurrencyFormatter.formatWithDrCr(c.getValue().amount(), c.getValue().drCr())));
        colAmt.getStyleClass().add("money-cell");
        colAmt.setPrefWidth(140);
        tblAllocated.getColumns().addAll(List.of(colType, colName, colAmt));

        Button btnRemove = new Button("Remove Selected");
        btnRemove.getStyleClass().add("top-icon-btn");
        btnRemove.setOnAction(e -> {
            BillAllocation sel = tblAllocated.getSelectionModel().getSelectedItem();
            if (sel != null) {
                rows.remove(sel);
                updateRemaining.run();
            }
        });

        Button btnAccept = new Button("Accept Bills (Ctrl+A)");
        btnAccept.getStyleClass().add("brand-primary-btn");
        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");

        AtomicReference<List<BillAllocation>> resultRef = new AtomicReference<>();
        Runnable acceptAction = () -> {
            if (rows.isEmpty() && MoneyUtils.isPositive(totalTarget)) {
                addLineAction.run();
                if (rows.isEmpty()) {
                    return;
                }
            }
            resultRef.set(new ArrayList<>(rows));
            dialog.close();
        };
        btnAccept.setOnAction(e -> acceptAction.run());
        btnCancel.setOnAction(e -> dialog.close());

        HBox headerBar = new HBox(12, lblTarget, new Region(), lblRemaining);
        HBox.setHgrow(headerBar.getChildren().get(1), Priority.ALWAYS);
        HBox entryBar = new HBox(8, cmbMethod, txtBillName, txtAmount, btnAdd);
        HBox footerBar = new HBox(8, btnRemove, new Region(), btnCancel, btnAccept);
        HBox.setHgrow(footerBar.getChildren().get(1), Priority.ALWAYS);

        VBox root = new VBox(10,
                headerBar,
                new Label("Pending Invoices (Select for Against Ref):"),
                tblPending,
                new Label("Add Allocation:"),
                entryBar,
                tblAllocated,
                lblError,
                footerBar
        );
        root.setPadding(new Insets(14));
        root.setPrefWidth(540);

        Scene scene = new Scene(root);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            } else if (event.isControlDown() && event.getCode() == KeyCode.A) {
                acceptAction.run();
                event.consume();
            } else if (event.getCode() == KeyCode.ENTER && event.getTarget() == txtAmount) {
                addLineAction.run();
                event.consume();
            }
        });

        dialog.setScene(scene);
        dialog.sizeToScene();
        dialog.setOnHidden(e -> context.getFocusStack().popAndRestore());
        dialog.showAndWait();
        return Optional.ofNullable(resultRef.get());
    }
}

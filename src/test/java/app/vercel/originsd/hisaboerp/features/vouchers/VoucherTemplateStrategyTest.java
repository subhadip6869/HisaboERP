package app.vercel.originsd.hisaboerp.features.vouchers;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateStrategy;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateStrategyRegistry;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VoucherTemplateStrategyTest {

    private final VoucherTemplateStrategyRegistry registry = VoucherTemplateStrategyRegistry.createDefault();

    @Test
    void mapsEveryVoucherTypeToItsDefaultTemplateAndCtrlHCycle() {
        assertThat(registry.getStrategy(VoucherParentType.CONTRA).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY);
        assertThat(registry.getStrategy(VoucherParentType.PAYMENT).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY);
        assertThat(registry.getStrategy(VoucherParentType.RECEIPT).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY);
        assertThat(registry.getStrategy(VoucherParentType.JOURNAL).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.DOUBLE_ENTRY);
        assertThat(registry.getStrategy(VoucherParentType.SALES).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.ITEM_INVOICE);
        assertThat(registry.getStrategy(VoucherParentType.PURCHASE).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.ITEM_INVOICE);
        assertThat(registry.getStrategy(VoucherParentType.CREDIT_NOTE).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.ITEM_INVOICE);
        assertThat(registry.getStrategy(VoucherParentType.DEBIT_NOTE).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.ITEM_INVOICE);
        assertThat(registry.getStrategy(VoucherParentType.STOCK_JOURNAL).defaultTemplateMode())
                .isEqualTo(VoucherTemplateMode.STOCK_JOURNAL);

        // Sales cycles Item Invoice -> Accounting Invoice -> Double Entry -> Item Invoice
        VoucherTemplateStrategy sales = registry.getStrategy(VoucherParentType.SALES);
        assertThat(sales.nextMode(VoucherTemplateMode.ITEM_INVOICE)).isEqualTo(VoucherTemplateMode.ACCOUNTING_INVOICE);
        assertThat(sales.nextMode(VoucherTemplateMode.ACCOUNTING_INVOICE)).isEqualTo(VoucherTemplateMode.DOUBLE_ENTRY);
        assertThat(sales.nextMode(VoucherTemplateMode.DOUBLE_ENTRY)).isEqualTo(VoucherTemplateMode.ITEM_INVOICE);

        // Journal stays in Double-Entry only
        VoucherTemplateStrategy journal = registry.getStrategy(VoucherParentType.JOURNAL);
        assertThat(journal.nextMode(VoucherTemplateMode.DOUBLE_ENTRY)).isEqualTo(VoucherTemplateMode.DOUBLE_ENTRY);
    }

    @Test
    void assignsDistinctVisualBadgeClassesAndEnforcesJournalCashBankFilter() {
        assertThat(registry.getStrategy(VoucherParentType.SALES).badgeStyleClass()).isEqualTo("voucher-badge-sales");
        assertThat(registry.getStrategy(VoucherParentType.PURCHASE).badgeStyleClass()).isEqualTo("voucher-badge-purchase");
        assertThat(registry.getStrategy(VoucherParentType.RECEIPT).badgeStyleClass()).isEqualTo("voucher-badge-receipt");
        assertThat(registry.getStrategy(VoucherParentType.PAYMENT).badgeStyleClass()).isEqualTo("voucher-badge-payment");
        assertThat(registry.getStrategy(VoucherParentType.CONTRA).badgeStyleClass()).isEqualTo("voucher-badge-contra");
        assertThat(registry.getStrategy(VoucherParentType.JOURNAL).badgeStyleClass()).isEqualTo("voucher-badge-journal");
        assertThat(registry.getStrategy(VoucherParentType.CREDIT_NOTE).badgeStyleClass()).isEqualTo("voucher-badge-note");
        assertThat(registry.getStrategy(VoucherParentType.DEBIT_NOTE).badgeStyleClass()).isEqualTo("voucher-badge-note");
        assertThat(registry.getStrategy(VoucherParentType.STOCK_JOURNAL).badgeStyleClass()).isEqualTo("voucher-badge-stock");

        Ledger cash = new Ledger(1, "Cash", null, 1, "Cash-in-Hand",
                BigDecimal.ZERO, DrCr.DR, BigDecimal.ZERO, DrCr.DR, null, "19", null, null,
                BigDecimal.ZERO, 0, null, null, null, true, true);
        Ledger bank = new Ledger(2, "HDFC Bank", null, 2, "Bank Accounts",
                BigDecimal.ZERO, DrCr.DR, BigDecimal.ZERO, DrCr.DR, null, "19", null, null,
                BigDecimal.ZERO, 0, null, null, null, false, true);
        Ledger rent = new Ledger(3, "Office Rent", null, 3, "Indirect Expenses",
                BigDecimal.ZERO, DrCr.DR, BigDecimal.ZERO, DrCr.DR, null, "19", null, null,
                BigDecimal.ZERO, 0, null, null, null, false, true);

        VoucherTemplateStrategy contra = registry.getStrategy(VoucherParentType.CONTRA);
        assertThat(contra.filterHeaderLedgers(List.of(cash, bank, rent))).containsExactlyInAnyOrder(cash, bank);

        VoucherTemplateStrategy journal = registry.getStrategy(VoucherParentType.JOURNAL);
        VoucherF12Config defaultCfg = VoucherF12Config.defaults();
        assertThat(journal.filterDetailLedgers(List.of(cash, bank, rent), defaultCfg)).containsExactly(rent);

        VoucherF12Config allowCashBankCfg = defaultCfg.withAllowCashBankInJournal(true);
        assertThat(journal.filterDetailLedgers(List.of(cash, bank, rent), allowCashBankCfg))
                .containsExactlyInAnyOrder(cash, bank, rent);
    }
}

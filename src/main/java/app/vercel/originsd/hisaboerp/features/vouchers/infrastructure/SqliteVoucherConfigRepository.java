package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.SideLabelStyle;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateStrategyRegistry;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Persists F12 voucher configuration toggles in the per-company SQLite {@code voucher_configurations} table.
 */
public final class SqliteVoucherConfigRepository implements VoucherConfigRepository {

    private final TransactionManager transactionManager;

    public SqliteVoucherConfigRepository(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public VoucherF12Config loadConfig() {
        String sql = "SELECT config_key, config_value FROM voucher_configurations";
        Map<String, String> values = transactionManager.executeReadOnly(conn -> {
            Map<String, String> map = new HashMap<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getString("config_key"), rs.getString("config_value"));
                }
            }
            return map;
        });

        VoucherF12Config def = VoucherF12Config.defaults();
        SideLabelStyle labelStyle = parseEnum(
                values.get(VoucherTemplateStrategyRegistry.F12_SIDE_LABELS),
                def.sideLabelStyle()
        );
        return new VoucherF12Config(
                labelStyle,
                parseBool(values.get(VoucherTemplateStrategyRegistry.F12_SHOW_DISCOUNT), def.showDiscountColumn()),
                parseBool(values.get(VoucherTemplateStrategyRegistry.F12_SHOW_GODOWN), def.showGodownColumn()),
                parseBool(values.get(VoucherTemplateStrategyRegistry.F12_BILL_BY_BILL), def.enableBillByBill()),
                parseBool(values.get(VoucherTemplateStrategyRegistry.F12_ALLOW_CASH_BANK_JOURNAL), def.allowCashBankInJournal()),
                parseBool(values.get(VoucherTemplateStrategyRegistry.F12_BUYER_DISPATCH), def.showBuyerDispatchDetails()),
                parseBool(values.get(VoucherTemplateStrategyRegistry.F12_COST_CENTRE), def.showCostCentre()),
                parseBool(values.get(VoucherTemplateStrategyRegistry.F12_CASH_DENOMINATION), def.enableCashDenomination()),
                parseBool(values.get(VoucherTemplateStrategyRegistry.F12_PRINT_AFTER_SAVE), def.printImmediatelyAfterSave())
        );
    }

    @Override
    public void saveConfig(VoucherF12Config config) {
        Objects.requireNonNull(config, "config must not be null");
        String sql = """
                INSERT INTO voucher_configurations (config_key, config_value, updated_at)
                VALUES (?, ?, datetime('now'))
                ON CONFLICT(config_key) DO UPDATE SET
                    config_value = excluded.config_value,
                    updated_at = datetime('now')
                """;
        Map<String, String> entries = Map.of(
                VoucherTemplateStrategyRegistry.F12_SIDE_LABELS, config.sideLabelStyle().name(),
                VoucherTemplateStrategyRegistry.F12_SHOW_DISCOUNT, Boolean.toString(config.showDiscountColumn()),
                VoucherTemplateStrategyRegistry.F12_SHOW_GODOWN, Boolean.toString(config.showGodownColumn()),
                VoucherTemplateStrategyRegistry.F12_BILL_BY_BILL, Boolean.toString(config.enableBillByBill()),
                VoucherTemplateStrategyRegistry.F12_ALLOW_CASH_BANK_JOURNAL, Boolean.toString(config.allowCashBankInJournal()),
                VoucherTemplateStrategyRegistry.F12_BUYER_DISPATCH, Boolean.toString(config.showBuyerDispatchDetails()),
                VoucherTemplateStrategyRegistry.F12_COST_CENTRE, Boolean.toString(config.showCostCentre()),
                VoucherTemplateStrategyRegistry.F12_CASH_DENOMINATION, Boolean.toString(config.enableCashDenomination()),
                VoucherTemplateStrategyRegistry.F12_PRINT_AFTER_SAVE, Boolean.toString(config.printImmediatelyAfterSave())
        );

        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (Map.Entry<String, String> e : entries.entrySet()) {
                    ps.setString(1, e.getKey());
                    ps.setString(2, e.getValue());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    private static boolean parseBool(String raw, boolean fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return Boolean.parseBoolean(raw.trim());
    }

    private static SideLabelStyle parseEnum(String raw, SideLabelStyle fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return SideLabelStyle.valueOf(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}

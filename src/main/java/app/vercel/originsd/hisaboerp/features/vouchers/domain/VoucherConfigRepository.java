package app.vercel.originsd.hisaboerp.features.vouchers.domain;

/**
 * Repository contract for persisting per-company F12 Voucher Configuration toggles.
 */
public interface VoucherConfigRepository {

    VoucherF12Config loadConfig();

    void saveConfig(VoucherF12Config config);
}

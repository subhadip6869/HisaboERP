package app.vercel.originsd.hisaboerp.features.company.domain;

/**
 * Categorized per-company feature flags and statutory configuration persisted in SQLite.
 */
public record CompanyFeatures(
        // A. Accounting Features
        boolean enableBillByBill,
        boolean enableCostCentres,
        boolean enableCreditLimitChecks,
        boolean enableBankingBrs,
        // B. Inventory Features
        boolean enableInventory,
        boolean integrateAccountsWithInventory,
        boolean enableMultipleGodowns,
        boolean enableAlternateUnits,
        boolean enableSeparateDiscountCol,
        boolean blockNegativeStock,
        // C. Statutory & Taxation Features
        boolean enableGst,
        String gstin,
        String gstRegType,
        String stateCode,
        String stateName,
        String gstPeriodicity,
        boolean enableTds,
        String tdsTan,
        String tdsDeductorType
) {
    public CompanyFeatures {
        if (gstRegType == null || gstRegType.isBlank()) {
            gstRegType = "Regular";
        }
        if (gstPeriodicity == null || gstPeriodicity.isBlank()) {
            gstPeriodicity = "Monthly";
        }
        if (tdsDeductorType == null || tdsDeductorType.isBlank()) {
            tdsDeductorType = "Company";
        }
        if (stateCode == null || stateCode.isBlank()) {
            stateCode = "19";
        }
        if (stateName == null || stateName.isBlank()) {
            stateName = "West Bengal";
        }
    }

    public static CompanyFeatures defaults() {
        return new CompanyFeatures(
                true, false, true, true,
                true, true, true, true, true, false,
                true, null, "Regular", "19", "West Bengal", "Monthly",
                false, null, "Company"
        );
    }

    public static CompanyFeatures fromProfile(CompanyProfile profile) {
        if (profile == null) {
            return defaults();
        }
        return new CompanyFeatures(
                profile.enableBillByBill(),
                profile.enableCostCentres(),
                profile.enableCreditLimitChecks(),
                profile.enableBankingBrs(),
                profile.enableInventory(),
                profile.integrateAccountsWithInventory(),
                profile.enableMultipleGodowns(),
                profile.enableAlternateUnits(),
                profile.enableSeparateDiscountCol(),
                profile.blockNegativeStock(),
                profile.enableGst(),
                profile.gstin(),
                profile.gstRegType(),
                profile.stateCode(),
                profile.stateName(),
                profile.gstPeriodicity(),
                profile.enableTds(),
                profile.tdsTan(),
                profile.tdsDeductorType()
        );
    }
}

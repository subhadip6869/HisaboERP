package app.vercel.originsd.hisaboerp.features.company.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Pure domain entity representing a local company database profile.
 */
public record CompanyProfile(
        long id,
        String companyCode,
        String name,
        String mailingName,
        String address,
        String stateName,
        String stateCode,
        String pincode,
        String phone,
        String email,
        String gstin,
        String pan,
        LocalDate financialYearStart,
        LocalDate booksBeginningFrom,
        String baseCurrencySymbol,
        String baseCurrencyName,
        int decimalPlaces,
        boolean enableInventory,
        boolean enableGst,
        boolean enableTds,
        boolean enableCostCentres,
        boolean enableBillByBill,
        boolean enableCreditLimitChecks,
        boolean enableBankingBrs,
        boolean integrateAccountsWithInventory,
        boolean enableMultipleGodowns,
        boolean enableAlternateUnits,
        boolean enableSeparateDiscountCol,
        boolean blockNegativeStock,
        String gstRegType,
        String gstPeriodicity,
        String tdsTan,
        String tdsDeductorType
) {
    public CompanyProfile(
            long id,
            String companyCode,
            String name,
            String mailingName,
            String address,
            String stateName,
            String stateCode,
            String pincode,
            String phone,
            String email,
            String gstin,
            String pan,
            LocalDate financialYearStart,
            LocalDate booksBeginningFrom,
            String baseCurrencySymbol,
            String baseCurrencyName,
            int decimalPlaces,
            boolean enableInventory,
            boolean enableGst,
            boolean enableTds,
            boolean enableCostCentres
    ) {
        this(id, companyCode, name, mailingName, address, stateName, stateCode,
                pincode, phone, email, gstin, pan, financialYearStart, booksBeginningFrom,
                baseCurrencySymbol, baseCurrencyName, decimalPlaces,
                enableInventory, enableGst, enableTds, enableCostCentres,
                true, true, true,
                true, true, true, true, false,
                "Regular", "Monthly", null, "Company");
    }

    public CompanyProfile {
        Objects.requireNonNull(companyCode, "companyCode must not be null");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Company name must not be blank");
        }
        if (mailingName == null || mailingName.isBlank()) {
            mailingName = name;
        }
        Objects.requireNonNull(financialYearStart, "financialYearStart must not be null");
        if (booksBeginningFrom == null) {
            booksBeginningFrom = financialYearStart;
        }
        if (baseCurrencySymbol == null || baseCurrencySymbol.isBlank()) {
            baseCurrencySymbol = "₹";
        }
        if (baseCurrencyName == null || baseCurrencyName.isBlank()) {
            baseCurrencyName = "INR";
        }
        if (gstRegType == null || gstRegType.isBlank()) {
            gstRegType = "Regular";
        }
        if (gstPeriodicity == null || gstPeriodicity.isBlank()) {
            gstPeriodicity = "Monthly";
        }
        if (tdsDeductorType == null || tdsDeductorType.isBlank()) {
            tdsDeductorType = "Company";
        }
    }

    public CompanyFeatures toFeatures() {
        return CompanyFeatures.fromProfile(this);
    }
}

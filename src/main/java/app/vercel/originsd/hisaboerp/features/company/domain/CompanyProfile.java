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
        boolean enableCostCentres
) {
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
    }
}

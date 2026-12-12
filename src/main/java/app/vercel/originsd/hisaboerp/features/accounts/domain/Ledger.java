package app.vercel.originsd.hisaboerp.features.accounts.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstRegistrationType;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Pure domain entity representing an Accounting Ledger.
 */
public record Ledger(
        long id,
        String name,
        String alias,
        long groupId,
        String groupName,
        BigDecimal openingBalance,
        DrCr openingBalanceType,
        BigDecimal currentBalance,
        DrCr currentBalanceType,
        String gstin,
        String stateCode,
        String pan,
        GstRegistrationType registrationType,
        BigDecimal creditLimit,
        int creditDays,
        String bankAccountNo,
        String ifscCode,
        String bankName,
        boolean systemDefault,
        boolean active,
        boolean billWiseEnabled,
        boolean costCentresEnabled,
        String stateName,
        String address,
        String phone,
        String email,
        String bankAccountHolder,
        String bankBranch,
        String taxType,
        String taxHead,
        BigDecimal taxRate,
        boolean gstApplicable,
        String hsnSac,
        boolean tdsDeductible,
        String tdsDeducteeType,
        Long defaultTdsSectionId
) {
    public Ledger(
            long id,
            String name,
            String alias,
            long groupId,
            String groupName,
            BigDecimal openingBalance,
            DrCr openingBalanceType,
            BigDecimal currentBalance,
            DrCr currentBalanceType,
            String gstin,
            String stateCode,
            String pan,
            GstRegistrationType registrationType,
            BigDecimal creditLimit,
            int creditDays,
            String bankAccountNo,
            String ifscCode,
            String bankName,
            boolean systemDefault,
            boolean active,
            boolean billWiseEnabled,
            boolean costCentresEnabled,
            String stateName,
            String address,
            String phone,
            String email,
            String bankAccountHolder,
            String bankBranch,
            String taxType,
            String taxHead,
            BigDecimal taxRate,
            boolean gstApplicable,
            String hsnSac
    ) {
        this(id, name, alias, groupId, groupName,
                openingBalance, openingBalanceType, currentBalance, currentBalanceType,
                gstin, stateCode, pan, registrationType, creditLimit, creditDays,
                bankAccountNo, ifscCode, bankName, systemDefault, active,
                billWiseEnabled, costCentresEnabled, stateName, address, phone, email,
                bankAccountHolder, bankBranch, taxType, taxHead, taxRate, gstApplicable, hsnSac,
                false, "Company", null);
    }
    public Ledger(
            long id,
            String name,
            String alias,
            long groupId,
            String groupName,
            BigDecimal openingBalance,
            DrCr openingBalanceType,
            BigDecimal currentBalance,
            DrCr currentBalanceType,
            String gstin,
            String stateCode,
            String pan,
            GstRegistrationType registrationType,
            BigDecimal creditLimit,
            int creditDays,
            String bankAccountNo,
            String ifscCode,
            String bankName,
            boolean systemDefault,
            boolean active
    ) {
        this(
                id, name, alias, groupId, groupName,
                openingBalance, openingBalanceType, currentBalance, currentBalanceType,
                gstin, stateCode, pan, registrationType, creditLimit, creditDays,
                bankAccountNo, ifscCode, bankName, systemDefault, active,
                isDefaultBillWiseGroup(groupName), false
        );
    }

    public Ledger(
            long id,
            String name,
            String alias,
            long groupId,
            String groupName,
            BigDecimal openingBalance,
            DrCr openingBalanceType,
            BigDecimal currentBalance,
            DrCr currentBalanceType,
            String gstin,
            String stateCode,
            String pan,
            GstRegistrationType registrationType,
            BigDecimal creditLimit,
            int creditDays,
            String bankAccountNo,
            String ifscCode,
            String bankName,
            boolean systemDefault,
            boolean active,
            boolean billWiseEnabled,
            boolean costCentresEnabled
    ) {
        this(
                id, name, alias, groupId, groupName,
                openingBalance, openingBalanceType, currentBalance, currentBalanceType,
                gstin, stateCode, pan, registrationType, creditLimit, creditDays,
                bankAccountNo, ifscCode, bankName, systemDefault, active,
                billWiseEnabled, costCentresEnabled,
                null, null, null, null, null, null, null, null, MoneyUtils.ZERO, false, null,
                false, "Company", null
        );
    }

    public static boolean isDefaultBillWiseGroup(String groupName) {
        return "Sundry Debtors".equalsIgnoreCase(groupName)
                || "Sundry Creditors".equalsIgnoreCase(groupName);
    }

    public Ledger {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Ledger name must not be blank");
        }
        if (groupId <= 0) {
            throw new IllegalArgumentException("Ledger must belong to a valid Account Group");
        }
        openingBalance = MoneyUtils.scaleInternal(openingBalance);
        currentBalance = MoneyUtils.scaleInternal(currentBalance);
        creditLimit = MoneyUtils.scaleInternal(creditLimit);
        taxRate = MoneyUtils.scaleInternal(taxRate);
        Objects.requireNonNull(openingBalanceType, "openingBalanceType must not be null");
        Objects.requireNonNull(currentBalanceType, "currentBalanceType must not be null");
        if (registrationType == null) {
            registrationType = GstRegistrationType.REGULAR;
        }
    }
}

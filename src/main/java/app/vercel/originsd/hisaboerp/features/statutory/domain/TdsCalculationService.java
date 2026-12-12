package app.vercel.originsd.hisaboerp.features.statutory.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Pure Java BigDecimal TDS calculator enforcing Section 206AA (20% higher rate when Party PAN is missing).
 */
public final class TdsCalculationService {

    private static final BigDecimal SECTION_206AA_RATE = new BigDecimal("20.0000");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public record TdsResult(
            BigDecimal grossAmount,
            BigDecimal appliedRate,
            BigDecimal tdsAmount,
            BigDecimal netPayable,
            boolean panMissing206aa,
            String warningMessage
    ) {
    }

    private TdsCalculationService() {
    }

    public static boolean isValidPan(String pan) {
        if (pan == null) {
            return false;
        }
        return pan.trim().toUpperCase().matches("^[A-Z]{5}[0-9]{4}[A-Z]$");
    }

    public static TdsResult calculate(
            BigDecimal grossAmount,
            TdsSection section,
            String deducteeType,
            String partyPan
    ) {
        Objects.requireNonNull(section, "section must not be null");
        BigDecimal gross = MoneyUtils.scaleInternal(grossAmount);
        if (!MoneyUtils.isPositive(gross)) {
            return new TdsResult(MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, false, "");
        }

        boolean individual = deducteeType != null && deducteeType.toLowerCase().contains("individual");
        BigDecimal sectionRate = individual ? section.rateIndividual() : section.rateOther();
        boolean panMissing = !isValidPan(partyPan);
        BigDecimal appliedRate = panMissing ? sectionRate.max(SECTION_206AA_RATE) : sectionRate;

        BigDecimal rawTds = gross.multiply(appliedRate).divide(HUNDRED, MoneyUtils.DISPLAY_SCALE, RoundingMode.HALF_UP);
        BigDecimal tdsAmount = MoneyUtils.scaleInternal(rawTds);
        BigDecimal netPayable = MoneyUtils.scaleInternal(gross.subtract(tdsAmount));
        String warning = panMissing
                ? "Section 206AA: Party PAN missing/invalid — 20% higher TDS rate applied."
                : "";
        return new TdsResult(gross, appliedRate, tdsAmount, netPayable, panMissing, warning);
    }
}

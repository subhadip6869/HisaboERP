package app.vercel.originsd.hisaboerp.features.statutory.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;

/**
 * Pure domain entity for Indian Income Tax TDS Sections (194C, 194J, 194H, 194I, 194A, etc.).
 */
public record TdsSection(
        long id,
        String sectionCode,
        String description,
        BigDecimal rateIndividual,
        BigDecimal rateOther,
        BigDecimal thresholdLimit,
        boolean active
) {
    public TdsSection {
        rateIndividual = MoneyUtils.scaleInternal(rateIndividual);
        rateOther = MoneyUtils.scaleInternal(rateOther);
        thresholdLimit = MoneyUtils.scaleInternal(thresholdLimit);
    }

    public String displayLabel() {
        return sectionCode + " - " + description + " (" + MoneyUtils.scaleDisplay(rateIndividual)
                + "% / " + MoneyUtils.scaleDisplay(rateOther) + "%)";
    }
}

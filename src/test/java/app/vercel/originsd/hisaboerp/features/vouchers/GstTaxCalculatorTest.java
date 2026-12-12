package app.vercel.originsd.hisaboerp.features.vouchers;

import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.GstSplit;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.InvoiceTaxSummary;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.LineTaxResult;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GstTaxCalculatorTest {

    @Test
    void splitsIntraStateGstEquallyBetweenCgstAndSgst() {
        GstSplit split = GstTaxCalculator.calculate(
                new BigDecimal("10000.00"),
                new BigDecimal("18"),
                "19",
                "19"
        );

        assertThat(split.intraState()).isTrue();
        assertThat(split.cgstAmount()).isEqualByComparingTo("900.0000");
        assertThat(split.sgstAmount()).isEqualByComparingTo("900.0000");
        assertThat(split.igstAmount()).isEqualByComparingTo("0.0000");
        assertThat(split.invoiceTotal()).isEqualByComparingTo("11800.0000");
    }

    @Test
    void appliesIgstForInterStateSupply() {
        GstSplit split = GstTaxCalculator.calculate(
                new BigDecimal("10000.00"),
                new BigDecimal("18"),
                "19",
                "27"
        );

        assertThat(split.intraState()).isFalse();
        assertThat(split.cgstAmount()).isEqualByComparingTo("0.0000");
        assertThat(split.sgstAmount()).isEqualByComparingTo("0.0000");
        assertThat(split.igstAmount()).isEqualByComparingTo("1800.0000");
        assertThat(split.invoiceTotal()).isEqualByComparingTo("11800.0000");
    }

    @Test
    void calculatesLineDiscountAndMultiSlabInvoiceSummaryWithGstinStateResolution() {
        String resolvedPos = GstTaxCalculator.resolvePlaceOfSupplyStateCode(
                "19", "27ABCDE1234F1Z5", null, null
        );
        assertThat(resolvedPos).isEqualTo("27");

        // 10 units @ 1000 with 10% discount = 9000 taxable; 18% IGST = 1620; total = 10620
        LineTaxResult line1 = GstTaxCalculator.calculateLine(
                new BigDecimal("10"),
                new BigDecimal("1000"),
                new BigDecimal("10"),
                new BigDecimal("18"),
                "19",
                resolvedPos
        );
        assertThat(line1.grossAmount()).isEqualByComparingTo("10000.0000");
        assertThat(line1.discountAmount()).isEqualByComparingTo("1000.0000");
        assertThat(line1.taxableValue()).isEqualByComparingTo("9000.0000");
        assertThat(line1.igstAmount()).isEqualByComparingTo("1620.0000");
        assertThat(line1.totalAmount()).isEqualByComparingTo("10620.0000");

        // Second item 5% GST slab: 2000 taxable -> 100 IGST
        LineTaxResult line2 = GstTaxCalculator.calculateLine(
                new BigDecimal("2"),
                new BigDecimal("1000"),
                BigDecimal.ZERO,
                new BigDecimal("5"),
                "19",
                resolvedPos
        );

        VoucherItemLine item1 = new VoucherItemLine(
                0L, 1, VoucherItemLine.LineKind.ITEM, 1L, "Laptop", 10L, "Sales",
                1L, "Main Location", "8471", new BigDecimal("10"), "Nos",
                new BigDecimal("1000"), new BigDecimal("10"), line1.taxableValue(),
                new BigDecimal("18"), line1.cgstAmount(), line1.sgstAmount(), line1.igstAmount(),
                BigDecimal.ZERO, line1.totalAmount()
        );
        VoucherItemLine item2 = new VoucherItemLine(
                0L, 2, VoucherItemLine.LineKind.ITEM, 2L, "Cable", 10L, "Sales",
                1L, "Main Location", "8544", new BigDecimal("2"), "Nos",
                new BigDecimal("1000"), BigDecimal.ZERO, line2.taxableValue(),
                new BigDecimal("5"), line2.cgstAmount(), line2.sgstAmount(), line2.igstAmount(),
                BigDecimal.ZERO, line2.totalAmount()
        );
        VoucherItemLine freight = new VoucherItemLine(
                0L, 3, VoucherItemLine.LineKind.CHARGE, null, "Freight", 11L, "Freight Outward",
                null, null, "9965", BigDecimal.ONE, null,
                new BigDecimal("500"), BigDecimal.ZERO, new BigDecimal("500"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("500")
        );

        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                List.of(item1, item2, freight),
                new BigDecimal("-0.50"),
                "19",
                resolvedPos
        );

        assertThat(summary.intraState()).isFalse();
        assertThat(summary.totalTaxable()).isEqualByComparingTo("11000.0000");
        assertThat(summary.additionalChargesTotal()).isEqualByComparingTo("500.0000");
        assertThat(summary.totalIgst()).isEqualByComparingTo("1720.0000");
        assertThat(summary.roundOffAmount()).isEqualByComparingTo("-0.5000");
        assertThat(summary.grandTotal()).isEqualByComparingTo("13219.5000");
        assertThat(summary.slabBreakdown()).hasSize(2);
    }
}

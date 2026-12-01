package app.vercel.originsd.hisaboerp.features.vouchers;

import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.GstSplit;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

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
}

package app.vercel.originsd.hisaboerp.core.accounting;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyUtilsTest {

    @Test
    void enforcesInternalScaleFourWithHalfUpRounding() {
        BigDecimal value = MoneyUtils.of("123.45675");
        assertThat(value).isEqualByComparingTo("123.4568");
        assertThat(value.scale()).isEqualTo(4);
    }

    @Test
    void calculatesPercentageWithExactScaleFour() {
        // 18% GST on 1000.50 = 180.0900
        BigDecimal gst = MoneyUtils.percentage(MoneyUtils.of("1000.50"), MoneyUtils.of("18"));
        assertThat(gst).isEqualByComparingTo("180.0900");
        assertThat(gst.scale()).isEqualTo(4);
    }

    @Test
    void comparesMonetaryValuesIgnoringTrailingZeroScaleDifferences() {
        assertThat(MoneyUtils.equalsMonetary(new BigDecimal("100.5"), new BigDecimal("100.5000"))).isTrue();
    }

    @Test
    void throwsOnDivisionByZero() {
        assertThatThrownBy(() -> MoneyUtils.divide(MoneyUtils.of("100"), BigDecimal.ZERO))
                .isInstanceOf(ArithmeticException.class);
    }
}

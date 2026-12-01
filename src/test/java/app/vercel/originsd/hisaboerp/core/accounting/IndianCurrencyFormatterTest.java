package app.vercel.originsd.hisaboerp.core.accounting;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class IndianCurrencyFormatterTest {

    @Test
    void formatsNumbersInIndianNumberingSystem() {
        assertThat(IndianCurrencyFormatter.format(new BigDecimal("1234567.00"))).isEqualTo("12,34,567.00");
        assertThat(IndianCurrencyFormatter.format(new BigDecimal("100000.5"))).isEqualTo("1,00,000.50");
        assertThat(IndianCurrencyFormatter.format(new BigDecimal("999.99"))).isEqualTo("999.99");
        assertThat(IndianCurrencyFormatter.format(new BigDecimal("-54321.10"))).isEqualTo("-54,321.10");
    }

    @Test
    void formatsWithRupeeSymbolAndDrCr() {
        assertThat(IndianCurrencyFormatter.formatWithSymbol(new BigDecimal("1234567.00")))
                .isEqualTo("₹ 12,34,567.00");
        assertThat(IndianCurrencyFormatter.formatWithDrCr(new BigDecimal("50000"), DrCr.DR))
                .isEqualTo("50,000.00 Dr");
        assertThat(IndianCurrencyFormatter.formatWithDrCr(new BigDecimal("50000"), DrCr.CR))
                .isEqualTo("50,000.00 Cr");
    }
}

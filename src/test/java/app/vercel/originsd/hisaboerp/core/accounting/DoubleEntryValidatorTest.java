package app.vercel.originsd.hisaboerp.core.accounting;

import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.ValidationResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DoubleEntryValidatorTest {

    @Test
    void acceptsBalancedMultiLineVoucher() {
        List<EntryLine> lines = List.of(
                new EntryLine(1L, DrCr.DR, new BigDecimal("11800.00")),
                new EntryLine(2L, DrCr.CR, new BigDecimal("10000.00")),
                new EntryLine(3L, DrCr.CR, new BigDecimal("900.00")),
                new EntryLine(4L, DrCr.CR, new BigDecimal("900.00"))
        );

        ValidationResult result = DoubleEntryValidator.validate(lines);

        assertThat(result.totalDebit()).isEqualByComparingTo("11800.0000");
        assertThat(result.totalCredit()).isEqualByComparingTo("11800.0000");
    }

    @Test
    void rejectsUnbalancedVoucher() {
        List<EntryLine> lines = List.of(
                new EntryLine(1L, DrCr.DR, new BigDecimal("1000.00")),
                new EntryLine(2L, DrCr.CR, new BigDecimal("999.99"))
        );

        assertThatThrownBy(() -> DoubleEntryValidator.validate(lines))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("Unbalanced voucher");
    }

    @Test
    void rejectsSingleLineVoucher() {
        List<EntryLine> lines = List.of(
                new EntryLine(1L, DrCr.DR, new BigDecimal("500.00"))
        );

        assertThatThrownBy(() -> DoubleEntryValidator.validate(lines))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("at least 2 accounting lines");
    }

    @Test
    void rejectsZeroOrNegativeAmount() {
        List<EntryLine> lines = List.of(
                new EntryLine(1L, DrCr.DR, BigDecimal.ZERO),
                new EntryLine(2L, DrCr.CR, new BigDecimal("100.00"))
        );

        assertThatThrownBy(() -> DoubleEntryValidator.validate(lines))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("greater than zero");
    }
}

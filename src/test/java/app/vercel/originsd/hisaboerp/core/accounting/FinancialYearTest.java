package app.vercel.originsd.hisaboerp.core.accounting;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FinancialYearTest {

    @Test
    void resolvesIndianFinancialYearFromAprilToMarch() {
        FinancialYear marchEnd = FinancialYear.forDate(LocalDate.of(2026, 3, 31));
        assertThat(marchEnd.getStartDate()).isEqualTo(LocalDate.of(2025, 4, 1));
        assertThat(marchEnd.getEndDate()).isEqualTo(LocalDate.of(2026, 3, 31));
        assertThat(marchEnd.getLabel()).isEqualTo("FY 2025-26");

        FinancialYear aprilStart = FinancialYear.forDate(LocalDate.of(2026, 4, 1));
        assertThat(aprilStart.getStartDate()).isEqualTo(LocalDate.of(2026, 4, 1));
        assertThat(aprilStart.getEndDate()).isEqualTo(LocalDate.of(2027, 3, 31));
        assertThat(aprilStart.getLabel()).isEqualTo("FY 2026-27");
    }

    @Test
    void rejectsNonAprilFirstStartDate() {
        assertThatThrownBy(() -> new FinancialYear(LocalDate.of(2026, 1, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

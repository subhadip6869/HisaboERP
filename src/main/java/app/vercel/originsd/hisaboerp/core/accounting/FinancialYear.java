package app.vercel.originsd.hisaboerp.core.accounting;

import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Represents an Indian Financial Year running from April 1 to March 31.
 */
public final class FinancialYear {

    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("d-MMM-yyyy");

    private final LocalDate startDate;
    private final LocalDate endDate;

    public FinancialYear(LocalDate startDate) {
        Objects.requireNonNull(startDate, "startDate must not be null");
        if (startDate.getMonth() != Month.APRIL || startDate.getDayOfMonth() != 1) {
            throw new IllegalArgumentException("Indian Financial Year must start on April 1, got: " + startDate);
        }
        this.startDate = startDate;
        this.endDate = startDate.plusYears(1).minusDays(1);
    }

    public static FinancialYear forDate(LocalDate date) {
        Objects.requireNonNull(date, "date must not be null");
        int startYear = date.getMonthValue() >= Month.APRIL.getValue()
                ? date.getYear()
                : date.getYear() - 1;
        return new FinancialYear(LocalDate.of(startYear, Month.APRIL, 1));
    }

    public static FinancialYear current() {
        return forDate(LocalDate.now());
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public boolean contains(LocalDate date) {
        if (date == null) {
            return false;
        }
        return !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    public FinancialYear previous() {
        return new FinancialYear(startDate.minusYears(1));
    }

    public FinancialYear next() {
        return new FinancialYear(startDate.plusYears(1));
    }

    public String getLabel() {
        int startYear = startDate.getYear();
        int endYearShort = endDate.getYear() % 100;
        return String.format("FY %d-%02d", startYear, endYearShort);
    }

    public String formatPeriod() {
        return startDate.format(DISPLAY_FMT) + " to " + endDate.format(DISPLAY_FMT);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FinancialYear that)) return false;
        return startDate.equals(that.startDate);
    }

    @Override
    public int hashCode() {
        return startDate.hashCode();
    }

    @Override
    public String toString() {
        return getLabel() + " (" + formatPeriod() + ")";
    }
}

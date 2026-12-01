package app.vercel.originsd.hisaboerp.features.inventory.domain;

/**
 * Pure domain entity for Units of Measure (Nos, Pcs, Kg, Box).
 */
public record UnitOfMeasure(
        long id,
        String symbol,
        String formalName,
        String uqcCode,
        int decimalPlaces
) {
    public UnitOfMeasure {
        if (symbol == null || symbol.isBlank()) {
            throw new IllegalArgumentException("Unit symbol must not be blank");
        }
    }
}

# Contributing to HisaboERP

Thank you for contributing to **HisaboERP**!

## Architecture & Engineering Rules

1. **Feature-First (Vertical Slice) Layout**:
   All business modules live under `src/main/java/app/vercel/originsd/hisaboerp/features/<feature>/` with strict Clean Architecture sub-packages:
   - `domain/`: Pure Java entities, value objects, domain rules, and repository interfaces. **Zero JavaFX or SQL imports allowed.**
   - `application/`: Use-case services and orchestrators.
   - `infrastructure/`: SQLite JDBC repositories, XML/PDF/Excel adapters.
   - `presentation/`: JavaFX FXML controllers and modals.

2. **Financial Math & Accounting Integrity**:
   - Always use `java.math.BigDecimal` via `MoneyUtils` (scale `4`, `RoundingMode.HALF_UP`). Never use `double` or `float` for money.
   - All voucher mutations must pass `DoubleEntryValidator` and run inside a single `TransactionManager` ACID transaction with an `AuditLogService` entry.

3. **Running Checks**:
   ```bash
   mvn -B test
   ```

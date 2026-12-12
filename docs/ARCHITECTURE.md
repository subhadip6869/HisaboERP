# HisaboERP Architecture

## 1. Feature-First Vertical Slice + Clean Architecture

```
src/main/java/app/vercel/originsd/hisaboerp/
├── Launcher.java                # Classpath-safe JavaFX launcher
├── app/                         # DI bootstrapper (ApplicationContext), AppPaths, AppConfigService, GlobalExceptionHandler
├── shared/
│   └── ui/                      # TooltipHelper, TableTooltipSupport (app-wide hover tooltips)
├── core/
│   ├── accounting/              # MoneyUtils (BigDecimal scale 4), SignedAmount, BalanceProjectionEngine, DoubleEntryValidator, FinancialYear
│   ├── audit/                   # Append-only AuditLogService
│   ├── database/                # ConnectionManager (SQLite WAL), TransactionManager, FlywayMigrationRunner
│   ├── events/                  # In-process EventBus (ActiveCompanyChangedEvent, CompanyFeaturesChangedEvent, drill-down events)
│   ├── keyboard/                # FocusStack, ShortcutRegistry, TallyKeymapEngine, SearchableComboBoxSupport, CalculatorEvaluator
│   ├── navigation/              # NavigationManager (single-screen history stack), AppRoute, ViewLifecycle
│   └── theme/                   # ThemeManager (hisabo-light.css / hisabo-dark.css)
└── features/
    ├── company/                 # Company lifecycle, F1/Alt+F1/F11 CompanyFeaturesDialog, Settings, .hbk backup/restore
    ├── gateway/                 # 4-zone MainShell.fxml & MainShellController (240px/56px rail, single-screen workspace)
    ├── accounts/                # 28 Account Groups, Ledgers, OpeningBalanceReconciler, CostCentreService, QuickLedgerModal
    ├── inventory/               # Stock Items (Goods/Service), Stock Groups, GST UQC Units, Godowns, UnitConversionService, InventoryValuationService
    ├── vouchers/                # VoucherShell + 5 specialized templates (CashBank, DoubleEntry, ItemInvoice, AccountingInvoice, StockJournal), GstTaxCalculator, BillAllocationService
    ├── reports/                 # FinancialReportGenerator implementations (TB, P&L, BS, DayBook, Ledger, CostCentre, Ageing, StockSummary, ItemStockLedger, GSTR-1/HSN/3B, TDS)
    ├── banking/                 # Bank Reconciliation (BRS)
    ├── statutory/               # GstinValidator, GstRegistrationType, TdsSection, TdsCalculationService (Section 206AA)
    └── io/                      # OpenPDF, FastExcel, StAX XML, localhost:9000 sync
```

## 2. Per-Company Local SQLite Storage & Flyway Migrations

Each company lives in its own numbered directory (`10000/company.sqlite`) under the configured data root, with `PRAGMA journal_mode = WAL`, `PRAGMA foreign_keys = ON`, and `PRAGMA busy_timeout = 5000`.

| Migration | Summary |
| --- | --- |
| `V1__initial_schema.sql` | Core tables: `company_profile`, `account_groups`, `cost_centres`, `ledgers`, `voucher_types`, `units_of_measure`, `stock_groups`, `godowns`, `stock_items`, `vouchers`, `voucher_entries`, `voucher_inventory_entries`, `gst_details`, `audit_logs` |
| `V2__voucher_allocations_and_invoices.sql` | `bill_allocations`, `bank_allocations`, `voucher_item_lines`, `voucher_configurations`, entry modes, and note references |
| `V3__ledgers_extended_fields.sql` | Extended party/bank/tax fields on `ledgers` and `is_system_default` on `account_groups` |
| `V4__allow_reuse_of_deleted_ledger_names.sql` | Partial unique index on active ledgers so soft-deleted ledger names can be reused |
| `V5__inventory_units_valuation_and_item_lines.sql` | Seeds 22 GST UQC units, `Primary` group, `Main Location` godown; adds Goods/Service, alternate unit conversion, standard rates, reorder level, and `billed_unit_id`/`billed_qty`/`base_qty` |
| `V6__company_features_cost_centres_and_tds.sql` | Extended F11 feature flags & statutory config on `company_profile`, ledger TDS fields, `voucher_cost_centre_allocations`, `tds_sections` (6 seeded sections), and `voucher_tds_entries` |

## 3. Core Engineering Invariants

- **Single-Source-of-Truth Calculation Strategy**: All internal arithmetic uses `SignedAmount` (`Dr = +`, `Cr = -`) and `BigDecimal` scale 4 (`RoundingMode.HALF_UP`). Alter Mode projections exclude the edited voucher via `excludeVoucherId`, and database balance/stock columns are recomputed from posted source entries rather than incremental deltas.
- **Single-Screen Workspace Lifecycle**: `NavigationManager` owns the active route and drill-down stack, invokes `ViewLifecycle.onShow()` on every mount/return, checks `hasUnsavedChanges()` before leaving, and avoids auto-focusing inputs on navigation.
- **Live Feature Gating**: Saving F11 Company Features persists to `company_profile` and publishes `CompanyFeaturesChangedEvent`, updating navigation rails, master forms, voucher screens, and available report types immediately.

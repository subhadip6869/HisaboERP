# HisaboERP Architecture

## 1. Vertical Slice + Clean Architecture

```
src/main/java/app/vercel/originsd/hisaboerp/
├── Launcher.java                # Classpath-safe JavaFX launcher
├── app/                         # DI bootstrapper, AppPaths, AppConfigService, GlobalExceptionHandler
├── core/
│   ├── accounting/              # MoneyUtils (BigDecimal scale 4), DoubleEntryValidator, FinancialYear
│   ├── audit/                   # Append-only AuditLogService
│   ├── database/                # ConnectionManager (SQLite WAL), TransactionManager, FlywayMigrationRunner
│   ├── events/                  # In-process EventBus
│   ├── keyboard/                # FocusStack, ShortcutRegistry, TallyKeymapEngine, CalculatorEvaluator
│   └── theme/                   # ThemeManager (hisabo-light.css / hisabo-dark.css)
└── features/
    ├── company/                 # Company lifecycle, F1/Alt+F1/F11/F12, .hbk backup/restore
    ├── gateway/                 # 4-zone MainShell.fxml & MainShellController
    ├── accounts/                # 28 Account Groups, Ledgers, Alt+C QuickLedgerModal
    ├── inventory/               # Stock Items, HSN/SAC, Units, Godowns
    ├── vouchers/                # F4-F9, Ctrl+F8/F9, Alt+F7, Strategy Pattern, GST auto-split
    ├── reports/                 # LSP FinancialReportGenerator (TB, P&L, BS, DayBook, Ledger, GSTR)
    ├── banking/                 # Bank Reconciliation (BRS)
    ├── statutory/               # GSTIN validation & GstRegistrationType
    └── io/                      # OpenPDF, FastExcel, StAX XML, localhost:9000 sync
```

## 2. Per-Company Local SQLite Storage

Each company lives in its own numbered directory (`10000/company.sqlite`) under the configured data root, with `PRAGMA journal_mode = WAL`, `PRAGMA foreign_keys = ON`, and `PRAGMA busy_timeout = 5000`.

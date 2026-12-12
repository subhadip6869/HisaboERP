<div align="center">
  <img src="src/main/resources/app/vercel/originsd/hisaboerp/assets/icons/hisaboerp-logo.svg" alt="HisaboERP Logo" width="96" height="96"/>
  <h1>HisaboERP</h1>
  <p><strong>100% Offline, Keyboard-First Desktop Accounting &amp; Inventory ERP</strong><br/>
  Built with Java 21 LTS &amp; JavaFX 21 by <a href="https://originsd.vercel.app">OriginSD</a></p>

  <p>
    <a href="https://github.com/subhadip6869/HisaboERP/actions/workflows/release.yml">
      <img src="https://img.shields.io/github/actions/workflow/status/subhadip6869/HisaboERP/release.yml?branch=main&label=build&style=flat-square" alt="Build Status"/>
    </a>
    <a href="https://github.com/subhadip6869/HisaboERP/releases">
      <img src="https://img.shields.io/github/v/release/subhadip6869/HisaboERP?label=release&style=flat-square&color=0F766E" alt="Release"/>
    </a>
    <a href="LICENSE">
      <img src="https://img.shields.io/badge/license-MIT-blue?style=flat-square" alt="License: MIT"/>
    </a>
    <img src="https://img.shields.io/badge/Java-21%20LTS-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21 LTS"/>
    <img src="https://img.shields.io/badge/JavaFX-21.0.6-4285F4?style=flat-square" alt="JavaFX 21.0.6"/>
    <img src="https://img.shields.io/badge/SQLite-3.47%20WAL-003B57?style=flat-square&logo=sqlite&logoColor=white" alt="SQLite 3.47"/>
    <img src="https://img.shields.io/badge/Flyway-10.21-CC0200?style=flat-square" alt="Flyway 10.21"/>
    <img src="https://img.shields.io/badge/OpenPDF-2.0.3-0D9488?style=flat-square" alt="OpenPDF 2.0.3"/>
    <img src="https://img.shields.io/badge/FastExcel-0.18.4-10B981?style=flat-square" alt="FastExcel 0.18.4"/>
  </p>
</div>

---

- **Lead Developer**: Subhadip Dutta - [github.com/subhadip6869](https://github.com/subhadip6869)
- **Organization**: [OriginSD](https://originsd.vercel.app) - Bankura, West Bengal, India
- **Default Locale**: `en-IN` (`₹`, Indian numbering `12,34,567.00`, April 1 – March 31 Financial Year, CGST/SGST/IGST, TDS)

## Key Features

- **100% Local & Offline Storage**: Each company is stored in its own numbered folder (`10000/company.sqlite`) using embedded SQLite in WAL mode with versioned **Flyway** migrations (`V1`–`V6`).
- **Portable `.hbk` Backups**: Compress any company into a portable `.hbk` (ZIP) archive with a `manifest.properties` and SHA-256 integrity checksum, and restore offline to any folder.
- **Chart of Accounts, Ledgers & Cost Centres**:
  - Auto-seeds **28 standard Account Groups**, `Cash`, `Profit & Loss A/c`, 9 Voucher Types, 22 Indian GST Units (`Nos`, `Pcs`, `Box`, `Kg`, `Ltr`, `Hrs`, etc.), `Primary` Stock Group, `Main Location` godown, and 6 Indian TDS sections (`194C`, `194J`, `194H`, `194I-L`, `194I-P`, `194A`).
  - 4-view workspace (**Ledgers**, **Account Groups**, **Hierarchy Tree**, **Cost Centres**) with editable Opening Balances, live Opening Balance Difference reconciliation, GSTIN auto-extraction (State Code & PAN), TDS configuration, and safe delete guards.
- **Enterprise Inventory, Alternate Units & Valuation**:
  - 4-view workspace (**Stock Items**, **Stock Groups**, **Units of Measure**, **Godowns**) supporting both **Goods** and **Service (SAC)** items, Primary/Alternate unit conversions (`UnitConversionService`), and Weighted Average Cost valuation (`InventoryValuationService`).
- **Specialized Voucher Engine & Global Calculation Strategy**:
  - Shared `VoucherShell` + 5 specialized body templates (`CashBank`, `DoubleEntry`, `ItemInvoice`, `AccountingInvoice`, `StockJournal`) with `Ctrl+H` mode switching, `F12` per-company configuration drawer, and a collapsible Recent Vouchers drawer (`Ctrl+L`).
  - `F4` Contra, `F5` Payment, `F6` Receipt, `F7` Journal, `F8` Sales, `F9` Purchase, `Ctrl+F8` Credit Note, `Ctrl+F9` Debit Note, and `Alt+F7` Stock Journal.
  - Supports Bill-by-Bill allocations (`New Ref` / `Against Ref`), Bank Allocations, Cost Centre 100% splits, Credit Limit checks, Negative Stock blocking, and TDS Section 206AA (20% missing-PAN rule).
  - Baseline-excluded (`excludeVoucherId`) signed `BigDecimal` projection (`SignedAmount` + `BalanceProjectionEngine`) prevents double-counting in Alter Mode.
- **Categorized Company Features (`F11`)**:
  - 3-section live feature control center (**Accounting**, **Inventory**, **Statutory & Taxation**) publishing `CompanyFeaturesChangedEvent` so navigation, forms, vouchers, and reports adapt immediately without restart.
- **Dynamic Reports & Exports**:
  - Trial Balance, Balance Sheet, Profit & Loss A/c (with optional Trading Opening/Closing Stock integration), Day Book, Ledger Statement, Cost Centre Summary, Bills Receivable/Payable Ageing, Stock Summary, Item Stock Ledger, GSTR-1, GSTR-1 HSN/SAC Summary, GSTR-3B, and TDS Payable & Challan Summary.
  - Print-ready **PDF** (`OpenPDF`) and **Excel** (`.xlsx` via `FastExcel`) exports plus Bank Reconciliation (**BRS**).
- **Single-Screen Workspace, Themes & Universal Tooltips**:
  - Single-screen navigation powered by `NavigationManager` with drill-down history (`Esc` to pop back), `ViewLifecycle` fresh SQLite reload, unsaved-changes guard, no-auto-focus + outside-click focus clearing, and universal hover tooltips (`TooltipHelper` & `TableTooltipSupport`).
  - Instant runtime switching between **Origin Light** (`hisabo-light.css`) and **Origin Midnight** (`hisabo-dark.css`).

## OS-Specific Data & Config Locations

| OS | Default Root Directory |
| --- | --- |
| **Windows** | `%LOCALAPPDATA%\OriginSD\HisaboERP` |
| **macOS** | `~/Library/Application Support/OriginSD/HisaboERP` |
| **Linux** | `$XDG_DATA_HOME/OriginSD/HisaboERP` (fallback `~/.local/share/OriginSD/HisaboERP`) |

*(The company data folder can be changed anytime under **Settings**.)*

## Essential Keyboard Shortcuts

| Shortcut | Action |
| --- | --- |
| `F1` / `Alt+F3` | Select / Create / Alter / Backup Company |
| `Alt+F1` | Shut Active Company |
| `F2` / `Alt+F2` | Change Working Date / Financial Period |
| `F4` – `F9` | Contra, Payment, Receipt, Journal, Sales, Purchase |
| `Ctrl+F8` / `Ctrl+F9` | Credit Note / Debit Note |
| `Alt+F7` | Stock Journal |
| `Ctrl+H` | Switch Voucher Mode (Item / Accounting / As Voucher / Express / Double-Entry) |
| `Ctrl+L` | Toggle Recent Vouchers Drawer |
| `Alt+C` | Quick Create Master inline (preserves form state) |
| `Ctrl+A` | Save / Update active form |
| `Alt+X` / `Alt+2` | Cancel / Duplicate selected voucher |
| `Alt+P` / `Alt+J` | Save & Print Preview / Journal Statutory Adjustment |
| `F11` / `F12` | Company Features / Voucher Configuration Drawer |
| `Ctrl+K` / `Ctrl+B` | Quick Jump / Toggle Navigation Rail |
| `Esc` | Dismiss overlays, cancel edit, or pop drill-down history stack |
| `Ctrl+N` / `Ctrl+M` | Toggle Calculator Dock / Return to Workspace |

## Documentation

- [User Guide](docs/USER_GUIDE.md)
- [Architecture Overview](docs/ARCHITECTURE.md)
- [Offline XML Migration Guide](docs/MIGRATION_GUIDE.md)
- [Contributing Guidelines](CONTRIBUTING.md)
- [Security Policy](SECURITY.md)

## Build, Run & Package

### Prerequisites
- **Java 21 LTS**
- **Maven 3.9+**

### Run Locally
```bash
mvn javafx:run
```

### Run Tests
```bash
mvn test
```

### Native Installers (`jlink` + `jpackage`)
Platform packaging scripts live under `scripts/packaging/` and are invoked automatically by [`.github/workflows/release.yml`](.github/workflows/release.yml) on version tags (`v*`):
- Windows (`.exe`): `scripts/packaging/package-windows.ps1`
- macOS (`.dmg`): `scripts/packaging/package-macos.sh`
- Linux (`.deb` / `.rpm`): `scripts/packaging/package-linux.sh <deb|rpm>`

## License

Licensed under the [MIT License](LICENSE).

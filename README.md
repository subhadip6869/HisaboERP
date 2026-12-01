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

- **Lead Developer**: Subhadip Dutta — [github.com/subhadip6869](https://github.com/subhadip6869)
- **Organization**: [OriginSD](https://originsd.vercel.app) — Bankura, West Bengal, India
- **Default Locale**: `en-IN` (`₹`, Indian numbering `12,34,567.00`, April 1 – March 31 Financial Year, CGST/SGST/IGST)

## Key Features

- **100% Local & Offline Storage**: Each company is stored in its own numbered folder (`10000/company.sqlite`) using embedded SQLite in WAL mode with versioned **Flyway** migrations.
- **Portable `.hbk` Backups**: Compress any company into a portable `.hbk` (ZIP) archive with a `manifest.properties` and SHA-256 integrity checksum, and restore offline to any folder.
- **Auto-Seeded Chart of Accounts**: Creating a company automatically seeds all **28 standard Account Groups** (15 Primary + 13 Sub-Groups), `Cash`, `Profit & Loss A/c`, 9 Voucher Types, default Units (`Nos`, `Pcs`, `Kg`, `Box`), and `Main Location` godown.
- **Strict Double-Entry & Audit Trail**: Enforces `Total Debit == Total Credit` using exact `BigDecimal` (scale 4, `RoundingMode.HALF_UP`), ACID SQLite transactions, and an append-only `audit_logs` table.
- **Full Voucher Engine**:
  - `F4` Contra (Cash/Bank restricted), `F5` Payment, `F6` Receipt, `F7` Journal
  - `F8` Sales, `F9` Purchase, `Ctrl+F8` Credit Note, `Ctrl+F9` Debit Note, `Alt+F7` Stock Journal
  - Automatic Intra-State (`CGST + SGST`) vs. Inter-State (`IGST`) calculation
  - `Ctrl+A` Save/Update, `Alt+X` Cancel (preserves voucher number), `Alt+2` Duplicate, and Alter/Restore support
- **Dynamic Reports & Exports**:
  - Trial Balance, Balance Sheet, Profit & Loss A/c, Day Book, Ledger Statement, GSTR-1, and GSTR-3B with `Enter` / double-click drill-down
  - Bank Reconciliation (**BRS**)
  - Print-ready **PDF** (`OpenPDF`) and **Excel** (`.xlsx` via `FastExcel`) exports
- **Bidirectional XML Migration & Local Sync**:
  - Streaming StAX XML import/export (`Master.xml` and `DayBook.xml`)
  - Offline sync over `http://localhost:9000`
  - Built-in interactive **Step-by-Step Migration Guide** inside the app and in [MIGRATION_GUIDE.md](docs/MIGRATION_GUIDE.md)
- **Original 4-Zone Workspace & Themes**:
  - Top Command Header with `Ctrl+K` Quick Jump, collapsible Left Navigation Rail (`Ctrl+B`), Multi-Tab Center Workspace (`Ctrl+Tab`), and `Ctrl+N` / `Ctrl+M` Live Calculator Dock
  - Instant runtime switching between **Origin Light** (`hisabo-light.css`) and **Origin Midnight** (`hisabo-dark.css`)

## OS-Specific Data & Config Locations

| OS | Default Root Directory |
| --- | --- |
| **Windows** | `%LOCALAPPDATA%\OriginSD\HisaboERP` |
| **macOS** | `~/Library/Application Support/OriginSD/HisaboERP` |
| **Linux** | `$XDG_DATA_HOME/OriginSD/HisaboERP` (fallback `~/.local/share/OriginSD/HisaboERP`) |

*(The company data folder can be changed anytime under **Settings (`F12`)**.)*

## Essential Keyboard Shortcuts

| Shortcut | Action |
| --- | --- |
| `F1` / `Alt+F3` | Select / Create / Alter / Backup Company |
| `Alt+F1` | Shut Active Company |
| `F2` / `Alt+F2` | Change Working Date / Financial Period |
| `F4` – `F9` | Contra, Payment, Receipt, Journal, Sales, Purchase |
| `Ctrl+F8` / `Ctrl+F9` | Credit Note / Debit Note |
| `Alt+F7` | Stock Journal |
| `Alt+C` | Quick Create Ledger inline (preserves focus) |
| `Ctrl+A` | Save / Update active form |
| `Alt+X` / `Alt+2` | Cancel / Duplicate selected voucher |
| `F11` / `F12` | Company Features / Application Settings |
| `Ctrl+K` / `Ctrl+B` | Quick Jump / Toggle Navigation Rail |
| `Ctrl+Tab` | Switch open workspace tabs |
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

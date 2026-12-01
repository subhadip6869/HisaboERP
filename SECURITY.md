# Security Policy

## Local-First & Offline Privacy
HisaboERP is 100% offline. No accounting data, GSTINs, ledgers, or vouchers ever leave your machine.

## Built-In Protections
- **XXE Prevention**: `XmlDataExchangeService` disables external DTDs (`SUPPORT_DTD = false`) and external entities (`IS_SUPPORTING_EXTERNAL_ENTITIES = false`) on all StAX XML readers.
- **Backup Integrity**: Every `.hbk` backup archive stores a `manifest.properties` with a SHA-256 checksum of `company.sqlite` and verifies it before restoring.
- **SQL Injection Prevention**: All SQLite queries use parameterized `PreparedStatement` bindings.

## Reporting a Vulnerability
Please report security issues privately via GitHub: [github.com/subhadip6869](https://github.com/subhadip6869).

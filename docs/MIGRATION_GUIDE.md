# HisaboERP Offline Data Migration & Backup Guide

## 1. Handling Proprietary Binary Backups (`TBK900` / `.900` Files)
Tally binary backup files (`TBK900`, `.900`) are proprietary and cannot be parsed directly outside Tally ERP 9.
1. Open **Tally ERP 9** and restore the `.900` / `TBK900` archive (`Alt+F3 -> Restore`).
2. Open the restored company and export its data as standard XML files using Section 2 below.

## 2. Exporting Masters & Vouchers from Tally ERP 9 as XML
- **Export Masters (`Master.xml`)**:
  `Gateway of Tally -> Display -> List of Accounts -> Alt+E -> Format: XML -> Master.xml`
- **Export Vouchers (`DayBook.xml`)**:
  `Gateway of Tally -> Display -> Day Book -> Alt+F2 (full period) -> Alt+E -> Format: XML -> DayBook.xml`

## 3. Importing into HisaboERP
1. Open or create the target company in HisaboERP (`F1` or `Alt+F3`).
2. Open **XML Migration** (`X` or **Import** in the top header).
3. Import **`Master.xml` first** so all Account Groups and Ledgers are created.
4. Import **`DayBook.xml` second** to post all accounting vouchers and review the Validation & Execution Log.

## 4. Exporting a Company from HisaboERP to XML
1. Open your active company in HisaboERP.
2. In **XML Migration**, click **Export Master.xml...** and **Export DayBook.xml...**.

## 5. Importing HisaboERP's Exported XML Back into Tally ERP 9
1. In Tally ERP 9, open the destination company.
2. `Gateway of Tally -> Import Data -> Masters` -> select `Master.xml`.
3. `Gateway of Tally -> Import Data -> Vouchers` -> select `DayBook.xml`.

## 6. Enabling Local XML Server on Port `9000`
1. In Tally ERP 9: `F12 (Configure) -> Advanced Configuration -> Client/Server Configuration`.
2. Set `Tally is acting as` = `Both` (or `Server`) and `Port` = `9000`.
3. Restart Tally ERP 9 and use `http://localhost:9000` in HisaboERP's **Offline Local XML Server Sync** panel.

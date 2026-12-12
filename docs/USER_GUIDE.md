# HisaboERP User Guide

## 1. Create or Open a Company (`F1` / `Alt+F3`)
1. Press `F1` (or click **Company & Backup** in the left rail).
2. Enter your Company Name, State, State Code, GSTIN (optional), and Financial Year start date (`April 1`).
3. Click **Create & Seed Company**. HisaboERP automatically creates `company.sqlite` and seeds 28 Account Groups, `Cash`, `Profit & Loss A/c`, 9 Voucher Types, 22 Indian GST Units, `Primary` Stock Group, `Main Location` godown, and 6 TDS sections.
4. Double-click any company row (or press `Enter`) to switch to it anytime.

## 2. Configure Company Features (`F11`)
Press **`F11`** (or click **Features** in the top header) to open the 3-section Company Features control center:
- **Accounting**: Bill-by-Bill Tracking, Cost Centres, Credit Limit Checks, Banking & BRS.
- **Inventory**: Master Inventory toggle plus sub-options for Integrating Accounts with Inventory, Multiple Godowns, Alternate Units, Separate Discount Column, and Blocking Negative Stock.
- **Statutory & Taxation**: GST (GSTIN, Registration Type, State, Periodicity) and TDS (Company TAN, Deductor Type).
Changes take effect immediately across the navigation rail, master forms, vouchers, and reports.

## 3. Accounts, Ledgers, Cost Centres & Inventory (`A` / `I`)
- **Accounts & Ledgers (`A`)**: Switch between **Ledgers**, **Account Groups**, **Hierarchy Tree**, and **Cost Centres** (when enabled). Opening Balances are editable anytime with live Opening Balance Difference reconciliation. Entering a valid 15-char GSTIN auto-fills State Code and PAN.
- **Inventory & HSN (`I`)**: Switch between **Stock Items**, **Stock Groups**, **Units of Measure**, and **Godowns**. Choose **Goods** or **Service (SAC)**, configure optional Alternate Unit conversions (e.g., `1 Box = 12 Pcs`), GST rates, standard purchase/selling rates, and anytime-editable Opening Stock.
- While entering any voucher, press **`Alt+C`** to create masters inline without losing your draft.

## 4. Record & Alter Vouchers (`F4`–`F9`)
- Use `F4` Contra, `F5` Payment, `F6` Receipt, `F7` Journal, `F8` Sales, `F9` Purchase, `Ctrl+F8` Credit Note, `Ctrl+F9` Debit Note, or `Alt+F7` Stock Journal.
- Press **`Ctrl+H`** to switch voucher modes (Item Invoice / Accounting Invoice / As Voucher / Express / Double-Entry), **`F12`** to open the per-company configuration drawer, and **`Ctrl+L`** to toggle the Recent Vouchers drawer.
- Press **`Ctrl+A`** to save (`Total Debit == Total Credit`), **`Alt+P`** to save and preview PDF, **`Alt+X`** to Cancel, or **`Alt+2`** to Duplicate.
- Double-click any voucher in **Recent Vouchers** (or press `Enter` from Day Book / Ledger Statement) to **Alter** it; live balance previews automatically exclude the saved voucher's own amount so there is no double-counting.

## 5. Reports, Banking & Backups
- Open **Financial Reports (`R`)** or **GST & TDS Returns (`G`)** and press `Enter` on any row to drill down. Export via **PDF (`Alt+P`)** or **Excel (`Alt+E`)**.
- Open **Banking & BRS (`K`)** to reconcile bank entries.
- Use **Backup Selected (`.hbk`)** in **Company & Backup (`Alt+F3`)** to create portable SHA-256 verified backups.

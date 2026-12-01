# HisaboERP User Guide

## 1. Create or Open a Company (`F1` / `Alt+F3`)
1. Press `F1` (or click **Company & Backup** in the left rail).
2. Enter your Company Name, State, State Code, GSTIN (optional), and Financial Year start date (`April 1`).
3. Click **Create & Seed Company**. HisaboERP automatically creates the local database and seeds 28 Account Groups, `Cash`, `Profit & Loss A/c`, 9 Voucher Types, Units, and `Main Location`.
4. Double-click any company row (or press `Enter`) to switch to it anytime.

## 2. Create Ledgers & Stock Items (`A` / `I`)
- Open **Accounts & Ledgers (`A`)** to create, edit, or delete ledgers under any of the 28 Account Groups.
- While entering a voucher, press **`Alt+C`** to create a ledger inline without losing focus.
- Open **Inventory & HSN (`I`)** to manage Stock Items with HSN/SAC codes and GST rates.

## 3. Record & Alter Vouchers (`F4`–`F9`)
- Use `F4` Contra (Cash/Bank only), `F5` Payment, `F6` Receipt, `F7` Journal, `F8` Sales, `F9` Purchase, `Ctrl+F8` Credit Note, `Ctrl+F9` Debit Note, or `Alt+F7` Stock Journal.
- Press **`Ctrl+A`** to save (`Total Debit` must equal `Total Credit`).
- Double-click any voucher in **Recent Vouchers** (or press `Enter` from Day Book / Ledger Statement) to **Alter** it, **`Alt+X`** to Cancel, or **`Alt+2`** to Duplicate.

## 4. Reports, Banking & Backups
- Open **Financial Reports (`R`)** or **GST Returns (`G`)** and press `Enter` on any ledger or voucher row to drill down. Export via **PDF (`Alt+P`)** or **Excel (`Alt+E`)**.
- Open **Banking & BRS (`K`)** to reconcile bank entries.
- Use **Backup Selected (`.hbk`)** in **Company & Backup (`Alt+F3`)** to create portable SHA-256 verified backups.

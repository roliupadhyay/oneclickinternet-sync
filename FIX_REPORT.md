# OneClickAdmin_Sync — Master Fix Report

Date: 2027-01-01
Scope: Phases 1, 2, 4, 5, 6, 7, 8, 9, 10, and 12 across `OneClickAdmin_Sync`.

## Summary of Implemented Fixes

### 1. Firestore Security Rules & Role Isolation (`firestore.rules`, `firebase-blueprint.json`)
- Replaced all open `allow read, write: if true;` rules with strict default-deny (`match /{document=**} { allow read, write: if false; }`).
- Enforced `admins/{uid}` check for operator collections, locked `/operators` to server-only (`allow read, write: if false;`), scoped `/customers` and `/billing_ledger` to admins or owning customers, restricted `/counters/invoice_seq` to strictly monotonic increments, made `/used_utrs/{utr}` create-only immutable 12-digit locks, exposed `/area_outages` publicly only when `isActive == true`, and added immutable `/audit_logs`.

### 2. Server-Side Operator Auth & Session Revocation (`OneClickRepository.kt`, `OperatorSessionManager.kt`, `OperatorSettingsScreen.kt`, `MainActivity.kt`, `ForgotPasswordDialog.kt`)
- Removed hardcoded plaintext password fallbacks and direct client Firestore writes to `app_config/operator_auth`.
- Routed credential verification, password updates, operator listing, and session revocation exclusively through `/api/admin/operators` endpoints (`verify`, `password`, `revoke`, `GET /api/admin/operators`).
- Added real-time `operator_session_revocations/{operatorId}` snapshot listener in `MainActivity` / `OperatorSessionManager` to clear local encrypted session state and sign out immediately upon server revocation.
- Added an Operator Sessions & Revocation card in `OperatorSettingsScreen`.

### 3. Canonical Customer Deduplication & Soft-Delete Protection (`OneClickRepository.kt`, `PdfCustomerListParser.kt`, `CreateCustomerByAdminDialog.kt`, `SmartPdfCustomerLoaderScreen.kt`)
- Normalized Indian mobile numbers (`+91`, `91`, leading `0` stripped to canonical 10 digits) across creation and bulk import flows.
- Converted `createCustomerByAdmin` and `batchUpsertCustomers` to Firestore `runTransaction` writes that reject overwriting soft-deleted (`isDeleted == true` / `deletedByAdmin == true`) profiles.
- Changed `deleteSingleCustomerEntry` for `customers` to soft-delete (`isDeleted = true`, `accountStatus = "Deleted"`, `deletedAt = serverTimestamp()`) preserving audit trails.
- Added live duplicate conflict banners in both `CreateCustomerByAdminDialog` and `SmartPdfCustomerLoaderScreen` (pre-import duplicate User ID & 10-digit Mobile preview).

### 4. Unified Billing Ledger, Anti-Fraud UTR & Auto-Updating A4 PDF Invoices (`OneClickRepository.kt`, `TransactionItem.kt`, `BillingLedgerScreen.kt`, `CreateCustomBillDialog.kt`, `ExtraBillsSection.kt`, `InvoicePreviewDialog.kt`, `InvoicePdfHelper.kt`)
- Unified `CreateCustomBillDialog` and `createExtraBill` onto `billing_ledger` with atomic sequential invoice numbering via `counters/invoice_seq` (`OCI-2027-XXXX`).
- Enforced strict 12-digit numeric UTR validation and transactional locking in `used_utrs/{utr}` for online/UPI payments.
- Added Speed-only plans (`20 Mbps`–`1 Gbps`), Base duration (`1–12M`) adjacent to `+ Extra Free Month` (`+0–12M`), `Paid Now`, `Balance Due`, and `Promise Due Date`.
- Updated `InvoicePreviewDialog`, `ExtraBillsSection`, and `InvoicePdfHelper` to render `PARTIAL / BALANCE DUE` stamps, paid/due breakdown, promise dates, and extra free months, and automatically flip to `PAID` on full balance receipt while preserving the same invoice number.

### 5. OLT, GenieACS, WhatsApp Dispatch & Area Outages (`OneClickRepository.kt`, `LiveOltMonitorSection.kt`, `AreaOutagesScreen.kt`)
- Enforced logged-in operator authorization, strict command allowlists (`ALLOWED_OLT_ACTIONS`, `ALLOWED_ROUTER_ACTIONS`), restricted office Live IP blocking, `timeoutMs = 60_000L`, retry cap (`MAX_COMMAND_RETRIES = 3`), and immutable `audit_logs` entries across `olt_commands`, `router_commands`, and `mikrotik_commands`.
- Verified all 3 distinct WhatsApp dispatch buttons (`🔧 Send to Technician`, `👤 Update Customer`, `💳 Payment Reminder`) inside `OltOnuCard`.
- Verified real-time `area_outages` broadcast screen and live home alert banner.

### 6. Android Security, FCM Lifecycle & Build Hardening (`AndroidManifest.xml`, `network_security_config.xml`, `AdminAlertMessagingService.kt`, `AdminAlertNotifier.kt`, `app/build.gradle.kts`, `app/proguard-rules.pro`)
- Set `android:allowBackup="false"`, added `android:permission="android.permission.RECEIVE_BOOT_COMPLETED"` on `PackageReplacedReceiver`, and wired `network_security_config.xml` disallowing general cleartext HTTP while permitting only `45.195.129.231` and explicit local router management IPs.
- Added FCM topic unsubscribe + `deleteToken()` cleanup on logout / invalid token handling in `AdminAlertMessagingService` and `AdminAlertNotifier`.
- Verified runtime `POST_NOTIFICATIONS` permission checks on Android 13+.
- Enabled R8 minification (`isMinifyEnabled = true`, `isShrinkResources = true`) with tailored keep rules in `app/proguard-rules.pro`.
- Confirmed zero release-blocking `TODO`/`FIXME` markers and zero hardcoded office Live IP (`103.49.240.205`) references in source code.

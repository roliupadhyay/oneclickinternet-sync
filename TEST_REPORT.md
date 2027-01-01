# OneClickAdmin_Sync — Verification & Test Report

Date: 2027-01-01

## Automated Static & Build Checks
- **Secret / Restricted IP Scan (`grep`):** Verified zero hardcoded occurrences of restricted office Live IP `103.49.240.205` across `app/src/main/` and repository config.
- **Release-Blocking Markers Scan (`grep`):** Verified zero `TODO`, `FIXME`, `HACK`, or `XXX` blockers in `app/src/main/`.
- **Manifest Verification (`verifyDebugMergedManifest`):** Strictly 1 `LAUNCHER` category (`MainActivity`). `android:allowBackup="false"`, `networkSecurityConfig` linked, `PackageReplacedReceiver` guarded by `RECEIVE_BOOT_COMPLETED`.
- **Android Build (`compile_applet`):** Verified Kotlin/Compose compilation and resource processing after all changes.

## Manual / Device Validation Recommended
*(Streaming emulator and ADB are unavailable in this headless build environment.)*
1. **Operator Auth & Revocation:** Sign in via `/api/admin/operators/verify`, verify password update via MSG91 flow, then trigger `/api/admin/operators/revoke` to confirm instant sign-out and FCM token cleanup.
2. **Customer Deduplication & Soft-Delete:** Attempt importing a PDF with duplicate User IDs / 10-digit mobiles to confirm the pre-import conflict banner appears; soft-delete a customer and confirm re-import skips overwriting it.
3. **Billing Ledger & Anti-Fraud UTR:** Create a partial bill (`6M + 3M Free`), verify A4 PDF stamps `PARTIAL / BALANCE DUE` with Promise Date, try reusing a 12-digit UTR (must reject), then receive remaining balance and verify the same invoice updates to `PAID`.
4. **OLT / GenieACS Commands & WhatsApp:** Trigger a reboot/refresh command and confirm `audit_logs` records it; test all 3 WhatsApp buttons on an ONU card.
5. **Area Outages:** Toggle a zone broadcast ON/OFF and confirm the top alert banner updates instantly.
6. **Release Build Smoke Test:** Run `./gradlew :app:assembleRelease` once release keystore secrets are configured to confirm R8 shrinking completes cleanly with `app/proguard-rules.pro`.

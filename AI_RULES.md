# AI Rules & Session Guidelines for OneClickInternet / AdminSync (`OneClick_Sync`)

This document defines mandatory operational rules for any future AI assistant or Google AI Studio session working on this repository.

## 1. Firebase Project & Database Integrity
- **NEVER** create a new Firebase project, provisioning wizard, or new Firestore database ID.
- **ALWAYS** connect to the existing Firebase project **`oneclick-internet`** and its **`(default)`** Firestore database (`ai-studio-android-oneclick-071c37ac-4455-4948-a0b3-6642c2380e20`).

## 2. File & Namespace Preservation (No Duplication)
- **NEVER** rename or duplicate existing source files, Kotlin classes, Compose functions, or package names (`com.oneclick.customer` for Customer App, `com.oneclick.adminsync` for Admin Sync App).
- **ALWAYS** inspect existing code and perform surgical in-place edits using `replace_file_content` to prevent `Redeclaration` or duplicate launcher icon issues.

## 3. Build & CI/CD Integrity
- **NEVER** modify `.github/workflows/build-apk.yml` signing secrets (`ANDROID_KEYSTORE_BASE64`) or add `foojay-resolver-convention` to `settings.gradle.kts`.
- Keep `settings.gradle.kts` clean and standard without third-party toolchain conventions.

## 4. Feature & Business Logic Preservation
- **ALWAYS** preserve:
  - Exact Kalyan East (`421306`) Fiber & One IPTV plans.
  - PayU, Easebuzz, Paytm, Zaakpay, and Cash payment gateway master toggles and individual mode toggles (`app_config/payment_gateways`).
  - Professional A4 PDF Invoice generator (`InvoicePdfHelper`).
  - Real-time `customer_logs`, `payments`, `bookings`, `customer_documents`, and `notices` Firestore sync.
  - High-priority push notifications and sound/vibration alerts (`oneclick_admin_urgent_v2`).

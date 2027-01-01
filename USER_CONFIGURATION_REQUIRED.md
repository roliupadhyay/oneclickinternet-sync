# User Configuration Required Before Production Release

To activate all hardened backend and security controls in production, please complete these steps outside the Android repository:

## 1. Seed Admin UIDs in Firestore (`admins/{uid}`)
The strict `firestore.rules` rely on `exists(/databases/$(database)/documents/admins/$(request.auth.uid))`.
- Create documents under `admins/<firebase-auth-uid>` for every authorized administrator (managed via Firebase Console or Admin SDK only — client writes are denied).

## 2. Deploy Tightened Firestore Rules
Deploy the updated `/firestore.rules` file to project `oneclick-internet` (`(default)` DB):
```bash
firebase deploy --only firestore:rules
```
> Note: Ensure `OneClickAdmin_Sync` and the Website/Customer App authenticate via Firebase Auth / custom tokens matching the rules before switching production traffic.

## 3. Deploy `/api/admin/operators` Backend Endpoints
Host these authenticated server routes on `https://oneclickinternetbroadbandservices.com`:
- `POST /api/admin/operators/verify` — verifies hashed operator credentials (`bcrypt`/`argon2`/`scrypt`) and returns `{ "valid": true|false }`.
- `POST /api/admin/operators/password` — updates hashed operator password after MSG91 verification.
- `GET /api/admin/operators` — lists operator accounts (`operatorId`, `role`, `active`, `lastActiveMs`).
- `POST /api/admin/operators/revoke` — writes `operator_session_revocations/{operatorId}` (`revoked: true`, `revokedAtMs`, `reason`) so active devices log out immediately.

## 4. Network Security Config & Local Router IPs
Android's `network_security_config.xml` XML schema does **not** support CIDR wildcard ranges such as `192.168.0.0/16`; it requires explicit host/IP `<domain>` entries. The file currently permits cleartext HTTP only for:
- `45.195.129.231` (GenieACS)
- `192.168.0.1`, `192.168.1.1`, `192.168.0.201`, `192.168.0.202`, `192.168.1.100`, `192.168.1.254`

If your field routers use additional LAN gateway IPs, add each explicit IP to `app/src/main/res/xml/network_security_config.xml` (or prefer HTTPS).

## 5. Secrets & Release Signing
Set any third-party tokens and release keystore credentials in **AI Studio Secrets** / CI environment variables (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `MSG91_TOKEN_AUTH`). Never commit keys or `local.properties`.

## 6. Cross-Repo Sync
Apply the matching `billing_ledger`, `counters/invoice_seq`, `used_utrs`, and `area_outages` banner updates in the external `OneClickNetWebsite` and `OneClickFiberAndroid` repositories if they are not yet synced.

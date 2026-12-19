# FunCol Commercial Backend & Android Integration Test Cases

## A. Automated Backend Test Suite (`pytest`)
Run from repository root:
```bash
pytest -vv Backend/tests
```

| Suite | File | What Is Verified |
|---|---|---|
| Phase 1 Core | `Backend/tests/test_phase1_core.py` | Health endpoints, `razorpay_enabled=false` default, security headers, Alembic `001_baseline_core` + `002_commercial_extensions` full upgrade, DB-level 1-activation-to-1-event `UNIQUE(order_id)` enforcement, Indian phone normalization, password hashing, AES-256-GCM field encryption & AAD tamper rejection, event-scoped HMAC phone lookup |
| Phase 2 Auth, Pricing & Events | `Backend/tests/test_phase2_auth_payments_events.py` | Mobile registration without email, login, refresh token rotation + old-token invalidation, one-time recovery code password reset + session revocation, unset pricing checkout block, Razorpay disabled-by-default 503 block, promotional pricing window, 100% free promo code auto-activation, order `request_id` idempotency, resumable activations, strict 1-activation-1-event 409 block, free reopen with `report_version` increment, `MANAGER` ↔ `PLANNER` mapping, sandbox TEST idempotent verify |
| Phase 3 Sync, Invites & Backups | `Backend/tests/test_phase3_sync_isolation_backups.py` | Multi-customer isolation with overlapping local `A-0001` receipts, cross-customer 403 block, idempotent duplicate sync push, modified-replay 409 conflict rejection, free event lookup & single-use invite token replay rejection, Counter B station enforcement & anti-spoofing, Counter B isolation from expenses/other stations/summary, revoked-device late push quarantine (`NEEDS_REVIEW`) + owner accept/reject, exact Family & Planner accounting worked examples, owner-only encrypted `.funcolbak` upload/download & cross-customer 403 |
| Phase 4 Web Admin Panel | `Backend/tests/test_phase4_admin.py` | First-run `/admin/setup` creation & permanent lockout, CSRF 403 enforcement, live pricing & promo code edits without code changes, customer search, manual offline (₹499) & complimentary (₹0) activation with audit log, customer consumes manual activation to create event, LIVE revenue excludes TEST payments + ₹0 complimentary + customer private gifts, strict admin privacy check (zero guest names/phones/gift amounts in HTML), admin-issued one-time recovery token password reset, customer suspend/reactivate, audit log completeness |

## B. Automated Android Unit & Robolectric Tests
Run from repository root:
```bash
./gradlew :app:testDebugUnitTest
```

| Test Class | What Is Verified |
|---|---|
| `FunColDomainUnitTest` | Core accounting rules (Family & Event Manager), receipt formatting, denomination totals, permission matrix |
| `FunColRepositoryRobolectricTest` | Room database CRUD, gift replacement chains, cash drawer reconciliation, encrypted `.funcolbak` round-trip, wrong passphrase handling |
| `FunColCloudSyncRobolectricTest` | Room `MIGRATION_1_2` preserves all existing local data without data loss; `admin/admin` demo account stays strictly isolated from cloud API; `MANAGER` ↔ `PLANNER` DTO mapping; idempotent cloud sync push/pull into Room with zero duplicates; offline continuity when server is unreachable/503; WorkManager sync scheduling |

## C. Manual End-to-End Commercial Verification Checklist
1. **Offline Continuity During Server Outage**: Activate an event, enable Airplane Mode (or stop API), record 5 gifts + 1 expense + 1 cash count, restart the Android app -> verify all entries persist cleanly and receipts print normally. Reconnect internet -> verify WorkManager pushes all 7 pending ops automatically without duplicates.
2. **Device Reboot Sync Recovery**: Record 2 gifts offline, reboot the Android device, reconnect Wi-Fi -> verify WorkManager retries and syncs pending operations to the cloud.
3. **Manual Admin Activation Flow**: Register a new customer on Android with mobile number + display name + password (no email). In `/admin`, grant a `MANUAL_OFFLINE` or `COMPLIMENTARY` activation. In Android Create Event screen, tap **Check Cloud Activations** -> verify the activation is detected and creates exactly 1 event.
4. **Demo Isolation**: Sign in as `admin` / `admin` -> verify Demo badge is displayed and zero network calls are sent to `https://api.funcol.kallah.in/api/v1`.
5. **Local Wi-Fi Counter Sync Preserved**: Connect 2 phones to home Wi-Fi, pair Counter B via QR/Manual IP, record gifts on Counter B, tap Sync -> verify local Wi-Fi sync still works completely offline alongside cloud sync for production owners.

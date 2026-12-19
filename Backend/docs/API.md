# FunCol Commercial API v1 Reference

Base URL: `https://api.funcol.kallah.in/api/v1`

All authenticated requests require:
- `Authorization: Bearer <access_token>`
- `X-Device-Id: <device_id>` (recommended on all mobile requests)

All money values are integer **paise** (`1 INR = 100 paise`). Metal weights are integer **milligrams** (`1 g = 1000 mg`).

---

## Health
- `GET /health` and `GET /api/v1/health` — Returns service & DB connectivity plus `razorpay_enabled`.

## Authentication, Profile & Recovery (`/api/v1/auth/...`)
- `POST /auth/register` — Register with `phone` (required, 10-digit Indian or E.164), `display_name` (required), `password` (min 8 chars), `profile` (`FAMILY` or `PLANNER`/`MANAGER`), optional `email`, optional `device_id`/`device_name`/`platform`/`app_version`. Returns tokens + **8 one-time recovery codes** (shown once).
- `POST /auth/login` — Sign in with `identifier` (mobile or email), `password`, and optional `device_id`.
- `POST /auth/refresh` — Rotate `refresh_token` and receive a new access + refresh token pair.
- `POST /auth/logout` — Revoke current session.
- `GET /auth/me` / `PATCH /auth/me` — Fetch or update `display_name`, optional `email`, `profile`.
- `POST /auth/change-password` — Verify `current_password`, update password, revoke other sessions.
- `POST /auth/recovery-codes/regenerate` — Issue 8 fresh one-time recovery codes (invalidates old ones).
- `POST /auth/recovery/reset-password` — Reset password with `phone`/`identifier`, `recovery_code` (either a personal one-time code OR an admin-issued 2-hour recovery token), and `new_password`. Revokes all existing sessions.
- `POST /auth/devices/register` / `GET /auth/devices` / `POST /auth/devices/<device_id>/revoke` — Device registration and revocation.

## Pricing, Promos, Event Orders & Activations
- `GET /pricing?profile=FAMILY|PLANNER&promo_code=...` — Live quote showing base fee, active promo price/label, promo code discount, `payable_paise`, `free_activation_available`, and `razorpay_enabled`.
- `POST /event-orders` — Create idempotent order (`request_id`, `profile`, optional `promo_code`, optional `payment_mode`: `LIVE` or `TEST`). If `payable_paise == 0`, activates immediately as `PROMO_FREE`. If `RAZORPAY_ENABLED=false` and `payable_paise > 0` in `LIVE` mode, returns `503 PAYMENT_GATEWAY_DISABLED`.
- `POST /event-orders/<order_id>/verify` — Verify payment (`provider_payment_id`, `provider_signature`, `provider_order_id`). Strictly idempotent on repeated callbacks.
- `GET /event-activations/resumable` — List verified, non-refunded activations (including admin manual/complimentary activations) not yet used to create an event.
- `POST /webhooks/razorpay` — Verifies `X-Razorpay-Signature` (HMAC-SHA256) and activates `payment.captured` / `order.paid` idempotently.

## Events (`/api/v1/events/...`)
- `POST /events` — Create an event using one verified `order_id` (`title`, `event_date`, optional `venue`, `budget_paise`). One verified activation can create **at most one event** (`409 ACTIVATION_ALREADY_USED` on reuse).
- `GET /events` — List customer's owned and joined events.
- `GET /events/<event_id>` / `PATCH /events/<event_id>` — View or update event metadata (owner only).
- `POST /events/<event_id>/freeze` / `unfreeze` / `close` / `reopen` — Lifecycle transitions. Reopening a closed event requires `reason`, increments `report_version`, and costs **₹0**.

## Free Team Invites & Member Permissions
- `GET /events/lookup/<public_code>` — Safe public lookup (`join_fee_paise: 0`, no private financial data).
- `POST /events/<event_id>/invites` — Owner creates single-use invite token (`COUNTER_JOINER`, `INVITED_MANAGER`, `VIEWER`).
- `POST /invites/redeem` — Free (`₹0`) redemption of single-use invite token. Creates `PENDING` grant for owner approval.
- `GET /events/<event_id>/members` — Owner lists all device grants.
- `POST /events/<event_id>/members/<device_id>/approve` | `reject` | `revoke` — Owner assigns station (`B`, `C`, ...) or revokes helper access.

## Cloud Sync, Quarantine & Accounting
- `POST /events/<event_id>/sync/push` — Push up to 200 operations (`op_id`, `op_type`, `payload`). Idempotent on `(event_id, op_id)`: identical replay returns `DUPLICATE`; modified replay returns `409 CONFLICT`. Station is always derived from server grant. Late pushes from revoked devices are quarantined (`NEEDS_REVIEW`) without mutating ledgers.
  - Supported `op_type`: `PERSON_UPSERT`, `GIFT_CREATE`, `GIFT_REPLACE`, `CASH_MOVEMENT`, `CASH_COUNT`, `EXPENSE_UPSERT`, `PLANNER_CONTRACT_UPSERT`, `VENDOR_BILL_UPSERT`, `PLANNER_PAYMENT_UPSERT`, `PLANNER_TASK_UPSERT`.
- `GET /events/<event_id>/sync/pull?after_seq=0&limit=200` — Cursor pull. `COUNTER_JOINER` receives only their own device's operations.
- `POST /events/<event_id>/sync/quarantine/<op_id>/decision` — Owner `ACCEPT` or `REJECT` quarantined revoked-device operations.
- `GET /events/<event_id>/summary` — Exact Family & Planner financial summary (forbidden for `COUNTER_JOINER`).
- `GET /events/<event_id>/audit` — Owner-only audit log for the event.

## Encrypted Event Backups (`.funcolbak`)
- `POST /events/<event_id>/backups` — Owner uploads client-encrypted `.funcolbak` file (stored outside webroot in `STORAGE_ROOT`).
- `GET /events/<event_id>/backups` — Owner lists backup metadata & SHA-256 digests.
- `GET /events/<event_id>/backups/<backup_id>` — Owner downloads `.funcolbak` for restore.

## Web Admin Panel (`/admin`)
- `/admin/setup` (first-run lockable), `/admin/login`, `/admin/` (Dashboard & Live Revenue), `/admin/customers`, `/admin/customers/<id>` (Manual Activation, Suspend/Reactivate, Recovery Token, Devices), `/admin/events` (metadata only), `/admin/pricing` (Pricing & Promo Codes), `/admin/payments` (Payments & Refunds), `/admin/audit`.

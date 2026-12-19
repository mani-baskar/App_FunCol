# FunCol Commercial Backend

Python **Flask + SQLAlchemy + Alembic** commercial backend and **Web Admin Panel** for FunCol (`https://api.funcol.kallah.in/api/v1`), built for affordable **cPanel Python Application (Passenger WSGI) + MySQL / MariaDB** hosting.

## Key Capabilities
- **Customer Accounts & Recovery**: Simple registration with mobile number, display name, and password (email optional); scrypt password hashing; JWT access tokens + rotating hashed refresh tokens; 8 one-time recovery codes + admin-assisted 2-hour recovery tokens.
- **Commercial Event Activation**: One-time per-event pricing configured via Admin Panel (no hardcoded prices, no subscriptions). Supports promotional pricing windows, promo codes (`FREE` / `PERCENT` / `FIXED`), free launch toggles, and Admin manual/complimentary activations. **Razorpay is disabled by default** (`RAZORPAY_ENABLED=false`) until live credentials are provided.
- **Strict 1-Activation = 1-Event**: Enforced both in service logic and database `UNIQUE(order_id)` + composite foreign keys.
- **Free Team Joining & Cloud Sync**: Joining an existing event and counter helper devices are always ₹0. Idempotent `sync/push` and cursor `sync/pull` with AES-256-GCM operation logs, modified-replay conflict protection, Counter role isolation, and revoked-device quarantine.
- **Encrypted Cloud Backups**: Owner-only `.funcolbak` uploads stored outside webroot under `STORAGE_ROOT`.
- **Privacy-Preserving Web Admin Console (`/admin`)**: Customer search, device management, manual activations, pricing/promo management, live vs. test payment tracking, daily/monthly platform revenue, suspension/reactivation, and audit logs — with **zero access** to customer private gifts, guests, or ledgers.

## Project Structure
```text
Backend/
├── passenger_wsgi.py              # cPanel Passenger WSGI entrypoint
├── requirements.txt               # Production dependencies
├── requirements-dev.txt           # Test dependencies (pytest)
├── .env.example                   # Safe environment template (Razorpay OFF by default)
├── alembic.ini                    # Alembic migration configuration
├── database/
│   ├── 001_core.sql               # Core InnoDB customer-isolated schema (preserved)
│   └── 002_commercial_extensions.sql
├── migrations/                    # Alembic migrations (001 + 002)
├── funcol_api/
│   ├── app.py                     # Flask application factory
│   ├── config.py                  # Env-only configuration
│   ├── models.py                  # SQLAlchemy 2.0 ORM models
│   ├── security.py                # scrypt, JWT, AES-256-GCM, phone normalization
│   ├── cli.py                     # SSH/cPanel CLI (generate-secrets, create-admin)
│   ├── services/                  # Auth, Payments, Events, Invites, Sync, Accounting, Backups, Admin
│   ├── routes/                    # API v1 blueprints + /admin web routes
│   └── templates/admin/           # Responsive self-contained Admin UI templates
├── tests/                         # Phased pytest suites (Phases 1–4)
└── docs/
    ├── DEPLOYMENT_CPANEL.md       # Complete cPanel, MySQL, Alembic & First Admin guide
    ├── API.md                     # REST API v1 specification
    └── INTEGRATION_TEST_CASES.md  # Backend + Android integration test plan
```

## Quick Local Verification
```bash
pip install -r Backend/requirements-dev.txt
pytest -vv Backend/tests
```

## Documentation
- **cPanel & MySQL Deployment + First Admin Setup**: [`docs/DEPLOYMENT_CPANEL.md`](docs/DEPLOYMENT_CPANEL.md)
- **REST API v1 Reference**: [`docs/API.md`](docs/API.md)
- **Test Cases**: [`docs/INTEGRATION_TEST_CASES.md`](docs/INTEGRATION_TEST_CASES.md)

# FunCol Backend — cPanel & MySQL Deployment Guide

This guide deploys the FunCol Commercial API (`https://api.funcol.kallah.in/api/v1`) and Admin Console (`https://api.funcol.kallah.in/admin`) on cPanel Python Application hosting with Passenger WSGI and MySQL / MariaDB.

> **Safety Notice**: Razorpay live checkout is **disabled by default** (`RAZORPAY_ENABLED=false`). Do not enable live payments until you have tested manual/promo activations and verified your live Razorpay credentials and webhook secret.

---

## 1. Publish Branch Layout

The existing GitHub Actions workflow (`.github/workflows/publish-backend.yml`) automatically mirrors `Backend/` to the root of the `Publish` branch. On cPanel, pull/deploy from the `Publish` branch directly into your Python app root (for example `/home/<CPANEL_USER>/api.funcol.kallah.in`).

Never commit `.env`, `.sqlite*`, `.pem`, `.key`, `.apk`, or `.funcolbak` files to Git.

---

## 2. Create MySQL / MariaDB Database in cPanel

1. Open **cPanel → MySQL® Databases**.
2. Create a database (e.g. `<CPANEL_USER>_funcol_prod`).
3. Create a dedicated database user (e.g. `<CPANEL_USER>_funcol_user`) with a strong password.
4. Assign the user to the database with **ALL PRIVILEGES**.
5. Verify InnoDB and `utf8mb4` support (default on MySQL 8.0+ and MariaDB 10.6+).

---

## 3. Configure cPanel Python Application (Passenger WSGI)

1. Open **cPanel → Setup Python App**.
2. Click **Create Application**:
   - **Python version**: `3.11` (or `3.12`)
   - **Application root**: `api.funcol.kallah.in` (where the `Publish` branch is checked out)
   - **Application URL**: `api.funcol.kallah.in` (with HTTPS / AutoSSL enabled)
   - **Application startup file**: `passenger_wsgi.py`
   - **Application Entry point**: `application`
3. Click **Create**, then copy the **virtual environment activation command** shown at the top of the cPanel Python App screen (for example `source /home/<CPANEL_USER>/virtualenv/api.funcol.kallah.in/3.11/bin/activate`).

---

## 4. Install Dependencies & Create Private Storage Directory

Connect via cPanel **Terminal** or SSH:

```bash
source /home/<CPANEL_USER>/virtualenv/api.funcol.kallah.in/3.11/bin/activate
cd /home/<CPANEL_USER>/api.funcol.kallah.in

# Install pinned production dependencies
pip install --upgrade pip
pip install -r requirements.txt

# Create private backup storage OUTSIDE public_html and outside the git repo
mkdir -p /home/<CPANEL_USER>/funcol_storage
chmod 700 /home/<CPANEL_USER>/funcol_storage
```

---

## 5. Configure `.env` Secrets (Server Only)

Generate fresh production secrets:

```bash
python3 -m funcol_api.cli generate-secrets
```

Copy `.env.example` to `.env` and set permissions to owner-read-only:

```bash
cp .env.example .env
chmod 600 .env
nano .env
```

Fill in:
- `FLASK_ENV=production`
- `APP_SECRET_KEY`, `JWT_SECRET_KEY`, `FIELD_ENCRYPTION_KEY` (from `generate-secrets` above)
- `DATABASE_URL=mysql+pymysql://<DB_USER>:<URL_ENCODED_PASSWORD>@localhost:3306/<DB_NAME>?charset=utf8mb4`
- `STORAGE_ROOT=/home/<CPANEL_USER>/funcol_storage`
- `SESSION_COOKIE_SECURE=true`
- Keep `RAZORPAY_ENABLED=false` and `TEST_PAYMENTS_ENABLED=false` until ready for live gateway payments.

---

## 6. Run Database Migrations

### Option A — Fresh Database (Recommended via Alembic)

```bash
alembic upgrade head
```

This applies `001_baseline_core` (`database/001_core.sql`) followed by `002_commercial_extensions` cleanly.

### Option B — Database Where `001_core.sql` Was Already Imported Manually

If you already imported `database/001_core.sql` via phpMyAdmin / MySQL CLI:

```bash
alembic stamp 001_baseline_core
alembic upgrade head
```

### Verify Tables

```bash
python3 -c "from funcol_api import create_app; app=create_app(); print('Engine OK:', app.extensions['db_engine'] is not None)"
```

---

## 7. Create the First Admin Account

You have two secure options:

### Option A — CLI Command (Recommended on SSH / cPanel Terminal)

```bash
python3 -m funcol_api.cli create-admin --username owner --display-name "FunCol Owner"
```

Enter a strong password (minimum 8 characters). Once created, the `/admin/setup` page automatically locks itself permanently.

### Option B — One-Time Browser Claim

If you leave `ADMIN_USERNAME` and `ADMIN_PASSWORD_HASH` empty in `.env` and have not run `create-admin`, visit `https://api.funcol.kallah.in/admin/setup` immediately after deployment to create the first administrator. It locks permanently after submission.

---

## 8. Restart Passenger & Verify Health

In cPanel **Setup Python App**, click **Restart** (or run `touch tmp/restart.txt`).

Verify from terminal or browser:

```bash
curl -sS https://api.funcol.kallah.in/api/v1/health
```

Expected response:
```json
{
  "api_prefix": "/api/v1",
  "database": "connected",
  "razorpay_enabled": false,
  "service": "funcol-api",
  "status": "ok"
}
```

---

## 9. Configure Initial Pricing, Promos & Manual Activations (No Code Changes)

1. Sign in at `https://api.funcol.kallah.in/admin/login`.
2. Open **Pricing & Promos**:
   - Set **Family Member** and **Event Manager (Planner)** base fees (INR).
   - Optionally set a promotional price + start/end dates, or toggle **Enable Free Event Activation (₹0)**.
   - Optionally create promo codes (e.g. `FIRST100` as `FREE`, `PERCENT`, or `FIXED`).
3. For initial customers paying via UPI / cash / bank transfer or receiving complimentary access:
   - Open **Customers → Manage → Manual Event Activation**.
   - Choose `MANUAL_OFFLINE` or `COMPLIMENTARY`, enter amount/reference and mandatory audit reason.
   - The activation immediately appears in the customer's Android app so they can create 1 event.

---

## 10. Enabling Razorpay Later (Opt-In Only)

When ready to accept automated online payments:
1. Obtain live `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, and configure a webhook pointing to:
   `https://api.funcol.kallah.in/api/v1/webhooks/razorpay` (events: `payment.captured`, `order.paid`).
2. Update `.env` on the server:
   ```dotenv
   RAZORPAY_ENABLED=true
   RAZORPAY_KEY_ID=rzp_live_...
   RAZORPAY_KEY_SECRET=...
   RAZORPAY_WEBHOOK_SECRET=...
   ```
3. Restart the Python App in cPanel. Confirm the Admin Dashboard badge switches to **Razorpay Live: ENABLED**.

---

## 11. Recommended Daily MySQL Backup Cron (cPanel Cron Jobs)

```bash
0 2 * * * mysqldump --single-transaction --routines --triggers -u <DB_USER> -p'<DB_PASS>' <DB_NAME> | gzip > /home/<CPANEL_USER>/funcol_storage/db_backup_$(date +\%F).sql.gz
```

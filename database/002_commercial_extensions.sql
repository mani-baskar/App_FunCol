-- FunCol Commercial Extensions Migration (002)
-- Apply AFTER Backend/database/001_core.sql on MySQL 8.0+ / MariaDB 10.6+
-- All statements are additive and preserve existing customer/event data.

ALTER TABLE customers
  ADD COLUMN phone_e164 VARCHAR(24) NULL UNIQUE,
  ADD COLUMN email VARCHAR(191) NULL UNIQUE,
  ADD COLUMN password_hash VARCHAR(255) NOT NULL DEFAULT '',
  ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  ADD COLUMN suspended_reason VARCHAR(255) NULL,
  ADD COLUMN suspended_at DATETIME(6) NULL,
  ADD COLUMN recovery_codes_json TEXT NULL,
  ADD COLUMN updated_at DATETIME(6) NULL,
  ADD CONSTRAINT ck_customers_status CHECK (status IN ('ACTIVE','SUSPENDED'));

-- Allow 0-paise complimentary / 100%-free promotional event orders while keeping paid checks in service layer.
ALTER TABLE event_orders
  ADD COLUMN base_fee_paise BIGINT NOT NULL DEFAULT 0,
  ADD COLUMN discount_paise BIGINT NOT NULL DEFAULT 0,
  ADD COLUMN promo_code VARCHAR(40) NULL,
  ADD COLUMN payment_mode VARCHAR(12) NOT NULL DEFAULT 'LIVE',
  ADD COLUMN provider VARCHAR(40) NOT NULL DEFAULT 'RAZORPAY',
  ADD COLUMN provider_order_id VARCHAR(128) NULL UNIQUE,
  ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  ADD CONSTRAINT ck_event_orders_base_fee_nonneg CHECK (base_fee_paise >= 0),
  ADD CONSTRAINT ck_event_orders_discount_nonneg CHECK (discount_paise >= 0),
  ADD CONSTRAINT ck_event_orders_mode CHECK (payment_mode IN ('LIVE','TEST')),
  ADD CONSTRAINT ck_event_orders_status CHECK (status IN ('PENDING','PAID','CANCELLED','FAILED'));

-- Note: If MySQL 8.0 enforced unnamed CHECK(fee_paise > 0) from 001_core.sql (event_orders_chk_2),
-- drop that constraint via Alembic migration 002 or:
-- ALTER TABLE event_orders DROP CHECK event_orders_chk_2;
-- ALTER TABLE event_orders ADD CONSTRAINT ck_event_orders_fee_nonneg CHECK (fee_paise >= 0);

ALTER TABLE event_activations
  ADD COLUMN payment_mode VARCHAR(12) NOT NULL DEFAULT 'LIVE',
  ADD COLUMN activation_type VARCHAR(24) NOT NULL DEFAULT 'GATEWAY_LIVE',
  ADD COLUMN amount_paise BIGINT NOT NULL DEFAULT 0,
  ADD COLUMN activation_reason VARCHAR(255) NULL,
  ADD COLUMN activated_by_admin_id VARCHAR(64) NULL,
  ADD COLUMN refund_reason VARCHAR(255) NULL,
  ADD COLUMN refund_ref VARCHAR(191) NULL,
  ADD CONSTRAINT ck_event_activations_mode CHECK (payment_mode IN ('LIVE','TEST')),
  ADD CONSTRAINT ck_event_activations_type CHECK (activation_type IN ('GATEWAY_LIVE','GATEWAY_TEST','MANUAL_OFFLINE','COMPLIMENTARY','PROMO_FREE')),
  ADD CONSTRAINT ck_event_activations_amount_nonneg CHECK (amount_paise >= 0);

ALTER TABLE events
  ADD COLUMN venue VARCHAR(200) NULL,
  ADD COLUMN currency CHAR(3) NOT NULL DEFAULT 'INR',
  ADD COLUMN created_at DATETIME(6) NULL,
  ADD COLUMN updated_at DATETIME(6) NULL,
  ADD COLUMN closed_at DATETIME(6) NULL;

ALTER TABLE devices
  ADD COLUMN device_name VARCHAR(120) NULL,
  ADD COLUMN platform VARCHAR(32) NULL,
  ADD COLUMN app_version VARCHAR(32) NULL,
  ADD COLUMN last_seen_at DATETIME(6) NULL,
  ADD COLUMN created_at DATETIME(6) NULL;

ALTER TABLE grants_by_device
  ADD COLUMN display_name VARCHAR(160) NULL,
  ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  ADD COLUMN created_at DATETIME(6) NULL,
  ADD COLUMN approved_at DATETIME(6) NULL,
  ADD CONSTRAINT ck_grants_status CHECK (status IN ('PENDING','ACTIVE','REJECTED','REVOKED'));

ALTER TABLE invites
  ADD COLUMN invite_id VARCHAR(64) NULL UNIQUE,
  ADD COLUMN public_token_hint VARCHAR(16) NULL,
  ADD COLUMN created_by_customer_id VARCHAR(64) NULL,
  ADD COLUMN created_at DATETIME(6) NULL,
  ADD COLUMN used_by_device_id VARCHAR(64) NULL;

ALTER TABLE people
  ADD COLUMN role_tag VARCHAR(24) NOT NULL DEFAULT 'GUEST',
  ADD COLUMN created_at DATETIME(6) NULL,
  ADD COLUMN updated_at DATETIME(6) NULL;

ALTER TABLE expenses
  ADD COLUMN expense_date DATE NULL,
  ADD COLUMN vendor_name VARCHAR(160) NULL,
  ADD COLUMN vendor_phone_ciphertext TEXT NULL,
  ADD COLUMN notes VARCHAR(255) NULL,
  ADD COLUMN recorded_at DATETIME(6) NULL,
  ADD COLUMN updated_at DATETIME(6) NULL;

ALTER TABLE cash_movements
  ADD COLUMN notes VARCHAR(255) NULL,
  ADD COLUMN actor_device_id VARCHAR(64) NULL;

ALTER TABLE cash_counts
  ADD COLUMN notes VARCHAR(255) NULL,
  ADD COLUMN actor_device_id VARCHAR(64) NULL;

ALTER TABLE planner_contracts
  ADD COLUMN client_phone_ciphertext TEXT NULL,
  ADD COLUMN notes VARCHAR(255) NULL,
  ADD COLUMN updated_at DATETIME(6) NULL;

ALTER TABLE vendor_bills
  ADD COLUMN category VARCHAR(100) NULL,
  ADD COLUMN title VARCHAR(200) NULL,
  ADD COLUMN notes VARCHAR(255) NULL,
  ADD COLUMN recorded_at DATETIME(6) NULL;

ALTER TABLE planner_payments
  ADD COLUMN payment_mode VARCHAR(16) NULL,
  ADD COLUMN reference_code VARCHAR(128) NULL,
  ADD COLUMN notes VARCHAR(255) NULL,
  ADD COLUMN recorded_at DATETIME(6) NULL;

CREATE TABLE customer_sessions (
  session_id VARCHAR(64) PRIMARY KEY,
  customer_id VARCHAR(64) NOT NULL,
  device_id VARCHAR(64) NULL,
  refresh_token_hash CHAR(64) NOT NULL UNIQUE,
  created_at DATETIME(6) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  last_used_at DATETIME(6) NULL,
  revoked_at DATETIME(6) NULL,
  FOREIGN KEY (customer_id) REFERENCES customers(customer_id),
  FOREIGN KEY (device_id) REFERENCES devices(device_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX ix_customer_sessions_customer ON customer_sessions(customer_id, expires_at);

CREATE TABLE account_recovery_tokens (
  token_id VARCHAR(64) PRIMARY KEY,
  customer_id VARCHAR(64) NOT NULL,
  token_hash CHAR(64) NOT NULL UNIQUE,
  issued_by VARCHAR(32) NOT NULL,
  issued_by_admin_id VARCHAR(64) NULL,
  created_at DATETIME(6) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  used_at DATETIME(6) NULL,
  FOREIGN KEY (customer_id) REFERENCES customers(customer_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX ix_recovery_customer ON account_recovery_tokens(customer_id, expires_at);

CREATE TABLE pricing_config (
  profile VARCHAR(16) PRIMARY KEY CHECK(profile IN ('FAMILY','PLANNER')),
  fee_paise BIGINT NOT NULL CHECK(fee_paise >= 0),
  promo_fee_paise BIGINT NULL CHECK(promo_fee_paise >= 0),
  promo_label VARCHAR(120) NULL,
  promo_starts_at DATETIME(6) NULL,
  promo_ends_at DATETIME(6) NULL,
  free_activation_enabled TINYINT(1) NOT NULL DEFAULT 0,
  is_active TINYINT(1) NOT NULL DEFAULT 1,
  currency CHAR(3) NOT NULL DEFAULT 'INR' CHECK(currency = 'INR'),
  updated_by_admin_id VARCHAR(64) NULL,
  updated_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE promo_codes (
  code VARCHAR(40) PRIMARY KEY,
  profile_scope VARCHAR(16) NOT NULL DEFAULT 'ALL' CHECK(profile_scope IN ('ALL','FAMILY','PLANNER')),
  discount_type VARCHAR(16) NOT NULL CHECK(discount_type IN ('FIXED','PERCENT','FREE')),
  discount_value BIGINT NOT NULL DEFAULT 0 CHECK(discount_value >= 0),
  max_redemptions INTEGER NULL,
  redemption_count INTEGER NOT NULL DEFAULT 0 CHECK(redemption_count >= 0),
  valid_from DATETIME(6) NULL,
  valid_until DATETIME(6) NULL,
  is_active TINYINT(1) NOT NULL DEFAULT 1,
  notes VARCHAR(255) NULL,
  created_by_admin_id VARCHAR(64) NULL,
  created_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE planner_tasks (
  event_id VARCHAR(64) NOT NULL,
  task_id VARCHAR(64) NOT NULL,
  title VARCHAR(200) NOT NULL,
  assignee_name VARCHAR(160) NULL,
  due_date DATE NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  notes VARCHAR(255) NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (event_id, task_id),
  FOREIGN KEY (event_id) REFERENCES events(event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE event_backups (
  backup_id VARCHAR(64) PRIMARY KEY,
  event_id VARCHAR(64) NOT NULL,
  customer_id VARCHAR(64) NOT NULL,
  filename VARCHAR(160) NOT NULL,
  storage_key VARCHAR(255) NOT NULL UNIQUE,
  sha256_hex CHAR(64) NOT NULL,
  size_bytes BIGINT NOT NULL,
  report_version INTEGER NOT NULL DEFAULT 1,
  uploaded_at DATETIME(6) NOT NULL,
  FOREIGN KEY (event_id) REFERENCES events(event_id),
  FOREIGN KEY (customer_id) REFERENCES customers(customer_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX ix_event_backups_event ON event_backups(event_id, uploaded_at);

CREATE TABLE admin_users (
  admin_id VARCHAR(64) PRIMARY KEY,
  username VARCHAR(80) NOT NULL UNIQUE,
  display_name VARCHAR(160) NOT NULL,
  password_hash VARCHAR(255) NOT NULL,
  is_active TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME(6) NOT NULL,
  last_login_at DATETIME(6) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE admin_audit_logs (
  log_id VARCHAR(64) PRIMARY KEY,
  admin_id VARCHAR(64) NOT NULL,
  action_code VARCHAR(64) NOT NULL,
  target_type VARCHAR(40) NOT NULL,
  target_id VARCHAR(64) NOT NULL,
  reason VARCHAR(255) NULL,
  metadata_json TEXT NULL,
  ip_address VARCHAR(64) NULL,
  created_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX ix_admin_audit_created ON admin_audit_logs(created_at, log_id);

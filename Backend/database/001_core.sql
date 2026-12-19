CREATE TABLE accounts (
  account_id VARCHAR(64) PRIMARY KEY,
  auth_subject VARCHAR(191) NOT NULL UNIQUE,
  display_name VARCHAR(160) NOT NULL
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE tenants (
  tenant_id VARCHAR(64) PRIMARY KEY,
  name VARCHAR(160) NOT NULL
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE tenant_members (
  tenant_id VARCHAR(64) NOT NULL,
  account_id VARCHAR(64) NOT NULL,
  access_level VARCHAR(16) NOT NULL CHECK(access_level IN ('ADMIN','MEMBER')),
  revoked_at DATETIME(6) NULL,
  PRIMARY KEY (tenant_id, account_id),
  FOREIGN KEY (tenant_id) REFERENCES tenants(tenant_id),
  FOREIGN KEY (account_id) REFERENCES accounts(account_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE events (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  owner_id VARCHAR(64) NOT NULL,
  public_code VARCHAR(24) NOT NULL UNIQUE,
  title VARCHAR(200) NOT NULL,
  profile VARCHAR(16) NOT NULL CHECK(profile IN ('FAMILY','PLANNER')),
  event_date DATE NOT NULL,
  budget_paise BIGINT CHECK(budget_paise >= 0),
  state VARCHAR(12) NOT NULL CHECK(state IN ('OPEN','FROZEN','CLOSED')),
  report_version INTEGER NOT NULL DEFAULT 1 CHECK(report_version > 0),
  last_seq BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (tenant_id,event_id),
  FOREIGN KEY (tenant_id,owner_id) REFERENCES tenant_members(tenant_id,account_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX event_calendar ON events(tenant_id,event_date,event_id);
CREATE TABLE devices (
  tenant_id VARCHAR(64) NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  account_id VARCHAR(64) NOT NULL,
  revoked_at DATETIME(6) NULL,
  PRIMARY KEY (tenant_id,device_id),
  FOREIGN KEY (tenant_id,account_id) REFERENCES tenant_members(tenant_id,account_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE grants_by_device (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  role_code VARCHAR(20) NOT NULL CHECK(role_code IN ('OWNER','INVITED_MANAGER','COUNTER_JOINER','VIEWER')),
  station VARCHAR(12),
  next_serial BIGINT NOT NULL DEFAULT 1 CHECK(next_serial > 0),
  revoked_at DATETIME(6) NULL,
  PRIMARY KEY (tenant_id,event_id,device_id),
  UNIQUE (tenant_id,event_id,station),
  UNIQUE (tenant_id,event_id,device_id,station),
  FOREIGN KEY (tenant_id,device_id) REFERENCES devices(tenant_id,device_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE invites (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  token_digest CHAR(64) NOT NULL,
  role_code VARCHAR(20) NOT NULL CHECK(role_code IN ('COUNTER_JOINER','INVITED_MANAGER','VIEWER')),
  station VARCHAR(12),
  expires_at DATETIME(6) NOT NULL,
  used_at DATETIME(6) NULL,
  PRIMARY KEY (tenant_id,event_id,token_digest),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE people (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  person_id VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  town VARCHAR(160),
  phone_ciphertext TEXT,
  phone_lookup CHAR(64),
  PRIMARY KEY (tenant_id,event_id,person_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE operations (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  op_id VARCHAR(64) NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  seq BIGINT NOT NULL CHECK(seq > 0),
  payload_hash CHAR(64) NOT NULL,
  payload_ciphertext MEDIUMTEXT NOT NULL,
  decision VARCHAR(16) NOT NULL CHECK(decision IN ('APPLIED','NEEDS_REVIEW','REJECTED')),
  received_at DATETIME(6) NOT NULL,
  PRIMARY KEY (tenant_id,event_id,op_id),
  UNIQUE (tenant_id,event_id,seq),
  FOREIGN KEY (tenant_id,event_id,device_id) REFERENCES grants_by_device(tenant_id,event_id,device_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE gifts (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  gift_id VARCHAR(64) NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  station VARCHAR(12) NOT NULL,
  serial_no BIGINT NOT NULL CHECK(serial_no > 0),
  op_id VARCHAR(64) NOT NULL,
  person_id VARCHAR(64),
  recorded_at DATETIME(6) NOT NULL,
  replaces_id VARCHAR(64),
  reason VARCHAR(255),
  PRIMARY KEY (tenant_id,event_id,gift_id),
  UNIQUE (tenant_id,event_id,station,serial_no),
  UNIQUE (tenant_id,event_id,op_id),
  UNIQUE (tenant_id,event_id,replaces_id),
  CHECK(replaces_id IS NULL OR (replaces_id <> gift_id AND reason IS NOT NULL AND LENGTH(TRIM(reason)) > 0)),
  FOREIGN KEY (tenant_id,event_id,replaces_id) REFERENCES gifts(tenant_id,event_id,gift_id),
  FOREIGN KEY (tenant_id,event_id,person_id) REFERENCES people(tenant_id,event_id,person_id),
  FOREIGN KEY (tenant_id,event_id,device_id,station) REFERENCES grants_by_device(tenant_id,event_id,device_id,station),
  FOREIGN KEY (tenant_id,event_id,op_id) REFERENCES operations(tenant_id,event_id,op_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE gift_lines (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  gift_id VARCHAR(64) NOT NULL,
  line_no INTEGER NOT NULL CHECK(line_no > 0),
  kind VARCHAR(12) NOT NULL,
  payment_status VARCHAR(12) NOT NULL CHECK(payment_status IN ('CONFIRMED','PENDING','RETURNED')),
  amount_paise BIGINT NOT NULL DEFAULT 0,
  weight_mg BIGINT NOT NULL DEFAULT 0,
  quantity INTEGER NOT NULL DEFAULT 0,
  description VARCHAR(255),
  estimate_paise BIGINT CHECK(estimate_paise >= 0),
  reference_code VARCHAR(128),
  PRIMARY KEY (tenant_id,event_id,gift_id,line_no),
  FOREIGN KEY (tenant_id,event_id,gift_id) REFERENCES gifts(tenant_id,event_id,gift_id),
  CHECK ((kind IN ('CASH','UPI','BANK','CHEQUE') AND amount_paise > 0 AND weight_mg=0 AND quantity=0)
   OR (kind IN ('GOLD','SILVER') AND amount_paise=0 AND weight_mg>0 AND quantity=0)
   OR (kind='ARTICLE' AND amount_paise=0 AND weight_mg=0 AND quantity>0)),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE expenses (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  expense_id VARCHAR(64) NOT NULL,
  category VARCHAR(100) NOT NULL,
  title VARCHAR(200) NOT NULL,
  booked_paise BIGINT NOT NULL CHECK(booked_paise >= 0),
  paid_paise BIGINT NOT NULL CHECK(paid_paise >= 0),
  invoice_object_key VARCHAR(255),
  PRIMARY KEY (tenant_id,event_id,expense_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE cash_movements (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  movement_id VARCHAR(64) NOT NULL,
  station VARCHAR(12) NOT NULL,
  kind VARCHAR(16) NOT NULL CHECK(kind IN ('HANDOVER','PAYOUT','REFUND')),
  amount_paise BIGINT NOT NULL CHECK(amount_paise>0),
  recorded_at DATETIME(6) NOT NULL,
  PRIMARY KEY (tenant_id,event_id,movement_id),
  FOREIGN KEY (tenant_id,event_id,station) REFERENCES grants_by_device(tenant_id,event_id,station),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE cash_counts (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  count_id VARCHAR(64) NOT NULL,
  station VARCHAR(12) NOT NULL,
  denominations_json TEXT NOT NULL,
  counted_paise BIGINT NOT NULL CHECK(counted_paise>=0),
  expected_paise BIGINT NOT NULL,
  recorded_at DATETIME(6) NOT NULL,
  PRIMARY KEY (tenant_id,event_id,count_id),
  FOREIGN KEY (tenant_id,event_id,station) REFERENCES grants_by_device(tenant_id,event_id,station),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE planner_contracts (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  client_name VARCHAR(160) NOT NULL,
  fee_paise BIGINT NOT NULL CHECK(fee_paise>=0),
  extras_paise BIGINT NOT NULL CHECK(extras_paise>=0),
  discount_paise BIGINT NOT NULL CHECK(discount_paise>=0),
  PRIMARY KEY (tenant_id,event_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE vendor_bills (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  bill_id VARCHAR(64) NOT NULL,
  vendor_id VARCHAR(64) NOT NULL,
  approved_paise BIGINT NOT NULL CHECK(approved_paise>=0),
  PRIMARY KEY (tenant_id,event_id,bill_id),
  FOREIGN KEY (tenant_id,event_id,vendor_id) REFERENCES people(tenant_id,event_id,person_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE planner_payments (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  payment_id VARCHAR(64) NOT NULL,
  bill_id VARCHAR(64),
  kind VARCHAR(16) NOT NULL CHECK(kind IN ('CLIENT','VENDOR')),
  amount_paise BIGINT NOT NULL CHECK(amount_paise>0),
  payment_status VARCHAR(12) NOT NULL CHECK(payment_status IN ('CONFIRMED','PENDING','RETURNED')),
  CHECK((kind='CLIENT' AND bill_id IS NULL) OR (kind='VENDOR' AND bill_id IS NOT NULL)),
  PRIMARY KEY (tenant_id,event_id,payment_id),
  FOREIGN KEY (tenant_id,event_id,bill_id) REFERENCES vendor_bills(tenant_id,event_id,bill_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE TABLE audit_entries (
  tenant_id VARCHAR(64) NOT NULL,
  event_id VARCHAR(64) NOT NULL,
  audit_id VARCHAR(64) NOT NULL,
  actor_id VARCHAR(64) NOT NULL,
  action_code VARCHAR(64) NOT NULL,
  record_id VARCHAR(64) NOT NULL,
  reason VARCHAR(255),
  recorded_at DATETIME(6) NOT NULL,
  PRIMARY KEY (tenant_id,event_id,audit_id),
  FOREIGN KEY (tenant_id,actor_id) REFERENCES tenant_members(tenant_id,account_id),
  FOREIGN KEY (tenant_id,event_id) REFERENCES events(tenant_id,event_id)
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
CREATE INDEX gift_feed ON gifts(tenant_id,event_id,recorded_at,gift_id);
CREATE INDEX guest_lookup ON people(tenant_id,event_id,phone_lookup);
CREATE INDEX review_queue ON operations(tenant_id,event_id,decision,seq);
CREATE INDEX audit_feed ON audit_entries(tenant_id,event_id,recorded_at,audit_id);
CREATE INDEX latest_count ON cash_counts(tenant_id,event_id,station,recorded_at);
CREATE INDEX account_devices ON devices(tenant_id,account_id);
CREATE INDEX device_events ON grants_by_device(tenant_id,device_id,event_id);

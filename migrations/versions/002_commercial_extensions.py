"""002 commercial extensions: auth, recovery, pricing, promo codes, manual activations, backups, admin.

Revision ID: 002_commercial_extensions
Revises: 001_baseline_core
Create Date: 2026-12-18
"""
from __future__ import annotations

from alembic import op
import sqlalchemy as sa
from sqlalchemy import inspect, text

revision = "002_commercial_extensions"
down_revision = "001_baseline_core"
branch_labels = None
depends_on = None


def _has_column(inspector, table: str, column: str) -> bool:
    return any(col["name"] == column for col in inspector.get_columns(table))


def _has_table(inspector, table: str) -> bool:
    return table in inspector.get_table_names()


def _relax_mysql_fee_positive_check(bind) -> None:
    """Relax 001_core.sql CHECK(fee_paise > 0) to fee_paise >= 0 on MySQL 8+ for complimentary/free promos."""
    if bind.dialect.name != "mysql":
        return
    rows = bind.execute(
        text(
            """
            SELECT tc.CONSTRAINT_NAME
            FROM information_schema.TABLE_CONSTRAINTS tc
            JOIN information_schema.CHECK_CONSTRAINTS cc
              ON tc.CONSTRAINT_SCHEMA = cc.CONSTRAINT_SCHEMA
             AND tc.CONSTRAINT_NAME = cc.CONSTRAINT_NAME
            WHERE tc.TABLE_SCHEMA = DATABASE()
              AND tc.TABLE_NAME = 'event_orders'
              AND tc.CONSTRAINT_TYPE = 'CHECK'
              AND cc.CHECK_CLAUSE LIKE '%fee_paise%> 0%'
            """
        )
    ).fetchall()
    for row in rows:
        cname = row[0]
        bind.execute(text(f"ALTER TABLE event_orders DROP CHECK `{cname}`"))
    bind.execute(
        text(
            "ALTER TABLE event_orders ADD CONSTRAINT ck_event_orders_fee_nonneg CHECK (fee_paise >= 0)"
        )
    )


def upgrade() -> None:
    bind = op.get_bind()
    inspector = inspect(bind)

    # 1. customers extensions
    if not _has_column(inspector, "customers", "phone_e164"):
        op.add_column("customers", sa.Column("phone_e164", sa.String(24), nullable=True))
        op.create_index("uq_customers_phone_e164", "customers", ["phone_e164"], unique=True)
    if not _has_column(inspector, "customers", "email"):
        op.add_column("customers", sa.Column("email", sa.String(191), nullable=True))
        op.create_index("uq_customers_email", "customers", ["email"], unique=True)
    if not _has_column(inspector, "customers", "password_hash"):
        op.add_column(
            "customers",
            sa.Column("password_hash", sa.String(255), nullable=False, server_default=""),
        )
    if not _has_column(inspector, "customers", "status"):
        op.add_column(
            "customers",
            sa.Column("status", sa.String(16), nullable=False, server_default="ACTIVE"),
        )
    if not _has_column(inspector, "customers", "suspended_reason"):
        op.add_column("customers", sa.Column("suspended_reason", sa.String(255), nullable=True))
    if not _has_column(inspector, "customers", "suspended_at"):
        op.add_column("customers", sa.Column("suspended_at", sa.DateTime(6), nullable=True))
    if not _has_column(inspector, "customers", "recovery_codes_json"):
        op.add_column("customers", sa.Column("recovery_codes_json", sa.Text(), nullable=True))
    if not _has_column(inspector, "customers", "updated_at"):
        op.add_column("customers", sa.Column("updated_at", sa.DateTime(6), nullable=True))

    # 2. event_orders extensions
    _relax_mysql_fee_positive_check(bind)
    for col_name, col in [
        ("base_fee_paise", sa.Column("base_fee_paise", sa.BigInteger(), nullable=False, server_default="0")),
        ("discount_paise", sa.Column("discount_paise", sa.BigInteger(), nullable=False, server_default="0")),
        ("promo_code", sa.Column("promo_code", sa.String(40), nullable=True)),
        ("payment_mode", sa.Column("payment_mode", sa.String(12), nullable=False, server_default="LIVE")),
        ("provider", sa.Column("provider", sa.String(40), nullable=False, server_default="RAZORPAY")),
        ("provider_order_id", sa.Column("provider_order_id", sa.String(128), nullable=True)),
        ("status", sa.Column("status", sa.String(20), nullable=False, server_default="PENDING")),
    ]:
        if not _has_column(inspector, "event_orders", col_name):
            op.add_column("event_orders", col)

    # 3. event_activations extensions
    for col_name, col in [
        ("payment_mode", sa.Column("payment_mode", sa.String(12), nullable=False, server_default="LIVE")),
        ("activation_type", sa.Column("activation_type", sa.String(24), nullable=False, server_default="GATEWAY_LIVE")),
        ("amount_paise", sa.Column("amount_paise", sa.BigInteger(), nullable=False, server_default="0")),
        ("activation_reason", sa.Column("activation_reason", sa.String(255), nullable=True)),
        ("activated_by_admin_id", sa.Column("activated_by_admin_id", sa.String(64), nullable=True)),
        ("refund_reason", sa.Column("refund_reason", sa.String(255), nullable=True)),
        ("refund_ref", sa.Column("refund_ref", sa.String(191), nullable=True)),
    ]:
        if not _has_column(inspector, "event_activations", col_name):
            op.add_column("event_activations", col)

    # 4. events, devices, grants, invites, people, expenses, cash, planner tables
    table_additions = {
        "events": [
            ("venue", sa.Column("venue", sa.String(200), nullable=True)),
            ("currency", sa.Column("currency", sa.CHAR(3), nullable=False, server_default="INR")),
            ("created_at", sa.Column("created_at", sa.DateTime(6), nullable=True)),
            ("updated_at", sa.Column("updated_at", sa.DateTime(6), nullable=True)),
            ("closed_at", sa.Column("closed_at", sa.DateTime(6), nullable=True)),
        ],
        "devices": [
            ("device_name", sa.Column("device_name", sa.String(120), nullable=True)),
            ("platform", sa.Column("platform", sa.String(32), nullable=True)),
            ("app_version", sa.Column("app_version", sa.String(32), nullable=True)),
            ("last_seen_at", sa.Column("last_seen_at", sa.DateTime(6), nullable=True)),
            ("created_at", sa.Column("created_at", sa.DateTime(6), nullable=True)),
        ],
        "grants_by_device": [
            ("display_name", sa.Column("display_name", sa.String(160), nullable=True)),
            ("status", sa.Column("status", sa.String(16), nullable=False, server_default="ACTIVE")),
            ("created_at", sa.Column("created_at", sa.DateTime(6), nullable=True)),
            ("approved_at", sa.Column("approved_at", sa.DateTime(6), nullable=True)),
        ],
        "invites": [
            ("invite_id", sa.Column("invite_id", sa.String(64), nullable=True)),
            ("public_token_hint", sa.Column("public_token_hint", sa.String(16), nullable=True)),
            ("created_by_customer_id", sa.Column("created_by_customer_id", sa.String(64), nullable=True)),
            ("created_at", sa.Column("created_at", sa.DateTime(6), nullable=True)),
            ("used_by_device_id", sa.Column("used_by_device_id", sa.String(64), nullable=True)),
        ],
        "people": [
            ("role_tag", sa.Column("role_tag", sa.String(24), nullable=False, server_default="GUEST")),
            ("created_at", sa.Column("created_at", sa.DateTime(6), nullable=True)),
            ("updated_at", sa.Column("updated_at", sa.DateTime(6), nullable=True)),
        ],
        "expenses": [
            ("expense_date", sa.Column("expense_date", sa.Date(), nullable=True)),
            ("vendor_name", sa.Column("vendor_name", sa.String(160), nullable=True)),
            ("vendor_phone_ciphertext", sa.Column("vendor_phone_ciphertext", sa.Text(), nullable=True)),
            ("notes", sa.Column("notes", sa.String(255), nullable=True)),
            ("recorded_at", sa.Column("recorded_at", sa.DateTime(6), nullable=True)),
            ("updated_at", sa.Column("updated_at", sa.DateTime(6), nullable=True)),
        ],
        "cash_movements": [
            ("notes", sa.Column("notes", sa.String(255), nullable=True)),
            ("actor_device_id", sa.Column("actor_device_id", sa.String(64), nullable=True)),
        ],
        "cash_counts": [
            ("notes", sa.Column("notes", sa.String(255), nullable=True)),
            ("actor_device_id", sa.Column("actor_device_id", sa.String(64), nullable=True)),
        ],
        "planner_contracts": [
            ("client_phone_ciphertext", sa.Column("client_phone_ciphertext", sa.Text(), nullable=True)),
            ("notes", sa.Column("notes", sa.String(255), nullable=True)),
            ("updated_at", sa.Column("updated_at", sa.DateTime(6), nullable=True)),
        ],
        "vendor_bills": [
            ("category", sa.Column("category", sa.String(100), nullable=True)),
            ("title", sa.Column("title", sa.String(200), nullable=True)),
            ("notes", sa.Column("notes", sa.String(255), nullable=True)),
            ("recorded_at", sa.Column("recorded_at", sa.DateTime(6), nullable=True)),
        ],
        "planner_payments": [
            ("payment_mode", sa.Column("payment_mode", sa.String(16), nullable=True)),
            ("reference_code", sa.Column("reference_code", sa.String(128), nullable=True)),
            ("notes", sa.Column("notes", sa.String(255), nullable=True)),
            ("recorded_at", sa.Column("recorded_at", sa.DateTime(6), nullable=True)),
        ],
    }

    for table_name, cols in table_additions.items():
        for col_name, col in cols:
            if not _has_column(inspector, table_name, col_name):
                op.add_column(table_name, col)

    # 5. Create new commercial tables
    if not _has_table(inspector, "customer_sessions"):
        op.create_table(
            "customer_sessions",
            sa.Column("session_id", sa.String(64), primary_key=True),
            sa.Column("customer_id", sa.String(64), sa.ForeignKey("customers.customer_id"), nullable=False),
            sa.Column("device_id", sa.String(64), sa.ForeignKey("devices.device_id"), nullable=True),
            sa.Column("refresh_token_hash", sa.CHAR(64), nullable=False, unique=True),
            sa.Column("created_at", sa.DateTime(6), nullable=False),
            sa.Column("expires_at", sa.DateTime(6), nullable=False),
            sa.Column("last_used_at", sa.DateTime(6), nullable=True),
            sa.Column("revoked_at", sa.DateTime(6), nullable=True),
        )
        op.create_index("ix_customer_sessions_customer", "customer_sessions", ["customer_id", "expires_at"])

    if not _has_table(inspector, "account_recovery_tokens"):
        op.create_table(
            "account_recovery_tokens",
            sa.Column("token_id", sa.String(64), primary_key=True),
            sa.Column("customer_id", sa.String(64), sa.ForeignKey("customers.customer_id"), nullable=False),
            sa.Column("token_hash", sa.CHAR(64), nullable=False, unique=True),
            sa.Column("issued_by", sa.String(32), nullable=False),
            sa.Column("issued_by_admin_id", sa.String(64), nullable=True),
            sa.Column("created_at", sa.DateTime(6), nullable=False),
            sa.Column("expires_at", sa.DateTime(6), nullable=False),
            sa.Column("used_at", sa.DateTime(6), nullable=True),
        )
        op.create_index("ix_recovery_customer", "account_recovery_tokens", ["customer_id", "expires_at"])

    if not _has_table(inspector, "pricing_config"):
        op.create_table(
            "pricing_config",
            sa.Column("profile", sa.String(16), primary_key=True),
            sa.Column("fee_paise", sa.BigInteger(), nullable=False),
            sa.Column("promo_fee_paise", sa.BigInteger(), nullable=True),
            sa.Column("promo_label", sa.String(120), nullable=True),
            sa.Column("promo_starts_at", sa.DateTime(6), nullable=True),
            sa.Column("promo_ends_at", sa.DateTime(6), nullable=True),
            sa.Column("free_activation_enabled", sa.Boolean(), nullable=False, server_default=sa.false()),
            sa.Column("is_active", sa.Boolean(), nullable=False, server_default=sa.true()),
            sa.Column("currency", sa.CHAR(3), nullable=False, server_default="INR"),
            sa.Column("updated_by_admin_id", sa.String(64), nullable=True),
            sa.Column("updated_at", sa.DateTime(6), nullable=False),
        )

    if not _has_table(inspector, "promo_codes"):
        op.create_table(
            "promo_codes",
            sa.Column("code", sa.String(40), primary_key=True),
            sa.Column("profile_scope", sa.String(16), nullable=False, server_default="ALL"),
            sa.Column("discount_type", sa.String(16), nullable=False),
            sa.Column("discount_value", sa.BigInteger(), nullable=False, server_default="0"),
            sa.Column("max_redemptions", sa.Integer(), nullable=True),
            sa.Column("redemption_count", sa.Integer(), nullable=False, server_default="0"),
            sa.Column("valid_from", sa.DateTime(6), nullable=True),
            sa.Column("valid_until", sa.DateTime(6), nullable=True),
            sa.Column("is_active", sa.Boolean(), nullable=False, server_default=sa.true()),
            sa.Column("notes", sa.String(255), nullable=True),
            sa.Column("created_by_admin_id", sa.String(64), nullable=True),
            sa.Column("created_at", sa.DateTime(6), nullable=False),
        )

    if not _has_table(inspector, "planner_tasks"):
        op.create_table(
            "planner_tasks",
            sa.Column("event_id", sa.String(64), sa.ForeignKey("events.event_id"), primary_key=True),
            sa.Column("task_id", sa.String(64), primary_key=True),
            sa.Column("title", sa.String(200), nullable=False),
            sa.Column("assignee_name", sa.String(160), nullable=True),
            sa.Column("due_date", sa.Date(), nullable=True),
            sa.Column("status", sa.String(20), nullable=False, server_default="OPEN"),
            sa.Column("notes", sa.String(255), nullable=True),
            sa.Column("updated_at", sa.DateTime(6), nullable=False),
        )

    if not _has_table(inspector, "event_backups"):
        op.create_table(
            "event_backups",
            sa.Column("backup_id", sa.String(64), primary_key=True),
            sa.Column("event_id", sa.String(64), sa.ForeignKey("events.event_id"), nullable=False),
            sa.Column("customer_id", sa.String(64), sa.ForeignKey("customers.customer_id"), nullable=False),
            sa.Column("filename", sa.String(160), nullable=False),
            sa.Column("storage_key", sa.String(255), nullable=False, unique=True),
            sa.Column("sha256_hex", sa.CHAR(64), nullable=False),
            sa.Column("size_bytes", sa.BigInteger(), nullable=False),
            sa.Column("report_version", sa.Integer(), nullable=False, server_default="1"),
            sa.Column("uploaded_at", sa.DateTime(6), nullable=False),
        )
        op.create_index("ix_event_backups_event", "event_backups", ["event_id", "uploaded_at"])

    if not _has_table(inspector, "admin_users"):
        op.create_table(
            "admin_users",
            sa.Column("admin_id", sa.String(64), primary_key=True),
            sa.Column("username", sa.String(80), nullable=False, unique=True),
            sa.Column("display_name", sa.String(160), nullable=False),
            sa.Column("password_hash", sa.String(255), nullable=False),
            sa.Column("is_active", sa.Boolean(), nullable=False, server_default=sa.true()),
            sa.Column("created_at", sa.DateTime(6), nullable=False),
            sa.Column("last_login_at", sa.DateTime(6), nullable=True),
        )

    if not _has_table(inspector, "admin_audit_logs"):
        op.create_table(
            "admin_audit_logs",
            sa.Column("log_id", sa.String(64), primary_key=True),
            sa.Column("admin_id", sa.String(64), nullable=False),
            sa.Column("action_code", sa.String(64), nullable=False),
            sa.Column("target_type", sa.String(40), nullable=False),
            sa.Column("target_id", sa.String(64), nullable=False),
            sa.Column("reason", sa.String(255), nullable=True),
            sa.Column("metadata_json", sa.Text(), nullable=True),
            sa.Column("ip_address", sa.String(64), nullable=True),
            sa.Column("created_at", sa.DateTime(6), nullable=False),
        )
        op.create_index("ix_admin_audit_created", "admin_audit_logs", ["created_at", "log_id"])


def downgrade() -> None:
    # Forward-only commercial migration to avoid destructive table/column drops.
    pass

"""SQLAlchemy 2.0 ORM models aligned with Backend/database/001_core.sql + 002_commercial_extensions."""
from __future__ import annotations

from datetime import date, datetime

from sqlalchemy import (
    BigInteger,
    Boolean,
    CHAR,
    CheckConstraint,
    Date,
    DateTime,
    ForeignKey,
    ForeignKeyConstraint,
    Index,
    Integer,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.orm import Mapped, mapped_column

from .extensions import Base


class Customer(Base):
    __tablename__ = "customers"
    __table_args__ = (
        CheckConstraint("profile IN ('FAMILY','PLANNER')", name="ck_customers_profile"),
        CheckConstraint("status IN ('ACTIVE','SUSPENDED')", name="ck_customers_status"),
    )

    customer_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    auth_subject: Mapped[str] = mapped_column(String(191), nullable=False, unique=True)
    display_name: Mapped[str] = mapped_column(String(160), nullable=False)
    profile: Mapped[str] = mapped_column(String(16), nullable=False)
    registered_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)

    # 002 commercial extensions
    phone_e164: Mapped[str | None] = mapped_column(String(24), nullable=True, unique=True)
    email: Mapped[str | None] = mapped_column(String(191), nullable=True, unique=True)
    password_hash: Mapped[str] = mapped_column(String(255), nullable=False, default="")
    status: Mapped[str] = mapped_column(String(16), nullable=False, default="ACTIVE")
    suspended_reason: Mapped[str | None] = mapped_column(String(255), nullable=True)
    suspended_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    recovery_codes_json: Mapped[str | None] = mapped_column(Text, nullable=True)
    updated_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class EventOrder(Base):
    __tablename__ = "event_orders"
    __table_args__ = (
        CheckConstraint("profile IN ('FAMILY','PLANNER')", name="ck_event_orders_profile"),
        CheckConstraint("fee_paise >= 0", name="ck_event_orders_fee_nonneg"),
        CheckConstraint("base_fee_paise >= 0", name="ck_event_orders_base_fee_nonneg"),
        CheckConstraint("discount_paise >= 0", name="ck_event_orders_discount_nonneg"),
        CheckConstraint("currency = 'INR'", name="ck_event_orders_currency"),
        CheckConstraint("payment_mode IN ('LIVE','TEST')", name="ck_event_orders_mode"),
        CheckConstraint(
            "status IN ('PENDING','PAID','CANCELLED','FAILED')",
            name="ck_event_orders_status",
        ),
        UniqueConstraint("customer_id", "request_id", name="uq_event_orders_customer_request"),
        UniqueConstraint("customer_id", "order_id", "profile", name="uq_event_orders_composite"),
        Index("customer_orders", "customer_id", "created_at", "order_id"),
    )

    order_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    customer_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("customers.customer_id"), nullable=False
    )
    request_id: Mapped[str] = mapped_column(String(64), nullable=False)
    profile: Mapped[str] = mapped_column(String(16), nullable=False)
    fee_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    currency: Mapped[str] = mapped_column(CHAR(3), nullable=False, default="INR")
    created_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    cancelled_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)

    # 002 commercial extensions
    base_fee_paise: Mapped[int] = mapped_column(BigInteger, nullable=False, default=0)
    discount_paise: Mapped[int] = mapped_column(BigInteger, nullable=False, default=0)
    promo_code: Mapped[str | None] = mapped_column(String(40), nullable=True)
    payment_mode: Mapped[str] = mapped_column(String(12), nullable=False, default="LIVE")
    provider: Mapped[str] = mapped_column(String(40), nullable=False, default="RAZORPAY")
    provider_order_id: Mapped[str | None] = mapped_column(String(128), nullable=True, unique=True)
    status: Mapped[str] = mapped_column(String(20), nullable=False, default="PENDING")


class EventActivation(Base):
    __tablename__ = "event_activations"
    __table_args__ = (
        CheckConstraint("payment_mode IN ('LIVE','TEST')", name="ck_event_activations_mode"),
        CheckConstraint(
            "activation_type IN ('GATEWAY_LIVE','GATEWAY_TEST','MANUAL_OFFLINE','COMPLIMENTARY','PROMO_FREE')",
            name="ck_event_activations_type",
        ),
        CheckConstraint("amount_paise >= 0", name="ck_event_activations_amount_nonneg"),
        UniqueConstraint("provider", "transaction_ref", name="uq_event_activations_provider_tx"),
        Index("verified_sales", "verified_at", "order_id"),
    )

    order_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("event_orders.order_id"), primary_key=True
    )
    provider: Mapped[str] = mapped_column(String(40), nullable=False)
    transaction_ref: Mapped[str] = mapped_column(String(191), nullable=False)
    verified_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    refunded_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)

    # 002 commercial extensions
    payment_mode: Mapped[str] = mapped_column(String(12), nullable=False, default="LIVE")
    activation_type: Mapped[str] = mapped_column(
        String(24), nullable=False, default="GATEWAY_LIVE"
    )
    amount_paise: Mapped[int] = mapped_column(BigInteger, nullable=False, default=0)
    activation_reason: Mapped[str | None] = mapped_column(String(255), nullable=True)
    activated_by_admin_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    refund_reason: Mapped[str | None] = mapped_column(String(255), nullable=True)
    refund_ref: Mapped[str | None] = mapped_column(String(191), nullable=True)


class Event(Base):
    __tablename__ = "events"
    __table_args__ = (
        CheckConstraint("profile IN ('FAMILY','PLANNER')", name="ck_events_profile"),
        CheckConstraint("budget_paise >= 0", name="ck_events_budget_nonneg"),
        CheckConstraint("state IN ('OPEN','FROZEN','CLOSED')", name="ck_events_state"),
        CheckConstraint("report_version > 0", name="ck_events_report_ver_pos"),
        ForeignKeyConstraint(
            ["order_id"],
            ["event_activations.order_id"],
            name="fk_events_activation",
        ),
        ForeignKeyConstraint(
            ["customer_id", "order_id", "profile"],
            ["event_orders.customer_id", "event_orders.order_id", "event_orders.profile"],
            name="fk_events_order_composite",
        ),
        Index("event_calendar", "customer_id", "event_date", "event_id"),
    )

    event_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    customer_id: Mapped[str] = mapped_column(String(64), nullable=False)
    order_id: Mapped[str] = mapped_column(String(64), nullable=False, unique=True)
    public_code: Mapped[str] = mapped_column(String(24), nullable=False, unique=True)
    title: Mapped[str] = mapped_column(String(200), nullable=False)
    profile: Mapped[str] = mapped_column(String(16), nullable=False)
    event_date: Mapped[date] = mapped_column(Date, nullable=False)
    budget_paise: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    state: Mapped[str] = mapped_column(String(12), nullable=False, default="OPEN")
    report_version: Mapped[int] = mapped_column(Integer, nullable=False, default=1)
    last_seq: Mapped[int] = mapped_column(BigInteger, nullable=False, default=0)

    # 002 commercial extensions
    venue: Mapped[str | None] = mapped_column(String(200), nullable=True)
    currency: Mapped[str] = mapped_column(CHAR(3), nullable=False, default="INR")
    created_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    updated_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    closed_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class Device(Base):
    __tablename__ = "devices"
    __table_args__ = (Index("customer_devices", "customer_id"),)

    device_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    customer_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("customers.customer_id"), nullable=False
    )
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)

    # 002 commercial extensions
    device_name: Mapped[str | None] = mapped_column(String(120), nullable=True)
    platform: Mapped[str | None] = mapped_column(String(32), nullable=True)
    app_version: Mapped[str | None] = mapped_column(String(32), nullable=True)
    last_seen_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    created_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class GrantByDevice(Base):
    __tablename__ = "grants_by_device"
    __table_args__ = (
        CheckConstraint(
            "role_code IN ('OWNER','INVITED_MANAGER','COUNTER_JOINER','VIEWER')",
            name="ck_grants_role",
        ),
        CheckConstraint("next_serial > 0", name="ck_grants_next_serial"),
        CheckConstraint(
            "status IN ('PENDING','ACTIVE','REJECTED','REVOKED')",
            name="ck_grants_status",
        ),
        UniqueConstraint("event_id", "station", name="uq_grants_event_station"),
        UniqueConstraint("event_id", "device_id", "station", name="uq_grants_event_dev_station"),
        Index("device_events", "device_id", "event_id"),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    device_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("devices.device_id"), primary_key=True
    )
    role_code: Mapped[str] = mapped_column(String(20), nullable=False)
    station: Mapped[str | None] = mapped_column(String(12), nullable=True)
    next_serial: Mapped[int] = mapped_column(BigInteger, nullable=False, default=1)
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)

    # 002 commercial extensions
    display_name: Mapped[str | None] = mapped_column(String(160), nullable=True)
    status: Mapped[str] = mapped_column(String(16), nullable=False, default="ACTIVE")
    created_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    approved_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class Invite(Base):
    __tablename__ = "invites"
    __table_args__ = (
        CheckConstraint(
            "role_code IN ('COUNTER_JOINER','INVITED_MANAGER','VIEWER')",
            name="ck_invites_role",
        ),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    token_digest: Mapped[str] = mapped_column(CHAR(64), primary_key=True)
    role_code: Mapped[str] = mapped_column(String(20), nullable=False)
    station: Mapped[str | None] = mapped_column(String(12), nullable=True)
    expires_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    used_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)

    # 002 commercial extensions
    invite_id: Mapped[str | None] = mapped_column(String(64), nullable=True, unique=True)
    public_token_hint: Mapped[str | None] = mapped_column(String(16), nullable=True)
    created_by_customer_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    created_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    used_by_device_id: Mapped[str | None] = mapped_column(String(64), nullable=True)


class Person(Base):
    __tablename__ = "people"
    __table_args__ = (Index("guest_lookup", "event_id", "phone_lookup"),)

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    person_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    name: Mapped[str] = mapped_column(String(160), nullable=False)
    town: Mapped[str | None] = mapped_column(String(160), nullable=True)
    phone_ciphertext: Mapped[str | None] = mapped_column(Text, nullable=True)
    phone_lookup: Mapped[str | None] = mapped_column(CHAR(64), nullable=True)

    # 002 commercial extensions
    role_tag: Mapped[str] = mapped_column(String(24), nullable=False, default="GUEST")
    created_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    updated_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class Operation(Base):
    __tablename__ = "operations"
    __table_args__ = (
        CheckConstraint("seq > 0", name="ck_operations_seq_pos"),
        CheckConstraint(
            "decision IN ('APPLIED','NEEDS_REVIEW','REJECTED')",
            name="ck_operations_decision",
        ),
        UniqueConstraint("event_id", "seq", name="uq_operations_event_seq"),
        ForeignKeyConstraint(
            ["event_id", "device_id"],
            ["grants_by_device.event_id", "grants_by_device.device_id"],
            name="fk_operations_grant",
        ),
        Index("review_queue", "event_id", "decision", "seq"),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    op_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), nullable=False)
    seq: Mapped[int] = mapped_column(BigInteger, nullable=False)
    payload_hash: Mapped[str] = mapped_column(CHAR(64), nullable=False)
    payload_ciphertext: Mapped[str] = mapped_column(Text, nullable=False)
    decision: Mapped[str] = mapped_column(String(16), nullable=False)
    received_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)


class Gift(Base):
    __tablename__ = "gifts"
    __table_args__ = (
        CheckConstraint("serial_no > 0", name="ck_gifts_serial_pos"),
        CheckConstraint(
            "replaces_id IS NULL OR (replaces_id <> gift_id AND reason IS NOT NULL AND LENGTH(TRIM(reason)) > 0)",
            name="ck_gifts_replaces_reason",
        ),
        UniqueConstraint("event_id", "station", "serial_no", name="uq_gifts_station_serial"),
        UniqueConstraint("event_id", "op_id", name="uq_gifts_event_op"),
        UniqueConstraint("event_id", "replaces_id", name="uq_gifts_replaces"),
        ForeignKeyConstraint(
            ["event_id", "replaces_id"],
            ["gifts.event_id", "gifts.gift_id"],
            name="fk_gifts_replaces",
        ),
        ForeignKeyConstraint(
            ["event_id", "person_id"],
            ["people.event_id", "people.person_id"],
            name="fk_gifts_person",
        ),
        ForeignKeyConstraint(
            ["event_id", "device_id", "station"],
            ["grants_by_device.event_id", "grants_by_device.device_id", "grants_by_device.station"],
            name="fk_gifts_grant_station",
        ),
        ForeignKeyConstraint(
            ["event_id", "op_id"],
            ["operations.event_id", "operations.op_id"],
            name="fk_gifts_operation",
        ),
        Index("gift_feed", "event_id", "recorded_at", "gift_id"),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    gift_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    device_id: Mapped[str] = mapped_column(String(64), nullable=False)
    station: Mapped[str] = mapped_column(String(12), nullable=False)
    serial_no: Mapped[int] = mapped_column(BigInteger, nullable=False)
    op_id: Mapped[str] = mapped_column(String(64), nullable=False)
    person_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    recorded_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    replaces_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    reason: Mapped[str | None] = mapped_column(String(255), nullable=True)


class GiftLine(Base):
    __tablename__ = "gift_lines"
    __table_args__ = (
        CheckConstraint("line_no > 0", name="ck_gift_lines_no_pos"),
        CheckConstraint(
            "payment_status IN ('CONFIRMED','PENDING','RETURNED')",
            name="ck_gift_lines_status",
        ),
        CheckConstraint("estimate_paise >= 0", name="ck_gift_lines_estimate_nonneg"),
        CheckConstraint(
            "(kind IN ('CASH','UPI','BANK','CHEQUE') AND amount_paise > 0 AND weight_mg=0 AND quantity=0) "
            "OR (kind IN ('GOLD','SILVER') AND amount_paise=0 AND weight_mg>0 AND quantity=0) "
            "OR (kind='ARTICLE' AND amount_paise=0 AND weight_mg=0 AND quantity>0)",
            name="ck_gift_lines_kind_shape",
        ),
        ForeignKeyConstraint(
            ["event_id", "gift_id"],
            ["gifts.event_id", "gifts.gift_id"],
            name="fk_gift_lines_gift",
        ),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    gift_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    line_no: Mapped[int] = mapped_column(Integer, primary_key=True)
    kind: Mapped[str] = mapped_column(String(12), nullable=False)
    payment_status: Mapped[str] = mapped_column(String(12), nullable=False)
    amount_paise: Mapped[int] = mapped_column(BigInteger, nullable=False, default=0)
    weight_mg: Mapped[int] = mapped_column(BigInteger, nullable=False, default=0)
    quantity: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    description: Mapped[str | None] = mapped_column(String(255), nullable=True)
    estimate_paise: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    reference_code: Mapped[str | None] = mapped_column(String(128), nullable=True)


class Expense(Base):
    __tablename__ = "expenses"
    __table_args__ = (
        CheckConstraint("booked_paise >= 0", name="ck_expenses_booked_nonneg"),
        CheckConstraint("paid_paise >= 0", name="ck_expenses_paid_nonneg"),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    expense_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    category: Mapped[str] = mapped_column(String(100), nullable=False)
    title: Mapped[str] = mapped_column(String(200), nullable=False)
    booked_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    paid_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    invoice_object_key: Mapped[str | None] = mapped_column(String(255), nullable=True)

    # 002 commercial extensions
    expense_date: Mapped[date | None] = mapped_column(Date, nullable=True)
    vendor_name: Mapped[str | None] = mapped_column(String(160), nullable=True)
    vendor_phone_ciphertext: Mapped[str | None] = mapped_column(Text, nullable=True)
    notes: Mapped[str | None] = mapped_column(String(255), nullable=True)
    recorded_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    updated_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class CashMovement(Base):
    __tablename__ = "cash_movements"
    __table_args__ = (
        CheckConstraint("kind IN ('HANDOVER','PAYOUT','REFUND')", name="ck_cash_mov_kind"),
        CheckConstraint("amount_paise > 0", name="ck_cash_mov_amount_pos"),
        ForeignKeyConstraint(
            ["event_id", "station"],
            ["grants_by_device.event_id", "grants_by_device.station"],
            name="fk_cash_mov_station",
        ),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    movement_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    station: Mapped[str] = mapped_column(String(12), nullable=False)
    kind: Mapped[str] = mapped_column(String(16), nullable=False)
    amount_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    recorded_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)

    # 002 commercial extensions
    notes: Mapped[str | None] = mapped_column(String(255), nullable=True)
    actor_device_id: Mapped[str | None] = mapped_column(String(64), nullable=True)


class CashCount(Base):
    __tablename__ = "cash_counts"
    __table_args__ = (
        CheckConstraint("counted_paise >= 0", name="ck_cash_counts_counted_nonneg"),
        ForeignKeyConstraint(
            ["event_id", "station"],
            ["grants_by_device.event_id", "grants_by_device.station"],
            name="fk_cash_counts_station",
        ),
        Index("latest_count", "event_id", "station", "recorded_at"),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    count_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    station: Mapped[str] = mapped_column(String(12), nullable=False)
    denominations_json: Mapped[str] = mapped_column(Text, nullable=False)
    counted_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    expected_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    recorded_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)

    # 002 commercial extensions
    notes: Mapped[str | None] = mapped_column(String(255), nullable=True)
    actor_device_id: Mapped[str | None] = mapped_column(String(64), nullable=True)


class PlannerContract(Base):
    __tablename__ = "planner_contracts"
    __table_args__ = (
        CheckConstraint("fee_paise >= 0", name="ck_planner_fee_nonneg"),
        CheckConstraint("extras_paise >= 0", name="ck_planner_extras_nonneg"),
        CheckConstraint("discount_paise >= 0", name="ck_planner_discount_nonneg"),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    client_name: Mapped[str] = mapped_column(String(160), nullable=False)
    fee_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    extras_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    discount_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)

    # 002 commercial extensions
    client_phone_ciphertext: Mapped[str | None] = mapped_column(Text, nullable=True)
    notes: Mapped[str | None] = mapped_column(String(255), nullable=True)
    updated_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class VendorBill(Base):
    __tablename__ = "vendor_bills"
    __table_args__ = (
        CheckConstraint("approved_paise >= 0", name="ck_vendor_bills_approved_nonneg"),
        ForeignKeyConstraint(
            ["event_id", "vendor_id"],
            ["people.event_id", "people.person_id"],
            name="fk_vendor_bills_person",
        ),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    bill_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    vendor_id: Mapped[str] = mapped_column(String(64), nullable=False)
    approved_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)

    # 002 commercial extensions
    category: Mapped[str | None] = mapped_column(String(100), nullable=True)
    title: Mapped[str | None] = mapped_column(String(200), nullable=True)
    notes: Mapped[str | None] = mapped_column(String(255), nullable=True)
    recorded_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class PlannerPayment(Base):
    __tablename__ = "planner_payments"
    __table_args__ = (
        CheckConstraint("kind IN ('CLIENT','VENDOR')", name="ck_planner_pay_kind"),
        CheckConstraint("amount_paise > 0", name="ck_planner_pay_amount_pos"),
        CheckConstraint(
            "payment_status IN ('CONFIRMED','PENDING','RETURNED')",
            name="ck_planner_pay_status",
        ),
        CheckConstraint(
            "(kind='CLIENT' AND bill_id IS NULL) OR (kind='VENDOR' AND bill_id IS NOT NULL)",
            name="ck_planner_pay_bill_rule",
        ),
        ForeignKeyConstraint(
            ["event_id", "bill_id"],
            ["vendor_bills.event_id", "vendor_bills.bill_id"],
            name="fk_planner_pay_bill",
        ),
    )

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    payment_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    bill_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    kind: Mapped[str] = mapped_column(String(16), nullable=False)
    amount_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    payment_status: Mapped[str] = mapped_column(String(12), nullable=False)

    # 002 commercial extensions
    payment_mode: Mapped[str | None] = mapped_column(String(16), nullable=True)
    reference_code: Mapped[str | None] = mapped_column(String(128), nullable=True)
    notes: Mapped[str | None] = mapped_column(String(255), nullable=True)
    recorded_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class AuditEntry(Base):
    __tablename__ = "audit_entries"
    __table_args__ = (Index("audit_feed", "event_id", "recorded_at", "audit_id"),)

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    audit_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    actor_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("customers.customer_id"), nullable=False
    )
    action_code: Mapped[str] = mapped_column(String(64), nullable=False)
    record_id: Mapped[str] = mapped_column(String(64), nullable=False)
    reason: Mapped[str | None] = mapped_column(String(255), nullable=True)
    recorded_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)


# --- Commercial Extension Tables (002_commercial_extensions) ---


class CustomerSession(Base):
    __tablename__ = "customer_sessions"
    __table_args__ = (Index("ix_customer_sessions_customer", "customer_id", "expires_at"),)

    session_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    customer_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("customers.customer_id"), nullable=False
    )
    device_id: Mapped[str | None] = mapped_column(
        String(64), ForeignKey("devices.device_id"), nullable=True
    )
    refresh_token_hash: Mapped[str] = mapped_column(CHAR(64), nullable=False, unique=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    last_used_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    revoked_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class AccountRecoveryToken(Base):
    __tablename__ = "account_recovery_tokens"
    __table_args__ = (Index("ix_recovery_customer", "customer_id", "expires_at"),)

    token_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    customer_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("customers.customer_id"), nullable=False
    )
    token_hash: Mapped[str] = mapped_column(CHAR(64), nullable=False, unique=True)
    issued_by: Mapped[str] = mapped_column(String(32), nullable=False)  # ADMIN | SELF
    issued_by_admin_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    used_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class PricingConfig(Base):
    __tablename__ = "pricing_config"
    __table_args__ = (
        CheckConstraint("profile IN ('FAMILY','PLANNER')", name="ck_pricing_profile"),
        CheckConstraint("fee_paise >= 0", name="ck_pricing_fee_nonneg"),
        CheckConstraint("promo_fee_paise >= 0", name="ck_pricing_promo_fee_nonneg"),
        CheckConstraint("currency = 'INR'", name="ck_pricing_currency"),
    )

    profile: Mapped[str] = mapped_column(String(16), primary_key=True)
    fee_paise: Mapped[int] = mapped_column(BigInteger, nullable=False)
    promo_fee_paise: Mapped[int | None] = mapped_column(BigInteger, nullable=True)
    promo_label: Mapped[str | None] = mapped_column(String(120), nullable=True)
    promo_starts_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    promo_ends_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    free_activation_enabled: Mapped[bool] = mapped_column(
        Boolean, nullable=False, default=False
    )
    is_active: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True)
    currency: Mapped[str] = mapped_column(CHAR(3), nullable=False, default="INR")
    updated_by_admin_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    updated_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)


class PromoCode(Base):
    __tablename__ = "promo_codes"
    __table_args__ = (
        CheckConstraint(
            "profile_scope IN ('ALL','FAMILY','PLANNER')", name="ck_promo_scope"
        ),
        CheckConstraint(
            "discount_type IN ('FIXED','PERCENT','FREE')", name="ck_promo_type"
        ),
        CheckConstraint("discount_value >= 0", name="ck_promo_value_nonneg"),
        CheckConstraint("redemption_count >= 0", name="ck_promo_redemptions_nonneg"),
    )

    code: Mapped[str] = mapped_column(String(40), primary_key=True)
    profile_scope: Mapped[str] = mapped_column(String(16), nullable=False, default="ALL")
    discount_type: Mapped[str] = mapped_column(String(16), nullable=False)
    discount_value: Mapped[int] = mapped_column(BigInteger, nullable=False, default=0)
    max_redemptions: Mapped[int | None] = mapped_column(Integer, nullable=True)
    redemption_count: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    valid_from: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    valid_until: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)
    is_active: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True)
    notes: Mapped[str | None] = mapped_column(String(255), nullable=True)
    created_by_admin_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)


class PlannerTask(Base):
    __tablename__ = "planner_tasks"

    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), primary_key=True
    )
    task_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    title: Mapped[str] = mapped_column(String(200), nullable=False)
    assignee_name: Mapped[str | None] = mapped_column(String(160), nullable=True)
    due_date: Mapped[date | None] = mapped_column(Date, nullable=True)
    status: Mapped[str] = mapped_column(String(20), nullable=False, default="OPEN")
    notes: Mapped[str | None] = mapped_column(String(255), nullable=True)
    updated_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)


class EventBackup(Base):
    __tablename__ = "event_backups"
    __table_args__ = (Index("ix_event_backups_event", "event_id", "uploaded_at"),)

    backup_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    event_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("events.event_id"), nullable=False
    )
    customer_id: Mapped[str] = mapped_column(
        String(64), ForeignKey("customers.customer_id"), nullable=False
    )
    filename: Mapped[str] = mapped_column(String(160), nullable=False)
    storage_key: Mapped[str] = mapped_column(String(255), nullable=False, unique=True)
    sha256_hex: Mapped[str] = mapped_column(CHAR(64), nullable=False)
    size_bytes: Mapped[int] = mapped_column(BigInteger, nullable=False)
    report_version: Mapped[int] = mapped_column(Integer, nullable=False, default=1)
    uploaded_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)


class AdminUser(Base):
    __tablename__ = "admin_users"

    admin_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    username: Mapped[str] = mapped_column(String(80), nullable=False, unique=True)
    display_name: Mapped[str] = mapped_column(String(160), nullable=False)
    password_hash: Mapped[str] = mapped_column(String(255), nullable=False)
    is_active: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)
    last_login_at: Mapped[datetime | None] = mapped_column(DateTime(6), nullable=True)


class AdminAuditLog(Base):
    __tablename__ = "admin_audit_logs"
    __table_args__ = (Index("ix_admin_audit_created", "created_at", "log_id"),)

    log_id: Mapped[str] = mapped_column(String(64), primary_key=True)
    admin_id: Mapped[str] = mapped_column(String(64), nullable=False)
    action_code: Mapped[str] = mapped_column(String(64), nullable=False)
    target_type: Mapped[str] = mapped_column(String(40), nullable=False)
    target_id: Mapped[str] = mapped_column(String(64), nullable=False)
    reason: Mapped[str | None] = mapped_column(String(255), nullable=True)
    metadata_json: Mapped[str | None] = mapped_column(Text, nullable=True)
    ip_address: Mapped[str | None] = mapped_column(String(64), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(6), nullable=False)

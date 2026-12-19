"""Phase 1 tests: core boot, health, Alembic migrations, schema constraints, and security primitives."""
from __future__ import annotations

from datetime import date
from pathlib import Path

import pytest
from alembic import command
from alembic.config import Config
from sqlalchemy import inspect
from sqlalchemy.exc import IntegrityError

from funcol_api.errors import ApiError
from funcol_api.models import Customer, Event, EventActivation, EventOrder
from funcol_api.security import (
    FieldCipher,
    generate_recovery_codes,
    hash_password,
    normalize_email,
    normalize_phone,
    normalize_profile,
    utcnow,
    verify_password,
)


def test_health_endpoints_and_razorpay_disabled_by_default(client):
    res_root = client.get("/health")
    assert res_root.status_code == 200
    body = res_root.get_json()
    assert body["status"] == "ok"
    assert body["database"] == "connected"
    assert body["razorpay_enabled"] is False

    res_api = client.get("/api/v1/health")
    assert res_api.status_code == 200
    assert res_api.get_json()["api_prefix"] == "/api/v1"
    assert res_api.headers["X-Content-Type-Options"] == "nosniff"
    assert res_api.headers["X-Frame-Options"] == "DENY"


def test_alembic_migrations_001_and_002_upgrade_cleanly(tmp_path: Path, monkeypatch):
    backend_dir = Path(__file__).resolve().parent.parent
    db_file = tmp_path / "alembic_test.db"
    monkeypatch.setenv("DATABASE_URL", f"sqlite:///{db_file}")

    alembic_cfg = Config(str(backend_dir / "alembic.ini"))
    alembic_cfg.set_main_option("script_location", str(backend_dir / "migrations"))
    command.upgrade(alembic_cfg, "head")

    from funcol_api.extensions import create_db_engine

    engine = create_db_engine(f"sqlite:///{db_file}")
    tables = set(inspect(engine).get_table_names())
    required = {
        "customers",
        "event_orders",
        "event_activations",
        "events",
        "devices",
        "grants_by_device",
        "invites",
        "people",
        "operations",
        "gifts",
        "gift_lines",
        "expenses",
        "cash_movements",
        "cash_counts",
        "planner_contracts",
        "vendor_bills",
        "planner_payments",
        "audit_entries",
        "customer_sessions",
        "account_recovery_tokens",
        "pricing_config",
        "promo_codes",
        "planner_tasks",
        "event_backups",
        "admin_users",
        "admin_audit_logs",
    }
    assert required.issubset(tables)


def test_one_activation_cannot_create_two_events_at_db_layer(db_session):
    now = utcnow()
    cust = Customer(
        customer_id="cust_1",
        auth_subject="+919876543210",
        phone_e164="+919876543210",
        display_name="Selvam",
        profile="FAMILY",
        password_hash=hash_password("StrongPass123"),
        status="ACTIVE",
        registered_at=now,
    )
    order = EventOrder(
        order_id="ord_1",
        customer_id="cust_1",
        request_id="req_1",
        profile="FAMILY",
        fee_paise=49900,
        base_fee_paise=49900,
        discount_paise=0,
        currency="INR",
        created_at=now,
        status="PAID",
    )
    act = EventActivation(
        order_id="ord_1",
        provider="TEST_SANDBOX",
        transaction_ref="tx_1",
        verified_at=now,
        payment_mode="TEST",
        activation_type="GATEWAY_TEST",
        amount_paise=49900,
    )
    ev1 = Event(
        event_id="ev_1",
        customer_id="cust_1",
        order_id="ord_1",
        public_code="FC-AAA111",
        title="Wedding 1",
        profile="FAMILY",
        event_date=date(2026, 12, 20),
        state="OPEN",
        report_version=1,
        last_seq=0,
    )
    db_session.add(cust)
    db_session.flush()
    db_session.add(order)
    db_session.flush()
    db_session.add(act)
    db_session.flush()
    db_session.add(ev1)
    db_session.commit()

    ev2 = Event(
        event_id="ev_2",
        customer_id="cust_1",
        order_id="ord_1",  # duplicate order_id MUST fail UNIQUE constraint
        public_code="FC-BBB222",
        title="Wedding 2",
        profile="FAMILY",
        event_date=date(2026, 12, 21),
        state="OPEN",
        report_version=1,
        last_seq=0,
    )
    db_session.add(ev2)
    with pytest.raises(IntegrityError):
        db_session.commit()
    db_session.rollback()


def test_security_primitives_phone_password_cipher_and_recovery():
    assert normalize_phone("9876543210") == "+919876543210"
    assert normalize_phone("098765 43210") == "+919876543210"
    assert normalize_phone("+91-98765-43210") == "+919876543210"
    with pytest.raises(ApiError):
        normalize_phone("12345")

    assert normalize_email("  User@Example.COM ") == "user@example.com"
    assert normalize_email("") is None
    assert normalize_email(None) is None

    assert normalize_profile("FAMILY") == "FAMILY"
    assert normalize_profile("MANAGER") == "PLANNER"
    assert normalize_profile("PLANNER") == "PLANNER"

    ph = hash_password("FunColSecure99")
    assert verify_password(ph, "FunColSecure99") is True
    assert verify_password(ph, "WrongPass99") is False

    cipher = FieldCipher("unit-test-master-secret")
    enc = cipher.encrypt_text("+919876543210", aad="ev_1:phone")
    assert enc is not None and "9876543210" not in enc
    assert cipher.decrypt_text(enc, aad="ev_1:phone") == "+919876543210"
    with pytest.raises(Exception):
        cipher.decrypt_text(enc, aad="ev_2:phone")

    # Event-scoped HMAC phone lookup must differ across events
    h1 = cipher.phone_lookup("ev_1", "+91 98765 43210")
    h2 = cipher.phone_lookup("ev_2", "+91 98765 43210")
    assert h1 is not None and h2 is not None and h1 != h2

    plain, hashes = generate_recovery_codes(8)
    assert len(plain) == 8 and len(set(hashes)) == 8

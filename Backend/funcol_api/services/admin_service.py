"""Admin domain service: strict privacy boundary (NEVER reads customer gifts, guests, expenses, or ops)."""
from __future__ import annotations

import json
from collections import defaultdict
from datetime import datetime, timedelta
from typing import Any

from flask import current_app
from sqlalchemy import func, or_, select
from sqlalchemy.orm import Session

from ..errors import ApiError
from ..models import (
    AccountRecoveryToken,
    AdminAuditLog,
    AdminUser,
    Customer,
    CustomerSession,
    Device,
    Event,
    EventActivation,
    EventOrder,
    PricingConfig,
    PromoCode,
)
from ..security import (
    generate_opaque_token,
    hash_password,
    new_id,
    normalize_profile,
    sha256_hex,
    utcnow,
    verify_password,
)


def has_any_admin(db: Session) -> bool:
    if current_app.config.get("ADMIN_USERNAME") and current_app.config.get("ADMIN_PASSWORD_HASH"):
        return True
    count = db.execute(select(func.count(AdminUser.admin_id))).scalar_one()
    return count > 0


def bootstrap_first_admin(
    db: Session, username: str, display_name: str, password: str, ip_address: str | None = None
) -> AdminUser:
    if has_any_admin(db):
        raise ApiError("ADMIN_ALREADY_INITIALIZED", "Admin setup is already complete.", status_code=403)
    uname = (username or "").strip().lower()
    if len(uname) < 3 or len(uname) > 80:
        raise ApiError("INVALID_USERNAME", "Username must be 3-80 characters.", status_code=400)
    dname = (display_name or uname).strip()[:160]
    now = utcnow()
    admin = AdminUser(
        admin_id=new_id("adm"),
        username=uname,
        display_name=dname,
        password_hash=hash_password(password),
        is_active=True,
        created_at=now,
    )
    db.add(admin)
    db.add(
        AdminAuditLog(
            log_id=new_id("alog"),
            admin_id=admin.admin_id,
            action_code="ADMIN_BOOTSTRAPPED",
            target_type="ADMIN",
            target_id=admin.admin_id,
            reason="Initial first-run admin account created",
            ip_address=ip_address,
            created_at=now,
        )
    )
    db.commit()
    return admin


def authenticate_admin(db: Session, username: str, password: str) -> dict[str, str] | None:
    uname = (username or "").strip().lower()
    env_user = (current_app.config.get("ADMIN_USERNAME") or "").strip().lower()
    env_hash = (current_app.config.get("ADMIN_PASSWORD_HASH") or "").strip()

    if env_user and env_hash and uname == env_user and verify_password(env_hash, password):
        return {"admin_id": f"env:{env_user}", "username": env_user, "display_name": "Env Admin"}

    admin = db.execute(
        select(AdminUser).where(AdminUser.username == uname, AdminUser.is_active.is_(True))
    ).scalar_one_or_none()
    if admin is None or not verify_password(admin.password_hash, password):
        return None
    admin.last_login_at = utcnow()
    db.commit()
    return {
        "admin_id": admin.admin_id,
        "username": admin.username,
        "display_name": admin.display_name,
    }


def log_admin_action(
    db: Session,
    admin_id: str,
    action_code: str,
    target_type: str,
    target_id: str,
    reason: str | None = None,
    metadata: dict[str, Any] | None = None,
    ip_address: str | None = None,
) -> None:
    db.add(
        AdminAuditLog(
            log_id=new_id("alog"),
            admin_id=admin_id,
            action_code=action_code,
            target_type=target_type,
            target_id=target_id,
            reason=(reason or "").strip()[:255] or None,
            metadata_json=json.dumps(metadata, sort_keys=True) if metadata else None,
            ip_address=(ip_address or "")[:64] or None,
            created_at=utcnow(),
        )
    )


def get_dashboard_metrics(db: Session) -> dict[str, Any]:
    total_customers = db.execute(select(func.count(Customer.customer_id))).scalar_one()
    suspended_customers = db.execute(
        select(func.count(Customer.customer_id)).where(Customer.status == "SUSPENDED")
    ).scalar_one()
    total_events = db.execute(select(func.count(Event.event_id))).scalar_one()
    active_events = db.execute(
        select(func.count(Event.event_id)).where(Event.state == "OPEN")
    ).scalar_one()
    active_devices = db.execute(
        select(func.count(Device.device_id)).where(Device.revoked_at.is_(None))
    ).scalar_one()

    # Platform revenue strictly from LIVE paid activations (GATEWAY_LIVE + MANUAL_OFFLINE), minus refunds.
    # Strictly excludes TEST payments, ₹0 COMPLIMENTARY/PROMO_FREE, and NEVER touches customer gifts/expenses.
    activations = db.execute(
        select(EventActivation).where(
            EventActivation.payment_mode == "LIVE",
            EventActivation.activation_type.in_(["GATEWAY_LIVE", "MANUAL_OFFLINE"]),
        )
    ).scalars().all()

    now = utcnow()
    today_key = now.strftime("%Y-%m-%d")
    month_key = now.strftime("%Y-%m")

    daily_gross: dict[str, int] = defaultdict(int)
    daily_refunds: dict[str, int] = defaultdict(int)
    monthly_gross: dict[str, int] = defaultdict(int)
    monthly_refunds: dict[str, int] = defaultdict(int)

    total_live_gross = 0
    total_live_refunds = 0

    for act in activations:
        amt = int(act.amount_paise)
        v_day = act.verified_at.strftime("%Y-%m-%d")
        v_mon = act.verified_at.strftime("%Y-%m")
        daily_gross[v_day] += amt
        monthly_gross[v_mon] += amt
        total_live_gross += amt
        if act.refunded_at is not None:
            r_day = act.refunded_at.strftime("%Y-%m-%d")
            r_mon = act.refunded_at.strftime("%Y-%m")
            daily_refunds[r_day] += amt
            monthly_refunds[r_mon] += amt
            total_live_refunds += amt

    # Build recent daily (last 14 days with activity) and monthly breakdown
    all_days = sorted(set(daily_gross.keys()) | set(daily_refunds.keys()), reverse=True)[:14]
    daily_rows = [
        {
            "period": d,
            "gross_paise": daily_gross[d],
            "refund_paise": daily_refunds[d],
            "net_paise": daily_gross[d] - daily_refunds[d],
        }
        for d in all_days
    ]

    all_months = sorted(set(monthly_gross.keys()) | set(monthly_refunds.keys()), reverse=True)[:12]
    monthly_rows = [
        {
            "period": m,
            "gross_paise": monthly_gross[m],
            "refund_paise": monthly_refunds[m],
            "net_paise": monthly_gross[m] - monthly_refunds[m],
        }
        for m in all_months
    ]

    complimentary_count = db.execute(
        select(func.count(EventActivation.order_id)).where(
            EventActivation.activation_type.in_(["COMPLIMENTARY", "PROMO_FREE"])
        )
    ).scalar_one()
    test_count = db.execute(
        select(func.count(EventActivation.order_id)).where(EventActivation.payment_mode == "TEST")
    ).scalar_one()

    return {
        "total_customers": total_customers,
        "suspended_customers": suspended_customers,
        "total_events": total_events,
        "active_events": active_events,
        "active_devices": active_devices,
        "today_net_paise": daily_gross[today_key] - daily_refunds[today_key],
        "month_net_paise": monthly_gross[month_key] - monthly_refunds[month_key],
        "total_net_paise": total_live_gross - total_live_refunds,
        "complimentary_activations": complimentary_count,
        "test_activations": test_count,
        "daily_revenue": daily_rows,
        "monthly_revenue": monthly_rows,
        "razorpay_enabled": bool(current_app.config.get("RAZORPAY_ENABLED")),
        "test_payments_enabled": bool(current_app.config.get("TEST_PAYMENTS_ENABLED")),
    }


def search_customers(db: Session, query: str | None = None, limit: int = 100) -> list[Customer]:
    stmt = select(Customer)
    if query and query.strip():
        pattern = f"%{query.strip()}%"
        stmt = stmt.where(
            or_(
                Customer.display_name.ilike(pattern),
                Customer.phone_e164.ilike(pattern),
                Customer.email.ilike(pattern),
                Customer.customer_id.ilike(pattern),
            )
        )
    stmt = stmt.order_by(Customer.registered_at.desc()).limit(limit)
    return list(db.execute(stmt).scalars().all())


def set_customer_status(
    db: Session,
    admin_id: str,
    customer_id: str,
    suspend: bool,
    reason: str,
    ip_address: str | None = None,
) -> Customer:
    cust = db.get(Customer, customer_id)
    if cust is None:
        raise ApiError("CUSTOMER_NOT_FOUND", "Customer not found.", status_code=404)
    clean_reason = (reason or "").strip()
    if not clean_reason:
        raise ApiError("REASON_REQUIRED", "A reason is required for status changes.", status_code=400)

    now = utcnow()
    if suspend:
        cust.status = "SUSPENDED"
        cust.suspended_reason = clean_reason[:255]
        cust.suspended_at = now
        # Revoke all active customer sessions immediately
        sessions = db.execute(
            select(CustomerSession).where(
                CustomerSession.customer_id == customer_id,
                CustomerSession.revoked_at.is_(None),
            )
        ).scalars().all()
        for ses in sessions:
            ses.revoked_at = now
        action = "CUSTOMER_SUSPENDED"
    else:
        cust.status = "ACTIVE"
        cust.suspended_reason = None
        cust.suspended_at = None
        action = "CUSTOMER_REACTIVATED"

    cust.updated_at = now
    log_admin_action(
        db, admin_id, action, "CUSTOMER", customer_id, reason=clean_reason, ip_address=ip_address
    )
    db.commit()
    return cust


def issue_admin_recovery_token(
    db: Session,
    admin_id: str,
    customer_id: str,
    reason: str,
    ttl_hours: int = 2,
    ip_address: str | None = None,
) -> str:
    cust = db.get(Customer, customer_id)
    if cust is None:
        raise ApiError("CUSTOMER_NOT_FOUND", "Customer not found.", status_code=404)
    clean_reason = (reason or "").strip() or "Customer account recovery assistance"
    raw_token = f"REC-{generate_opaque_token(12).upper()}"
    now = utcnow()
    db.add(
        AccountRecoveryToken(
            token_id=new_id("rtok"),
            customer_id=customer_id,
            token_hash=sha256_hex(raw_token),
            issued_by="ADMIN",
            issued_by_admin_id=admin_id,
            created_at=now,
            expires_at=now + timedelta(hours=max(1, min(24, ttl_hours))),
        )
    )
    log_admin_action(
        db,
        admin_id,
        "RECOVERY_TOKEN_ISSUED",
        "CUSTOMER",
        customer_id,
        reason=clean_reason,
        ip_address=ip_address,
    )
    db.commit()
    return raw_token


def admin_revoke_device(
    db: Session,
    admin_id: str,
    device_id: str,
    reason: str,
    ip_address: str | None = None,
) -> Device:
    dev = db.get(Device, device_id)
    if dev is None:
        raise ApiError("DEVICE_NOT_FOUND", "Device not found.", status_code=404)
    now = utcnow()
    dev.revoked_at = now
    sessions = db.execute(
        select(CustomerSession).where(
            CustomerSession.device_id == device_id,
            CustomerSession.revoked_at.is_(None),
        )
    ).scalars().all()
    for ses in sessions:
        ses.revoked_at = now
    log_admin_action(
        db,
        admin_id,
        "DEVICE_REVOKED_BY_ADMIN",
        "DEVICE",
        device_id,
        reason=reason or "Admin device revocation",
        metadata={"customer_id": dev.customer_id},
        ip_address=ip_address,
    )
    db.commit()
    return dev


def create_manual_event_activation(
    db: Session,
    admin_id: str,
    customer_id: str,
    raw_profile: str,
    activation_type: str,
    amount_paise: int,
    payment_ref: str | None,
    reason: str,
    ip_address: str | None = None,
) -> tuple[EventOrder, EventActivation]:
    """Admin manually grants 1 verified event activation (offline payment or complimentary)."""
    cust = db.get(Customer, customer_id)
    if cust is None:
        raise ApiError("CUSTOMER_NOT_FOUND", "Customer not found.", status_code=404)
    profile = normalize_profile(raw_profile)
    act_type = (activation_type or "").strip().upper()
    if act_type not in {"MANUAL_OFFLINE", "COMPLIMENTARY"}:
        raise ApiError(
            "INVALID_ACTIVATION_TYPE",
            "Manual activation_type must be MANUAL_OFFLINE or COMPLIMENTARY.",
            status_code=400,
        )
    clean_reason = (reason or "").strip()
    if not clean_reason:
        raise ApiError(
            "REASON_REQUIRED",
            "A clear reason is mandatory for manual/complimentary event activation.",
            status_code=400,
        )

    amt = int(amount_paise or 0)
    if act_type == "COMPLIMENTARY":
        amt = 0
    elif amt < 0:
        raise ApiError("INVALID_AMOUNT", "Amount must be >= 0.", status_code=400)

    now = utcnow()
    order_id = new_id("ord")
    tx_ref = (payment_ref or "").strip()[:180] or f"manual_{order_id}"
    provider = "ADMIN_COMPLIMENTARY" if act_type == "COMPLIMENTARY" else "MANUAL_OFFLINE"

    order = EventOrder(
        order_id=order_id,
        customer_id=cust.customer_id,
        request_id=f"admin_{order_id}",
        profile=profile,
        fee_paise=amt,
        base_fee_paise=amt,
        discount_paise=0,
        currency="INR",
        payment_mode="LIVE",
        provider=provider,
        provider_order_id=None,
        status="PAID",
        created_at=now,
    )
    db.add(order)
    db.flush()

    act = EventActivation(
        order_id=order_id,
        provider=provider,
        transaction_ref=tx_ref,
        verified_at=now,
        payment_mode="LIVE",
        activation_type=act_type,
        amount_paise=amt,
        activation_reason=clean_reason[:255],
        activated_by_admin_id=admin_id,
    )
    db.add(act)
    log_admin_action(
        db,
        admin_id,
        "MANUAL_EVENT_ACTIVATION",
        "ORDER",
        order_id,
        reason=clean_reason,
        metadata={
            "customer_id": cust.customer_id,
            "profile": profile,
            "activation_type": act_type,
            "amount_paise": amt,
            "transaction_ref": tx_ref,
        },
        ip_address=ip_address,
    )
    db.commit()
    return order, act


def mark_activation_refunded(
    db: Session,
    admin_id: str,
    order_id: str,
    reason: str,
    refund_ref: str | None = None,
    ip_address: str | None = None,
) -> EventActivation:
    act = db.get(EventActivation, order_id)
    if act is None:
        raise ApiError("ACTIVATION_NOT_FOUND", "Activation record not found.", status_code=404)
    if act.refunded_at is not None:
        raise ApiError("ALREADY_REFUNDED", "This activation is already marked refunded.", status_code=409)
    clean_reason = (reason or "").strip()
    if not clean_reason:
        raise ApiError("REASON_REQUIRED", "Refund reason is required.", status_code=400)
    now = utcnow()
    act.refunded_at = now
    act.refund_reason = clean_reason[:255]
    act.refund_ref = (refund_ref or "").strip()[:191] or f"ref_{order_id}"
    log_admin_action(
        db,
        admin_id,
        "ACTIVATION_REFUNDED",
        "ORDER",
        order_id,
        reason=clean_reason,
        metadata={"amount_paise": int(act.amount_paise), "refund_ref": act.refund_ref},
        ip_address=ip_address,
    )
    db.commit()
    return act


def save_pricing_config(
    db: Session,
    admin_id: str,
    raw_profile: str,
    fee_paise: int,
    promo_fee_paise: int | None,
    promo_label: str | None,
    promo_starts_at: datetime | None,
    promo_ends_at: datetime | None,
    free_activation_enabled: bool,
    is_active: bool,
    ip_address: str | None = None,
) -> PricingConfig:
    profile = normalize_profile(raw_profile)
    if fee_paise < 0 or (promo_fee_paise is not None and promo_fee_paise < 0):
        raise ApiError("INVALID_PRICE", "Prices must be >= 0 paise.", status_code=400)
    now = utcnow()
    cfg = db.get(PricingConfig, profile)
    if cfg is None:
        cfg = PricingConfig(
            profile=profile,
            fee_paise=fee_paise,
            promo_fee_paise=promo_fee_paise,
            promo_label=(promo_label or "").strip()[:120] or None,
            promo_starts_at=promo_starts_at,
            promo_ends_at=promo_ends_at,
            free_activation_enabled=free_activation_enabled,
            is_active=is_active,
            currency="INR",
            updated_by_admin_id=admin_id,
            updated_at=now,
        )
        db.add(cfg)
    else:
        cfg.fee_paise = fee_paise
        cfg.promo_fee_paise = promo_fee_paise
        cfg.promo_label = (promo_label or "").strip()[:120] or None
        cfg.promo_starts_at = promo_starts_at
        cfg.promo_ends_at = promo_ends_at
        cfg.free_activation_enabled = free_activation_enabled
        cfg.is_active = is_active
        cfg.updated_by_admin_id = admin_id
        cfg.updated_at = now

    log_admin_action(
        db,
        admin_id,
        "PRICING_UPDATED",
        "PRICING",
        profile,
        reason=f"Base={fee_paise} Promo={promo_fee_paise} FreeToggle={free_activation_enabled}",
        ip_address=ip_address,
    )
    db.commit()
    return cfg


def create_or_update_promo_code(
    db: Session,
    admin_id: str,
    code_raw: str,
    profile_scope: str,
    discount_type: str,
    discount_value: int,
    max_redemptions: int | None,
    valid_until: datetime | None,
    notes: str | None,
    is_active: bool = True,
    ip_address: str | None = None,
) -> PromoCode:
    code = (code_raw or "").strip().upper()[:40]
    if len(code) < 3:
        raise ApiError("INVALID_PROMO_CODE", "Promo code must be at least 3 characters.", status_code=400)
    scope = (profile_scope or "ALL").strip().upper()
    if scope not in {"ALL", "FAMILY", "PLANNER"}:
        raise ApiError("INVALID_SCOPE", "Scope must be ALL, FAMILY, or PLANNER.", status_code=400)
    dtype = (discount_type or "").strip().upper()
    if dtype not in {"FIXED", "PERCENT", "FREE"}:
        raise ApiError("INVALID_DISCOUNT_TYPE", "Discount type must be FIXED, PERCENT, or FREE.", status_code=400)
    dval = 0 if dtype == "FREE" else max(0, int(discount_value or 0))
    if dtype == "PERCENT" and dval > 100:
        dval = 100

    existing = db.get(PromoCode, code)
    now = utcnow()
    if existing is None:
        promo = PromoCode(
            code=code,
            profile_scope=scope,
            discount_type=dtype,
            discount_value=dval,
            max_redemptions=max_redemptions,
            redemption_count=0,
            valid_until=valid_until,
            is_active=is_active,
            notes=(notes or "").strip()[:255] or None,
            created_by_admin_id=admin_id,
            created_at=now,
        )
        db.add(promo)
        action = "PROMO_CODE_CREATED"
    else:
        existing.profile_scope = scope
        existing.discount_type = dtype
        existing.discount_value = dval
        existing.max_redemptions = max_redemptions
        existing.valid_until = valid_until
        existing.is_active = is_active
        existing.notes = (notes or "").strip()[:255] or None
        promo = existing
        action = "PROMO_CODE_UPDATED"

    log_admin_action(
        db,
        admin_id,
        action,
        "PROMO_CODE",
        code,
        reason=f"{dtype}:{dval} scope={scope} active={is_active}",
        ip_address=ip_address,
    )
    db.commit()
    return promo

"""Configurable pricing, promo codes, Razorpay (disabled by default), sandbox test mode, and resumable activations."""
from __future__ import annotations

import base64
import hashlib
import hmac
import json
import urllib.error
import urllib.request
from typing import Any

from flask import current_app
from sqlalchemy import select
from sqlalchemy.orm import Session

from ..errors import ApiError
from ..models import Event, EventActivation, EventOrder, PricingConfig, PromoCode
from ..security import (
    constant_time_equals,
    new_id,
    normalize_profile,
    utcnow,
)


def serialize_order(order: EventOrder, activation: EventActivation | None = None) -> dict[str, Any]:
    return {
        "order_id": order.order_id,
        "customer_id": order.customer_id,
        "request_id": order.request_id,
        "profile": order.profile,
        "base_fee_paise": int(order.base_fee_paise),
        "discount_paise": int(order.discount_paise),
        "fee_paise": int(order.fee_paise),
        "currency": order.currency,
        "promo_code": order.promo_code,
        "payment_mode": order.payment_mode,
        "provider": order.provider,
        "provider_order_id": order.provider_order_id,
        "status": order.status,
        "created_at": order.created_at.isoformat() + "Z",
        "activation": serialize_activation(activation) if activation else None,
    }


def serialize_activation(activation: EventActivation) -> dict[str, Any]:
    return {
        "order_id": activation.order_id,
        "provider": activation.provider,
        "transaction_ref": activation.transaction_ref,
        "payment_mode": activation.payment_mode,
        "activation_type": activation.activation_type,
        "amount_paise": int(activation.amount_paise),
        "activation_reason": activation.activation_reason,
        "verified_at": activation.verified_at.isoformat() + "Z",
        "refunded_at": activation.refunded_at.isoformat() + "Z" if activation.refunded_at else None,
    }


def _is_promo_window_active(cfg: PricingConfig, now) -> bool:
    if cfg.promo_fee_paise is None:
        return False
    if cfg.promo_starts_at and now < cfg.promo_starts_at:
        return False
    if cfg.promo_ends_at and now > cfg.promo_ends_at:
        return False
    return True


def _validate_promo_code(db: Session, code_raw: str, profile: str) -> PromoCode:
    code = code_raw.strip().upper()
    promo = db.get(PromoCode, code)
    now = utcnow()
    if promo is None or not promo.is_active:
        raise ApiError("INVALID_PROMO_CODE", "Promo code is invalid or inactive.", status_code=400)
    if promo.profile_scope not in {"ALL", profile}:
        raise ApiError(
            "PROMO_PROFILE_MISMATCH",
            f"Promo code '{code}' does not apply to {profile} events.",
            status_code=400,
        )
    if promo.valid_from and now < promo.valid_from:
        raise ApiError("PROMO_NOT_STARTED", "Promo code is not active yet.", status_code=400)
    if promo.valid_until and now > promo.valid_until:
        raise ApiError("PROMO_EXPIRED", "Promo code has expired.", status_code=400)
    if promo.max_redemptions is not None and promo.redemption_count >= promo.max_redemptions:
        raise ApiError(
            "PROMO_EXHAUSTED",
            "Promo code redemption limit has been reached.",
            status_code=400,
        )
    return promo


def compute_pricing_quote(
    db: Session, raw_profile: str, promo_code_raw: str | None = None
) -> dict[str, Any]:
    profile = normalize_profile(raw_profile)
    cfg = db.get(PricingConfig, profile)
    razorpay_enabled = bool(
        current_app.config.get("RAZORPAY_ENABLED")
        and current_app.config.get("RAZORPAY_KEY_ID")
        and current_app.config.get("RAZORPAY_KEY_SECRET")
    )
    test_enabled = bool(current_app.config.get("TEST_PAYMENTS_ENABLED"))

    if cfg is None or not cfg.is_active:
        return {
            "profile": profile,
            "configured": False,
            "currency": "INR",
            "base_fee_paise": None,
            "effective_fee_paise": None,
            "discount_paise": 0,
            "payable_paise": None,
            "free_activation_available": False,
            "promo_label": None,
            "promo_code_applied": None,
            "razorpay_enabled": razorpay_enabled,
            "test_payments_enabled": test_enabled,
            "message": "Pricing is not configured yet for this profile.",
        }

    now = utcnow()
    base_fee = int(cfg.fee_paise)
    effective_fee = base_fee
    promo_label: str | None = None
    free_reason: str | None = None

    if cfg.free_activation_enabled:
        effective_fee = 0
        promo_label = cfg.promo_label or "Free Launch Activation"
        free_reason = "PROFILE_FREE_TOGGLE"
    elif _is_promo_window_active(cfg, now):
        effective_fee = int(cfg.promo_fee_paise)
        promo_label = cfg.promo_label or "Promotional Offer"

    discount_paise = max(0, base_fee - effective_fee)
    payable_paise = effective_fee
    applied_code: str | None = None

    if promo_code_raw and promo_code_raw.strip():
        promo = _validate_promo_code(db, promo_code_raw, profile)
        applied_code = promo.code
        extra_discount = 0
        if promo.discount_type == "FREE":
            extra_discount = payable_paise
            free_reason = f"PROMO_CODE:{promo.code}"
        elif promo.discount_type == "FIXED":
            extra_discount = min(payable_paise, int(promo.discount_value))
        elif promo.discount_type == "PERCENT":
            pct = min(100, max(0, int(promo.discount_value)))
            extra_discount = (payable_paise * pct) // 100
            if pct == 100:
                free_reason = f"PROMO_CODE:{promo.code}"
        payable_paise = max(0, payable_paise - extra_discount)
        discount_paise = max(0, base_fee - payable_paise)

    return {
        "profile": profile,
        "configured": True,
        "currency": cfg.currency,
        "base_fee_paise": base_fee,
        "effective_fee_paise": effective_fee,
        "discount_paise": discount_paise,
        "payable_paise": payable_paise,
        "free_activation_available": payable_paise == 0,
        "free_reason": free_reason,
        "promo_label": promo_label,
        "promo_code_applied": applied_code,
        "razorpay_enabled": razorpay_enabled,
        "test_payments_enabled": test_enabled,
    }


def _create_razorpay_order(amount_paise: int, receipt_id: str) -> str:
    key_id = current_app.config.get("RAZORPAY_KEY_ID", "")
    key_secret = current_app.config.get("RAZORPAY_KEY_SECRET", "")
    auth = base64.b64encode(f"{key_id}:{key_secret}".encode("utf-8")).decode("ascii")
    body = json.dumps(
        {
            "amount": amount_paise,
            "currency": "INR",
            "receipt": receipt_id[:40],
            "payment_capture": 1,
        }
    ).encode("utf-8")
    req = urllib.request.Request(
        "https://api.razorpay.com/v1/orders",
        data=body,
        headers={
            "Authorization": f"Basic {auth}",
            "Content-Type": "application/json",
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            order_id = data.get("id")
            if not order_id:
                raise ApiError(
                    "GATEWAY_ERROR", "Razorpay did not return an order id.", status_code=502
                )
            return str(order_id)
    except urllib.error.HTTPError as exc:
        raise ApiError(
            "GATEWAY_ERROR",
            f"Razorpay order creation failed (HTTP {exc.code}).",
            status_code=502,
        ) from exc
    except Exception as exc:
        raise ApiError(
            "GATEWAY_UNAVAILABLE",
            "Could not reach payment gateway. Please try again.",
            status_code=502,
        ) from exc


def create_event_order(
    db: Session,
    customer_id: str,
    raw_profile: str,
    request_id: str | None,
    promo_code_raw: str | None = None,
    requested_mode: str | None = None,
) -> dict[str, Any]:
    profile = normalize_profile(raw_profile)
    req_id = (request_id or "").strip()
    if not req_id or len(req_id) > 64:
        raise ApiError("INVALID_REQUEST_ID", "request_id (1-64 chars) is required.", status_code=400)

    # Strict idempotency on (customer_id, request_id)
    existing = db.execute(
        select(EventOrder).where(
            EventOrder.customer_id == customer_id,
            EventOrder.request_id == req_id,
        )
    ).scalar_one_or_none()
    if existing is not None:
        act = db.get(EventActivation, existing.order_id)
        return {
            "order": serialize_order(existing, act),
            "checkout": _checkout_hints(existing),
            "idempotent_replay": True,
        }

    quote = compute_pricing_quote(db, profile, promo_code_raw)
    if not quote["configured"]:
        raise ApiError(
            "PRICING_NOT_CONFIGURED",
            f"Event activation pricing is not configured yet for {profile}.",
            status_code=503,
        )

    now = utcnow()
    payable = int(quote["payable_paise"])
    base_fee = int(quote["base_fee_paise"])
    discount = int(quote["discount_paise"])
    applied_code = quote["promo_code_applied"]
    order_id = new_id("ord")

    # Case 1: ₹0 Free Promotional / Launch Activation (no gateway call needed)
    if payable == 0:
        order = EventOrder(
            order_id=order_id,
            customer_id=customer_id,
            request_id=req_id,
            profile=profile,
            fee_paise=0,
            base_fee_paise=base_fee,
            discount_paise=discount,
            promo_code=applied_code,
            currency="INR",
            payment_mode="LIVE",
            provider="PROMO_FREE",
            provider_order_id=None,
            status="PAID",
            created_at=now,
        )
        db.add(order)
        db.flush()

        act = EventActivation(
            order_id=order_id,
            provider="PROMO_FREE",
            transaction_ref=f"free_{order_id}",
            verified_at=now,
            payment_mode="LIVE",
            activation_type="PROMO_FREE",
            amount_paise=0,
            activation_reason=quote.get("free_reason") or "FREE_PROMO",
        )
        db.add(act)
        if applied_code:
            promo = db.get(PromoCode, applied_code)
            if promo is not None:
                promo.redemption_count += 1
        db.commit()
        return {
            "order": serialize_order(order, act),
            "checkout": _checkout_hints(order),
            "idempotent_replay": False,
        }

    # Case 2: Paid Order (TEST_SANDBOX vs LIVE RAZORPAY)
    mode = (requested_mode or "LIVE").strip().upper()
    if mode not in {"LIVE", "TEST"}:
        raise ApiError("INVALID_PAYMENT_MODE", "payment_mode must be LIVE or TEST.", status_code=400)

    if mode == "TEST":
        if not current_app.config.get("TEST_PAYMENTS_ENABLED"):
            raise ApiError(
                "TEST_PAYMENTS_DISABLED",
                "Sandbox test payments are disabled on this server.",
                status_code=403,
            )
        provider = "TEST_SANDBOX"
        provider_order_id = f"test_order_{order_id}"
    else:
        if not (
            current_app.config.get("RAZORPAY_ENABLED")
            and current_app.config.get("RAZORPAY_KEY_ID")
            and current_app.config.get("RAZORPAY_KEY_SECRET")
        ):
            raise ApiError(
                "PAYMENT_GATEWAY_DISABLED",
                "Online Razorpay checkout is currently disabled. Contact FunCol admin for manual activation or apply a valid promo code.",
                status_code=503,
            )
        provider = "RAZORPAY"
        provider_order_id = _create_razorpay_order(payable, order_id)

    order = EventOrder(
        order_id=order_id,
        customer_id=customer_id,
        request_id=req_id,
        profile=profile,
        fee_paise=payable,
        base_fee_paise=base_fee,
        discount_paise=discount,
        promo_code=applied_code,
        currency="INR",
        payment_mode=mode,
        provider=provider,
        provider_order_id=provider_order_id,
        status="PENDING",
        created_at=now,
    )
    db.add(order)
    db.commit()
    return {
        "order": serialize_order(order, None),
        "checkout": _checkout_hints(order),
        "idempotent_replay": False,
    }


def _checkout_hints(order: EventOrder) -> dict[str, Any]:
    if order.provider == "RAZORPAY":
        return {
            "provider": "RAZORPAY",
            "payment_mode": "LIVE",
            "key_id": current_app.config.get("RAZORPAY_KEY_ID", ""),
            "provider_order_id": order.provider_order_id,
            "amount_paise": int(order.fee_paise),
            "currency": order.currency,
        }
    if order.provider == "TEST_SANDBOX":
        return {
            "provider": "TEST_SANDBOX",
            "payment_mode": "TEST",
            "provider_order_id": order.provider_order_id,
            "amount_paise": int(order.fee_paise),
            "currency": order.currency,
        }
    return {
        "provider": order.provider,
        "payment_mode": order.payment_mode,
        "amount_paise": int(order.fee_paise),
        "currency": order.currency,
        "auto_activated": order.status == "PAID",
    }


def compute_razorpay_signature(provider_order_id: str, provider_payment_id: str, secret: str) -> str:
    msg = f"{provider_order_id}|{provider_payment_id}".encode("utf-8")
    return hmac.new(secret.encode("utf-8"), msg, hashlib.sha256).hexdigest()


def verify_order_payment(
    db: Session,
    customer_id: str,
    order_id: str,
    provider_payment_id: str | None,
    provider_signature: str | None = None,
    provider_order_id: str | None = None,
) -> dict[str, Any]:
    order = db.get(EventOrder, order_id)
    if order is None or order.customer_id != customer_id:
        raise ApiError("ORDER_NOT_FOUND", "Order not found.", status_code=404)
    if order.cancelled_at is not None or order.status == "CANCELLED":
        raise ApiError("ORDER_CANCELLED", "Cancelled orders cannot be activated.", status_code=409)

    existing_act = db.get(EventActivation, order.order_id)
    if existing_act is not None:
        # Idempotent replay if same transaction_ref or already free-activated
        if (
            not provider_payment_id
            or existing_act.transaction_ref == provider_payment_id.strip()
            or order.provider == "PROMO_FREE"
        ):
            return {
                "order": serialize_order(order, existing_act),
                "idempotent_replay": True,
            }
        raise ApiError(
            "ORDER_ALREADY_ACTIVATED",
            "This order is already verified with another transaction.",
            status_code=409,
        )

    tx_ref = (provider_payment_id or "").strip()
    if not tx_ref:
        raise ApiError("INVALID_PAYMENT_REF", "provider_payment_id is required.", status_code=400)

    # Check if transaction ref was already used by another order
    dup_tx = db.execute(
        select(EventActivation).where(
            EventActivation.provider == order.provider,
            EventActivation.transaction_ref == tx_ref,
        )
    ).scalar_one_or_none()
    if dup_tx is not None:
        raise ApiError(
            "DUPLICATE_TRANSACTION_REF",
            "This payment transaction has already been redeemed.",
            status_code=409,
        )

    if order.provider == "RAZORPAY":
        if not current_app.config.get("RAZORPAY_ENABLED"):
            raise ApiError("PAYMENT_GATEWAY_DISABLED", "Razorpay is disabled.", status_code=503)
        expected_order_id = order.provider_order_id or ""
        if provider_order_id and provider_order_id != expected_order_id:
            raise ApiError("ORDER_MISMATCH", "Razorpay order id mismatch.", status_code=400)
        secret = current_app.config.get("RAZORPAY_KEY_SECRET", "")
        expected_sig = compute_razorpay_signature(expected_order_id, tx_ref, secret)
        if not provider_signature or not constant_time_equals(expected_sig, provider_signature.strip()):
            raise ApiError("INVALID_SIGNATURE", "Payment signature verification failed.", status_code=400)
        activation_type = "GATEWAY_LIVE"
        payment_mode = "LIVE"
    elif order.provider == "TEST_SANDBOX":
        if not current_app.config.get("TEST_PAYMENTS_ENABLED"):
            raise ApiError("TEST_PAYMENTS_DISABLED", "Test payments are disabled.", status_code=403)
        activation_type = "GATEWAY_TEST"
        payment_mode = "TEST"
    else:
        raise ApiError("UNSUPPORTED_PROVIDER", "Unsupported payment provider.", status_code=400)

    now = utcnow()
    order.status = "PAID"
    activation = EventActivation(
        order_id=order.order_id,
        provider=order.provider,
        transaction_ref=tx_ref,
        verified_at=now,
        payment_mode=payment_mode,
        activation_type=activation_type,
        amount_paise=int(order.fee_paise),
    )
    db.add(activation)
    if order.promo_code:
        promo = db.get(PromoCode, order.promo_code)
        if promo is not None:
            promo.redemption_count += 1
    db.commit()
    return {
        "order": serialize_order(order, activation),
        "idempotent_replay": False,
    }


def process_razorpay_webhook(db: Session, raw_body: bytes, signature_header: str | None) -> dict[str, Any]:
    if not current_app.config.get("RAZORPAY_ENABLED"):
        raise ApiError("PAYMENT_GATEWAY_DISABLED", "Razorpay webhook processing is disabled.", status_code=503)
    webhook_secret = current_app.config.get("RAZORPAY_WEBHOOK_SECRET", "")
    if not webhook_secret:
        raise ApiError("WEBHOOK_NOT_CONFIGURED", "Razorpay webhook secret is not configured.", status_code=503)

    expected = hmac.new(webhook_secret.encode("utf-8"), raw_body, hashlib.sha256).hexdigest()
    if not signature_header or not constant_time_equals(expected, signature_header.strip()):
        raise ApiError("INVALID_WEBHOOK_SIGNATURE", "Invalid webhook signature.", status_code=400)

    payload = json.loads(raw_body.decode("utf-8"))
    event_name = payload.get("event", "")
    if event_name not in {"payment.captured", "order.paid"}:
        return {"status": "ignored", "event": event_name}

    payment_entity = (
        payload.get("payload", {}).get("payment", {}).get("entity", {})
    )
    rzp_order_id = payment_entity.get("order_id")
    rzp_payment_id = payment_entity.get("id")
    if not rzp_order_id or not rzp_payment_id:
        return {"status": "ignored", "reason": "missing_ids"}

    order = db.execute(
        select(EventOrder).where(EventOrder.provider_order_id == rzp_order_id)
    ).scalar_one_or_none()
    if order is None:
        return {"status": "ignored", "reason": "order_not_found"}

    existing = db.get(EventActivation, order.order_id)
    if existing is not None:
        return {"status": "already_verified", "order_id": order.order_id}

    now = utcnow()
    order.status = "PAID"
    act = EventActivation(
        order_id=order.order_id,
        provider="RAZORPAY",
        transaction_ref=str(rzp_payment_id),
        verified_at=now,
        payment_mode="LIVE",
        activation_type="GATEWAY_LIVE",
        amount_paise=int(order.fee_paise),
    )
    db.add(act)
    db.commit()
    return {"status": "verified", "order_id": order.order_id}


def list_resumable_activations(db: Session, customer_id: str) -> list[dict[str, Any]]:
    """Return verified, non-refunded activations for this customer that have not yet created an event."""
    used_order_ids = select(Event.order_id).where(Event.customer_id == customer_id)
    rows = db.execute(
        select(EventOrder, EventActivation)
        .join(EventActivation, EventOrder.order_id == EventActivation.order_id)
        .where(
            EventOrder.customer_id == customer_id,
            EventActivation.refunded_at.is_(None),
            EventOrder.order_id.notin_(used_order_ids),
        )
        .order_by(EventActivation.verified_at.desc())
    ).all()
    return [serialize_order(order, act) for order, act in rows]

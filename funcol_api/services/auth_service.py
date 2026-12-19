"""Customer authentication, device registration, session rotation, and account recovery."""
from __future__ import annotations

import json
from datetime import timedelta
from functools import wraps
from typing import Any

from flask import current_app, g, request
from sqlalchemy import or_, select
from sqlalchemy.orm import Session

from ..app import get_db
from ..errors import ApiError
from ..models import AccountRecoveryToken, Customer, CustomerSession, Device
from ..security import (
    decode_access_token,
    generate_opaque_token,
    generate_recovery_codes,
    hash_password,
    issue_access_token,
    new_id,
    normalize_email,
    normalize_phone,
    normalize_profile,
    normalize_recovery_code,
    sha256_hex,
    utcnow,
    verify_password,
)


def serialize_customer(customer: Customer) -> dict[str, Any]:
    return {
        "customer_id": customer.customer_id,
        "phone_e164": customer.phone_e164,
        "email": customer.email,
        "display_name": customer.display_name,
        "profile": customer.profile,
        "status": customer.status,
        "registered_at": customer.registered_at.isoformat() + "Z",
    }


def serialize_device(device: Device) -> dict[str, Any]:
    return {
        "device_id": device.device_id,
        "customer_id": device.customer_id,
        "device_name": device.device_name,
        "platform": device.platform,
        "app_version": device.app_version,
        "last_seen_at": device.last_seen_at.isoformat() + "Z" if device.last_seen_at else None,
        "created_at": device.created_at.isoformat() + "Z" if device.created_at else None,
        "revoked_at": device.revoked_at.isoformat() + "Z" if device.revoked_at else None,
        "is_active": device.revoked_at is None,
    }


def _upsert_device(
    db: Session,
    customer_id: str,
    device_id: str | None,
    device_name: str | None = None,
    platform: str | None = None,
    app_version: str | None = None,
) -> Device | None:
    if not device_id or not device_id.strip():
        return None
    clean_id = device_id.strip()[:64]
    now = utcnow()
    existing = db.get(Device, clean_id)
    if existing is not None:
        if existing.customer_id != customer_id:
            raise ApiError(
                "DEVICE_OWNERSHIP_CONFLICT",
                "This device identifier is registered to another account.",
                status_code=409,
            )
        if existing.revoked_at is not None:
            raise ApiError(
                "DEVICE_REVOKED",
                "This device has been revoked. Please sign in on an active device.",
                status_code=403,
            )
        if device_name:
            existing.device_name = device_name.strip()[:120]
        if platform:
            existing.platform = platform.strip()[:32]
        if app_version:
            existing.app_version = app_version.strip()[:32]
        existing.last_seen_at = now
        return existing

    dev = Device(
        device_id=clean_id,
        customer_id=customer_id,
        device_name=(device_name or "Android Device").strip()[:120],
        platform=(platform or "ANDROID").strip()[:32],
        app_version=(app_version or "").strip()[:32] or None,
        created_at=now,
        last_seen_at=now,
    )
    db.add(dev)
    db.flush()
    return dev


def _create_session_tokens(
    db: Session, customer: Customer, device_id: str | None
) -> dict[str, Any]:
    now = utcnow()
    refresh_token = generate_opaque_token(36)
    ttl_days = int(current_app.config.get("REFRESH_TOKEN_TTL_DAYS", 30))
    ttl_seconds = int(current_app.config.get("ACCESS_TOKEN_TTL_SECONDS", 900))
    session = CustomerSession(
        session_id=new_id("ses"),
        customer_id=customer.customer_id,
        device_id=device_id,
        refresh_token_hash=sha256_hex(refresh_token),
        created_at=now,
        expires_at=now + timedelta(days=ttl_days),
        last_used_at=now,
    )
    db.add(session)
    db.flush()

    access_token = issue_access_token(
        secret_key=current_app.config["JWT_SECRET_KEY"],
        customer_id=customer.customer_id,
        session_id=session.session_id,
        device_id=device_id,
        profile=customer.profile,
        ttl_seconds=ttl_seconds,
    )
    return {
        "access_token": access_token,
        "refresh_token": refresh_token,
        "token_type": "Bearer",
        "expires_in": ttl_seconds,
        "session_id": session.session_id,
    }


def register_customer(db: Session, payload: dict[str, Any]) -> dict[str, Any]:
    phone_e164 = normalize_phone(payload.get("phone") or payload.get("mobile"))
    display_name = (payload.get("display_name") or "").strip()
    if len(display_name) < 2 or len(display_name) > 160:
        raise ApiError(
            "INVALID_DISPLAY_NAME",
            "Display name must be between 2 and 160 characters.",
            status_code=400,
        )
    email = normalize_email(payload.get("email"))
    profile = normalize_profile(payload.get("profile") or "FAMILY")
    pw_hash = hash_password(payload.get("password") or "")

    existing_phone = db.execute(
        select(Customer).where(
            or_(Customer.phone_e164 == phone_e164, Customer.auth_subject == phone_e164)
        )
    ).scalar_one_or_none()
    if existing_phone is not None:
        raise ApiError(
            "PHONE_ALREADY_REGISTERED",
            "An account with this mobile number already exists.",
            status_code=409,
        )

    if email:
        existing_email = db.execute(
            select(Customer).where(Customer.email == email)
        ).scalar_one_or_none()
        if existing_email is not None:
            raise ApiError(
                "EMAIL_ALREADY_REGISTERED",
                "An account with this email address already exists.",
                status_code=409,
            )

    plain_codes, hashed_codes = generate_recovery_codes(8)
    now = utcnow()
    customer = Customer(
        customer_id=new_id("cust"),
        auth_subject=phone_e164,
        phone_e164=phone_e164,
        email=email,
        display_name=display_name,
        profile=profile,
        password_hash=pw_hash,
        status="ACTIVE",
        recovery_codes_json=json.dumps(hashed_codes),
        registered_at=now,
        updated_at=now,
    )
    db.add(customer)
    db.flush()

    device = _upsert_device(
        db,
        customer_id=customer.customer_id,
        device_id=payload.get("device_id"),
        device_name=payload.get("device_name"),
        platform=payload.get("platform"),
        app_version=payload.get("app_version"),
    )
    tokens = _create_session_tokens(
        db, customer, device.device_id if device else None
    )
    db.commit()

    return {
        "customer": serialize_customer(customer),
        "device": serialize_device(device) if device else None,
        "tokens": tokens,
        "recovery_codes": plain_codes,
        "recovery_notice": "Save these one-time recovery codes safely. They will not be shown again.",
    }


def _find_customer_by_identifier(db: Session, identifier: str | None) -> Customer | None:
    if not identifier or not isinstance(identifier, str) or not identifier.strip():
        return None
    raw = identifier.strip()
    if "@" in raw:
        email = normalize_email(raw)
        return db.execute(select(Customer).where(Customer.email == email)).scalar_one_or_none()
    try:
        phone_e164 = normalize_phone(raw)
    except ApiError:
        return None
    return db.execute(
        select(Customer).where(
            or_(Customer.phone_e164 == phone_e164, Customer.auth_subject == phone_e164)
        )
    ).scalar_one_or_none()


def login_customer(db: Session, payload: dict[str, Any]) -> dict[str, Any]:
    identifier = (
        payload.get("identifier")
        or payload.get("phone")
        or payload.get("mobile")
        or payload.get("email")
    )
    password = payload.get("password") or ""
    customer = _find_customer_by_identifier(db, identifier)
    if customer is None or not verify_password(customer.password_hash, password):
        raise ApiError(
            "INVALID_CREDENTIALS",
            "Invalid mobile number/email or password.",
            status_code=401,
        )
    if customer.status != "ACTIVE":
        raise ApiError(
            "ACCOUNT_SUSPENDED",
            "Your account is suspended. Please contact FunCol support.",
            status_code=403,
        )

    device = _upsert_device(
        db,
        customer_id=customer.customer_id,
        device_id=payload.get("device_id"),
        device_name=payload.get("device_name"),
        platform=payload.get("platform"),
        app_version=payload.get("app_version"),
    )
    tokens = _create_session_tokens(
        db, customer, device.device_id if device else None
    )
    db.commit()

    return {
        "customer": serialize_customer(customer),
        "device": serialize_device(device) if device else None,
        "tokens": tokens,
    }


def refresh_customer_session(db: Session, refresh_token: str | None) -> dict[str, Any]:
    if not refresh_token or not isinstance(refresh_token, str):
        raise ApiError("INVALID_REFRESH_TOKEN", "Refresh token is required.", status_code=401)
    token_hash = sha256_hex(refresh_token.strip())
    session = db.execute(
        select(CustomerSession).where(CustomerSession.refresh_token_hash == token_hash)
    ).scalar_one_or_none()
    now = utcnow()
    if session is None or session.revoked_at is not None or session.expires_at <= now:
        raise ApiError(
            "INVALID_REFRESH_TOKEN",
            "Session expired or revoked. Please sign in again.",
            status_code=401,
        )

    customer = db.get(Customer, session.customer_id)
    if customer is None or customer.status != "ACTIVE":
        raise ApiError(
            "ACCOUNT_SUSPENDED",
            "Your account is suspended. Please contact FunCol support.",
            status_code=403,
        )
    if session.device_id:
        dev = db.get(Device, session.device_id)
        if dev is None or dev.revoked_at is not None:
            raise ApiError("DEVICE_REVOKED", "This device has been revoked.", status_code=403)
        dev.last_seen_at = now

    # Rotate refresh token on every refresh
    new_refresh = generate_opaque_token(36)
    ttl_days = int(current_app.config.get("REFRESH_TOKEN_TTL_DAYS", 30))
    ttl_seconds = int(current_app.config.get("ACCESS_TOKEN_TTL_SECONDS", 900))
    session.refresh_token_hash = sha256_hex(new_refresh)
    session.last_used_at = now
    session.expires_at = now + timedelta(days=ttl_days)
    db.commit()

    access_token = issue_access_token(
        secret_key=current_app.config["JWT_SECRET_KEY"],
        customer_id=customer.customer_id,
        session_id=session.session_id,
        device_id=session.device_id,
        profile=customer.profile,
        ttl_seconds=ttl_seconds,
    )
    return {
        "customer": serialize_customer(customer),
        "tokens": {
            "access_token": access_token,
            "refresh_token": new_refresh,
            "token_type": "Bearer",
            "expires_in": ttl_seconds,
            "session_id": session.session_id,
        },
    }


def logout_session(db: Session, session_id: str) -> None:
    session = db.get(CustomerSession, session_id)
    if session is not None and session.revoked_at is None:
        session.revoked_at = utcnow()
        db.commit()


def update_profile(db: Session, customer: Customer, payload: dict[str, Any]) -> dict[str, Any]:
    if "display_name" in payload and payload["display_name"] is not None:
        name = str(payload["display_name"]).strip()
        if len(name) < 2 or len(name) > 160:
            raise ApiError(
                "INVALID_DISPLAY_NAME",
                "Display name must be between 2 and 160 characters.",
                status_code=400,
            )
        customer.display_name = name

    if "email" in payload:
        new_email = normalize_email(payload.get("email"))
        if new_email and new_email != customer.email:
            clash = db.execute(
                select(Customer).where(
                    Customer.email == new_email,
                    Customer.customer_id != customer.customer_id,
                )
            ).scalar_one_or_none()
            if clash is not None:
                raise ApiError(
                    "EMAIL_ALREADY_REGISTERED",
                    "This email address is already used by another account.",
                    status_code=409,
                )
        customer.email = new_email

    if "profile" in payload and payload["profile"]:
        customer.profile = normalize_profile(payload["profile"])

    customer.updated_at = utcnow()
    db.commit()
    return serialize_customer(customer)


def change_password(
    db: Session,
    customer: Customer,
    current_password: str | None,
    new_password: str | None,
    keep_session_id: str | None = None,
) -> None:
    if not verify_password(customer.password_hash, current_password):
        raise ApiError("INVALID_PASSWORD", "Current password is incorrect.", status_code=400)
    customer.password_hash = hash_password(new_password or "")
    customer.updated_at = utcnow()

    # Revoke other sessions on password change
    now = utcnow()
    sessions = db.execute(
        select(CustomerSession).where(
            CustomerSession.customer_id == customer.customer_id,
            CustomerSession.revoked_at.is_(None),
        )
    ).scalars().all()
    for ses in sessions:
        if keep_session_id and ses.session_id == keep_session_id:
            continue
        ses.revoked_at = now
    db.commit()


def regenerate_recovery_codes(
    db: Session, customer: Customer, current_password: str | None
) -> list[str]:
    if not verify_password(customer.password_hash, current_password):
        raise ApiError("INVALID_PASSWORD", "Current password is incorrect.", status_code=400)
    plain, hashed = generate_recovery_codes(8)
    customer.recovery_codes_json = json.dumps(hashed)
    customer.updated_at = utcnow()
    db.commit()
    return plain


def reset_password_with_recovery(
    db: Session,
    identifier: str | None,
    recovery_code: str | None,
    new_password: str | None,
) -> dict[str, Any]:
    """Reset password using either a one-time recovery code OR a time-limited admin recovery token."""
    customer = _find_customer_by_identifier(db, identifier)
    if customer is None:
        raise ApiError(
            "RECOVERY_FAILED",
            "Account or recovery code could not be verified.",
            status_code=400,
        )
    if customer.status != "ACTIVE":
        raise ApiError(
            "ACCOUNT_SUSPENDED",
            "Suspended accounts cannot reset passwords. Contact support.",
            status_code=403,
        )

    raw_code = (recovery_code or "").strip()
    if not raw_code:
        raise ApiError("INVALID_RECOVERY_CODE", "Recovery code is required.", status_code=400)

    now = utcnow()
    verified = False

    # 1. Check customer's one-time recovery codes
    normalized_code = normalize_recovery_code(raw_code)
    code_hash = sha256_hex(normalized_code)
    stored_hashes: list[str] = []
    if customer.recovery_codes_json:
        try:
            stored_hashes = list(json.loads(customer.recovery_codes_json))
        except Exception:
            stored_hashes = []

    if code_hash in stored_hashes:
        stored_hashes.remove(code_hash)
        customer.recovery_codes_json = json.dumps(stored_hashes)
        verified = True

    # 2. Check time-limited admin/support recovery token
    if not verified:
        raw_hash = sha256_hex(raw_code)
        rec_token = db.execute(
            select(AccountRecoveryToken).where(
                AccountRecoveryToken.customer_id == customer.customer_id,
                AccountRecoveryToken.token_hash.in_([raw_hash, code_hash]),
                AccountRecoveryToken.used_at.is_(None),
                AccountRecoveryToken.expires_at > now,
            )
        ).scalar_one_or_none()
        if rec_token is not None:
            rec_token.used_at = now
            verified = True

    if not verified:
        raise ApiError(
            "RECOVERY_FAILED",
            "Account or recovery code could not be verified.",
            status_code=400,
        )

    customer.password_hash = hash_password(new_password or "")
    customer.updated_at = now

    # Revoke all active sessions after password reset
    sessions = db.execute(
        select(CustomerSession).where(
            CustomerSession.customer_id == customer.customer_id,
            CustomerSession.revoked_at.is_(None),
        )
    ).scalars().all()
    for ses in sessions:
        ses.revoked_at = now
    db.commit()

    return {
        "status": "password_reset",
        "remaining_recovery_codes": len(stored_hashes),
    }


def register_device(db: Session, customer: Customer, payload: dict[str, Any]) -> dict[str, Any]:
    device_id = (payload.get("device_id") or "").strip()
    if not device_id:
        raise ApiError("INVALID_DEVICE_ID", "device_id is required.", status_code=400)
    dev = _upsert_device(
        db,
        customer_id=customer.customer_id,
        device_id=device_id,
        device_name=payload.get("device_name"),
        platform=payload.get("platform"),
        app_version=payload.get("app_version"),
    )
    db.commit()
    return serialize_device(dev)


def list_customer_devices(db: Session, customer_id: str) -> list[dict[str, Any]]:
    devices = db.execute(
        select(Device)
        .where(Device.customer_id == customer_id)
        .order_by(Device.created_at.desc())
    ).scalars().all()
    return [serialize_device(d) for d in devices]


def revoke_customer_device(db: Session, customer_id: str, device_id: str) -> dict[str, Any]:
    dev = db.get(Device, device_id)
    if dev is None or dev.customer_id != customer_id:
        raise ApiError("DEVICE_NOT_FOUND", "Device not found.", status_code=404)
    now = utcnow()
    if dev.revoked_at is None:
        dev.revoked_at = now
    sessions = db.execute(
        select(CustomerSession).where(
            CustomerSession.customer_id == customer_id,
            CustomerSession.device_id == device_id,
            CustomerSession.revoked_at.is_(None),
        )
    ).scalars().all()
    for ses in sessions:
        ses.revoked_at = now
    db.commit()
    return serialize_device(dev)


def require_auth(fn):
    """Flask route decorator authenticating Bearer access tokens."""

    @wraps(fn)
    def wrapper(*args, **kwargs):
        auth_header = request.headers.get("Authorization", "")
        if not auth_header.startswith("Bearer "):
            raise ApiError("UNAUTHORIZED", "Missing Bearer access token.", status_code=401)
        token = auth_header[7:].strip()
        claims = decode_access_token(current_app.config["JWT_SECRET_KEY"], token)
        db = get_db()

        session = db.get(CustomerSession, claims["sid"])
        if session is None or session.revoked_at is not None or session.expires_at <= utcnow():
            raise ApiError("SESSION_REVOKED", "Session is no longer active.", status_code=401)

        customer = db.get(Customer, claims["sub"])
        if customer is None:
            raise ApiError("UNAUTHORIZED", "Customer account not found.", status_code=401)
        if customer.status != "ACTIVE":
            raise ApiError(
                "ACCOUNT_SUSPENDED",
                "Your account is suspended. Please contact FunCol support.",
                status_code=403,
            )

        device_id = claims.get("did") or request.headers.get("X-Device-Id")
        if device_id:
            dev = db.get(Device, device_id)
            if dev is not None and dev.customer_id == customer.customer_id and dev.revoked_at is not None:
                raise ApiError("DEVICE_REVOKED", "This device has been revoked.", status_code=403)

        g.current_customer = customer
        g.current_session = session
        g.current_device_id = device_id
        return fn(*args, **kwargs)

    return wrapper

"""Cryptographic, password, token, and input-normalization utilities."""
from __future__ import annotations

import base64
import hashlib
import hmac
import json
import os
import re
import secrets
from datetime import datetime, timedelta, timezone
from typing import Any

import jwt
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from werkzeug.security import check_password_hash, generate_password_hash

from .errors import ApiError

_EMAIL_RE = re.compile(r"^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$")
_INDIAN_LOCAL_RE = re.compile(r"^[6-9]\d{9}$")
_E164_RE = re.compile(r"^\+[1-9]\d{7,14}$")
_SAFE_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"


def utcnow() -> datetime:
    """Naive UTC timestamp compatible with both MySQL DATETIME(6) and SQLite."""
    return datetime.now(timezone.utc).replace(tzinfo=None)


def new_id(prefix: str = "") -> str:
    token = secrets.token_hex(16)
    return f"{prefix}_{token}" if prefix else token


def sha256_hex(value: str | bytes) -> str:
    raw = value.encode("utf-8") if isinstance(value, str) else value
    return hashlib.sha256(raw).hexdigest()


def canonical_json_bytes(payload: Any) -> bytes:
    return json.dumps(
        payload, sort_keys=True, separators=(",", ":"), ensure_ascii=False
    ).encode("utf-8")


def canonical_json_hash(payload: Any) -> str:
    return hashlib.sha256(canonical_json_bytes(payload)).hexdigest()


def hash_password(password: str) -> str:
    if not isinstance(password, str) or len(password) < 8:
        raise ApiError(
            "WEAK_PASSWORD",
            "Password must be at least 8 characters long.",
            status_code=400,
        )
    try:
        return generate_password_hash(password, method="scrypt")
    except ValueError:
        return generate_password_hash(password, method="pbkdf2:sha256:600000")


def verify_password(password_hash: str | None, candidate: str | None) -> bool:
    if not password_hash or not candidate:
        return False
    try:
        return check_password_hash(password_hash, candidate)
    except ValueError:
        return False


def normalize_phone(raw_phone: str | None) -> str:
    """Normalize Indian 10-digit numbers to +91XXXXXXXXXX or accept valid E.164."""
    if not raw_phone or not isinstance(raw_phone, str):
        raise ApiError("INVALID_PHONE", "Mobile number is required.", status_code=400)
    cleaned = re.sub(r"[\s\-().]+", "", raw_phone.strip())
    if cleaned.startswith("00"):
        cleaned = "+" + cleaned[2:]
    if cleaned.startswith("0") and len(cleaned) == 11 and _INDIAN_LOCAL_RE.match(cleaned[1:]):
        cleaned = "+91" + cleaned[1:]
    elif _INDIAN_LOCAL_RE.match(cleaned):
        cleaned = "+91" + cleaned
    elif cleaned.startswith("91") and len(cleaned) == 12 and _INDIAN_LOCAL_RE.match(cleaned[2:]):
        cleaned = "+" + cleaned

    if not _E164_RE.match(cleaned):
        raise ApiError(
            "INVALID_PHONE",
            "Enter a valid mobile number (10-digit Indian mobile or E.164 format).",
            status_code=400,
        )
    return cleaned


def normalize_email(raw_email: str | None) -> str | None:
    """Normalize optional email address; blank values become None."""
    if raw_email is None:
        return None
    cleaned = raw_email.strip().lower()
    if not cleaned:
        return None
    if len(cleaned) > 191 or not _EMAIL_RE.match(cleaned):
        raise ApiError("INVALID_EMAIL", "Enter a valid email address.", status_code=400)
    return cleaned


def normalize_profile(raw_profile: str | None) -> str:
    """Map FAMILY -> FAMILY and PLANNER/MANAGER -> PLANNER."""
    if not raw_profile or not isinstance(raw_profile, str):
        raise ApiError(
            "INVALID_PROFILE",
            "Profile must be FAMILY or PLANNER (Event Manager).",
            status_code=400,
        )
    upper = raw_profile.strip().upper()
    if upper == "FAMILY":
        return "FAMILY"
    if upper in {"PLANNER", "MANAGER", "EVENT_MANAGER"}:
        return "PLANNER"
    raise ApiError(
        "INVALID_PROFILE",
        "Profile must be FAMILY or PLANNER (Event Manager).",
        status_code=400,
    )


def generate_opaque_token(num_bytes: int = 32) -> str:
    return secrets.token_urlsafe(num_bytes)


def generate_public_event_code() -> str:
    part = "".join(secrets.choice(_SAFE_CODE_ALPHABET) for _ in range(6))
    return f"FC-{part}"


def generate_recovery_codes(count: int = 8) -> tuple[list[str], list[str]]:
    """Return (plaintext_codes, sha256_hashes). Plaintext is shown once to user."""
    plain: list[str] = []
    hashes: list[str] = []
    for _ in range(count):
        segs = [
            "".join(secrets.choice(_SAFE_CODE_ALPHABET) for _ in range(4))
            for _ in range(3)
        ]
        code = "-".join(segs)
        plain.append(code)
        hashes.append(sha256_hex(code))
    return plain, hashes


def normalize_recovery_code(raw: str | None) -> str:
    if not raw:
        return ""
    cleaned = re.sub(r"[^A-Za-z0-9]", "", raw.strip().upper())
    if len(cleaned) == 12:
        return f"{cleaned[0:4]}-{cleaned[4:8]}-{cleaned[8:12]}"
    return raw.strip().upper()


def constant_time_equals(a: str, b: str) -> bool:
    return hmac.compare_digest(a.encode("utf-8"), b.encode("utf-8"))


class FieldCipher:
    """Authenticated AES-256-GCM field encryption and event-scoped phone lookup."""

    def __init__(self, key_material: str) -> None:
        key_bytes = self._derive_32_byte_key(key_material)
        self._aes_key = hashlib.sha256(key_bytes + b":funcol-aes-gcm").digest()
        self._hmac_key = hashlib.sha256(key_bytes + b":funcol-phone-hmac").digest()
        self._aesgcm = AESGCM(self._aes_key)

    @staticmethod
    def _derive_32_byte_key(raw: str) -> bytes:
        try:
            decoded = base64.urlsafe_b64decode(raw.encode("ascii"))
            if len(decoded) >= 32:
                return decoded[:32]
        except Exception:
            pass
        return hashlib.sha256(raw.encode("utf-8")).digest()

    def encrypt_text(self, plaintext: str | None, aad: str = "") -> str | None:
        if plaintext is None:
            return None
        nonce = os.urandom(12)
        ciphertext = self._aesgcm.encrypt(
            nonce,
            plaintext.encode("utf-8"),
            aad.encode("utf-8") if aad else None,
        )
        blob = base64.urlsafe_b64encode(nonce + ciphertext).decode("ascii")
        return f"v1:{blob}"

    def decrypt_text(self, token: str | None, aad: str = "") -> str | None:
        if token is None:
            return None
        if not token.startswith("v1:"):
            raise ValueError("Unsupported ciphertext version.")
        raw = base64.urlsafe_b64decode(token[3:].encode("ascii"))
        nonce, ciphertext = raw[:12], raw[12:]
        plaintext = self._aesgcm.decrypt(
            nonce,
            ciphertext,
            aad.encode("utf-8") if aad else None,
        )
        return plaintext.decode("utf-8")

    def phone_lookup(self, event_id: str, phone: str | None) -> str | None:
        if not phone or not phone.strip():
            return None
        digits = re.sub(r"\D+", "", phone)
        if not digits:
            return None
        msg = f"{event_id}:{digits}".encode("utf-8")
        return hmac.new(self._hmac_key, msg, hashlib.sha256).hexdigest()


def issue_access_token(
    *,
    secret_key: str,
    customer_id: str,
    session_id: str,
    device_id: str | None,
    profile: str,
    ttl_seconds: int = 900,
) -> str:
    now = datetime.now(timezone.utc)
    payload = {
        "sub": customer_id,
        "sid": session_id,
        "did": device_id,
        "prf": profile,
        "typ": "access",
        "iat": int(now.timestamp()),
        "exp": int((now + timedelta(seconds=ttl_seconds)).timestamp()),
    }
    return jwt.encode(payload, secret_key, algorithm="HS256")


def decode_access_token(secret_key: str, token: str) -> dict[str, Any]:
    try:
        data = jwt.decode(token, secret_key, algorithms=["HS256"])
    except jwt.ExpiredSignatureError as exc:
        raise ApiError("TOKEN_EXPIRED", "Access token has expired.", status_code=401) from exc
    except jwt.InvalidTokenError as exc:
        raise ApiError("INVALID_TOKEN", "Invalid authentication token.", status_code=401) from exc

    if data.get("typ") != "access" or not data.get("sub") or not data.get("sid"):
        raise ApiError("INVALID_TOKEN", "Malformed authentication token.", status_code=401)
    return data

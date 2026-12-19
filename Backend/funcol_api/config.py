"""Application configuration loaded strictly from environment variables."""
from __future__ import annotations

import base64
import os
import secrets
from pathlib import Path


def _as_bool(value: str | None, default: bool = False) -> bool:
    if value is None:
        return default
    return value.strip().lower() in {"1", "true", "yes", "on"}


def _as_int(value: str | None, default: int) -> int:
    if value is None or not value.strip():
        return default
    try:
        return int(value.strip())
    except ValueError:
        return default


def _default_dev_key(seed_name: str) -> str:
    # Ephemeral key for local testing/dev only; production MUST provide env vars.
    return secrets.token_hex(32)


def _default_dev_fernet_key() -> str:
    return base64.urlsafe_b64encode(os.urandom(32)).decode("ascii")


class AppConfig:
    """Centralized settings with safe production defaults."""

    def __init__(self, overrides: dict | None = None) -> None:
        env = os.environ.get("FLASK_ENV", "production").strip().lower()
        self.FLASK_ENV = env
        self.TESTING = env == "testing"
        self.DEBUG = env == "development"

        self.APP_URL = os.environ.get("APP_URL", "https://api.funcol.kallah.in").rstrip("/")
        self.API_PREFIX = os.environ.get("API_PREFIX", "/api/v1").rstrip("/")

        self.SECRET_KEY = os.environ.get("APP_SECRET_KEY") or _default_dev_key("app")
        self.JWT_SECRET_KEY = os.environ.get("JWT_SECRET_KEY") or _default_dev_key("jwt")
        self.FIELD_ENCRYPTION_KEY = (
            os.environ.get("FIELD_ENCRYPTION_KEY") or _default_dev_fernet_key()
        )

        # Require explicit DATABASE_URL in production; allow override in tests
        self.DATABASE_URL = os.environ.get("DATABASE_URL", "")
        self.STORAGE_ROOT = os.environ.get(
            "STORAGE_ROOT",
            str(Path("/tmp") / "funcol_storage"),
        )

        self.ACCESS_TOKEN_TTL_SECONDS = _as_int(
            os.environ.get("ACCESS_TOKEN_TTL_SECONDS"), 900
        )
        self.REFRESH_TOKEN_TTL_DAYS = _as_int(
            os.environ.get("REFRESH_TOKEN_TTL_DAYS"), 30
        )

        # Cookie security
        self.SESSION_COOKIE_HTTPONLY = True
        self.SESSION_COOKIE_SAMESITE = "Lax"
        self.SESSION_COOKIE_SECURE = _as_bool(
            os.environ.get("SESSION_COOKIE_SECURE"),
            default=(env == "production"),
        )

        # Razorpay is DISABLED by default until explicit live credentials are provided
        self.RAZORPAY_ENABLED = _as_bool(
            os.environ.get("RAZORPAY_ENABLED"), default=False
        )
        self.RAZORPAY_KEY_ID = os.environ.get("RAZORPAY_KEY_ID", "").strip()
        self.RAZORPAY_KEY_SECRET = os.environ.get("RAZORPAY_KEY_SECRET", "").strip()
        self.RAZORPAY_WEBHOOK_SECRET = os.environ.get(
            "RAZORPAY_WEBHOOK_SECRET", ""
        ).strip()

        # Test payments are kept strictly separate and disabled by default in production
        self.TEST_PAYMENTS_ENABLED = _as_bool(
            os.environ.get("TEST_PAYMENTS_ENABLED"), default=(env != "production")
        )

        # Optional env-configured bootstrap admin
        self.ADMIN_USERNAME = os.environ.get("ADMIN_USERNAME", "").strip()
        self.ADMIN_PASSWORD_HASH = os.environ.get("ADMIN_PASSWORD_HASH", "").strip()

        cors_raw = os.environ.get("CORS_ALLOWED_ORIGINS", "").strip()
        self.CORS_ALLOWED_ORIGINS = [
            o.strip() for o in cors_raw.split(",") if o.strip()
        ]

        # Upload limit (15 MB max for encrypted .funcolbak backups)
        self.MAX_CONTENT_LENGTH = 15 * 1024 * 1024

        if overrides:
            for k, v in overrides.items():
                setattr(self, k, v)

    def as_dict(self) -> dict:
        return {k: v for k, v in self.__dict__.items() if k.isupper()}

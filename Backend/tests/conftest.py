"""Pytest fixtures for FunCol Commercial Backend tests.

All temporary SQLite databases and storage roots live under pytest's tmp_path
(outside Backend/) so Backend/ stays strictly compliant with Publish branch CI.
"""
from __future__ import annotations

import base64
import os
import sys
from pathlib import Path

import pytest

BACKEND_ROOT = Path(__file__).resolve().parent.parent
if str(BACKEND_ROOT) not in sys.path:
    sys.path.insert(0, str(BACKEND_ROOT))

from funcol_api.app import create_app, init_schema  # noqa: E402


@pytest.fixture()
def app(tmp_path: Path):
    db_file = tmp_path / "funcol_test.db"
    storage_dir = tmp_path / "storage"
    storage_dir.mkdir(parents=True, exist_ok=True)
    app_instance = create_app(
        config_override={
            "FLASK_ENV": "testing",
            "TESTING": True,
            "DATABASE_URL": f"sqlite:///{db_file}",
            "STORAGE_ROOT": str(storage_dir),
            "SECRET_KEY": "test-app-secret-key-not-for-prod-1234567890",
            "JWT_SECRET_KEY": "test-jwt-secret-key-not-for-prod-1234567890",
            "FIELD_ENCRYPTION_KEY": base64.urlsafe_b64encode(b"0" * 32).decode("ascii"),
            "SESSION_COOKIE_SECURE": False,
            "RAZORPAY_ENABLED": False,
            "TEST_PAYMENTS_ENABLED": True,
            "ADMIN_USERNAME": "",
            "ADMIN_PASSWORD_HASH": "",
        }
    )
    init_schema(app_instance)
    yield app_instance


@pytest.fixture()
def client(app):
    return app.test_client()


@pytest.fixture()
def db_session(app):
    factory = app.extensions["db_session_factory"]
    session = factory()
    try:
        yield session
    finally:
        session.close()

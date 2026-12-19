"""Flask application factory for FunCol Commercial API and Admin Panel."""
from __future__ import annotations

import logging
from pathlib import Path

from flask import Flask, current_app, g, jsonify, request
from sqlalchemy import text
from sqlalchemy.orm import Session

from .config import AppConfig
from .errors import register_error_handlers
from .extensions import Base, create_db_engine, create_session_factory
from .security import FieldCipher, utcnow


def get_db() -> Session:
    """Return the per-request SQLAlchemy session."""
    db: Session | None = getattr(g, "db", None)
    if db is None:
        factory = current_app.extensions["db_session_factory"]
        db = factory()
        g.db = db
    return db


def get_cipher() -> FieldCipher:
    return current_app.extensions["field_cipher"]


def create_app(config_override: dict | None = None) -> Flask:
    cfg = AppConfig(overrides=config_override)
    app = Flask(
        __name__,
        template_folder="templates",
        static_folder="static",
    )
    app.config.update(cfg.as_dict())

    # Configure safe structured logging (never log credentials/PII)
    if not app.logger.handlers:
        logging.basicConfig(level=logging.INFO)

    # Ensure private storage root exists when possible
    storage_root = Path(app.config["STORAGE_ROOT"]).resolve()
    storage_root.mkdir(parents=True, exist_ok=True)
    app.config["STORAGE_ROOT"] = str(storage_root)

    # Initialize field-level AES-256-GCM cipher
    app.extensions["field_cipher"] = FieldCipher(app.config["FIELD_ENCRYPTION_KEY"])

    # Database engine (allow lazy/in-memory setup for testing)
    db_url = app.config.get("DATABASE_URL") or (
        "sqlite:///:memory:" if app.config.get("TESTING") else ""
    )
    if db_url:
        engine = create_db_engine(db_url)
        session_factory = create_session_factory(engine)
        app.extensions["db_engine"] = engine
        app.extensions["db_session_factory"] = session_factory
    else:
        app.extensions["db_engine"] = None
        app.extensions["db_session_factory"] = None

    register_error_handlers(app)

    @app.teardown_appcontext
    def _close_db(_exc: BaseException | None) -> None:
        db: Session | None = g.pop("db", None)
        if db is not None:
            db.close()

    @app.after_request
    def _apply_security_headers(response):
        response.headers.setdefault("X-Content-Type-Options", "nosniff")
        response.headers.setdefault("X-Frame-Options", "DENY")
        response.headers.setdefault("Referrer-Policy", "no-referrer")
        response.headers.setdefault(
            "Content-Security-Policy",
            "default-src 'self'; style-src 'self' 'unsafe-inline'; frame-ancestors 'none';",
        )
        allowed_origins = app.config.get("CORS_ALLOWED_ORIGINS") or []
        origin = request.headers.get("Origin")
        if origin and origin in allowed_origins:
            response.headers["Access-Control-Allow-Origin"] = origin
            response.headers["Vary"] = "Origin"
            response.headers["Access-Control-Allow-Headers"] = (
                "Authorization, Content-Type, X-Device-Id, X-CSRF-Token"
            )
            response.headers["Access-Control-Allow-Methods"] = (
                "GET, POST, PUT, PATCH, DELETE, OPTIONS"
            )
        return response

    def _health_payload():
        db_ok = False
        engine = app.extensions.get("db_engine")
        if engine is not None:
            try:
                with engine.connect() as conn:
                    conn.execute(text("SELECT 1"))
                db_ok = True
            except Exception:
                db_ok = False
        status_code = 200 if db_ok else 503
        return (
            jsonify(
                {
                    "status": "ok" if db_ok else "degraded",
                    "service": "funcol-api",
                    "api_prefix": app.config["API_PREFIX"],
                    "database": "connected" if db_ok else "unavailable",
                    "razorpay_enabled": bool(app.config.get("RAZORPAY_ENABLED")),
                    "timestamp_utc": utcnow().isoformat() + "Z",
                }
            ),
            status_code,
        )

    api_prefix = app.config["API_PREFIX"]

    @app.get("/health")
    def health_root():
        return _health_payload()

    @app.get(f"{api_prefix}/health")
    def health_api():
        return _health_payload()

    # Register blueprints dynamically as modules are implemented across phases
    _register_blueprints(app, api_prefix)

    return app


def _register_blueprints(app: Flask, api_prefix: str) -> None:
    try:
        from .routes.auth import auth_bp

        app.register_blueprint(auth_bp, url_prefix=f"{api_prefix}/auth")
    except ImportError:
        pass

    try:
        from .routes.orders import orders_bp

        app.register_blueprint(orders_bp, url_prefix=api_prefix)
    except ImportError:
        pass

    try:
        from .routes.events import events_bp

        app.register_blueprint(events_bp, url_prefix=f"{api_prefix}/events")
    except ImportError:
        pass

    try:
        from .routes.invites import invites_bp

        app.register_blueprint(invites_bp, url_prefix=api_prefix)
    except ImportError:
        pass

    try:
        from .routes.sync import sync_bp

        app.register_blueprint(sync_bp, url_prefix=api_prefix)
    except ImportError:
        pass

    try:
        from .routes.backups import backups_bp

        app.register_blueprint(backups_bp, url_prefix=api_prefix)
    except ImportError:
        pass

    try:
        from .routes.admin import admin_bp

        app.register_blueprint(admin_bp, url_prefix="/admin")
    except ImportError:
        pass


def init_schema(app: Flask) -> None:
    """Create all ORM tables (used by tests and fresh local SQLite setups)."""
    engine = app.extensions["db_engine"]
    Base.metadata.create_all(bind=engine)

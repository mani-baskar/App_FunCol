"""Command-line utilities for cPanel / SSH operators.

Usage:
  python3 -m funcol_api.cli hash-password
  python3 -m funcol_api.cli create-admin --username owner --display-name "FunCol Owner"
  python3 -m funcol_api.cli generate-secrets
"""
from __future__ import annotations

import argparse
import base64
import getpass
import os
import secrets
from pathlib import Path

from sqlalchemy import select

try:
    from dotenv import load_dotenv

    env_path = Path(__file__).resolve().parent.parent / ".env"
    if env_path.exists():
        load_dotenv(env_path, override=False)
except Exception:
    pass

from .app import create_app, init_schema
from .models import AdminUser
from .security import hash_password, new_id, utcnow


def cmd_generate_secrets() -> None:
    print("APP_SECRET_KEY=" + secrets.token_hex(32))
    print("JWT_SECRET_KEY=" + secrets.token_hex(32))
    print(
        "FIELD_ENCRYPTION_KEY="
        + base64.urlsafe_b64encode(os.urandom(32)).decode("ascii")
    )


def cmd_hash_password() -> None:
    pwd = getpass.getpass("Enter password (min 8 chars): ")
    confirm = getpass.getpass("Confirm password: ")
    if pwd != confirm:
        raise SystemExit("Passwords do not match.")
    print(hash_password(pwd))


def cmd_create_admin(username: str, display_name: str, password: str | None) -> None:
    pwd = password or getpass.getpass("Enter admin password (min 8 chars): ")
    if not password:
        confirm = getpass.getpass("Confirm admin password: ")
        if pwd != confirm:
            raise SystemExit("Passwords do not match.")

    app = create_app()
    session_factory = app.extensions["db_session_factory"]
    if session_factory is None:
        raise SystemExit("DATABASE_URL is not configured.")

    with session_factory() as db:
        existing = db.execute(
            select(AdminUser).where(AdminUser.username == username.strip().lower())
        ).scalar_one_or_none()
        if existing is not None:
            raise SystemExit(f"Admin username '{username}' already exists.")

        admin = AdminUser(
            admin_id=new_id("adm"),
            username=username.strip().lower(),
            display_name=display_name.strip() or username.strip(),
            password_hash=hash_password(pwd),
            is_active=True,
            created_at=utcnow(),
        )
        db.add(admin)
        db.commit()
        print(f"Created admin user '{admin.username}' ({admin.admin_id}).")


def cmd_init_db() -> None:
    app = create_app()
    init_schema(app)
    print("Database tables verified/created.")


def main() -> None:
    parser = argparse.ArgumentParser(prog="funcol_api.cli")
    sub = parser.add_subparsers(dest="command", required=True)

    sub.add_parser("generate-secrets", help="Generate random secrets for .env")
    sub.add_parser("hash-password", help="Hash a password for ADMIN_PASSWORD_HASH")
    sub.add_parser("init-db", help="Create missing tables (non-destructive)")

    p_admin = sub.add_parser("create-admin", help="Create an admin user in DB")
    p_admin.add_argument("--username", required=True)
    p_admin.add_argument("--display-name", default="FunCol Admin")
    p_admin.add_argument("--password", default=None)

    args = parser.parse_args()
    if args.command == "generate-secrets":
        cmd_generate_secrets()
    elif args.command == "hash-password":
        cmd_hash_password()
    elif args.command == "init-db":
        cmd_init_db()
    elif args.command == "create-admin":
        cmd_create_admin(args.username, args.display_name, args.password)


if __name__ == "__main__":
    main()

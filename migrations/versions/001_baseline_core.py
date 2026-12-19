"""001 baseline core schema from Backend/database/001_core.sql.

Revision ID: 001_baseline_core
Revises:
Create Date: 2026-12-18
"""
from __future__ import annotations

from pathlib import Path

from alembic import op
from sqlalchemy import inspect, text

revision = "001_baseline_core"
down_revision = None
branch_labels = None
depends_on = None


def _split_sql(sql_text: str) -> list[str]:
    statements: list[str] = []
    buff: list[str] = []
    for raw_line in sql_text.splitlines():
        line = raw_line.strip()
        if not line or line.startswith("--"):
            continue
        buff.append(raw_line)
        if line.endswith(";"):
            statements.append("\n".join(buff).rstrip(";").strip())
            buff = []
    if buff:
        statements.append("\n".join(buff).rstrip(";").strip())
    return [s for s in statements if s]


def upgrade() -> None:
    bind = op.get_bind()
    inspector = inspect(bind)
    if "customers" in inspector.get_table_names():
        # Core schema was already applied directly via database/001_core.sql
        return

    sql_path = Path(__file__).resolve().parents[2] / "database" / "001_core.sql"
    sql_text = sql_path.read_text(encoding="utf-8")
    dialect = bind.dialect.name
    for stmt in _split_sql(sql_text):
        cleaned = stmt
        if dialect == "sqlite":
            cleaned = cleaned.replace(
                " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin", ""
            )
            cleaned = cleaned.replace("DATETIME(6)", "DATETIME")
            cleaned = cleaned.replace("MEDIUMTEXT", "TEXT")
        bind.execute(text(cleaned))


def downgrade() -> None:
    # Forward-only production migration to prevent accidental customer data loss.
    pass

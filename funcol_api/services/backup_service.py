"""Encrypted .funcolbak event backup upload, listing, and download with path-traversal confinement."""
from __future__ import annotations

import hashlib
import re
from pathlib import Path
from typing import Any

from flask import current_app
from sqlalchemy import select
from sqlalchemy.orm import Session

from ..errors import ApiError
from ..models import AuditEntry, Customer, Event, EventBackup
from ..security import new_id, utcnow

_SAFE_FILENAME_RE = re.compile(r"[^A-Za-z0-9._\-]+")


def serialize_backup(b: EventBackup) -> dict[str, Any]:
    return {
        "backup_id": b.backup_id,
        "event_id": b.event_id,
        "filename": b.filename,
        "sha256_hex": b.sha256_hex,
        "size_bytes": int(b.size_bytes),
        "report_version": int(b.report_version),
        "uploaded_at": b.uploaded_at.isoformat() + "Z",
    }


def _safe_resolve_under_storage(rel_key: str) -> Path:
    root = Path(current_app.config["STORAGE_ROOT"]).resolve()
    target = (root / rel_key).resolve()
    try:
        target.relative_to(root)
    except ValueError as exc:
        raise ApiError("INVALID_STORAGE_PATH", "Unsafe backup storage path.", status_code=400) from exc
    return target


def upload_event_backup(
    db: Session,
    event: Event,
    customer: Customer,
    raw_bytes: bytes,
    raw_filename: str | None = None,
) -> dict[str, Any]:
    if event.customer_id != customer.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can upload encrypted backups.", status_code=403)
    if not raw_bytes or len(raw_bytes) < 16:
        raise ApiError("EMPTY_BACKUP", "Backup file is empty or invalid.", status_code=400)

    clean_name = _SAFE_FILENAME_RE.sub("_", (raw_filename or "backup.funcolbak").strip())[:140]
    if not clean_name.endswith(".funcolbak"):
        clean_name = f"{clean_name}.funcolbak"

    backup_id = new_id("bak")
    rel_key = f"backups/{customer.customer_id}/{event.event_id}/{backup_id}.funcolbak"
    dest = _safe_resolve_under_storage(rel_key)
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(raw_bytes)

    digest = hashlib.sha256(raw_bytes).hexdigest()
    now = utcnow()
    rec = EventBackup(
        backup_id=backup_id,
        event_id=event.event_id,
        customer_id=customer.customer_id,
        filename=clean_name,
        storage_key=rel_key,
        sha256_hex=digest,
        size_bytes=len(raw_bytes),
        report_version=int(event.report_version),
        uploaded_at=now,
    )
    db.add(rec)
    db.add(
        AuditEntry(
            event_id=event.event_id,
            audit_id=new_id("aud"),
            actor_id=customer.customer_id,
            action_code="BACKUP_UPLOADED",
            record_id=backup_id,
            reason=f"SHA256 {digest[:12]} ({len(raw_bytes)} bytes)",
            recorded_at=now,
        )
    )
    db.commit()
    return serialize_backup(rec)


def list_event_backups(db: Session, event: Event, customer: Customer) -> list[dict[str, Any]]:
    if event.customer_id != customer.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can list backups.", status_code=403)
    items = db.execute(
        select(EventBackup)
        .where(EventBackup.event_id == event.event_id)
        .order_by(EventBackup.uploaded_at.desc())
    ).scalars().all()
    return [serialize_backup(b) for b in items]


def load_event_backup_file(
    db: Session, event: Event, customer: Customer, backup_id: str
) -> tuple[EventBackup, Path]:
    if event.customer_id != customer.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can download backups.", status_code=403)
    rec = db.get(EventBackup, backup_id)
    if rec is None or rec.event_id != event.event_id or rec.customer_id != customer.customer_id:
        raise ApiError("BACKUP_NOT_FOUND", "Backup not found.", status_code=404)
    path = _safe_resolve_under_storage(rec.storage_key)
    if not path.is_file():
        raise ApiError("BACKUP_FILE_MISSING", "Stored backup file is missing.", status_code=404)
    return rec, path

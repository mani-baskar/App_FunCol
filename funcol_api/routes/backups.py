"""Owner-only encrypted .funcolbak event backup upload, listing, and download."""
from __future__ import annotations

from flask import Blueprint, g, jsonify, request, send_file

from ..app import get_db
from ..errors import ApiError
from ..services.auth_service import require_auth
from ..services.backup_service import (
    list_event_backups,
    load_event_backup_file,
    upload_event_backup,
)
from ..services.event_service import resolve_event_access

backups_bp = Blueprint("backups", __name__)


@backups_bp.post("/events/<event_id>/backups")
@require_auth
def post_upload_backup(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    if "file" in request.files:
        f = request.files["file"]
        raw_bytes = f.read()
        filename = f.filename or "backup.funcolbak"
    else:
        raw_bytes = request.get_data()
        filename = request.headers.get("X-Backup-Filename", "backup.funcolbak")
    if not raw_bytes:
        raise ApiError("EMPTY_BACKUP", "No backup content received.", status_code=400)
    meta = upload_event_backup(get_db(), ev, g.current_customer, raw_bytes, filename)
    return jsonify({"backup": meta}), 201


@backups_bp.get("/events/<event_id>/backups")
@require_auth
def get_list_backups(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    return jsonify({"backups": list_event_backups(get_db(), ev, g.current_customer)}), 200


@backups_bp.get("/events/<event_id>/backups/<backup_id>")
@require_auth
def get_download_backup(event_id: str, backup_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    rec, path = load_event_backup_file(get_db(), ev, g.current_customer, backup_id)
    return send_file(
        path,
        mimetype="application/octet-stream",
        as_attachment=True,
        download_name=rec.filename,
    )

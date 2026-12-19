"""Cloud sync push/pull, quarantine review, accounting summary, and audit history endpoints."""
from __future__ import annotations

from flask import Blueprint, g, jsonify, request
from sqlalchemy import select

from ..app import get_db
from ..errors import ApiError
from ..models import AuditEntry
from ..services.accounting_service import compute_event_accounting
from ..services.auth_service import require_auth
from ..services.event_service import resolve_event_access
from ..services.sync_service import (
    pull_operations,
    push_operations,
    review_quarantined_operation,
)

sync_bp = Blueprint("sync", __name__)


def _json_body() -> dict:
    return request.get_json(silent=True) or {}


@sync_bp.post("/events/<event_id>/sync/push")
@require_auth
def post_sync_push(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    body = _json_body()
    device_id = body.get("device_id") or g.current_device_id
    ops = body.get("operations") or []
    result = push_operations(get_db(), ev, g.current_customer, device_id, ops)
    status_code = 409 if result["has_conflict"] else 200
    return jsonify(result), status_code


@sync_bp.get("/events/<event_id>/sync/pull")
@require_auth
def get_sync_pull(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    after_seq = int(request.args.get("after_seq", 0))
    limit = int(request.args.get("limit", 200))
    device_id = request.args.get("device_id") or g.current_device_id
    result = pull_operations(
        get_db(), ev, g.current_customer, device_id, after_seq=after_seq, limit=limit
    )
    return jsonify(result), 200


@sync_bp.post("/events/<event_id>/sync/quarantine/<op_id>/decision")
@require_auth
def post_quarantine_decision(event_id: str, op_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    body = _json_body()
    decision = str(body.get("decision") or "").strip().upper()
    if decision not in {"ACCEPT", "APPROVE", "REJECT"}:
        raise ApiError("INVALID_DECISION", "decision must be ACCEPT or REJECT.", status_code=400)
    result = review_quarantined_operation(
        get_db(),
        ev,
        g.current_customer,
        op_id=op_id,
        approve=(decision in {"ACCEPT", "APPROVE"}),
        reason=body.get("reason"),
    )
    return jsonify({"operation": result}), 200


@sync_bp.get("/events/<event_id>/summary")
@require_auth
def get_event_summary(event_id: str):
    ev, grant, is_owner = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    # Strict counter privacy: Counter Joiners cannot view full event financial summary
    if not is_owner and (grant is None or grant.role_code == "COUNTER_JOINER" or grant.status != "ACTIVE"):
        raise ApiError(
            "FORBIDDEN",
            "Counter devices cannot access full event financial summaries.",
            status_code=403,
        )
    summary = compute_event_accounting(get_db(), ev)
    return jsonify({"summary": summary}), 200


@sync_bp.get("/events/<event_id>/audit")
@require_auth
def get_event_audit(event_id: str):
    ev, _, is_owner = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    if not is_owner:
        raise ApiError("FORBIDDEN", "Only the event owner can read the event audit trail.", status_code=403)
    entries = (
        get_db()
        .execute(
            select(AuditEntry)
            .where(AuditEntry.event_id == ev.event_id)
            .order_by(AuditEntry.recorded_at.desc())
            .limit(200)
        )
        .scalars()
        .all()
    )
    return (
        jsonify(
            {
                "audit_entries": [
                    {
                        "audit_id": a.audit_id,
                        "actor_id": a.actor_id,
                        "action_code": a.action_code,
                        "record_id": a.record_id,
                        "reason": a.reason,
                        "recorded_at": a.recorded_at.isoformat() + "Z",
                    }
                    for a in entries
                ]
            }
        ),
        200,
    )

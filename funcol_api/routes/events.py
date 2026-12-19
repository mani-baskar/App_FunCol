"""Event creation, listing, update, and lifecycle transition endpoints (/api/v1/events/...)."""
from __future__ import annotations

from flask import Blueprint, g, jsonify, request

from ..app import get_db
from ..services.auth_service import require_auth
from ..services.event_service import (
    create_event_from_activation,
    list_customer_events,
    resolve_event_access,
    serialize_event,
    transition_event_state,
    update_event_details,
)

events_bp = Blueprint("events", __name__)


def _json_body() -> dict:
    return request.get_json(silent=True) or {}


@events_bp.post("")
@require_auth
def post_create_event():
    body = _json_body()
    device_id = body.get("device_id") or g.current_device_id
    ev = create_event_from_activation(get_db(), g.current_customer, device_id, body)
    return jsonify({"event": ev}), 201


@events_bp.get("")
@require_auth
def get_events():
    events = list_customer_events(
        get_db(), g.current_customer.customer_id, g.current_device_id
    )
    return jsonify({"events": events}), 200


@events_bp.get("/<event_id>")
@require_auth
def get_event_detail(event_id: str):
    ev, grant, is_owner = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    role = "OWNER" if is_owner else (grant.role_code if grant else None)
    station = grant.station if grant else ("A" if is_owner else None)
    return jsonify({"event": serialize_event(ev, role_code=role, station=station)}), 200


@events_bp.patch("/<event_id>")
@require_auth
def patch_event(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    updated = update_event_details(get_db(), ev, g.current_customer, _json_body())
    return jsonify({"event": updated}), 200


@events_bp.post("/<event_id>/freeze")
@require_auth
def post_freeze(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    updated = transition_event_state(
        get_db(), ev, g.current_customer, "FROZEN", _json_body().get("reason")
    )
    return jsonify({"event": updated}), 200


@events_bp.post("/<event_id>/unfreeze")
@require_auth
def post_unfreeze(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    updated = transition_event_state(
        get_db(), ev, g.current_customer, "OPEN", _json_body().get("reason")
    )
    return jsonify({"event": updated}), 200


@events_bp.post("/<event_id>/close")
@require_auth
def post_close(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    updated = transition_event_state(
        get_db(), ev, g.current_customer, "CLOSED", _json_body().get("reason")
    )
    return jsonify({"event": updated}), 200


@events_bp.post("/<event_id>/reopen")
@require_auth
def post_reopen(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    updated = transition_event_state(
        get_db(), ev, g.current_customer, "OPEN", _json_body().get("reason")
    )
    return jsonify({"event": updated}), 200

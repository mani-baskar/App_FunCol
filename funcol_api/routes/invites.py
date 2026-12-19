"""Event lookup, single-use free invites, member listing, approval, rejection, and revocation."""
from __future__ import annotations

from flask import Blueprint, g, jsonify, request

from ..app import get_db
from ..services.auth_service import require_auth
from ..services.event_service import resolve_event_access
from ..services.invite_service import (
    approve_member,
    create_invite,
    list_event_members,
    lookup_event_by_public_code,
    redeem_invite,
    reject_member,
    revoke_member,
)

invites_bp = Blueprint("invites", __name__)


def _json_body() -> dict:
    return request.get_json(silent=True) or {}


@invites_bp.get("/events/lookup/<public_code>")
@require_auth
def get_lookup_event(public_code: str):
    return jsonify({"event": lookup_event_by_public_code(get_db(), public_code)}), 200


@invites_bp.post("/events/<event_id>/invites")
@require_auth
def post_create_invite(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    body = _json_body()
    invite = create_invite(
        get_db(),
        event=ev,
        actor=g.current_customer,
        role_code=body.get("role_code", "COUNTER_JOINER"),
        station=body.get("station"),
        ttl_hours=body.get("ttl_hours", 24),
    )
    return jsonify({"invite": invite}), 201


@invites_bp.post("/invites/redeem")
@require_auth
def post_redeem_invite():
    body = _json_body()
    device_id = body.get("device_id") or g.current_device_id
    result = redeem_invite(
        get_db(),
        customer=g.current_customer,
        device_id=device_id,
        public_code=body.get("public_code"),
        invite_token=body.get("invite_token") or body.get("token"),
        display_name=body.get("display_name"),
    )
    return jsonify(result), 201


@invites_bp.get("/events/<event_id>/members")
@require_auth
def get_members(event_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    return jsonify({"members": list_event_members(get_db(), ev, g.current_customer)}), 200


@invites_bp.post("/events/<event_id>/members/<target_device_id>/approve")
@require_auth
def post_approve_member(event_id: str, target_device_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    body = _json_body()
    grant = approve_member(
        get_db(), ev, g.current_customer, target_device_id, body.get("station")
    )
    return jsonify({"member": grant}), 200


@invites_bp.post("/events/<event_id>/members/<target_device_id>/reject")
@require_auth
def post_reject_member(event_id: str, target_device_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    body = _json_body()
    grant = reject_member(
        get_db(), ev, g.current_customer, target_device_id, body.get("reason")
    )
    return jsonify({"member": grant}), 200


@invites_bp.post("/events/<event_id>/members/<target_device_id>/revoke")
@require_auth
def post_revoke_member(event_id: str, target_device_id: str):
    ev, _, _ = resolve_event_access(
        get_db(), event_id, g.current_customer.customer_id, g.current_device_id
    )
    body = _json_body()
    grant = revoke_member(
        get_db(), ev, g.current_customer, target_device_id, body.get("reason")
    )
    return jsonify({"member": grant}), 200

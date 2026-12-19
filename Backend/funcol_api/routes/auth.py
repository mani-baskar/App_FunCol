"""Auth, customer profile, account recovery, and device endpoints (/api/v1/auth/...)."""
from __future__ import annotations

from flask import Blueprint, g, jsonify, request

from ..app import get_db
from ..services.auth_service import (
    change_password,
    list_customer_devices,
    login_customer,
    logout_session,
    regenerate_recovery_codes,
    register_customer,
    register_device,
    require_auth,
    reset_password_with_recovery,
    revoke_customer_device,
    serialize_customer,
    update_profile,
    refresh_customer_session,
)

auth_bp = Blueprint("auth", __name__)


def _json_body() -> dict:
    return request.get_json(silent=True) or {}


@auth_bp.post("/register")
def register():
    result = register_customer(get_db(), _json_body())
    return jsonify(result), 201


@auth_bp.post("/login")
def login():
    result = login_customer(get_db(), _json_body())
    return jsonify(result), 200


@auth_bp.post("/refresh")
def refresh():
    body = _json_body()
    result = refresh_customer_session(get_db(), body.get("refresh_token"))
    return jsonify(result), 200


@auth_bp.post("/logout")
@require_auth
def logout():
    logout_session(get_db(), g.current_session.session_id)
    return jsonify({"status": "logged_out"}), 200


@auth_bp.get("/me")
@require_auth
def get_me():
    return jsonify({"customer": serialize_customer(g.current_customer)}), 200


@auth_bp.patch("/me")
@require_auth
def patch_me():
    updated = update_profile(get_db(), g.current_customer, _json_body())
    return jsonify({"customer": updated}), 200


@auth_bp.post("/change-password")
@require_auth
def post_change_password():
    body = _json_body()
    change_password(
        get_db(),
        g.current_customer,
        body.get("current_password"),
        body.get("new_password"),
        keep_session_id=g.current_session.session_id,
    )
    return jsonify({"status": "password_updated"}), 200


@auth_bp.post("/recovery-codes/regenerate")
@require_auth
def post_regenerate_recovery():
    body = _json_body()
    codes = regenerate_recovery_codes(
        get_db(), g.current_customer, body.get("current_password")
    )
    return (
        jsonify(
            {
                "recovery_codes": codes,
                "recovery_notice": "Previous recovery codes have been invalidated. Store these safely.",
            }
        ),
        200,
    )


@auth_bp.post("/recovery/reset-password")
def post_recovery_reset():
    body = _json_body()
    result = reset_password_with_recovery(
        get_db(),
        body.get("identifier") or body.get("phone") or body.get("mobile") or body.get("email"),
        body.get("recovery_code") or body.get("token"),
        body.get("new_password"),
    )
    return jsonify(result), 200


@auth_bp.post("/devices/register")
@require_auth
def post_register_device():
    dev = register_device(get_db(), g.current_customer, _json_body())
    return jsonify({"device": dev}), 200


@auth_bp.get("/devices")
@require_auth
def get_devices():
    return jsonify({"devices": list_customer_devices(get_db(), g.current_customer.customer_id)}), 200


@auth_bp.post("/devices/<device_id>/revoke")
@require_auth
def post_revoke_device(device_id: str):
    dev = revoke_customer_device(get_db(), g.current_customer.customer_id, device_id)
    return jsonify({"device": dev}), 200

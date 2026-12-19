"""Pricing quote, promo evaluation, event orders, verification, webhooks, and resumable activations."""
from __future__ import annotations

from flask import Blueprint, g, jsonify, request

from ..app import get_db
from ..services.auth_service import require_auth
from ..services.payment_service import (
    compute_pricing_quote,
    create_event_order,
    list_resumable_activations,
    process_razorpay_webhook,
    verify_order_payment,
)

orders_bp = Blueprint("orders", __name__)


def _json_body() -> dict:
    return request.get_json(silent=True) or {}


@orders_bp.get("/pricing")
@require_auth
def get_pricing():
    profile = request.args.get("profile") or g.current_customer.profile
    promo_code = request.args.get("promo_code")
    quote = compute_pricing_quote(get_db(), profile, promo_code)
    return jsonify({"pricing": quote}), 200


@orders_bp.post("/event-orders")
@require_auth
def post_create_order():
    body = _json_body()
    profile = body.get("profile") or g.current_customer.profile
    result = create_event_order(
        get_db(),
        customer_id=g.current_customer.customer_id,
        raw_profile=profile,
        request_id=body.get("request_id"),
        promo_code_raw=body.get("promo_code"),
        requested_mode=body.get("payment_mode"),
    )
    status = 200 if result["idempotent_replay"] else 201
    return jsonify(result), status


@orders_bp.post("/event-orders/<order_id>/verify")
@require_auth
def post_verify_order(order_id: str):
    body = _json_body()
    result = verify_order_payment(
        get_db(),
        customer_id=g.current_customer.customer_id,
        order_id=order_id,
        provider_payment_id=body.get("provider_payment_id") or body.get("transaction_ref"),
        provider_signature=body.get("provider_signature"),
        provider_order_id=body.get("provider_order_id"),
    )
    return jsonify(result), 200


@orders_bp.get("/event-activations/resumable")
@require_auth
def get_resumable_activations():
    items = list_resumable_activations(get_db(), g.current_customer.customer_id)
    return jsonify({"activations": items}), 200


@orders_bp.post("/webhooks/razorpay")
def post_razorpay_webhook():
    raw_body = request.get_data()
    sig = request.headers.get("X-Razorpay-Signature")
    result = process_razorpay_webhook(get_db(), raw_body, sig)
    return jsonify(result), 200

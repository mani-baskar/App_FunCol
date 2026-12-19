"""Phase 2 tests: Mobile auth, optional email, account recovery, dynamic pricing, promos, Razorpay disabled by default, 1-activation-1-event, free reopen."""
from __future__ import annotations

from datetime import timedelta

from funcol_api.models import PricingConfig, PromoCode
from funcol_api.security import utcnow


def _register(client, phone="9876543210", name="Karthik", profile="FAMILY", email=None, device_id="dev_1"):
    payload = {
        "phone": phone,
        "display_name": name,
        "password": "Password123!",
        "profile": profile,
        "device_id": device_id,
        "device_name": "Pixel Test",
    }
    if email is not None:
        payload["email"] = email
    return client.post("/api/v1/auth/register", json=payload)


def _auth_header(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


def test_mobile_registration_optional_email_login_refresh_and_recovery(client):
    # Register WITHOUT email (simple mobile + display_name + password)
    res = _register(client, phone="9876543210", name="Muthu Family", profile="FAMILY")
    assert res.status_code == 201
    body = res.get_json()
    assert body["customer"]["phone_e164"] == "+919876543210"
    assert body["customer"]["email"] is None
    assert len(body["recovery_codes"]) == 8
    first_code = body["recovery_codes"][0]
    access = body["tokens"]["access_token"]
    refresh = body["tokens"]["refresh_token"]

    # Fetch profile
    me = client.get("/api/v1/auth/me", headers=_auth_header(access))
    assert me.status_code == 200
    assert me.get_json()["customer"]["display_name"] == "Muthu Family"

    # Refresh token rotates cleanly and invalidates old refresh token
    ref = client.post("/api/v1/auth/refresh", json={"refresh_token": refresh})
    assert ref.status_code == 200
    new_refresh = ref.get_json()["tokens"]["refresh_token"]
    assert new_refresh != refresh
    replay_old = client.post("/api/v1/auth/refresh", json={"refresh_token": refresh})
    assert replay_old.status_code == 401

    # Reset password using one-time recovery code
    rst = client.post(
        "/api/v1/auth/recovery/reset-password",
        json={
            "phone": "9876543210",
            "recovery_code": first_code,
            "new_password": "NewStrongPassword9!",
        },
    )
    assert rst.status_code == 200
    assert rst.get_json()["remaining_recovery_codes"] == 7

    # Same recovery code cannot be reused
    rst_again = client.post(
        "/api/v1/auth/recovery/reset-password",
        json={
            "phone": "9876543210",
            "recovery_code": first_code,
            "new_password": "AnotherPassword9!",
        },
    )
    assert rst_again.status_code == 400

    # Previous refresh token is revoked after password reset
    post_rst_ref = client.post("/api/v1/auth/refresh", json={"refresh_token": new_refresh})
    assert post_rst_ref.status_code == 401

    # Login succeeds with new password
    login_res = client.post(
        "/api/v1/auth/login",
        json={"phone": "9876543210", "password": "NewStrongPassword9!", "device_id": "dev_1"},
    )
    assert login_res.status_code == 200


def test_pricing_unset_blocks_checkout_and_razorpay_disabled_by_default(client, db_session):
    reg = _register(client, phone="9876500001", profile="FAMILY")
    token = reg.get_json()["tokens"]["access_token"]

    # Pricing not yet configured -> checkout blocked cleanly
    q0 = client.get("/api/v1/pricing?profile=FAMILY", headers=_auth_header(token))
    assert q0.status_code == 200
    assert q0.get_json()["pricing"]["configured"] is False
    assert q0.get_json()["pricing"]["razorpay_enabled"] is False

    ord_unset = client.post(
        "/api/v1/event-orders",
        headers=_auth_header(token),
        json={"profile": "FAMILY", "request_id": "req_unset_1"},
    )
    assert ord_unset.status_code == 503
    assert ord_unset.get_json()["error"]["code"] == "PRICING_NOT_CONFIGURED"

    # Configure pricing in DB (no hardcoded amounts)
    db_session.add(
        PricingConfig(
            profile="FAMILY",
            fee_paise=49900,
            is_active=True,
            free_activation_enabled=False,
            currency="INR",
            updated_at=utcnow(),
        )
    )
    db_session.commit()

    # LIVE checkout blocked because Razorpay is disabled by default
    ord_live = client.post(
        "/api/v1/event-orders",
        headers=_auth_header(token),
        json={"profile": "FAMILY", "request_id": "req_live_1", "payment_mode": "LIVE"},
    )
    assert ord_live.status_code == 503
    assert ord_live.get_json()["error"]["code"] == "PAYMENT_GATEWAY_DISABLED"


def test_promo_pricing_free_code_and_strict_one_activation_one_event_plus_free_reopen(
    client, db_session
):
    now = utcnow()
    db_session.add(
        PricingConfig(
            profile="FAMILY",
            fee_paise=49900,
            promo_fee_paise=29900,
            promo_label="Pongal Offer",
            promo_starts_at=now - timedelta(days=1),
            promo_ends_at=now + timedelta(days=5),
            free_activation_enabled=False,
            is_active=True,
            currency="INR",
            updated_at=now,
        )
    )
    db_session.add(
        PromoCode(
            code="LAUNCHFREE",
            profile_scope="ALL",
            discount_type="FREE",
            discount_value=0,
            max_redemptions=10,
            redemption_count=0,
            is_active=True,
            created_at=now,
        )
    )
    db_session.commit()

    reg = _register(client, phone="9876500002", profile="FAMILY", device_id="dev_owner_a")
    token = reg.get_json()["tokens"]["access_token"]

    # Quote without promo code picks up active promotional window (₹299)
    q_promo = client.get("/api/v1/pricing?profile=FAMILY", headers=_auth_header(token))
    assert q_promo.status_code == 200
    assert q_promo.get_json()["pricing"]["payable_paise"] == 29900
    assert q_promo.get_json()["pricing"]["promo_label"] == "Pongal Offer"

    # Quote with 100% free promo code -> payable_paise == 0
    q_free = client.get(
        "/api/v1/pricing?profile=FAMILY&promo_code=LAUNCHFREE",
        headers=_auth_header(token),
    )
    assert q_free.status_code == 200
    assert q_free.get_json()["pricing"]["payable_paise"] == 0
    assert q_free.get_json()["pricing"]["free_activation_available"] is True

    # Creating order with LAUNCHFREE auto-activates cleanly (idempotent on request_id)
    ord_res = client.post(
        "/api/v1/event-orders",
        headers=_auth_header(token),
        json={"profile": "FAMILY", "request_id": "req_free_1", "promo_code": "LAUNCHFREE"},
    )
    assert ord_res.status_code == 201
    order_id = ord_res.get_json()["order"]["order_id"]
    assert ord_res.get_json()["order"]["status"] == "PAID"
    assert ord_res.get_json()["order"]["activation"]["activation_type"] == "PROMO_FREE"

    # Idempotent replay returns exact same order
    ord_replay = client.post(
        "/api/v1/event-orders",
        headers=_auth_header(token),
        json={"profile": "FAMILY", "request_id": "req_free_1", "promo_code": "LAUNCHFREE"},
    )
    assert ord_replay.status_code == 200
    assert ord_replay.get_json()["order"]["order_id"] == order_id

    # Appears in resumable activations before event creation
    resumable = client.get("/api/v1/event-activations/resumable", headers=_auth_header(token))
    assert resumable.status_code == 200
    assert len(resumable.get_json()["activations"]) == 1

    # Create Event 1 using this verified activation
    ev1 = client.post(
        "/api/v1/events",
        headers=_auth_header(token),
        json={
            "order_id": order_id,
            "title": "Anbu & Priya Wedding",
            "event_date": "2026-12-25",
            "venue": "Madurai Mahal",
            "budget_paise": 50000000,
        },
    )
    assert ev1.status_code == 201
    event_id = ev1.get_json()["event"]["event_id"]
    assert ev1.get_json()["event"]["report_version"] == 1

    # Resumable list is now empty
    resumable2 = client.get("/api/v1/event-activations/resumable", headers=_auth_header(token))
    assert len(resumable2.get_json()["activations"]) == 0

    # Attempting to reuse the SAME activation for a second event MUST fail with 409
    ev2 = client.post(
        "/api/v1/events",
        headers=_auth_header(token),
        json={
            "order_id": order_id,
            "title": "Second Event Attempt",
            "event_date": "2026-12-26",
        },
    )
    assert ev2.status_code == 409
    assert ev2.get_json()["error"]["code"] == "ACTIVATION_ALREADY_USED"

    # Close event and Free Reopen (requires reason, increments report_version, ₹0)
    cl = client.post(f"/api/v1/events/{event_id}/close", headers=_auth_header(token), json={})
    assert cl.status_code == 200
    assert cl.get_json()["event"]["state"] == "CLOSED"

    reopen_no_reason = client.post(
        f"/api/v1/events/{event_id}/reopen", headers=_auth_header(token), json={}
    )
    assert reopen_no_reason.status_code == 400

    reopen_ok = client.post(
        f"/api/v1/events/{event_id}/reopen",
        headers=_auth_header(token),
        json={"reason": "Late relative moi entry"},
    )
    assert reopen_ok.status_code == 200
    assert reopen_ok.get_json()["event"]["state"] == "OPEN"
    assert reopen_ok.get_json()["event"]["report_version"] == 2


def test_sandbox_test_order_and_idempotent_verification(client, db_session):
    db_session.add(
        PricingConfig(
            profile="PLANNER",
            fee_paise=99900,
            is_active=True,
            free_activation_enabled=False,
            currency="INR",
            updated_at=utcnow(),
        )
    )
    db_session.commit()

    # MANAGER profile maps seamlessly to PLANNER
    reg = _register(client, phone="9876500003", profile="MANAGER", device_id="dev_mgr_1")
    assert reg.status_code == 201
    assert reg.get_json()["customer"]["profile"] == "PLANNER"
    token = reg.get_json()["tokens"]["access_token"]

    ord_res = client.post(
        "/api/v1/event-orders",
        headers=_auth_header(token),
        json={"profile": "MANAGER", "request_id": "req_test_1", "payment_mode": "TEST"},
    )
    assert ord_res.status_code == 201
    order_id = ord_res.get_json()["order"]["order_id"]
    assert ord_res.get_json()["order"]["payment_mode"] == "TEST"

    # Repeated verify callback with same tx ref is idempotent
    v1 = client.post(
        f"/api/v1/event-orders/{order_id}/verify",
        headers=_auth_header(token),
        json={"provider_payment_id": "test_pay_12345"},
    )
    assert v1.status_code == 200
    assert v1.get_json()["idempotent_replay"] is False
    assert v1.get_json()["order"]["activation"]["payment_mode"] == "TEST"

    v2 = client.post(
        f"/api/v1/event-orders/{order_id}/verify",
        headers=_auth_header(token),
        json={"provider_payment_id": "test_pay_12345"},
    )
    assert v2.status_code == 200
    assert v2.get_json()["idempotent_replay"] is True

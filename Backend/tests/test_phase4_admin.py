"""Phase 4 tests: Admin first-run setup & lockout, CSRF protection, manual offline/complimentary activations, pricing & promo codes, suspend/reactivate, admin recovery token, revenue isolation, and customer privacy boundary."""
from __future__ import annotations

import re

from sqlalchemy import select

from funcol_api.models import AdminAuditLog, EventActivation, EventOrder
from funcol_api.security import utcnow


def _extract_csrf(html: str) -> str:
    m = re.search(r'name="csrf_token"\s+value="([^"]+)"', html)
    assert m, "CSRF token missing from admin form HTML"
    return m.group(1)


def test_admin_first_run_setup_csrf_manual_activation_revenue_and_privacy(client, db_session):
    # 1. Unauthenticated /admin/ redirects to /admin/setup before first admin exists
    r0 = client.get("/admin/")
    assert r0.status_code == 302
    assert "/admin/setup" in r0.headers["Location"]

    setup_get = client.get("/admin/setup")
    assert setup_get.status_code == 200
    csrf = _extract_csrf(setup_get.get_data(as_text=True))

    # Missing CSRF rejected with 403
    bad_csrf = client.post(
        "/admin/setup",
        data={
            "username": "owner",
            "display_name": "FunCol Owner",
            "password": "AdminPassword123!",
            "confirm_password": "AdminPassword123!",
        },
    )
    assert bad_csrf.status_code == 403

    # Create first admin cleanly
    setup_post = client.post(
        "/admin/setup",
        data={
            "csrf_token": csrf,
            "username": "owner",
            "display_name": "FunCol Owner",
            "password": "AdminPassword123!",
            "confirm_password": "AdminPassword123!",
        },
        follow_redirects=True,
    )
    assert setup_post.status_code == 200
    assert "Platform Overview" in setup_post.get_data(as_text=True)

    # Setup page is permanently locked now
    setup_again = client.get("/admin/setup")
    assert setup_again.status_code == 302
    assert "/admin/login" in setup_again.headers["Location"]

    # Refresh CSRF from dashboard
    dash_html = client.get("/admin/").get_data(as_text=True)
    csrf = _extract_csrf(dash_html)
    assert "Razorpay Live: DISABLED" in dash_html

    # 2. Configure Family & Planner pricing + promo code via Admin UI (zero code edits!)
    pr_res = client.post(
        "/admin/pricing",
        data={
            "csrf_token": csrf,
            "form_kind": "pricing",
            "profile": "FAMILY",
            "fee_inr": "499",
            "promo_fee_inr": "299",
            "promo_label": "Opening Offer",
            "is_active": "on",
        },
        follow_redirects=True,
    )
    assert pr_res.status_code == 200
    assert "Pricing configuration saved" in pr_res.get_data(as_text=True)

    promo_res = client.post(
        "/admin/pricing",
        data={
            "csrf_token": csrf,
            "form_kind": "promo",
            "code": "EARLYBIRD",
            "profile_scope": "ALL",
            "discount_type": "FREE",
            "discount_value": "0",
            "max_redemptions": "50",
            "notes": "First 50 customers",
            "is_active": "on",
        },
        follow_redirects=True,
    )
    assert promo_res.status_code == 200
    assert "EARLYBIRD" in promo_res.get_data(as_text=True)

    # 3. Register a customer and grant a MANUAL_OFFLINE ₹499 activation + COMPLIMENTARY ₹0 activation
    reg = client.post(
        "/api/v1/auth/register",
        json={
            "phone": "9876577777",
            "display_name": "Meenakshi Family",
            "password": "UserPass123!",
            "profile": "FAMILY",
            "device_id": "dev_meenakshi",
        },
    )
    assert reg.status_code == 201
    cust_id = reg.get_json()["customer"]["customer_id"]
    cust_token = reg.get_json()["tokens"]["access_token"]

    # Admin searches customer
    search_html = client.get("/admin/customers?q=Meenakshi").get_data(as_text=True)
    assert "Meenakshi Family" in search_html

    # Admin grants MANUAL_OFFLINE activation (₹499 UPI)
    m_off = client.post(
        f"/admin/customers/{cust_id}/manual-activation",
        data={
            "csrf_token": csrf,
            "profile": "FAMILY",
            "activation_type": "MANUAL_OFFLINE",
            "amount_inr": "499",
            "payment_ref": "UPI-UTR-998877",
            "reason": "Paid via GPay to founder account",
        },
        follow_redirects=True,
    )
    assert m_off.status_code == 200
    assert "Manual activation created" in m_off.get_data(as_text=True)

    # Admin grants COMPLIMENTARY activation (₹0)
    m_comp = client.post(
        f"/admin/customers/{cust_id}/manual-activation",
        data={
            "csrf_token": csrf,
            "profile": "FAMILY",
            "activation_type": "COMPLIMENTARY",
            "amount_inr": "999",  # forced to 0 for complimentary
            "reason": "Initial launch complimentary event",
        },
        follow_redirects=True,
    )
    assert m_comp.status_code == 200

    # Also add a TEST payment order to ensure TEST payments are excluded from LIVE revenue!
    t_ord = client.post(
        "/api/v1/event-orders",
        headers={"Authorization": f"Bearer {cust_token}", "X-Device-Id": "dev_meenakshi"},
        json={"profile": "FAMILY", "request_id": "req_t_1", "payment_mode": "TEST"},
    )
    t_oid = t_ord.get_json()["order"]["order_id"]
    client.post(
        f"/api/v1/event-orders/{t_oid}/verify",
        headers={"Authorization": f"Bearer {cust_token}", "X-Device-Id": "dev_meenakshi"},
        json={"provider_payment_id": "test_tx_exclude_me"},
    )

    # Customer sees resumable manual activations and creates an event with private gift data
    resumable = client.get(
        "/api/v1/event-activations/resumable",
        headers={"Authorization": f"Bearer {cust_token}"},
    ).get_json()["activations"]
    assert len(resumable) >= 2
    manual_order_id = next(
        a["order_id"] for a in resumable if a["activation"]["activation_type"] == "MANUAL_OFFLINE"
    )

    ev_res = client.post(
        "/api/v1/events",
        headers={"Authorization": f"Bearer {cust_token}", "X-Device-Id": "dev_meenakshi"},
        json={
            "order_id": manual_order_id,
            "title": "Secret Gift Wedding",
            "event_date": "2026-12-28",
        },
    )
    assert ev_res.status_code == 201
    ev_id = ev_res.get_json()["event"]["event_id"]

    # Customer records a private ₹2,50,000 gift from "Secret Uncle Rajagopal"
    client.post(
        f"/api/v1/events/{ev_id}/sync/push",
        headers={"Authorization": f"Bearer {cust_token}", "X-Device-Id": "dev_meenakshi"},
        json={
            "operations": [
                {
                    "op_id": "priv_op_1",
                    "op_type": "GIFT_CREATE",
                    "payload": {
                        "gift_id": "priv_g1",
                        "person": {
                            "person_id": "priv_p1",
                            "name": "Secret Uncle Rajagopal",
                            "phone": "9999988888",
                        },
                        "lines": [
                            {"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 25000000}
                        ],
                    },
                }
            ]
        },
    )

    # 4. Verify Dashboard Live Revenue == strictly ₹499.00 (excludes ₹2,50,000 customer gift, ₹0 complimentary, and TEST payment!)
    dash2 = client.get("/admin/").get_data(as_text=True)
    assert "₹499.00" in dash2
    assert "250,000" not in dash2
    assert "Secret Uncle Rajagopal" not in dash2

    # Verify Admin Events & Customer Detail NEVER leak private guest names or gift amounts
    events_html = client.get("/admin/events").get_data(as_text=True)
    assert "Secret Gift Wedding" in events_html
    assert "Secret Uncle Rajagopal" not in events_html
    assert "9999988888" not in events_html

    cust_html = client.get(f"/admin/customers/{cust_id}").get_data(as_text=True)
    assert "Secret Uncle Rajagopal" not in cust_html

    # 5. Admin issues one-time recovery token -> customer resets password cleanly
    rec_res = client.post(
        f"/admin/customers/{cust_id}/recovery-token",
        data={"csrf_token": csrf, "reason": "Verified customer identity on call"},
        follow_redirects=True,
    )
    rec_html = rec_res.get_data(as_text=True)
    m_tok = re.search(r"(REC-[A-Za-z0-9_\-]+)", rec_html)
    assert m_tok, "Admin recovery token not shown"
    admin_rec_token = m_tok.group(1)

    reset_res = client.post(
        "/api/v1/auth/recovery/reset-password",
        json={
            "phone": "9876577777",
            "recovery_code": admin_rec_token,
            "new_password": "RecoveredPassword99!",
        },
    )
    assert reset_res.status_code == 200

    # 6. Admin suspends customer -> customer login blocked immediately; then reactivates -> login works
    client.post(
        f"/admin/customers/{cust_id}/status",
        data={"csrf_token": csrf, "action": "suspend", "reason": "Chargeback review"},
        follow_redirects=True,
    )
    blocked_login = client.post(
        "/api/v1/auth/login",
        json={"phone": "9876577777", "password": "RecoveredPassword99!"},
    )
    assert blocked_login.status_code == 403

    client.post(
        f"/admin/customers/{cust_id}/status",
        data={"csrf_token": csrf, "action": "reactivate", "reason": "Resolved"},
        follow_redirects=True,
    )
    ok_login = client.post(
        "/api/v1/auth/login",
        json={"phone": "9876577777", "password": "RecoveredPassword99!"},
    )
    assert ok_login.status_code == 200

    # 7. Admin audit logs recorded every action cleanly
    audit_html = client.get("/admin/audit").get_data(as_text=True)
    assert "MANUAL_EVENT_ACTIVATION" in audit_html
    assert "PRICING_UPDATED" in audit_html
    assert "CUSTOMER_SUSPENDED" in audit_html
    assert "RECOVERY_TOKEN_ISSUED" in audit_html

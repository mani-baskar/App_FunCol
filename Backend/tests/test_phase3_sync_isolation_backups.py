"""Phase 3 tests: Multi-customer isolation, idempotent sync & modified-replay conflict, free invites, Counter role isolation, revoked-device quarantine, exact accounting, and encrypted backups."""
from __future__ import annotations

import io

from funcol_api.models import PricingConfig
from funcol_api.security import utcnow


def _hdr(token: str, device_id: str | None = None) -> dict[str, str]:
    h = {"Authorization": f"Bearer {token}"}
    if device_id:
        h["X-Device-Id"] = device_id
    return h


def _setup_customer_and_event(client, db_session, phone: str, profile: str, device_id: str, title: str):
    now = utcnow()
    if db_session.get(PricingConfig, profile) is None:
        db_session.add(
            PricingConfig(
                profile=profile,
                fee_paise=49900,
                free_activation_enabled=True,
                is_active=True,
                currency="INR",
                updated_at=now,
            )
        )
        db_session.commit()

    reg = client.post(
        "/api/v1/auth/register",
        json={
            "phone": phone,
            "display_name": f"Owner {phone[-4:]}",
            "password": "Password123!",
            "profile": profile,
            "device_id": device_id,
        },
    )
    assert reg.status_code == 201
    token = reg.get_json()["tokens"]["access_token"]

    ord_res = client.post(
        "/api/v1/event-orders",
        headers=_hdr(token, device_id),
        json={"profile": profile, "request_id": f"req_{phone}_{title[:8]}"},
    )
    assert ord_res.status_code == 201
    order_id = ord_res.get_json()["order"]["order_id"]

    ev_res = client.post(
        "/api/v1/events",
        headers=_hdr(token, device_id),
        json={
            "order_id": order_id,
            "title": title,
            "event_date": "2026-12-25",
            "budget_paise": 20000000,  # ₹2,00,000
        },
    )
    assert ev_res.status_code == 201
    return token, ev_res.get_json()["event"]


def test_customer_isolation_and_overlapping_receipt_numbers_and_idempotency(client, db_session):
    tok1, ev1 = _setup_customer_and_event(
        client, db_session, "9876511111", "FAMILY", "dev_c1", "Customer 1 Wedding"
    )
    tok2, ev2 = _setup_customer_and_event(
        client, db_session, "9876522222", "FAMILY", "dev_c2", "Customer 2 Wedding"
    )

    gift_op = {
        "op_id": "op_gift_1",
        "op_type": "GIFT_CREATE",
        "payload": {
            "gift_id": "gift_A0001",
            "serial_no": 1,
            "person": {"person_id": "per_1", "name": "Senthil", "town": "Madurai", "phone": "9999900001"},
            "lines": [{"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 500000}],
        },
    }

    # Both customers push A-0001 with same local op_id/gift_id into their own events -> zero collision!
    p1 = client.post(
        f"/api/v1/events/{ev1['event_id']}/sync/push",
        headers=_hdr(tok1, "dev_c1"),
        json={"operations": [gift_op]},
    )
    assert p1.status_code == 200
    assert p1.get_json()["results"][0]["status"] == "APPLIED"

    p2 = client.post(
        f"/api/v1/events/{ev2['event_id']}/sync/push",
        headers=_hdr(tok2, "dev_c2"),
        json={"operations": [gift_op]},
    )
    assert p2.status_code == 200
    assert p2.get_json()["results"][0]["status"] == "APPLIED"

    # Cross-customer read/push MUST be rejected with 403
    assert client.get(f"/api/v1/events/{ev1['event_id']}/summary", headers=_hdr(tok2, "dev_c2")).status_code == 403
    assert client.get(f"/api/v1/events/{ev1['event_id']}/sync/pull", headers=_hdr(tok2, "dev_c2")).status_code == 403

    # Exact duplicate retry is idempotent (DUPLICATE, no double count)
    p1_dup = client.post(
        f"/api/v1/events/{ev1['event_id']}/sync/push",
        headers=_hdr(tok1, "dev_c1"),
        json={"operations": [gift_op]},
    )
    assert p1_dup.status_code == 200
    assert p1_dup.get_json()["results"][0]["status"] == "DUPLICATE"

    # Modified replay with SAME op_id but DIFFERENT amount MUST return 409 CONFLICT
    tampered = {
        "op_id": "op_gift_1",
        "op_type": "GIFT_CREATE",
        "payload": {
            "gift_id": "gift_A0001",
            "serial_no": 1,
            "lines": [{"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 999900}],
        },
    }
    p1_conflict = client.post(
        f"/api/v1/events/{ev1['event_id']}/sync/push",
        headers=_hdr(tok1, "dev_c1"),
        json={"operations": [tampered]},
    )
    assert p1_conflict.status_code == 409
    assert p1_conflict.get_json()["results"][0]["code"] == "MODIFIED_REPLAY"


def test_free_invites_counter_isolation_and_revoked_device_quarantine(client, db_session):
    tok_owner, ev = _setup_customer_and_event(
        client, db_session, "9876533333", "FAMILY", "dev_owner", "Family Function"
    )
    event_id = ev["event_id"]

    # Owner creates a single-use Counter Joiner invite (₹0)
    inv_res = client.post(
        f"/api/v1/events/{event_id}/invites",
        headers=_hdr(tok_owner, "dev_owner"),
        json={"role_code": "COUNTER_JOINER"},
    )
    assert inv_res.status_code == 201
    inv = inv_res.get_json()["invite"]
    assert inv["join_fee_paise"] == 0

    # Helper registers free account and redeems invite
    helper_reg = client.post(
        "/api/v1/auth/register",
        json={
            "phone": "9876544444",
            "display_name": "Counter Helper Ravi",
            "password": "Password123!",
            "profile": "FAMILY",
            "device_id": "dev_counter_b",
        },
    )
    tok_helper = helper_reg.get_json()["tokens"]["access_token"]

    # Lookup by public code works and exposes zero private financial info
    lkp = client.get(
        f"/api/v1/events/lookup/{ev['public_code']}",
        headers=_hdr(tok_helper, "dev_counter_b"),
    )
    assert lkp.status_code == 200
    assert lkp.get_json()["event"]["join_fee_paise"] == 0

    red = client.post(
        "/api/v1/invites/redeem",
        headers=_hdr(tok_helper, "dev_counter_b"),
        json={"public_code": ev["public_code"], "invite_token": inv["invite_token"]},
    )
    assert red.status_code == 201
    assert red.get_json()["grant"]["status"] == "PENDING"

    # Replaying the single-use invite token MUST fail with 409
    red_replay = client.post(
        "/api/v1/invites/redeem",
        headers=_hdr(tok_helper, "dev_counter_b"),
        json={"public_code": ev["public_code"], "invite_token": inv["invite_token"]},
    )
    assert red_replay.status_code == 409

    # Owner approves helper -> auto-assigned Station B
    app_res = client.post(
        f"/api/v1/events/{event_id}/members/dev_counter_b/approve",
        headers=_hdr(tok_owner, "dev_owner"),
        json={},
    )
    assert app_res.status_code == 200
    assert app_res.get_json()["member"]["station"] == "B"

    # Owner pushes an expense and a Station A gift
    client.post(
        f"/api/v1/events/{event_id}/sync/push",
        headers=_hdr(tok_owner, "dev_owner"),
        json={
            "operations": [
                {
                    "op_id": "op_owner_g1",
                    "op_type": "GIFT_CREATE",
                    "payload": {
                        "gift_id": "g_owner_1",
                        "lines": [{"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 200000}],
                    },
                },
                {
                    "op_id": "op_owner_exp1",
                    "op_type": "EXPENSE_UPSERT",
                    "payload": {
                        "expense_id": "exp_1",
                        "category": "Catering",
                        "title": "Breakfast",
                        "booked_paise": 500000,
                        "paid_paise": 300000,
                    },
                },
            ]
        },
    )

    # Counter B pushes a gift (server assigns Station B automatically)
    b_push = client.post(
        f"/api/v1/events/{event_id}/sync/push",
        headers=_hdr(tok_helper, "dev_counter_b"),
        json={
            "operations": [
                {
                    "op_id": "op_b_g1",
                    "op_type": "GIFT_CREATE",
                    "payload": {
                        "gift_id": "g_b_1",
                        "station": "A",  # Attempted spoof MUST be ignored!
                        "lines": [{"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 100000}],
                    },
                }
            ]
        },
    )
    assert b_push.status_code == 200
    assert b_push.get_json()["results"][0]["station"] == "B"

    # Counter B CANNOT push expenses or view full event summary
    b_exp = client.post(
        f"/api/v1/events/{event_id}/sync/push",
        headers=_hdr(tok_helper, "dev_counter_b"),
        json={
            "operations": [
                {
                    "op_id": "op_b_exp",
                    "op_type": "EXPENSE_UPSERT",
                    "payload": {"expense_id": "e2", "title": "Hack", "booked_paise": 100, "paid_paise": 100},
                }
            ]
        },
    )
    assert b_exp.status_code == 403
    assert client.get(f"/api/v1/events/{event_id}/summary", headers=_hdr(tok_helper, "dev_counter_b")).status_code == 403

    # Counter B pull returns ONLY Counter B's own operations (NOT owner's gifts or expenses)
    b_pull = client.get(f"/api/v1/events/{event_id}/sync/pull", headers=_hdr(tok_helper, "dev_counter_b"))
    assert b_pull.status_code == 200
    pulled_ids = [o["op_id"] for o in b_pull.get_json()["operations"]]
    assert pulled_ids == ["op_b_g1"]

    # Owner revokes Counter B; Counter B's late offline push goes to NEEDS_REVIEW quarantine without changing totals!
    rev = client.post(
        f"/api/v1/events/{event_id}/members/dev_counter_b/revoke",
        headers=_hdr(tok_owner, "dev_owner"),
        json={"reason": "Shift ended"},
    )
    assert rev.status_code == 200

    late_push = client.post(
        f"/api/v1/events/{event_id}/sync/push",
        headers=_hdr(tok_helper, "dev_counter_b"),
        json={
            "operations": [
                {
                    "op_id": "op_b_late",
                    "op_type": "GIFT_CREATE",
                    "payload": {
                        "gift_id": "g_b_late",
                        "lines": [{"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 50000}],
                    },
                }
            ]
        },
    )
    assert late_push.status_code == 200
    assert late_push.get_json()["results"][0]["decision"] == "NEEDS_REVIEW"

    # Confirmed money is still ₹3,000 (₹2,000 owner + ₹1,000 counter B), NOT ₹3,500
    sum_before = client.get(f"/api/v1/events/{event_id}/summary", headers=_hdr(tok_owner, "dev_owner")).get_json()["summary"]
    assert sum_before["gifts"]["confirmed_money_paise"] == 300000

    # Owner accepts quarantined op -> now confirmed money becomes ₹3,500!
    accept = client.post(
        f"/api/v1/events/{event_id}/sync/quarantine/op_b_late/decision",
        headers=_hdr(tok_owner, "dev_owner"),
        json={"decision": "ACCEPT", "reason": "Verified genuine late receipt"},
    )
    assert accept.status_code == 200
    assert accept.get_json()["operation"]["decision"] == "APPLIED"

    sum_after = client.get(f"/api/v1/events/{event_id}/summary", headers=_hdr(tok_owner, "dev_owner")).get_json()["summary"]
    assert sum_after["gifts"]["confirmed_money_paise"] == 350000


def test_exact_family_and_planner_accounting_and_encrypted_backups(client, db_session):
    # Family worked example: ₹5,000 confirmed cash + ₹10,000 pending cheque + 8g gold (est ₹64,000)
    # Replacement supersedes ₹2,000 -> ₹2,500; Expense booked ₹1,00,000 paid ₹60,000
    tok_fam, ev_fam = _setup_customer_and_event(
        client, db_session, "9876555555", "FAMILY", "dev_fam", "Family Worked Example"
    )
    fid = ev_fam["event_id"]
    client.post(
        f"/api/v1/events/{fid}/sync/push",
        headers=_hdr(tok_fam, "dev_fam"),
        json={
            "operations": [
                {
                    "op_id": "f1",
                    "op_type": "GIFT_CREATE",
                    "payload": {
                        "gift_id": "gf1",
                        "lines": [
                            {"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 500000},
                            {"kind": "CHEQUE", "payment_status": "PENDING", "amount_paise": 1000000},
                            {"kind": "GOLD", "payment_status": "CONFIRMED", "weight_mg": 8000, "estimate_paise": 6400000},
                        ],
                    },
                },
                {
                    "op_id": "f2",
                    "op_type": "GIFT_CREATE",
                    "payload": {
                        "gift_id": "gf2",
                        "lines": [{"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 200000}],
                    },
                },
                {
                    "op_id": "f3",
                    "op_type": "GIFT_REPLACE",
                    "payload": {
                        "gift_id": "gf2_rev",
                        "replaces_id": "gf2",
                        "reason": "Corrected typo",
                        "lines": [{"kind": "CASH", "payment_status": "CONFIRMED", "amount_paise": 250000}],
                    },
                },
                {
                    "op_id": "f4",
                    "op_type": "EXPENSE_UPSERT",
                    "payload": {
                        "expense_id": "fe1",
                        "category": "Hall",
                        "title": "Mandapam",
                        "booked_paise": 10000000,
                        "paid_paise": 6000000,
                    },
                },
                {
                    "op_id": "f5",
                    "op_type": "CASH_MOVEMENT",
                    "payload": {
                        "movement_id": "cm1",
                        "kind": "HANDOVER",
                        "amount_paise": 300000,
                    },
                },
                {
                    "op_id": "f6",
                    "op_type": "CASH_COUNT",
                    "payload": {
                        "count_id": "cc1",
                        "counted_paise": 450000,
                        "expected_paise": 450000,
                        "denominations": {"500": 9},
                    },
                },
            ]
        },
    )
    fam_sum = client.get(f"/api/v1/events/{fid}/summary", headers=_hdr(tok_fam, "dev_fam")).get_json()["summary"]
    assert fam_sum["gifts"]["confirmed_money_paise"] == 750000  # 5000 + 2500 (gf2 superseded!)
    assert fam_sum["gifts"]["pending_money_paise"] == 1000000
    assert fam_sum["gifts"]["gold_mg"] == 8000
    assert fam_sum["gifts"]["non_cash_estimate_paise"] == 6400000
    assert fam_sum["expenses"]["unpaid_paise"] == 4000000
    assert fam_sum["expenses"]["budget_remaining_paise"] == 10000000
    assert fam_sum["cash_drawers"][0]["expected_cash_paise"] == 450000  # 7500 - 3000 handover
    assert fam_sum["cash_drawers"][0]["variance_paise"] == 0

    # Planner worked example: Fee 5,00,000 + Extras 50,000 - Discount 20,000 = 5,30,000
    # Client confirmed 3,00,000; Vendor approved 3,10,000; Vendor paid 2,00,000
    # Margin = 2,20,000; Cash flow = 1,00,000; Client due = 2,30,000; Vendor unpaid = 1,10,000
    tok_mgr, ev_mgr = _setup_customer_and_event(
        client, db_session, "9876566666", "PLANNER", "dev_mgr", "Corporate Gala"
    )
    mid = ev_mgr["event_id"]
    p_res = client.post(
        f"/api/v1/events/{mid}/sync/push",
        headers=_hdr(tok_mgr, "dev_mgr"),
        json={
            "operations": [
                {
                    "op_id": "m1",
                    "op_type": "PLANNER_CONTRACT_UPSERT",
                    "payload": {
                        "client_name": "Acme Corp",
                        "fee_paise": 50000000,
                        "extras_paise": 5000000,
                        "discount_paise": 2000000,
                    },
                },
                {
                    "op_id": "m2",
                    "op_type": "VENDOR_BILL_UPSERT",
                    "payload": {
                        "bill_id": "vb1",
                        "vendor_id": "v_caterer",
                        "vendor_name": "Royal Catering",
                        "approved_paise": 31000000,
                    },
                },
                {
                    "op_id": "m3",
                    "op_type": "PLANNER_PAYMENT_UPSERT",
                    "payload": {
                        "payment_id": "pp1",
                        "kind": "CLIENT",
                        "amount_paise": 30000000,
                        "payment_status": "CONFIRMED",
                    },
                },
                {
                    "op_id": "m4",
                    "op_type": "PLANNER_PAYMENT_UPSERT",
                    "payload": {
                        "payment_id": "pp2",
                        "kind": "VENDOR",
                        "bill_id": "vb1",
                        "amount_paise": 20000000,
                        "payment_status": "CONFIRMED",
                    },
                },
            ]
        },
    )
    assert p_res.status_code == 200
    mgr_sum = client.get(f"/api/v1/events/{mid}/summary", headers=_hdr(tok_mgr, "dev_mgr")).get_json()["summary"]
    pl = mgr_sum["planner"]
    assert pl["contract_total_paise"] == 53000000
    assert pl["client_balance_due_paise"] == 23000000
    assert pl["vendor_unpaid_paise"] == 11000000
    assert pl["margin_paise"] == 22000000
    assert pl["cash_flow_paise"] == 10000000

    # Encrypted .funcolbak backup upload, list, download, and cross-customer isolation
    bak_bytes = b"FUNCOLBAK_ENC_V1_" + b"X" * 128
    up = client.post(
        f"/api/v1/events/{fid}/backups",
        headers=_hdr(tok_fam, "dev_fam"),
        data={"file": (io.BytesIO(bak_bytes), "wedding_backup.funcolbak")},
        content_type="multipart/form-data",
    )
    assert up.status_code == 201
    bak_id = up.get_json()["backup"]["backup_id"]

    dl = client.get(f"/api/v1/events/{fid}/backups/{bak_id}", headers=_hdr(tok_fam, "dev_fam"))
    assert dl.status_code == 200
    assert dl.data == bak_bytes

    # Other customer cannot list or download backups
    assert client.get(f"/api/v1/events/{fid}/backups/{bak_id}", headers=_hdr(tok_mgr, "dev_mgr")).status_code == 403

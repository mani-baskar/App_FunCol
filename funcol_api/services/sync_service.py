"""Idempotent cloud sync engine with AES-GCM operation log, duplicate/conflict protection, role isolation, and revoked-device quarantine."""
from __future__ import annotations

import json
from datetime import date, datetime
from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from ..app import get_cipher
from ..errors import ApiError
from ..models import (
    AuditEntry,
    CashCount,
    CashMovement,
    Customer,
    Device,
    Event,
    Expense,
    Gift,
    GiftLine,
    GrantByDevice,
    Operation,
    Person,
    PlannerContract,
    PlannerPayment,
    PlannerTask,
    VendorBill,
)
from ..security import canonical_json_hash, new_id, utcnow

_COUNTER_ALLOWED_OPS = {
    "PERSON_UPSERT",
    "GIFT_CREATE",
    "GIFT_REPLACE",
    "CASH_MOVEMENT",
    "CASH_COUNT",
}

_ALL_ALLOWED_OPS = _COUNTER_ALLOWED_OPS | {
    "EXPENSE_UPSERT",
    "PLANNER_CONTRACT_UPSERT",
    "VENDOR_BILL_UPSERT",
    "PLANNER_PAYMENT_UPSERT",
    "PLANNER_TASK_UPSERT",
}


def _parse_iso_dt(raw: str | None) -> datetime:
    if not raw:
        return utcnow()
    try:
        cleaned = str(raw).strip().replace("Z", "+00:00")
        dt = datetime.fromisoformat(cleaned)
        return dt.replace(tzinfo=None)
    except ValueError:
        return utcnow()


def _parse_iso_date(raw: str | None) -> date | None:
    if not raw:
        return None
    try:
        return date.fromisoformat(str(raw).strip()[:10])
    except ValueError:
        return None


def _ensure_actor_grant(
    db: Session, event: Event, customer: Customer, device_id: str | None
) -> GrantByDevice:
    if not device_id or not device_id.strip():
        raise ApiError("DEVICE_REQUIRED", "X-Device-Id or device_id is required for sync.", status_code=400)
    clean_dev = device_id.strip()[:64]
    grant = db.get(GrantByDevice, (event.event_id, clean_dev))
    if grant is not None:
        dev = db.get(Device, clean_dev)
        if dev is None or dev.customer_id != customer.customer_id:
            raise ApiError("FORBIDDEN", "Device does not belong to this customer.", status_code=403)
        return grant

    # If the caller is the Event Owner using another of their own active devices, create an OWNER grant
    if event.customer_id == customer.customer_id:
        now = utcnow()
        dev = db.get(Device, clean_dev)
        if dev is None:
            dev = Device(
                device_id=clean_dev,
                customer_id=customer.customer_id,
                device_name=customer.display_name,
                platform="ANDROID",
                created_at=now,
                last_seen_at=now,
            )
            db.add(dev)
            db.flush()
        elif dev.revoked_at is not None:
            raise ApiError("DEVICE_REVOKED", "This device has been revoked.", status_code=403)

        used_stations = set(
            db.execute(
                select(GrantByDevice.station).where(
                    GrantByDevice.event_id == event.event_id,
                    GrantByDevice.station.is_not(None),
                )
            )
            .scalars()
            .all()
        )
        station = "A" if "A" not in used_stations else f"A{len(used_stations) + 1}"
        grant = GrantByDevice(
            event_id=event.event_id,
            device_id=clean_dev,
            role_code="OWNER",
            station=station,
            next_serial=1,
            display_name=customer.display_name,
            status="ACTIVE",
            created_at=now,
            approved_at=now,
        )
        db.add(grant)
        db.flush()
        return grant

    raise ApiError("FORBIDDEN", "Device has no grant for this event.", status_code=403)


def _apply_operation_payload(
    db: Session,
    event: Event,
    grant: GrantByDevice,
    op_id: str,
    op_type: str,
    payload: dict[str, Any],
) -> None:
    cipher = get_cipher()
    now = utcnow()

    if op_type == "PERSON_UPSERT":
        person_id = str(payload.get("person_id") or "").strip()[:64]
        name = str(payload.get("name") or "").strip()[:160]
        if not person_id or not name:
            raise ApiError("INVALID_PAYLOAD", "PERSON_UPSERT requires person_id and name.", status_code=400)
        town = (str(payload["town"]).strip()[:160]) if payload.get("town") else None
        phone = (str(payload["phone"]).strip()) if payload.get("phone") else None
        role_tag = str(payload.get("role_tag") or "GUEST").strip().upper()[:24]

        phone_enc = (
            cipher.encrypt_text(phone, aad=f"{event.event_id}:person:{person_id}")
            if phone
            else None
        )
        phone_lkp = cipher.phone_lookup(event.event_id, phone) if phone else None

        existing = db.get(Person, (event.event_id, person_id))
        if existing is None:
            db.add(
                Person(
                    event_id=event.event_id,
                    person_id=person_id,
                    name=name,
                    town=town,
                    phone_ciphertext=phone_enc,
                    phone_lookup=phone_lkp,
                    role_tag=role_tag,
                    created_at=now,
                    updated_at=now,
                )
            )
        else:
            existing.name = name
            existing.town = town
            if phone is not None:
                existing.phone_ciphertext = phone_enc
                existing.phone_lookup = phone_lkp
            existing.role_tag = role_tag
            existing.updated_at = now
        db.flush()
        return

    if op_type in {"GIFT_CREATE", "GIFT_REPLACE"}:
        gift_id = str(payload.get("gift_id") or "").strip()[:64]
        if not gift_id:
            raise ApiError("INVALID_PAYLOAD", f"{op_type} requires gift_id.", status_code=400)
        if db.get(Gift, (event.event_id, gift_id)) is not None:
            return  # Already materialized

        # Station is ALWAYS derived from the authenticated device's server grant
        station = grant.station
        if not station:
            raise ApiError("NO_STATION_ASSIGNED", "This device has no counter station assigned.", status_code=403)

        # Upsert inline person if supplied
        person_id = payload.get("person_id")
        if payload.get("person") and isinstance(payload["person"], dict):
            p_data = payload["person"]
            person_id = str(p_data.get("person_id") or person_id or new_id("per"))[:64]
            p_copy = dict(p_data)
            p_copy["person_id"] = person_id
            _apply_operation_payload(db, event, grant, op_id, "PERSON_UPSERT", p_copy)
        elif person_id:
            person_id = str(person_id).strip()[:64]
            if db.get(Person, (event.event_id, person_id)) is None:
                db.add(
                    Person(
                        event_id=event.event_id,
                        person_id=person_id,
                        name=str(payload.get("guest_name") or "Guest")[:160],
                        town=payload.get("guest_town"),
                        role_tag="GUEST",
                        created_at=now,
                        updated_at=now,
                    )
                )
                db.flush()

        replaces_id = str(payload.get("replaces_id") or "").strip()[:64] or None
        reason = str(payload.get("reason") or "").strip()[:255] or None
        if op_type == "GIFT_REPLACE" or replaces_id:
            if not replaces_id or not reason:
                raise ApiError(
                    "INVALID_REPLACEMENT",
                    "Replacement gift requires replaces_id and non-empty reason.",
                    status_code=400,
                )
            if db.get(Gift, (event.event_id, replaces_id)) is None:
                raise ApiError("ORIGINAL_GIFT_NOT_FOUND", "Original gift to replace not found.", status_code=404)

        requested_serial = payload.get("serial_no")
        serial_no = int(requested_serial) if requested_serial and int(requested_serial) > 0 else int(grant.next_serial)
        # Ensure uniqueness on (event_id, station, serial_no)
        clash = db.execute(
            select(Gift.gift_id).where(
                Gift.event_id == event.event_id,
                Gift.station == station,
                Gift.serial_no == serial_no,
            )
        ).scalar_one_or_none()
        if clash is not None:
            serial_no = max(int(grant.next_serial), serial_no + 1)
            while (
                db.execute(
                    select(Gift.gift_id).where(
                        Gift.event_id == event.event_id,
                        Gift.station == station,
                        Gift.serial_no == serial_no,
                    )
                ).scalar_one_or_none()
                is not None
            ):
                serial_no += 1

        if serial_no >= int(grant.next_serial):
            grant.next_serial = serial_no + 1

        lines_in = payload.get("lines") or []
        if not isinstance(lines_in, list) or not lines_in:
            raise ApiError("INVALID_GIFT_LINES", "Gift must include at least one line item.", status_code=400)

        gift = Gift(
            event_id=event.event_id,
            gift_id=gift_id,
            device_id=grant.device_id,
            station=station,
            serial_no=serial_no,
            op_id=op_id,
            person_id=person_id,
            recorded_at=_parse_iso_dt(payload.get("recorded_at")),
            replaces_id=replaces_id,
            reason=reason,
        )
        db.add(gift)
        db.flush()

        for idx, line in enumerate(lines_in, start=1):
            kind = str(line.get("kind") or "").strip().upper()
            p_status = str(line.get("payment_status") or "CONFIRMED").strip().upper()
            amount_paise = int(line.get("amount_paise") or 0)
            weight_mg = int(line.get("weight_mg") or 0)
            quantity = int(line.get("quantity") or 0)
            estimate_paise = (
                int(line["estimate_paise"])
                if line.get("estimate_paise") is not None
                else None
            )
            if kind in {"CASH", "UPI", "BANK", "CHEQUE"}:
                if amount_paise <= 0:
                    raise ApiError("INVALID_LINE", f"{kind} line requires amount_paise > 0.", status_code=400)
                weight_mg, quantity = 0, 0
            elif kind in {"GOLD", "SILVER"}:
                if weight_mg <= 0:
                    raise ApiError("INVALID_LINE", f"{kind} line requires weight_mg > 0.", status_code=400)
                amount_paise, quantity = 0, 0
            elif kind == "ARTICLE":
                if quantity <= 0:
                    raise ApiError("INVALID_LINE", "ARTICLE line requires quantity > 0.", status_code=400)
                amount_paise, weight_mg = 0, 0
            else:
                raise ApiError("INVALID_LINE_KIND", f"Unsupported gift line kind '{kind}'.", status_code=400)

            db.add(
                GiftLine(
                    event_id=event.event_id,
                    gift_id=gift_id,
                    line_no=int(line.get("line_no") or idx),
                    kind=kind,
                    payment_status=p_status,
                    amount_paise=amount_paise,
                    weight_mg=weight_mg,
                    quantity=quantity,
                    description=(str(line["description"])[:255]) if line.get("description") else None,
                    estimate_paise=estimate_paise,
                    reference_code=(str(line["reference_code"])[:128]) if line.get("reference_code") else None,
                )
            )
        return

    if op_type == "EXPENSE_UPSERT":
        expense_id = str(payload.get("expense_id") or "").strip()[:64]
        category = str(payload.get("category") or "General").strip()[:100]
        title = str(payload.get("title") or "").strip()[:200]
        booked = int(payload.get("booked_paise") or 0)
        paid = int(payload.get("paid_paise") or 0)
        if not expense_id or not title or booked < 0 or paid < 0:
            raise ApiError("INVALID_EXPENSE", "Invalid expense fields.", status_code=400)
        vendor_phone = payload.get("vendor_phone")
        v_enc = (
            cipher.encrypt_text(str(vendor_phone), aad=f"{event.event_id}:expense:{expense_id}")
            if vendor_phone
            else None
        )
        existing = db.get(Expense, (event.event_id, expense_id))
        if existing is None:
            db.add(
                Expense(
                    event_id=event.event_id,
                    expense_id=expense_id,
                    category=category,
                    title=title,
                    booked_paise=booked,
                    paid_paise=paid,
                    invoice_object_key=payload.get("invoice_object_key"),
                    expense_date=_parse_iso_date(payload.get("expense_date")),
                    vendor_name=(str(payload["vendor_name"])[:160]) if payload.get("vendor_name") else None,
                    vendor_phone_ciphertext=v_enc,
                    notes=(str(payload["notes"])[:255]) if payload.get("notes") else None,
                    recorded_at=_parse_iso_dt(payload.get("recorded_at")),
                    updated_at=now,
                )
            )
        else:
            existing.category = category
            existing.title = title
            existing.booked_paise = booked
            existing.paid_paise = paid
            existing.expense_date = _parse_iso_date(payload.get("expense_date"))
            existing.vendor_name = (str(payload["vendor_name"])[:160]) if payload.get("vendor_name") else existing.vendor_name
            if v_enc is not None:
                existing.vendor_phone_ciphertext = v_enc
            existing.notes = (str(payload["notes"])[:255]) if payload.get("notes") else existing.notes
            existing.updated_at = now
        return

    if op_type == "CASH_MOVEMENT":
        movement_id = str(payload.get("movement_id") or "").strip()[:64]
        kind = str(payload.get("kind") or "").strip().upper()
        amt = int(payload.get("amount_paise") or 0)
        station = grant.station if grant.role_code == "COUNTER_JOINER" else (payload.get("station") or grant.station)
        if not movement_id or kind not in {"HANDOVER", "PAYOUT", "REFUND"} or amt <= 0 or not station:
            raise ApiError("INVALID_CASH_MOVEMENT", "Invalid cash movement payload.", status_code=400)
        if db.get(CashMovement, (event.event_id, movement_id)) is None:
            db.add(
                CashMovement(
                    event_id=event.event_id,
                    movement_id=movement_id,
                    station=station,
                    kind=kind,
                    amount_paise=amt,
                    recorded_at=_parse_iso_dt(payload.get("recorded_at")),
                    notes=(str(payload["notes"])[:255]) if payload.get("notes") else None,
                    actor_device_id=grant.device_id,
                )
            )
        return

    if op_type == "CASH_COUNT":
        count_id = str(payload.get("count_id") or "").strip()[:64]
        counted = int(payload.get("counted_paise") or 0)
        expected = int(payload.get("expected_paise") or 0)
        station = grant.station if grant.role_code == "COUNTER_JOINER" else (payload.get("station") or grant.station)
        if not count_id or counted < 0 or not station:
            raise ApiError("INVALID_CASH_COUNT", "Invalid cash count payload.", status_code=400)
        denoms = payload.get("denominations_json") or payload.get("denominations") or {}
        denoms_str = denoms if isinstance(denoms, str) else json.dumps(denoms, sort_keys=True)
        if db.get(CashCount, (event.event_id, count_id)) is None:
            db.add(
                CashCount(
                    event_id=event.event_id,
                    count_id=count_id,
                    station=station,
                    denominations_json=denoms_str,
                    counted_paise=counted,
                    expected_paise=expected,
                    recorded_at=_parse_iso_dt(payload.get("recorded_at")),
                    notes=(str(payload["notes"])[:255]) if payload.get("notes") else None,
                    actor_device_id=grant.device_id,
                )
            )
        return

    if op_type == "PLANNER_CONTRACT_UPSERT":
        client_name = str(payload.get("client_name") or "").strip()[:160]
        fee = int(payload.get("fee_paise") or 0)
        extras = int(payload.get("extras_paise") or 0)
        discount = int(payload.get("discount_paise") or 0)
        if not client_name or fee < 0 or extras < 0 or discount < 0:
            raise ApiError("INVALID_CONTRACT", "Invalid planner contract fields.", status_code=400)
        c_phone = payload.get("client_phone")
        c_enc = (
            cipher.encrypt_text(str(c_phone), aad=f"{event.event_id}:contract")
            if c_phone
            else None
        )
        existing = db.get(PlannerContract, event.event_id)
        if existing is None:
            db.add(
                PlannerContract(
                    event_id=event.event_id,
                    client_name=client_name,
                    fee_paise=fee,
                    extras_paise=extras,
                    discount_paise=discount,
                    client_phone_ciphertext=c_enc,
                    notes=(str(payload["notes"])[:255]) if payload.get("notes") else None,
                    updated_at=now,
                )
            )
        else:
            existing.client_name = client_name
            existing.fee_paise = fee
            existing.extras_paise = extras
            existing.discount_paise = discount
            if c_enc is not None:
                existing.client_phone_ciphertext = c_enc
            existing.updated_at = now
        return

    if op_type == "VENDOR_BILL_UPSERT":
        bill_id = str(payload.get("bill_id") or "").strip()[:64]
        vendor_id = str(payload.get("vendor_id") or "").strip()[:64]
        approved = int(payload.get("approved_paise") or 0)
        if not bill_id or not vendor_id or approved < 0:
            raise ApiError("INVALID_VENDOR_BILL", "Invalid vendor bill payload.", status_code=400)
        if db.get(Person, (event.event_id, vendor_id)) is None:
            db.add(
                Person(
                    event_id=event.event_id,
                    person_id=vendor_id,
                    name=str(payload.get("vendor_name") or "Vendor")[:160],
                    role_tag="VENDOR",
                    created_at=now,
                    updated_at=now,
                )
            )
            db.flush()
        existing = db.get(VendorBill, (event.event_id, bill_id))
        if existing is None:
            db.add(
                VendorBill(
                    event_id=event.event_id,
                    bill_id=bill_id,
                    vendor_id=vendor_id,
                    approved_paise=approved,
                    category=(str(payload["category"])[:100]) if payload.get("category") else None,
                    title=(str(payload["title"])[:200]) if payload.get("title") else None,
                    notes=(str(payload["notes"])[:255]) if payload.get("notes") else None,
                    recorded_at=_parse_iso_dt(payload.get("recorded_at")),
                )
            )
        else:
            existing.approved_paise = approved
            existing.category = (str(payload["category"])[:100]) if payload.get("category") else existing.category
            existing.title = (str(payload["title"])[:200]) if payload.get("title") else existing.title
        return

    if op_type == "PLANNER_PAYMENT_UPSERT":
        payment_id = str(payload.get("payment_id") or "").strip()[:64]
        kind = str(payload.get("kind") or "").strip().upper()
        bill_id = str(payload.get("bill_id") or "").strip()[:64] or None
        amount = int(payload.get("amount_paise") or 0)
        p_status = str(payload.get("payment_status") or "CONFIRMED").strip().upper()
        if (
            not payment_id
            or kind not in {"CLIENT", "VENDOR"}
            or amount <= 0
            or p_status not in {"CONFIRMED", "PENDING", "RETURNED"}
            or (kind == "CLIENT" and bill_id is not None)
            or (kind == "VENDOR" and bill_id is None)
        ):
            raise ApiError("INVALID_PLANNER_PAYMENT", "Invalid planner payment payload.", status_code=400)
        existing = db.get(PlannerPayment, (event.event_id, payment_id))
        if existing is None:
            db.add(
                PlannerPayment(
                    event_id=event.event_id,
                    payment_id=payment_id,
                    bill_id=bill_id,
                    kind=kind,
                    amount_paise=amount,
                    payment_status=p_status,
                    payment_mode=(str(payload["payment_mode"])[:16]) if payload.get("payment_mode") else None,
                    reference_code=(str(payload["reference_code"])[:128]) if payload.get("reference_code") else None,
                    notes=(str(payload["notes"])[:255]) if payload.get("notes") else None,
                    recorded_at=_parse_iso_dt(payload.get("recorded_at")),
                )
            )
        else:
            existing.payment_status = p_status
            existing.amount_paise = amount
        return

    if op_type == "PLANNER_TASK_UPSERT":
        task_id = str(payload.get("task_id") or "").strip()[:64]
        title = str(payload.get("title") or "").strip()[:200]
        if not task_id or not title:
            raise ApiError("INVALID_TASK", "Invalid planner task payload.", status_code=400)
        existing = db.get(PlannerTask, (event.event_id, task_id))
        if existing is None:
            db.add(
                PlannerTask(
                    event_id=event.event_id,
                    task_id=task_id,
                    title=title,
                    assignee_name=(str(payload["assignee_name"])[:160]) if payload.get("assignee_name") else None,
                    due_date=_parse_iso_date(payload.get("due_date")),
                    status=str(payload.get("status") or "OPEN").strip().upper()[:20],
                    notes=(str(payload["notes"])[:255]) if payload.get("notes") else None,
                    updated_at=now,
                )
            )
        else:
            existing.title = title
            existing.status = str(payload.get("status") or existing.status).strip().upper()[:20]
            existing.assignee_name = (str(payload["assignee_name"])[:160]) if payload.get("assignee_name") else existing.assignee_name
            existing.updated_at = now
        return

    raise ApiError("UNSUPPORTED_OP_TYPE", f"Unsupported operation type '{op_type}'.", status_code=400)


def push_operations(
    db: Session,
    event: Event,
    customer: Customer,
    device_id: str | None,
    ops_in: list[dict[str, Any]],
) -> dict[str, Any]:
    if not isinstance(ops_in, list) or len(ops_in) == 0:
        raise ApiError("EMPTY_SYNC_BATCH", "operations list must be non-empty.", status_code=400)
    if len(ops_in) > 200:
        raise ApiError("BATCH_TOO_LARGE", "Maximum 200 operations per push request.", status_code=400)

    grant = _ensure_actor_grant(db, event, customer, device_id)
    if grant.status == "PENDING" or grant.status == "REJECTED":
        raise ApiError("GRANT_NOT_ACTIVE", "Your device join request is not approved.", status_code=403)
    if grant.role_code == "VIEWER":
        raise ApiError("VIEWER_READ_ONLY", "Viewers cannot push write operations.", status_code=403)

    is_revoked_device = grant.status == "REVOKED" or grant.revoked_at is not None

    if event.state == "CLOSED":
        raise ApiError("EVENT_CLOSED", "Closed events cannot accept new sync writes.", status_code=409)
    if event.state == "FROZEN" and grant.role_code != "OWNER" and not is_revoked_device:
        raise ApiError("EVENT_FROZEN", "Event is frozen. Only the owner can write changes.", status_code=409)

    cipher = get_cipher()
    now = utcnow()
    results: list[dict[str, Any]] = []
    has_conflict = False

    # Lock event row on MySQL/PostgreSQL for atomic seq assignment
    locked_event = db.execute(
        select(Event).where(Event.event_id == event.event_id).with_for_update()
    ).scalar_one()

    for raw_op in ops_in:
        op_id = str(raw_op.get("op_id") or "").strip()[:64]
        op_type = str(raw_op.get("op_type") or "").strip().upper()
        payload = raw_op.get("payload")
        if not op_id or op_type not in _ALL_ALLOWED_OPS or not isinstance(payload, dict):
            raise ApiError("INVALID_OPERATION", "Each operation needs op_id, valid op_type, and JSON payload.", status_code=400)

        if grant.role_code == "COUNTER_JOINER" and op_type not in _COUNTER_ALLOWED_OPS:
            raise ApiError(
                "ROLE_FORBIDDEN",
                f"Counter devices cannot push {op_type} operations.",
                status_code=403,
            )

        envelope = {"op_type": op_type, "payload": payload}
        p_hash = canonical_json_hash(envelope)

        existing = db.get(Operation, (locked_event.event_id, op_id))
        if existing is not None:
            if existing.payload_hash == p_hash:
                results.append(
                    {
                        "op_id": op_id,
                        "status": "DUPLICATE",
                        "decision": existing.decision,
                        "seq": int(existing.seq),
                    }
                )
            else:
                has_conflict = True
                results.append(
                    {
                        "op_id": op_id,
                        "status": "CONFLICT",
                        "code": "MODIFIED_REPLAY",
                        "decision": existing.decision,
                        "seq": int(existing.seq),
                    }
                )
            continue

        locked_event.last_seq = int(locked_event.last_seq) + 1
        seq = int(locked_event.last_seq)
        ciphertext = cipher.encrypt_text(
            json.dumps(envelope, sort_keys=True, separators=(",", ":"), ensure_ascii=False),
            aad=f"{locked_event.event_id}:op:{op_id}",
        )
        assert ciphertext is not None

        if is_revoked_device:
            # Quarantine late offline writes from a revoked device without touching event ledgers!
            db.add(
                Operation(
                    event_id=locked_event.event_id,
                    op_id=op_id,
                    device_id=grant.device_id,
                    seq=seq,
                    payload_hash=p_hash,
                    payload_ciphertext=ciphertext,
                    decision="NEEDS_REVIEW",
                    received_at=now,
                )
            )
            db.flush()
            results.append(
                {
                    "op_id": op_id,
                    "status": "QUARANTINED",
                    "decision": "NEEDS_REVIEW",
                    "seq": seq,
                }
            )
            continue

        db.add(
            Operation(
                event_id=locked_event.event_id,
                op_id=op_id,
                device_id=grant.device_id,
                seq=seq,
                payload_hash=p_hash,
                payload_ciphertext=ciphertext,
                decision="APPLIED",
                received_at=now,
            )
        )
        db.flush()

        _apply_operation_payload(db, locked_event, grant, op_id, op_type, payload)
        results.append(
            {
                "op_id": op_id,
                "status": "APPLIED",
                "decision": "APPLIED",
                "seq": seq,
                "station": grant.station,
            }
        )

    locked_event.updated_at = now
    db.commit()

    return {
        "event_id": locked_event.event_id,
        "last_seq": int(locked_event.last_seq),
        "has_conflict": has_conflict,
        "results": results,
    }


def pull_operations(
    db: Session,
    event: Event,
    customer: Customer,
    device_id: str | None,
    after_seq: int = 0,
    limit: int = 200,
) -> dict[str, Any]:
    grant = _ensure_actor_grant(db, event, customer, device_id)
    if grant.status != "ACTIVE" or grant.revoked_at is not None:
        raise ApiError("GRANT_REVOKED", "This device is no longer authorized to pull event data.", status_code=403)

    lim = max(1, min(500, int(limit or 200)))
    stmt = (
        select(Operation)
        .where(
            Operation.event_id == event.event_id,
            Operation.seq > int(after_seq),
        )
        .order_by(Operation.seq.asc())
        .limit(lim)
    )

    if grant.role_code == "COUNTER_JOINER":
        # Strict counter isolation: Counter B can ONLY pull its own device's operations
        stmt = stmt.where(
            Operation.device_id == grant.device_id,
            Operation.decision == "APPLIED",
        )
    elif grant.role_code != "OWNER":
        stmt = stmt.where(Operation.decision == "APPLIED")

    ops = db.execute(stmt).scalars().all()
    cipher = get_cipher()
    out = []
    next_cursor = int(after_seq)
    for op in ops:
        next_cursor = max(next_cursor, int(op.seq))
        plain_str = cipher.decrypt_text(
            op.payload_ciphertext, aad=f"{event.event_id}:op:{op.op_id}"
        )
        envelope = json.loads(plain_str) if plain_str else {}
        out.append(
            {
                "op_id": op.op_id,
                "device_id": op.device_id,
                "seq": int(op.seq),
                "decision": op.decision,
                "op_type": envelope.get("op_type"),
                "payload": envelope.get("payload"),
                "received_at": op.received_at.isoformat() + "Z",
            }
        )

    return {
        "event_id": event.event_id,
        "event_state": event.state,
        "report_version": int(event.report_version),
        "last_seq": int(event.last_seq),
        "next_cursor": next_cursor,
        "operations": out,
    }


def review_quarantined_operation(
    db: Session,
    event: Event,
    actor: Customer,
    op_id: str,
    approve: bool,
    reason: str | None = None,
) -> dict[str, Any]:
    if event.customer_id != actor.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can review quarantined operations.", status_code=403)
    op = db.get(Operation, (event.event_id, op_id))
    if op is None:
        raise ApiError("OPERATION_NOT_FOUND", "Operation not found.", status_code=404)
    if op.decision != "NEEDS_REVIEW":
        raise ApiError("NOT_IN_REVIEW", f"Operation is already {op.decision}.", status_code=409)

    now = utcnow()
    if approve:
        if event.state == "CLOSED":
            raise ApiError("EVENT_CLOSED", "Reopen the event before accepting quarantined entries.", status_code=409)
        cipher = get_cipher()
        plain_str = cipher.decrypt_text(
            op.payload_ciphertext, aad=f"{event.event_id}:op:{op.op_id}"
        )
        envelope = json.loads(plain_str or "{}")
        grant = db.get(GrantByDevice, (event.event_id, op.device_id))
        if grant is None:
            raise ApiError("GRANT_NOT_FOUND", "Original device grant missing.", status_code=404)
        _apply_operation_payload(
            db, event, grant, op.op_id, envelope["op_type"], envelope["payload"]
        )
        op.decision = "APPLIED"
        action_code = "QUARANTINE_ACCEPTED"
    else:
        op.decision = "REJECTED"
        action_code = "QUARANTINE_REJECTED"

    db.add(
        AuditEntry(
            event_id=event.event_id,
            audit_id=new_id("aud"),
            actor_id=actor.customer_id,
            action_code=action_code,
            record_id=op.op_id,
            reason=(reason or action_code)[:255],
            recorded_at=now,
        )
    )
    db.commit()
    return {
        "op_id": op.op_id,
        "seq": int(op.seq),
        "decision": op.decision,
    }

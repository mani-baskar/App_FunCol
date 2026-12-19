"""Event creation from verified activations, event listing, and lifecycle transitions."""
from __future__ import annotations

from datetime import date
from typing import Any

from sqlalchemy import or_, select
from sqlalchemy.orm import Session

from ..errors import ApiError
from ..models import (
    AuditEntry,
    Customer,
    Device,
    Event,
    EventActivation,
    EventOrder,
    GrantByDevice,
)
from ..security import generate_public_event_code, new_id, utcnow


def serialize_event(event: Event, role_code: str | None = None, station: str | None = None) -> dict[str, Any]:
    return {
        "event_id": event.event_id,
        "customer_id": event.customer_id,
        "order_id": event.order_id,
        "public_code": event.public_code,
        "title": event.title,
        "profile": event.profile,
        "event_date": event.event_date.isoformat(),
        "venue": event.venue,
        "currency": event.currency,
        "budget_paise": int(event.budget_paise) if event.budget_paise is not None else None,
        "state": event.state,
        "report_version": int(event.report_version),
        "last_seq": int(event.last_seq),
        "role_code": role_code,
        "station": station,
        "created_at": event.created_at.isoformat() + "Z" if event.created_at else None,
        "closed_at": event.closed_at.isoformat() + "Z" if event.closed_at else None,
    }


def _parse_event_date(raw: str | None) -> date:
    if not raw or not isinstance(raw, str):
        raise ApiError("INVALID_EVENT_DATE", "event_date (YYYY-MM-DD) is required.", status_code=400)
    try:
        return date.fromisoformat(raw.strip()[:10])
    except ValueError as exc:
        raise ApiError(
            "INVALID_EVENT_DATE", "event_date must be YYYY-MM-DD.", status_code=400
        ) from exc


def _unique_public_code(db: Session) -> str:
    for _ in range(10):
        code = generate_public_event_code()
        exists = db.execute(
            select(Event.event_id).where(Event.public_code == code)
        ).scalar_one_or_none()
        if exists is None:
            return code
    return f"FC-{new_id()[:8].upper()}"


def create_event_from_activation(
    db: Session,
    customer: Customer,
    device_id: str | None,
    payload: dict[str, Any],
) -> dict[str, Any]:
    order_id = (payload.get("order_id") or "").strip()
    if not order_id:
        raise ApiError("ORDER_ID_REQUIRED", "Verified order_id is required to create an event.", status_code=400)

    title = (payload.get("title") or "").strip()
    if len(title) < 2 or len(title) > 200:
        raise ApiError("INVALID_TITLE", "Event title must be between 2 and 200 characters.", status_code=400)

    ev_date = _parse_event_date(payload.get("event_date"))
    venue = (payload.get("venue") or "").strip()[:200] or None
    budget_paise = payload.get("budget_paise")
    if budget_paise is not None:
        try:
            budget_paise = int(budget_paise)
        except (TypeError, ValueError) as exc:
            raise ApiError("INVALID_BUDGET", "budget_paise must be a non-negative integer.", status_code=400) from exc
        if budget_paise < 0:
            raise ApiError("INVALID_BUDGET", "budget_paise must be >= 0.", status_code=400)

    order = db.get(EventOrder, order_id)
    if order is None or order.customer_id != customer.customer_id:
        raise ApiError("ORDER_NOT_FOUND", "Activation order not found for this customer.", status_code=404)

    activation = db.get(EventActivation, order_id)
    if activation is None:
        raise ApiError(
            "PAYMENT_NOT_VERIFIED",
            "Order has not been verified/activated yet.",
            status_code=402,
        )
    if activation.refunded_at is not None:
        raise ApiError(
            "ACTIVATION_REFUNDED",
            "This activation has been refunded and cannot be used.",
            status_code=409,
        )

    # Enforce 1 verified activation -> strictly 1 event
    already_used = db.execute(
        select(Event).where(Event.order_id == order_id)
    ).scalar_one_or_none()
    if already_used is not None:
        raise ApiError(
            "ACTIVATION_ALREADY_USED",
            "This verified activation has already been used for another event.",
            status_code=409,
            details={"event_id": already_used.event_id},
        )

    now = utcnow()
    event_id = (payload.get("event_id") or "").strip()[:64] or new_id("evt")
    if db.get(Event, event_id) is not None:
        event_id = new_id("evt")

    event = Event(
        event_id=event_id,
        customer_id=customer.customer_id,
        order_id=order.order_id,
        public_code=_unique_public_code(db),
        title=title,
        profile=order.profile,
        event_date=ev_date,
        venue=venue,
        currency=order.currency,
        budget_paise=budget_paise,
        state="OPEN",
        report_version=1,
        last_seq=0,
        created_at=now,
        updated_at=now,
    )
    db.add(event)
    db.flush()

    assigned_station = "A"
    if device_id:
        dev = db.get(Device, device_id)
        if dev is None:
            dev = Device(
                device_id=device_id,
                customer_id=customer.customer_id,
                device_name="Owner Device",
                platform="ANDROID",
                created_at=now,
                last_seen_at=now,
            )
            db.add(dev)
            db.flush()
        grant = GrantByDevice(
            event_id=event.event_id,
            device_id=dev.device_id,
            role_code="OWNER",
            station=assigned_station,
            next_serial=1,
            display_name=customer.display_name,
            status="ACTIVE",
            created_at=now,
            approved_at=now,
        )
        db.add(grant)

    db.add(
        AuditEntry(
            event_id=event.event_id,
            audit_id=new_id("aud"),
            actor_id=customer.customer_id,
            action_code="EVENT_CREATED",
            record_id=event.event_id,
            reason=f"Activated via {activation.activation_type}",
            recorded_at=now,
        )
    )
    db.commit()
    return serialize_event(event, role_code="OWNER", station=assigned_station)


def resolve_event_access(
    db: Session, event_id: str, customer_id: str, device_id: str | None
) -> tuple[Event, GrantByDevice | None, bool]:
    """Verify the caller is either the Event Owner or holds a grant on this event."""
    event = db.get(Event, event_id)
    if event is None:
        raise ApiError("EVENT_NOT_FOUND", "Event not found.", status_code=404)

    is_owner = event.customer_id == customer_id
    grant: GrantByDevice | None = None

    if device_id:
        grant = db.get(GrantByDevice, (event_id, device_id))
        if grant is not None:
            dev = db.get(Device, device_id)
            if dev is None or dev.customer_id != customer_id:
                grant = None

    if not is_owner and (grant is None or grant.status not in {"ACTIVE", "REVOKED"}):
        raise ApiError("FORBIDDEN", "You do not have access to this event.", status_code=403)

    return event, grant, is_owner


def list_customer_events(
    db: Session, customer_id: str, device_id: str | None = None
) -> list[dict[str, Any]]:
    # Owned events
    owned = db.execute(
        select(Event)
        .where(Event.customer_id == customer_id)
        .order_by(Event.event_date.desc(), Event.created_at.desc())
    ).scalars().all()

    seen: dict[str, dict[str, Any]] = {}
    for ev in owned:
        grant = db.get(GrantByDevice, (ev.event_id, device_id)) if device_id else None
        seen[ev.event_id] = serialize_event(
            ev,
            role_code="OWNER",
            station=grant.station if grant else "A",
        )

    # Joined events across any active device belonging to this customer
    cust_devices = select(Device.device_id).where(
        Device.customer_id == customer_id,
        Device.revoked_at.is_(None),
    )
    joined_rows = db.execute(
        select(Event, GrantByDevice)
        .join(GrantByDevice, Event.event_id == GrantByDevice.event_id)
        .where(
            GrantByDevice.device_id.in_(cust_devices),
            GrantByDevice.status == "ACTIVE",
            GrantByDevice.revoked_at.is_(None),
        )
        .order_by(Event.event_date.desc())
    ).all()

    for ev, grant in joined_rows:
        if ev.event_id not in seen:
            seen[ev.event_id] = serialize_event(
                ev, role_code=grant.role_code, station=grant.station
            )

    return list(seen.values())


def update_event_details(
    db: Session,
    event: Event,
    customer: Customer,
    payload: dict[str, Any],
) -> dict[str, Any]:
    if event.customer_id != customer.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can update event settings.", status_code=403)
    if event.state == "CLOSED":
        raise ApiError("EVENT_CLOSED", "Reopen the event before modifying settings.", status_code=409)

    if "title" in payload and payload["title"]:
        title = str(payload["title"]).strip()
        if len(title) < 2 or len(title) > 200:
            raise ApiError("INVALID_TITLE", "Title must be 2-200 characters.", status_code=400)
        event.title = title
    if "venue" in payload:
        event.venue = (str(payload["venue"]).strip()[:200]) if payload["venue"] else None
    if "event_date" in payload and payload["event_date"]:
        event.event_date = _parse_event_date(payload["event_date"])
    if "budget_paise" in payload:
        val = payload["budget_paise"]
        if val is None:
            event.budget_paise = None
        else:
            b = int(val)
            if b < 0:
                raise ApiError("INVALID_BUDGET", "budget_paise must be >= 0.", status_code=400)
            event.budget_paise = b

    event.updated_at = utcnow()
    db.commit()
    return serialize_event(event, role_code="OWNER")


def transition_event_state(
    db: Session,
    event: Event,
    customer: Customer,
    target_state: str,
    reason: str | None = None,
) -> dict[str, Any]:
    if event.customer_id != customer.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can change event state.", status_code=403)

    target = target_state.strip().upper()
    if target not in {"OPEN", "FROZEN", "CLOSED"}:
        raise ApiError("INVALID_STATE", "Target state must be OPEN, FROZEN, or CLOSED.", status_code=400)

    now = utcnow()
    clean_reason = (reason or "").strip()[:255] or None

    if event.state == target:
        return serialize_event(event, role_code="OWNER")

    action_code = f"EVENT_{target}"
    if event.state == "CLOSED" and target == "OPEN":
        # Free Reopen: increments report_version, charges ₹0, requires reason
        if not clean_reason:
            raise ApiError(
                "REASON_REQUIRED",
                "A reason is required to reopen a closed event.",
                status_code=400,
            )
        event.state = "OPEN"
        event.report_version += 1
        event.closed_at = None
        action_code = "EVENT_REOPENED"
    elif event.state == "CLOSED" and target == "FROZEN":
        raise ApiError("INVALID_TRANSITION", "Reopen a closed event before freezing.", status_code=409)
    else:
        event.state = target
        if target == "CLOSED":
            event.closed_at = now
        elif target == "OPEN":
            action_code = "EVENT_UNFROZEN"

    event.updated_at = now
    db.add(
        AuditEntry(
            event_id=event.event_id,
            audit_id=new_id("aud"),
            actor_id=customer.customer_id,
            action_code=action_code,
            record_id=event.event_id,
            reason=clean_reason,
            recorded_at=now,
        )
    )
    db.commit()
    return serialize_event(event, role_code="OWNER")

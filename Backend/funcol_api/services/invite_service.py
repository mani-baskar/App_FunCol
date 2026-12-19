"""Free event joining via single-use invites, owner approval, station assignment, and revocation."""
from __future__ import annotations

from datetime import timedelta
from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from ..errors import ApiError
from ..models import AuditEntry, Customer, Device, Event, GrantByDevice, Invite
from ..security import generate_opaque_token, new_id, sha256_hex, utcnow

_STATION_SEQUENCE = [chr(c) for c in range(ord("B"), ord("Z") + 1)] + [
    f"S{i}" for i in range(1, 50)
]


def serialize_grant(grant: GrantByDevice) -> dict[str, Any]:
    return {
        "event_id": grant.event_id,
        "device_id": grant.device_id,
        "role_code": grant.role_code,
        "station": grant.station,
        "next_serial": int(grant.next_serial),
        "display_name": grant.display_name,
        "status": grant.status,
        "created_at": grant.created_at.isoformat() + "Z" if grant.created_at else None,
        "approved_at": grant.approved_at.isoformat() + "Z" if grant.approved_at else None,
        "revoked_at": grant.revoked_at.isoformat() + "Z" if grant.revoked_at else None,
    }


def lookup_event_by_public_code(db: Session, public_code: str) -> dict[str, Any]:
    clean = (public_code or "").strip().upper()
    if not clean:
        raise ApiError("INVALID_EVENT_CODE", "Event code is required.", status_code=400)
    ev = db.execute(select(Event).where(Event.public_code == clean)).scalar_one_or_none()
    if ev is None:
        raise ApiError("EVENT_NOT_FOUND", "No event found with this code.", status_code=404)
    return {
        "event_id": ev.event_id,
        "public_code": ev.public_code,
        "title": ev.title,
        "profile": ev.profile,
        "event_date": ev.event_date.isoformat(),
        "state": ev.state,
        "join_fee_paise": 0,
    }


def _next_available_station(db: Session, event_id: str) -> str:
    used = set(
        db.execute(
            select(GrantByDevice.station).where(
                GrantByDevice.event_id == event_id,
                GrantByDevice.station.is_not(None),
            )
        )
        .scalars()
        .all()
    )
    for st in _STATION_SEQUENCE:
        if st not in used:
            return st
    return f"C{len(used) + 1}"


def create_invite(
    db: Session,
    event: Event,
    actor: Customer,
    role_code: str,
    station: str | None = None,
    ttl_hours: int = 24,
) -> dict[str, Any]:
    if event.customer_id != actor.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can create team invites.", status_code=403)
    if event.state == "CLOSED":
        raise ApiError("EVENT_CLOSED", "Cannot create invites for a closed event.", status_code=409)

    clean_role = (role_code or "COUNTER_JOINER").strip().upper()
    if clean_role not in {"COUNTER_JOINER", "INVITED_MANAGER", "VIEWER"}:
        raise ApiError(
            "INVALID_ROLE",
            "Invite role must be COUNTER_JOINER, INVITED_MANAGER, or VIEWER.",
            status_code=400,
        )

    clean_station = (station or "").strip().upper()[:12] or None
    if clean_station:
        clash = db.execute(
            select(GrantByDevice).where(
                GrantByDevice.event_id == event.event_id,
                GrantByDevice.station == clean_station,
            )
        ).scalar_one_or_none()
        if clash is not None:
            raise ApiError(
                "STATION_IN_USE",
                f"Station '{clean_station}' is already assigned.",
                status_code=409,
            )

    raw_token = generate_opaque_token(24)
    digest = sha256_hex(raw_token)
    now = utcnow()
    ttl = max(1, min(168, int(ttl_hours or 24)))
    invite = Invite(
        event_id=event.event_id,
        token_digest=digest,
        role_code=clean_role,
        station=clean_station,
        expires_at=now + timedelta(hours=ttl),
        invite_id=new_id("inv"),
        public_token_hint=raw_token[:6],
        created_by_customer_id=actor.customer_id,
        created_at=now,
    )
    db.add(invite)
    db.commit()

    return {
        "invite_id": invite.invite_id,
        "event_id": event.event_id,
        "public_code": event.public_code,
        "role_code": invite.role_code,
        "station": invite.station,
        "invite_token": raw_token,
        "expires_at": invite.expires_at.isoformat() + "Z",
        "join_fee_paise": 0,
    }


def redeem_invite(
    db: Session,
    customer: Customer,
    device_id: str | None,
    public_code: str | None,
    invite_token: str | None,
    display_name: str | None = None,
) -> dict[str, Any]:
    """Redeem a single-use invite token for free (₹0). Creates a PENDING grant for owner approval."""
    if not device_id or not device_id.strip():
        raise ApiError("DEVICE_REQUIRED", "device_id is required to join an event.", status_code=400)
    if not invite_token or not invite_token.strip():
        raise ApiError("INVALID_INVITE", "invite_token is required.", status_code=400)

    clean_dev = device_id.strip()[:64]
    dev = db.get(Device, clean_dev)
    now = utcnow()
    if dev is None:
        dev = Device(
            device_id=clean_dev,
            customer_id=customer.customer_id,
            device_name=display_name or customer.display_name,
            platform="ANDROID",
            created_at=now,
            last_seen_at=now,
        )
        db.add(dev)
        db.flush()
    elif dev.customer_id != customer.customer_id:
        raise ApiError("DEVICE_OWNERSHIP_CONFLICT", "Device belongs to another account.", status_code=409)
    elif dev.revoked_at is not None:
        raise ApiError("DEVICE_REVOKED", "This device has been revoked.", status_code=403)

    digest = sha256_hex(invite_token.strip())
    q = select(Invite).where(Invite.token_digest == digest)
    if public_code and public_code.strip():
        ev_by_code = db.execute(
            select(Event).where(Event.public_code == public_code.strip().upper())
        ).scalar_one_or_none()
        if ev_by_code is None:
            raise ApiError("EVENT_NOT_FOUND", "Event code not found.", status_code=404)
        q = q.where(Invite.event_id == ev_by_code.event_id)

    invite = db.execute(q).scalar_one_or_none()
    if invite is None:
        raise ApiError("INVALID_INVITE", "Invite token is invalid.", status_code=404)
    if invite.used_at is not None:
        raise ApiError("INVITE_ALREADY_USED", "This single-use invite has already been redeemed.", status_code=409)
    if invite.expires_at <= now:
        raise ApiError("INVITE_EXPIRED", "This invite has expired.", status_code=410)

    event = db.get(Event, invite.event_id)
    if event is None or event.state == "CLOSED":
        raise ApiError("EVENT_CLOSED", "Cannot join a closed event.", status_code=409)

    existing_grant = db.get(GrantByDevice, (event.event_id, clean_dev))
    if existing_grant is not None and existing_grant.status == "ACTIVE":
        raise ApiError("ALREADY_MEMBER", "This device is already active on this event.", status_code=409)

    # Mark invite single-use immediately
    invite.used_at = now
    invite.used_by_device_id = clean_dev

    if existing_grant is not None:
        existing_grant.role_code = invite.role_code
        existing_grant.status = "PENDING"
        existing_grant.revoked_at = None
        existing_grant.display_name = (display_name or customer.display_name).strip()[:160]
        grant = existing_grant
    else:
        grant = GrantByDevice(
            event_id=event.event_id,
            device_id=clean_dev,
            role_code=invite.role_code,
            station=None,  # Assigned on owner approval
            next_serial=1,
            display_name=(display_name or customer.display_name).strip()[:160],
            status="PENDING",
            created_at=now,
        )
        db.add(grant)

    db.add(
        AuditEntry(
            event_id=event.event_id,
            audit_id=new_id("aud"),
            actor_id=customer.customer_id,
            action_code="INVITE_REDEEMED",
            record_id=clean_dev,
            reason=f"Requested role {invite.role_code}",
            recorded_at=now,
        )
    )
    db.commit()
    return {
        "event_id": event.event_id,
        "public_code": event.public_code,
        "title": event.title,
        "grant": serialize_grant(grant),
        "join_fee_paise": 0,
    }


def list_event_members(db: Session, event: Event, actor: Customer) -> list[dict[str, Any]]:
    if event.customer_id != actor.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can view team members.", status_code=403)
    grants = db.execute(
        select(GrantByDevice)
        .where(GrantByDevice.event_id == event.event_id)
        .order_by(GrantByDevice.created_at.asc())
    ).scalars().all()
    return [serialize_grant(g) for g in grants]


def approve_member(
    db: Session,
    event: Event,
    actor: Customer,
    target_device_id: str,
    requested_station: str | None = None,
) -> dict[str, Any]:
    if event.customer_id != actor.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can approve members.", status_code=403)
    grant = db.get(GrantByDevice, (event.event_id, target_device_id))
    if grant is None:
        raise ApiError("MEMBER_NOT_FOUND", "Join request not found.", status_code=404)

    now = utcnow()
    if grant.role_code in {"COUNTER_JOINER", "INVITED_MANAGER"}:
        if requested_station and requested_station.strip():
            station = requested_station.strip().upper()[:12]
            clash = db.execute(
                select(GrantByDevice).where(
                    GrantByDevice.event_id == event.event_id,
                    GrantByDevice.station == station,
                    GrantByDevice.device_id != target_device_id,
                )
            ).scalar_one_or_none()
            if clash is not None:
                raise ApiError("STATION_IN_USE", f"Station '{station}' is already taken.", status_code=409)
            grant.station = station
        elif not grant.station:
            grant.station = _next_available_station(db, event.event_id)

    grant.status = "ACTIVE"
    grant.revoked_at = None
    grant.approved_at = now
    db.add(
        AuditEntry(
            event_id=event.event_id,
            audit_id=new_id("aud"),
            actor_id=actor.customer_id,
            action_code="MEMBER_APPROVED",
            record_id=target_device_id,
            reason=f"Approved as {grant.role_code} station={grant.station or '-'}",
            recorded_at=now,
        )
    )
    db.commit()
    return serialize_grant(grant)


def reject_member(
    db: Session, event: Event, actor: Customer, target_device_id: str, reason: str | None = None
) -> dict[str, Any]:
    if event.customer_id != actor.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can reject join requests.", status_code=403)
    grant = db.get(GrantByDevice, (event.event_id, target_device_id))
    if grant is None:
        raise ApiError("MEMBER_NOT_FOUND", "Join request not found.", status_code=404)
    if grant.role_code == "OWNER":
        raise ApiError("FORBIDDEN", "Cannot reject the owner device.", status_code=400)
    now = utcnow()
    grant.status = "REJECTED"
    grant.revoked_at = now
    db.add(
        AuditEntry(
            event_id=event.event_id,
            audit_id=new_id("aud"),
            actor_id=actor.customer_id,
            action_code="MEMBER_REJECTED",
            record_id=target_device_id,
            reason=(reason or "Rejected by owner")[:255],
            recorded_at=now,
        )
    )
    db.commit()
    return serialize_grant(grant)


def revoke_member(
    db: Session, event: Event, actor: Customer, target_device_id: str, reason: str | None = None
) -> dict[str, Any]:
    if event.customer_id != actor.customer_id:
        raise ApiError("FORBIDDEN", "Only the event owner can revoke team members.", status_code=403)
    grant = db.get(GrantByDevice, (event.event_id, target_device_id))
    if grant is None:
        raise ApiError("MEMBER_NOT_FOUND", "Member device not found.", status_code=404)
    if grant.role_code == "OWNER":
        raise ApiError("FORBIDDEN", "Cannot revoke the event owner grant.", status_code=400)
    now = utcnow()
    grant.status = "REVOKED"
    grant.revoked_at = now
    db.add(
        AuditEntry(
            event_id=event.event_id,
            audit_id=new_id("aud"),
            actor_id=actor.customer_id,
            action_code="MEMBER_REVOKED",
            record_id=target_device_id,
            reason=(reason or "Revoked by owner")[:255],
            recorded_at=now,
        )
    )
    db.commit()
    return serialize_grant(grant)

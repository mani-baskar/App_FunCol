"""Exact Family and Event Manager (Planner) accounting engine matching Android AccountingEngine."""
from __future__ import annotations

from typing import Any

from sqlalchemy import select
from sqlalchemy.orm import Session

from ..models import (
    CashCount,
    CashMovement,
    Event,
    Expense,
    Gift,
    GiftLine,
    PlannerContract,
    PlannerPayment,
    VendorBill,
)


def compute_event_accounting(db: Session, event: Event) -> dict[str, Any]:
    gifts = db.execute(select(Gift).where(Gift.event_id == event.event_id)).scalars().all()
    superseded_ids = {g.replaces_id for g in gifts if g.replaces_id}
    active_gift_map = {g.gift_id: g for g in gifts if g.gift_id not in superseded_ids}

    lines = db.execute(
        select(GiftLine).where(GiftLine.event_id == event.event_id)
    ).scalars().all()

    confirmed_money = 0
    pending_money = 0
    returned_money = 0
    gold_mg = 0
    silver_mg = 0
    article_qty = 0
    estimate_total = 0
    station_cash_in: dict[str, int] = {}

    for line in lines:
        gift = active_gift_map.get(line.gift_id)
        if gift is None:
            continue  # superseded receipt excluded

        if line.kind in {"CASH", "UPI", "BANK", "CHEQUE"}:
            amt = int(line.amount_paise)
            if line.payment_status == "CONFIRMED":
                confirmed_money += amt
                if line.kind == "CASH":
                    station_cash_in[gift.station] = station_cash_in.get(gift.station, 0) + amt
            elif line.payment_status == "PENDING":
                pending_money += amt
            elif line.payment_status == "RETURNED":
                returned_money += amt
        elif line.kind == "GOLD":
            if line.payment_status != "RETURNED":
                gold_mg += int(line.weight_mg)
                if line.estimate_paise:
                    estimate_total += int(line.estimate_paise)
        elif line.kind == "SILVER":
            if line.payment_status != "RETURNED":
                silver_mg += int(line.weight_mg)
                if line.estimate_paise:
                    estimate_total += int(line.estimate_paise)
        elif line.kind == "ARTICLE":
            if line.payment_status != "RETURNED":
                article_qty += int(line.quantity)
                if line.estimate_paise:
                    estimate_total += int(line.estimate_paise)

    # Expenses
    expenses = db.execute(
        select(Expense).where(Expense.event_id == event.event_id)
    ).scalars().all()
    expenses_booked = sum(int(e.booked_paise) for e in expenses)
    expenses_paid = sum(int(e.paid_paise) for e in expenses)
    expenses_unpaid = expenses_booked - expenses_paid
    budget_paise = int(event.budget_paise) if event.budget_paise is not None else None
    budget_remaining = (budget_paise - expenses_booked) if budget_paise is not None else None

    # Cash Drawer reconciliation per station
    movements = db.execute(
        select(CashMovement).where(CashMovement.event_id == event.event_id)
    ).scalars().all()
    station_cash_out: dict[str, int] = {}
    for mv in movements:
        station_cash_out[mv.station] = station_cash_out.get(mv.station, 0) + int(mv.amount_paise)

    counts = db.execute(
        select(CashCount)
        .where(CashCount.event_id == event.event_id)
        .order_by(CashCount.recorded_at.desc())
    ).scalars().all()
    latest_count_by_station: dict[str, CashCount] = {}
    for cnt in counts:
        if cnt.station not in latest_count_by_station:
            latest_count_by_station[cnt.station] = cnt

    all_stations = sorted(
        set(station_cash_in.keys())
        | set(station_cash_out.keys())
        | set(latest_count_by_station.keys())
    )
    cash_drawers = []
    for st in all_stations:
        expected = station_cash_in.get(st, 0) - station_cash_out.get(st, 0)
        latest = latest_count_by_station.get(st)
        counted = int(latest.counted_paise) if latest else None
        cash_drawers.append(
            {
                "station": st,
                "cash_in_paise": station_cash_in.get(st, 0),
                "cash_out_paise": station_cash_out.get(st, 0),
                "expected_cash_paise": expected,
                "last_counted_paise": counted,
                "variance_paise": (counted - expected) if counted is not None else None,
            }
        )

    result: dict[str, Any] = {
        "event_id": event.event_id,
        "profile": event.profile,
        "state": event.state,
        "report_version": int(event.report_version),
        "gifts": {
            "active_gift_count": len(active_gift_map),
            "confirmed_money_paise": confirmed_money,
            "pending_money_paise": pending_money,
            "returned_money_paise": returned_money,
            "gold_mg": gold_mg,
            "silver_mg": silver_mg,
            "article_quantity": article_qty,
            "non_cash_estimate_paise": estimate_total,
        },
        "expenses": {
            "booked_paise": expenses_booked,
            "paid_paise": expenses_paid,
            "unpaid_paise": expenses_unpaid,
            "budget_paise": budget_paise,
            "budget_remaining_paise": budget_remaining,
        },
        "net_cash_position_paise": confirmed_money - expenses_paid,
        "cash_drawers": cash_drawers,
    }

    # Planner (Event Manager) Business Summary
    contract = db.get(PlannerContract, event.event_id)
    bills = db.execute(
        select(VendorBill).where(VendorBill.event_id == event.event_id)
    ).scalars().all()
    payments = db.execute(
        select(PlannerPayment).where(PlannerPayment.event_id == event.event_id)
    ).scalars().all()

    if event.profile == "PLANNER" or contract is not None or bills or payments:
        contract_total = (
            int(contract.fee_paise) + int(contract.extras_paise) - int(contract.discount_paise)
            if contract is not None
            else 0
        )
        client_confirmed = sum(
            int(p.amount_paise)
            for p in payments
            if p.kind == "CLIENT" and p.payment_status == "CONFIRMED"
        )
        client_pending = sum(
            int(p.amount_paise)
            for p in payments
            if p.kind == "CLIENT" and p.payment_status == "PENDING"
        )
        vendor_approved = sum(int(b.approved_paise) for b in bills)
        vendor_paid = sum(
            int(p.amount_paise)
            for p in payments
            if p.kind == "VENDOR" and p.payment_status == "CONFIRMED"
        )
        result["planner"] = {
            "client_name": contract.client_name if contract else None,
            "contract_total_paise": contract_total,
            "client_confirmed_paise": client_confirmed,
            "client_pending_paise": client_pending,
            "client_balance_due_paise": contract_total - client_confirmed,
            "vendor_approved_paise": vendor_approved,
            "vendor_paid_paise": vendor_paid,
            "vendor_unpaid_paise": vendor_approved - vendor_paid,
            "margin_paise": contract_total - vendor_approved,
            "cash_flow_paise": client_confirmed - vendor_paid,
        }

    return result

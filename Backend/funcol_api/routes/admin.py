"""Secure server-rendered responsive Web Admin Panel (/admin)."""
from __future__ import annotations

import secrets
from datetime import datetime
from functools import wraps

from flask import (
    Blueprint,
    flash,
    redirect,
    render_template,
    request,
    session,
    url_for,
)
from sqlalchemy import select

from ..app import get_db
from ..errors import ApiError
from ..models import (
    AdminAuditLog,
    Customer,
    Device,
    Event,
    EventActivation,
    EventOrder,
    PricingConfig,
    PromoCode,
)
from ..services.admin_service import (
    admin_revoke_device,
    authenticate_admin,
    bootstrap_first_admin,
    create_manual_event_activation,
    create_or_update_promo_code,
    get_dashboard_metrics,
    has_any_admin,
    issue_admin_recovery_token,
    mark_activation_refunded,
    save_pricing_config,
    search_customers,
    set_customer_status,
)

admin_bp = Blueprint("admin", __name__)


def _csrf_token() -> str:
    tok = session.get("_admin_csrf")
    if not tok:
        tok = secrets.token_urlsafe(32)
        session["_admin_csrf"] = tok
    return tok


def _verify_csrf() -> None:
    expected = session.get("_admin_csrf", "")
    supplied = request.form.get("csrf_token") or request.headers.get("X-CSRF-Token") or ""
    if not expected or not supplied or not secrets.compare_digest(expected, supplied):
        raise ApiError("CSRF_FAILED", "Invalid or missing CSRF token.", status_code=403)


def _require_admin(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        if not session.get("admin_id"):
            if not has_any_admin(get_db()):
                return redirect(url_for("admin.setup_admin"))
            return redirect(url_for("admin.login"))
        return fn(*args, **kwargs)

    return wrapper


def _rupees_to_paise(raw: str | None) -> int | None:
    if raw is None or not str(raw).strip():
        return None
    val = float(str(raw).strip())
    return max(0, int(round(val * 100)))


def _parse_dt_local(raw: str | None) -> datetime | None:
    if not raw or not raw.strip():
        return None
    cleaned = raw.strip().replace("T", " ")
    for fmt in ("%Y-%m-%d %H:%M", "%Y-%m-%d %H:%M:%S", "%Y-%m-%d"):
        try:
            return datetime.strptime(cleaned, fmt)
        except ValueError:
            continue
    return None


@admin_bp.app_context_processor
def _inject_admin_helpers():
    return {
        "csrf_token": _csrf_token,
        "paise_to_inr": lambda p: f"₹{(int(p or 0) / 100):,.2f}",
        "admin_display_name": session.get("admin_display_name", ""),
    }


@admin_bp.route("/setup", methods=["GET", "POST"])
def setup_admin():
    db = get_db()
    if has_any_admin(db):
        flash("Admin account is already configured. Please sign in.", "info")
        return redirect(url_for("admin.login"))

    if request.method == "POST":
        _verify_csrf()
        username = request.form.get("username", "")
        display_name = request.form.get("display_name", "")
        password = request.form.get("password", "")
        confirm = request.form.get("confirm_password", "")
        if password != confirm:
            flash("Passwords do not match.", "error")
            return render_template("admin/setup.html"), 400
        try:
            admin = bootstrap_first_admin(
                db, username, display_name, password, ip_address=request.remote_addr
            )
            session.clear()
            session["admin_id"] = admin.admin_id
            session["admin_username"] = admin.username
            session["admin_display_name"] = admin.display_name
            _csrf_token()
            flash("First admin account created successfully.", "success")
            return redirect(url_for("admin.dashboard"))
        except ApiError as exc:
            flash(exc.message, "error")
            return render_template("admin/setup.html"), exc.status_code

    return render_template("admin/setup.html")


@admin_bp.route("/login", methods=["GET", "POST"])
def login():
    db = get_db()
    if not has_any_admin(db):
        return redirect(url_for("admin.setup_admin"))

    if request.method == "POST":
        _verify_csrf()
        username = request.form.get("username", "")
        password = request.form.get("password", "")
        admin_info = authenticate_admin(db, username, password)
        if admin_info is None:
            flash("Invalid admin username or password.", "error")
            return render_template("admin/login.html"), 401
        session.clear()
        session["admin_id"] = admin_info["admin_id"]
        session["admin_username"] = admin_info["username"]
        session["admin_display_name"] = admin_info["display_name"]
        _csrf_token()
        return redirect(url_for("admin.dashboard"))

    return render_template("admin/login.html")


@admin_bp.post("/logout")
@_require_admin
def logout():
    _verify_csrf()
    session.clear()
    return redirect(url_for("admin.login"))


@admin_bp.get("/")
@_require_admin
def dashboard():
    metrics = get_dashboard_metrics(get_db())
    return render_template("admin/dashboard.html", metrics=metrics)


@admin_bp.get("/customers")
@_require_admin
def customers_list():
    q = request.args.get("q", "").strip()
    customers = search_customers(get_db(), q)
    return render_template("admin/customers.html", customers=customers, query=q)


@admin_bp.get("/customers/<customer_id>")
@_require_admin
def customer_detail(customer_id: str):
    db = get_db()
    cust = db.get(Customer, customer_id)
    if cust is None:
        flash("Customer not found.", "error")
        return redirect(url_for("admin.customers_list"))

    devices = db.execute(
        select(Device)
        .where(Device.customer_id == customer_id)
        .order_by(Device.created_at.desc())
    ).scalars().all()
    events = db.execute(
        select(Event)
        .where(Event.customer_id == customer_id)
        .order_by(Event.event_date.desc())
    ).scalars().all()
    orders = db.execute(
        select(EventOrder, EventActivation)
        .outerjoin(EventActivation, EventOrder.order_id == EventActivation.order_id)
        .where(EventOrder.customer_id == customer_id)
        .order_by(EventOrder.created_at.desc())
    ).all()
    issued_token = session.pop("last_recovery_token", None)
    return render_template(
        "admin/customer_detail.html",
        customer=cust,
        devices=devices,
        events=events,
        orders=orders,
        issued_recovery_token=issued_token,
    )


@admin_bp.post("/customers/<customer_id>/status")
@_require_admin
def post_customer_status(customer_id: str):
    _verify_csrf()
    action = request.form.get("action", "suspend").lower()
    reason = request.form.get("reason", "")
    try:
        set_customer_status(
            get_db(),
            admin_id=session["admin_id"],
            customer_id=customer_id,
            suspend=(action == "suspend"),
            reason=reason,
            ip_address=request.remote_addr,
        )
        flash(
            "Customer suspended." if action == "suspend" else "Customer reactivated.",
            "success",
        )
    except ApiError as exc:
        flash(exc.message, "error")
    return redirect(url_for("admin.customer_detail", customer_id=customer_id))


@admin_bp.post("/customers/<customer_id>/recovery-token")
@_require_admin
def post_customer_recovery_token(customer_id: str):
    _verify_csrf()
    reason = request.form.get("reason", "")
    try:
        tok = issue_admin_recovery_token(
            get_db(),
            admin_id=session["admin_id"],
            customer_id=customer_id,
            reason=reason,
            ip_address=request.remote_addr,
        )
        session["last_recovery_token"] = tok
        flash("One-time recovery token generated (valid 2 hours). Share securely with the customer.", "success")
    except ApiError as exc:
        flash(exc.message, "error")
    return redirect(url_for("admin.customer_detail", customer_id=customer_id))


@admin_bp.post("/customers/<customer_id>/manual-activation")
@_require_admin
def post_manual_activation(customer_id: str):
    _verify_csrf()
    profile = request.form.get("profile", "FAMILY")
    activation_type = request.form.get("activation_type", "COMPLIMENTARY")
    amount_paise = _rupees_to_paise(request.form.get("amount_inr")) or 0
    payment_ref = request.form.get("payment_ref", "")
    reason = request.form.get("reason", "")
    try:
        order, _ = create_manual_event_activation(
            get_db(),
            admin_id=session["admin_id"],
            customer_id=customer_id,
            raw_profile=profile,
            activation_type=activation_type,
            amount_paise=amount_paise,
            payment_ref=payment_ref,
            reason=reason,
            ip_address=request.remote_addr,
        )
        flash(
            f"Manual activation created (Order {order.order_id}). Customer can now create 1 {order.profile} event.",
            "success",
        )
    except ApiError as exc:
        flash(exc.message, "error")
    return redirect(url_for("admin.customer_detail", customer_id=customer_id))


@admin_bp.post("/devices/<device_id>/revoke")
@_require_admin
def post_revoke_device(device_id: str):
    _verify_csrf()
    customer_id = request.form.get("customer_id", "")
    reason = request.form.get("reason", "Revoked by admin")
    try:
        admin_revoke_device(
            get_db(),
            admin_id=session["admin_id"],
            device_id=device_id,
            reason=reason,
            ip_address=request.remote_addr,
        )
        flash("Device revoked successfully.", "success")
    except ApiError as exc:
        flash(exc.message, "error")
    if customer_id:
        return redirect(url_for("admin.customer_detail", customer_id=customer_id))
    return redirect(url_for("admin.customers_list"))


@admin_bp.get("/events")
@_require_admin
def events_list():
    db = get_db()
    rows = db.execute(
        select(Event, Customer, EventActivation)
        .join(Customer, Event.customer_id == Customer.customer_id)
        .outerjoin(EventActivation, Event.order_id == EventActivation.order_id)
        .order_by(Event.event_date.desc())
        .limit(200)
    ).all()
    return render_template("admin/events.html", rows=rows)


@admin_bp.route("/pricing", methods=["GET", "POST"])
@_require_admin
def pricing_page():
    db = get_db()
    if request.method == "POST":
        _verify_csrf()
        form_kind = request.form.get("form_kind", "pricing")
        try:
            if form_kind == "pricing":
                save_pricing_config(
                    db,
                    admin_id=session["admin_id"],
                    raw_profile=request.form.get("profile", "FAMILY"),
                    fee_paise=_rupees_to_paise(request.form.get("fee_inr")) or 0,
                    promo_fee_paise=_rupees_to_paise(request.form.get("promo_fee_inr")),
                    promo_label=request.form.get("promo_label"),
                    promo_starts_at=_parse_dt_local(request.form.get("promo_starts_at")),
                    promo_ends_at=_parse_dt_local(request.form.get("promo_ends_at")),
                    free_activation_enabled=(request.form.get("free_activation_enabled") == "on"),
                    is_active=(request.form.get("is_active") == "on"),
                    ip_address=request.remote_addr,
                )
                flash("Pricing configuration saved.", "success")
            elif form_kind == "promo":
                dtype = request.form.get("discount_type", "FREE").upper()
                raw_val = request.form.get("discount_value", "0")
                dval = (
                    _rupees_to_paise(raw_val) or 0
                    if dtype == "FIXED"
                    else int(float(raw_val or 0))
                )
                max_red_raw = request.form.get("max_redemptions", "").strip()
                max_red = int(max_red_raw) if max_red_raw else None
                create_or_update_promo_code(
                    db,
                    admin_id=session["admin_id"],
                    code_raw=request.form.get("code", ""),
                    profile_scope=request.form.get("profile_scope", "ALL"),
                    discount_type=dtype,
                    discount_value=dval,
                    max_redemptions=max_red,
                    valid_until=_parse_dt_local(request.form.get("valid_until")),
                    notes=request.form.get("notes"),
                    is_active=(request.form.get("is_active") == "on"),
                    ip_address=request.remote_addr,
                )
                flash("Promo code saved.", "success")
        except (ApiError, ValueError) as exc:
            flash(getattr(exc, "message", str(exc)), "error")
        return redirect(url_for("admin.pricing_page"))

    family_cfg = db.get(PricingConfig, "FAMILY")
    planner_cfg = db.get(PricingConfig, "PLANNER")
    promos = db.execute(select(PromoCode).order_by(PromoCode.created_at.desc())).scalars().all()
    return render_template(
        "admin/pricing.html",
        family_cfg=family_cfg,
        planner_cfg=planner_cfg,
        promos=promos,
    )


@admin_bp.get("/payments")
@_require_admin
def payments_page():
    db = get_db()
    mode_filter = request.args.get("mode", "ALL").upper()
    stmt = (
        select(EventOrder, EventActivation, Customer, Event)
        .join(Customer, EventOrder.customer_id == Customer.customer_id)
        .outerjoin(EventActivation, EventOrder.order_id == EventActivation.order_id)
        .outerjoin(Event, EventOrder.order_id == Event.order_id)
    )
    if mode_filter in {"LIVE", "TEST"}:
        stmt = stmt.where(EventOrder.payment_mode == mode_filter)
    rows = db.execute(stmt.order_by(EventOrder.created_at.desc()).limit(200)).all()
    return render_template("admin/payments.html", rows=rows, mode_filter=mode_filter)


@admin_bp.post("/payments/<order_id>/refund")
@_require_admin
def post_refund(order_id: str):
    _verify_csrf()
    reason = request.form.get("reason", "")
    refund_ref = request.form.get("refund_ref", "")
    try:
        mark_activation_refunded(
            get_db(),
            admin_id=session["admin_id"],
            order_id=order_id,
            reason=reason,
            refund_ref=refund_ref,
            ip_address=request.remote_addr,
        )
        flash("Activation marked as refunded.", "success")
    except ApiError as exc:
        flash(exc.message, "error")
    return redirect(url_for("admin.payments_page"))


@admin_bp.get("/audit")
@_require_admin
def audit_page():
    logs = (
        get_db()
        .execute(select(AdminAuditLog).order_by(AdminAuditLog.created_at.desc()).limit(250))
        .scalars()
        .all()
    )
    return render_template("admin/audit.html", logs=logs)

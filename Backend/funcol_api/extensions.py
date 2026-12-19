"""SQLAlchemy engine and scoped session management."""
from __future__ import annotations

from sqlalchemy import create_engine, event
from sqlalchemy.engine import Engine
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker


class Base(DeclarativeBase):
    """Base ORM declarative model class."""


def create_db_engine(database_url: str) -> Engine:
    """Create a SQLAlchemy engine tuned for MySQL/MariaDB on cPanel or SQLite in tests."""
    if not database_url:
        raise ValueError("DATABASE_URL is not configured.")

    connect_args: dict = {}
    engine_kwargs: dict = {
        "future": True,
        "pool_pre_ping": True,
    }

    if database_url.startswith("sqlite"):
        connect_args["check_same_thread"] = False
        engine_kwargs["connect_args"] = connect_args
    else:
        # cPanel shared hosting MySQL typically drops idle connections aggressively
        engine_kwargs["pool_recycle"] = 280
        engine_kwargs["pool_size"] = 5
        engine_kwargs["max_overflow"] = 10

    engine = create_engine(database_url, **engine_kwargs)

    if database_url.startswith("sqlite"):

        @event.listens_for(engine, "connect")
        def _enable_sqlite_fks(dbapi_connection, _connection_record):
            cursor = dbapi_connection.cursor()
            cursor.execute("PRAGMA foreign_keys=ON;")
            cursor.close()

    return engine


def create_session_factory(engine: Engine) -> sessionmaker[Session]:
    return sessionmaker(
        bind=engine,
        autoflush=False,
        autocommit=False,
        expire_on_commit=False,
    )

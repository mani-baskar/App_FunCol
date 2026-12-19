"""Passenger WSGI entry point for cPanel Python Application hosting.

Works directly when the contents of Backend/ are published to the root of the
Publish branch (e.g. /home/<user>/api.funcol.kallah.in/passenger_wsgi.py).
"""
from __future__ import annotations

import os
import sys
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
if str(BASE_DIR) not in sys.path:
    sys.path.insert(0, str(BASE_DIR))

try:
    from dotenv import load_dotenv

    env_file = BASE_DIR / ".env"
    if env_file.exists():
        load_dotenv(dotenv_path=env_file, override=False)
except Exception:
    # python-dotenv is optional if env vars are configured directly in cPanel UI
    pass

from funcol_api.app import create_app

application = create_app()

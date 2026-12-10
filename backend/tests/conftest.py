import os

import pytest
from fastapi.testclient import TestClient

# FastAPI's TestClient sends Host: testserver. Allowed in tests only.
os.environ["JOURNAL_ALLOWED_HOSTS"] = "testserver"

from app.main import create_app  # noqa: E402


@pytest.fixture
def app(tmp_path):
    return create_app(db_path=tmp_path / "t.db", static_dir=tmp_path / "none")


@pytest.fixture
def client(app):
    with TestClient(app) as c:
        yield c

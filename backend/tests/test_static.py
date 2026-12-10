import pytest
from fastapi.testclient import TestClient

from app.main import create_app


@pytest.fixture
def spa(tmp_path):
    dist = tmp_path / "dist"
    (dist / "assets").mkdir(parents=True)
    (dist / "index.html").write_text("<html>app</html>")
    (dist / "assets" / "x.js").write_text("js")
    (tmp_path / "secret.txt").write_text("nope")
    with TestClient(create_app(db_path=tmp_path / "t.db", static_dir=dist)) as c:
        yield c


def test_serves_index_for_client_routes(spa):
    assert spa.get("/habits").text == "<html>app</html>"
    assert spa.get("/").text == "<html>app</html>"


def test_serves_assets(spa):
    assert spa.get("/assets/x.js").text == "js"


def test_unknown_api_path_is_404_not_index(spa):
    assert spa.get("/api/nope").status_code == 404


def test_no_path_traversal(spa):
    assert spa.get("/..%2Fsecret.txt").text == "<html>app</html>"

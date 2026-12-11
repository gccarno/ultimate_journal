import importlib.util
from pathlib import Path

from app.server import load_env_file, server_options

ROOT = Path(__file__).resolve().parents[2]


def test_load_env_file(tmp_path, monkeypatch):
    monkeypatch.delenv("JT_NEW", raising=False)
    monkeypatch.delenv("JT_QUOTED", raising=False)
    monkeypatch.setenv("JT_PRESET", "mine")
    f = tmp_path / ".env"
    f.write_text("# comment\n\nJT_NEW=value\nJT_PRESET=from-file\nJT_QUOTED=\"a b\"\n", encoding="utf-8")
    load_env_file(f)
    import os
    assert os.environ["JT_NEW"] == "value"
    assert os.environ["JT_PRESET"] == "mine"
    assert os.environ["JT_QUOTED"] == "a b"


def test_load_env_file_missing_is_fine(tmp_path):
    load_env_file(tmp_path / "nope.env")


def test_server_options(monkeypatch):
    monkeypatch.delenv("JOURNAL_HOST", raising=False)
    monkeypatch.delenv("JOURNAL_PORT", raising=False)
    assert server_options() == {"host": "127.0.0.1", "port": 8000}
    monkeypatch.setenv("JOURNAL_HOST", "0.0.0.0")
    monkeypatch.setenv("JOURNAL_PORT", "8080")
    assert server_options() == {"host": "0.0.0.0", "port": 8080}


def test_render_env_merge_keeps_unrelated_lines(tmp_path):
    spec = importlib.util.spec_from_file_location("render_env", ROOT / "scripts" / "render_env.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    f = tmp_path / ".env"
    f.write_text("# keep me\nJOURNAL_DB=/x.db\nJOURNAL_FIREBASE_API_KEY=old\n", encoding="utf-8")
    mod.merge_env(f, {"JOURNAL_FIREBASE_API_KEY": "new", "JOURNAL_FIREBASE_PROJECT": "p"})
    assert f.read_text(encoding="utf-8").splitlines() == [
        "# keep me", "JOURNAL_DB=/x.db", "JOURNAL_FIREBASE_API_KEY=new", "JOURNAL_FIREBASE_PROJECT=p"]

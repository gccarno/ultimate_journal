"""Write the app's config from `terraform output` in infra/.

Run after `terraform apply` (from backend/, so uv's Python is used):
    uv run python ../scripts/render_env.py

Writes (both gitignored):
    backend/.env                      JOURNAL_FIREBASE_* (existing unrelated keys are kept)
    android/app/google-services.json  only once the Android app exists (Phase 3)
"""

from __future__ import annotations

import json
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def tf_outputs(infra: Path) -> dict:
    out = subprocess.run(["terraform", f"-chdir={infra}", "output", "-json"],
                         check=True, capture_output=True, text=True).stdout
    return {k: v["value"] for k, v in json.loads(out).items()}


def merge_env(path: Path, values: dict[str, str]) -> None:
    lines, seen = [], set()
    if path.exists():
        for line in path.read_text(encoding="utf-8").splitlines():
            key = line.split("=", 1)[0].strip()
            if key in values:
                lines.append(f"{key}={values[key]}")
                seen.add(key)
            else:
                lines.append(line)
    lines += [f"{k}={v}" for k, v in values.items() if k not in seen]
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> int:
    out = tf_outputs(ROOT / "infra")
    web = out["firebase_web_config"]
    env = ROOT / "backend" / ".env"
    merge_env(env, {
        "JOURNAL_FIREBASE_API_KEY": web["apiKey"],
        "JOURNAL_FIREBASE_PROJECT": web["projectId"],
        "JOURNAL_FIREBASE_AUTH_DOMAIN": web["authDomain"],
        "JOURNAL_FIREBASE_APP_ID": web["appId"],
    })
    print(f"wrote {env.relative_to(ROOT)} (JOURNAL_FIREBASE_*)")
    app_dir = ROOT / "android" / "app"
    if app_dir.is_dir():
        (app_dir / "google-services.json").write_text(out["google_services_json"], encoding="utf-8")
        print("wrote android/app/google-services.json")
    else:
        print("android/app/ doesn't exist yet; in Phase 3 rerun this to write android/app/google-services.json")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

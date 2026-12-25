"""Markdown export laid out for AI summaries, and the JSON backup format.

User text is always written as `> ` blockquotes so a line starting with '#' can't become a heading."""

from __future__ import annotations

import json
import re
from datetime import date as _date

from app.core.content import RowsField, WorksheetTemplate

SLOT_FIELDS = {"morning": [("intention", "Intention")], "evening": [("went_well", "What went well")]}


def quote(text: str) -> str:
    return "\n".join(f"> {line}" if line.strip() else ">" for line in text.strip("\n").split("\n"))


_BLOCK_START = re.compile(r"^(#|>|[-*+] |\d+[.)] )")


def inline(text: str) -> str:
    """User text shown inline (names, prompt text): one line, and never read as a heading/quote/list."""
    one = " ".join(str(text).split())
    return "\\" + one if _BLOCK_START.match(one) else one


def _num(v: float) -> str:
    return str(int(v)) if float(v).is_integer() else f"{v:g}"


def _block(label: str, text: str | None) -> str | None:
    return f"**{label}**\n{quote(text)}" if text and text.strip() else None


def _entry(e: dict) -> list[str]:
    title = e["slot"].capitalize() + (f": mood {e['mood']}/10" if e.get("mood") else "")
    parts = [f"### {title}"]
    fields = dict(e.get("fields") or {})
    for key, label in SLOT_FIELDS[e["slot"]]:
        parts.append(_block(label, fields.pop(key, None)))
    answer = fields.pop("answer", None)
    if e.get("prompt_text") and answer and answer.strip():
        parts.append(f"**Prompt:** {inline(e['prompt_text'])}\n{quote(answer)}")
    for key, text in sorted(fields.items()):
        parts.append(_block(inline(key.replace("_", " ").capitalize()), text))
    return [p for p in parts if p]


def _habit_item(h: dict, value: float) -> str | None:
    """One habit line, or None when there is nothing to say (a bad yes/no habit on a clean day)."""
    bad = h.get("polarity") == "bad"
    if h["kind"] == "boolean":
        if bad:
            return f"{inline(h['name'])}: slipped" if value >= 1 else None
        return f"{inline(h['name'])} {'✓' if value >= 1 else '✗'}"
    unit = f" {inline(h['unit'])}" if h.get("unit") else ""
    if h.get("target") is None:  # tracking only
        return f"{inline(h['name'])} {_num(value)}{unit}"
    if bad:
        return f"{inline(h['name'])} {_num(value)}/{_num(h['target'])}{unit} (limit) {'✓' if value <= h['target'] else '✗'}"
    return f"{inline(h['name'])} {_num(value)}/{_num(h['target'])}{unit} {'✓' if value >= h['target'] else '✗'}"


def _thought(t: dict, names: dict[str, str]) -> list[str]:
    parts = ["### Thought record", _block("Situation", t.get("situation")),
             _block("Automatic thought", t.get("automatic_thought"))]
    if t.get("emotions"):
        emos = ", ".join(f"{inline(em['name'])} {em['before']}" + (f" → {em['after']}" if em.get("after") is not None else "")
                         for em in t["emotions"])
        parts.append(f"**Emotions:** {emos}")
    if t.get("distortions"):
        parts.append("**Thinking traps:** " + ", ".join(names.get(d, d) for d in t["distortions"]))
    for key, label in (("evidence_for", "Evidence for"), ("evidence_against", "Evidence against"),
                       ("balanced_thought", "Balanced thought")):
        parts.append(_block(label, t.get(key)))
    return [p for p in parts if p]


def _rows(f: RowsField, rows: list[dict]) -> str:
    """One quoted list item per row: the first column, then the others that are filled in."""
    lines = []
    for row in rows:
        first, *rest = f.all_columns
        cells = [f"{c.label}: {' '.join(str(row[c.id]).split())}" for c in rest if row.get(c.id) not in (None, "")]
        name = " ".join(str(row.get(first.id) or "").split())
        lines.append("- " + "; ".join([name or "(blank)", *cells]))
    return "\n".join(lines)


def _worksheet(w: dict, template: WorksheetTemplate | None) -> list[str]:
    parts = [f"### {inline(template.name if template else w['template_id'])}"]
    answers = {k: v for k, v in (w.get("answers") or {}).items() if v is not None}
    for f in template.fields if template else ():
        value = answers.pop(f.id, None)
        if value is None:
            continue
        if f.kind == "split":
            parts.append(f"**{f.label}:** {f.left} {value}, {f.right} {100 - value}")
        elif f.kind == "rows":
            parts.append(_block(f.label, _rows(f, value)))
        else:
            parts.append(_block(f.label, value))
    for key, value in sorted(answers.items()):  # answers a newer version saved
        text = value if isinstance(value, str) else json.dumps(value, ensure_ascii=False)
        parts.append(_block(inline(key), text))
    return [p for p in parts if p]


def render_markdown(start: str, end: str, entries: list[dict], habits: list[dict], checkins: list[dict],
                    thoughts: list[dict], distortions: dict[str, str], exported_at: str,
                    worksheets: list[dict], templates: dict[str, WorksheetTemplate]) -> str:
    """`habits` includes archived ones; `distortions` maps id -> display name; `templates` is keyed by id."""
    by_habit = {h["id"]: h for h in habits}
    checkins = [c for c in checkins if c["habit_id"] in by_habit and _habit_item(by_habit[c["habit_id"]], c["value"])]
    days = sorted({e["date"] for e in entries} | {c["date"] for c in checkins if c["habit_id"] in by_habit}
                  | {t["date"] for t in thoughts} | {w["date"] for w in worksheets})
    n = len(days)
    out = [f"# Journal export: {start} to {end}",
           f"_Generated {exported_at}. {n} day{'' if n == 1 else 's'} with entries._"]
    if not days:
        out.append("_No entries in this range._")
    for d in days:
        out.append(f"## {d} ({_date.fromisoformat(d).strftime('%A')})")
        for slot in ("morning", "evening"):
            for e in entries:
                if e["date"] == d and e["slot"] == slot:
                    out.extend(_entry(e))
        day_checks = sorted((c for c in checkins if c["date"] == d and c["habit_id"] in by_habit),
                            key=lambda c: (by_habit[c["habit_id"]]["sort"], by_habit[c["habit_id"]]["name"]))
        if day_checks:
            out += ["### Habits", "\n".join(f"- {_habit_item(by_habit[c['habit_id']], c['value'])}" for c in day_checks)]
        for t in thoughts:
            if t["date"] == d:
                out.extend(_thought(t, distortions))
        for w in worksheets:
            if w["date"] == d:
                out.extend(_worksheet(w, templates.get(w["template_id"])))
    return "\n\n".join(out) + "\n"

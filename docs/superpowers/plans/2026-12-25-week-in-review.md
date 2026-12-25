# Week in Review Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Review page with a weekly habit report, a one-click Claude summary, and prompts whose answers are saved.

**Architecture:** `core/review.py` computes the report (pure). `core/claude.py` runs the `claude` command with the text of a
project skill file. `api/reviews.py` joins them to a local-only `weekly_reviews` table. One React page shows it all.

**Tech Stack:** FastAPI, sqlite3, pydantic; React 18, TanStack Query; Claude Code CLI. No new dependencies.

**Spec:** `docs/superpowers/specs/2026-12-25-week-in-review-design.md`

## Global Constraints

- Laptop only: `weekly_reviews` is never in `sync.ORDER` or `mapping.COLUMNS`. No Android or infra changes.
- `week` is a Monday; `today` always comes from the client.
- Journal text goes to `claude` through stdin only, never argv or logs. No DB transaction is open during the call.
- Model `sonnet`, timeout 120 s, one summary at a time, no tools, no session saved.
- Automated tests never run the real `claude`; nobody but the user sends the user's own journal.

## Review Focus

1. An answer typed while a summary runs, saved after its prompt was replaced: the answer is kept (Task 3).
2. Two answers saved at the same moment: neither is lost (Task 3).
3. A habit that began mid-week: that part week doesn't distort the trend (Task 1).
4. Journal text with emoji and accents: reaches `claude` intact on Windows, UTF-8 both ways (Task 2).
5. An unfinished week: figures so far, and no trend (Task 1).

### Task 1: Habit report

**Files:** create `backend/app/core/review.py`, `backend/tests/test_review.py`

**Produces:**
- `week_end(week: str) -> str`; `is_finished(week: str, today: str) -> bool` (today >= Sunday)
- `habit_report(spec: HabitSpec, values: dict[str, float], week: str, today: str) -> dict` returning
  `{"measure": "goal"|"slips"|"total", "weeks": [{"week", "value", "of"} | None] * 8, "trend"}`, oldest first.
  `trend`: `better|worse|steady|up|down|early`, or `None` for an unfinished week.
- `report_text(rows: list[dict]) -> str`, one line per habit, for Claude

- [ ] Write failing tests: 8 weeks, blank before start; goal 10-point threshold both ways and steady; weekly bad habit counts
  slip days, fewer is better; total up/down/steady, including from zero; `early` with one earlier week; mid-week start
  excluded from the average; unfinished week has `trend None`; text contains the figures and trend words.
- [ ] Run `uv run pytest tests/test_review.py`; expect import failure. Implement. Expect PASS. Commit.

### Task 2: Running Claude

**Files:** create `backend/app/core/claude.py`, `.claude/skills/week-review/SKILL.md`, `backend/tests/test_claude.py`

**Produces:** `class ClaudeError(Exception)` with `.kind` in `missing|signed_out|limit|timeout|failed` and a plain message;
`ask(instructions: str, text: str, schema: dict, timeout: int = 120) -> dict`; `skill_text(path: Path) -> str` (no frontmatter)

- [ ] Write failing tests with `shutil.which` and `subprocess.run` replaced: journal text only in `input`, never argv; flags as in
  the spec; `encoding="utf-8"`; each error kind; malformed output is `failed`; frontmatter stripped from the real skill file.
- [ ] Implement, write the skill (`disable-model-invocation: true`). Expect PASS. Commit.

### Task 3: Storage and API

**Files:** create `backend/app/api/reviews.py`, `content/review_prompts.json`, `backend/tests/test_reviews.py`; modify `db.py` (v5),
`store.py`, `backup.py`, `content.py`, `api/export.py` (extract `markdown(conn, content, start, end) -> str`), `main.py`, and
the version and content tests

**Produces:**
- `GET /api/reviews/{week}?today=` returns `{week, end, finished, has_entries, summary, habit_comment, summarized_at, habits, prompts}`;
  each prompt is `{id, text, reason, answer}`
- `POST /api/reviews/{week}/summary` `{today}` returns the same shape; 409 if one is running, 422 if the week is empty, 503 for `ClaudeError`
- `PUT /api/reviews/{week}/answers/{prompt_id}` `{text, reason, answer}` returns 204. It carries the text so an answer to a prompt
  that has just been replaced is still kept (Review Focus 1).
- `app.state.ask_claude`, replaceable in tests

- [ ] Write failing tests: standard prompts before a summary; summary saved, sent text has the worksheet and habit report but not another
  week's text; new summary keeps answered prompts and drops the rest; answer during a summary kept; answer to a replaced prompt kept;
  parallel answers kept; failure changes nothing; non-Monday and future weeks 422; empty week 422; backup round trip;
  v4 upgrade keeps rows; table absent from `ORDER` and `COLUMNS`.
- [ ] Implement; read-modify-write runs under `BEGIN IMMEDIATE`. Full `uv run pytest` passes. Commit.

### Task 4: Review page

**Files:** create `frontend/src/pages/Review.tsx`, `Review.test.tsx`, `frontend/src/components/WeekBars.tsx`,
`frontend/e2e/review.spec.ts`; modify `api.ts`, `types.ts`, `lib/dates.ts` (`mondayOf`, `reviewWeek`), `App.tsx`, `styles.css`,
`backend/tests/e2e_server.py` (fake Claude)

- [ ] Write failing tests: Sunday opens this week, other days last week; no next button past this week; trend words; button disabled
  for an empty week; error shown and the old summary kept; ticking opens an answer; answered prompts start open; answer is saved.
- [ ] Implement. `npm test`, `npm run build`, `npm run e2e` pass; look at screenshots in both lights and at phone width. Commit.

### Task 5: Docs and a real run

- [ ] Update `CLAUDE.md`, `README.md`. Run the real `claude` once through the API with a made-up journal in a temporary database.
- [ ] Review the whole branch diff, rerun all suites, commit.

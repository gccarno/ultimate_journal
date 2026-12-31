# Quotes on the morning and evening check-ins

Status: approved 2026-12-27 (one quote per check-in, shown on both apps; the user asked for a library they can add to, and
for Stoic and philosophical quotes).

## What you see
- One short quote with its author and source at the top of each check-in, above the mood picker.
- A Quotes library (web: linked from Prompts; phone: under More) with the built-in quotes and your own. You can add, edit,
  pause and delete your own. A quote is for the morning, the evening, or both.

## Choosing the day's quote (`core/quotes.py`, `core/Quotes.kt`)
A pure function of the date and the library, so both apps agree and nothing is saved per day:
1. The candidates are the built-in quotes for the slot, in file order, then your active ones added on or before that date
   (by `start_date`, `created_at`, `id`).
2. On the day you add a quote, that quote shows (the newest, if you add several).
3. Otherwise it is candidate `days since 1970-01-01 mod count`.

Adding a quote never changes an earlier day. It does move the rotation on, so a quote may come round early once.
Pausing, editing or deleting your own can change what an earlier day shows. Quotes aren't part of an entry, so that's fine.

## Storage and sync
- New synced table `quotes`: `text`, `author` (may be empty), `slot` (`morning`, `evening`, `both`), `active`, `start_date`
  (local, sent by the client). Backend schema v6, Room v4, Firestore collection `quotes`, last in the sync order.
- The Firestore rules name each collection, so `quotes` must be added there **before** either app is updated. Until then
  everything else still syncs, but each sync ends in an error.
- Built-in quotes ship in `content/quotes.json` and never sync.

## Built-in quotes
30 per slot, from translations in the public domain. Every one was matched word for word against the book's text (Project
Gutenberg, Wikisource) before it went in; only punctuation, bracketed words and a starting capital differ. New ones need
the same check: many popular quotes are misattributed.

## Approaches considered
- **Built-in list plus a synced library (chosen):** works offline, same quote on both devices.
- Fetching from a quotes service: needs a connection, and attributions are unreliable.
- Claude writing them: not real quotes, and laptop only.

## Left out
Favorites, quotes in reminders, and quotes in the Markdown export. JSON backups do include your own quotes.

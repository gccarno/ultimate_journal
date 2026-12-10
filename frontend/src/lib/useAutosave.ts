import { useCallback, useEffect, useRef, useState } from "react";

export type SaveStatus = "idle" | "pending" | "saving" | "saved" | "error";

/** Debounced save: `schedule(v)` saves `v` after `delay` ms of quiet; `flush()` saves now (use on blur). */
export function useAutosave<T>(save: (value: T) => Promise<unknown>, delay = 800) {
  const [status, setStatus] = useState<SaveStatus>("idle");
  const [error, setError] = useState<string | null>(null);
  const pending = useRef<{ value: T } | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const saveRef = useRef(save);
  saveRef.current = save;

  const flush = useCallback(async () => {
    if (timer.current) clearTimeout(timer.current);
    timer.current = null;
    const p = pending.current;
    if (!p) return;
    pending.current = null;
    setStatus("saving");
    try {
      await saveRef.current(p.value);
      setError(null);
      setStatus(pending.current ? "pending" : "saved");
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setStatus("error");
      pending.current ??= p; // keep it so the next change or blur retries
    }
  }, []);

  const schedule = useCallback((value: T) => {
    pending.current = { value };
    setStatus("pending");
    if (timer.current) clearTimeout(timer.current);
    timer.current = setTimeout(() => void flush(), delay);
  }, [delay, flush]);

  useEffect(() => () => { void flush(); }, [flush]); // save on unmount (e.g. switching tab or day)

  return { status, error, schedule, flush };
}

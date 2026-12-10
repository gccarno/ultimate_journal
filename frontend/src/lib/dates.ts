/** Local-calendar date helpers. Dates are YYYY-MM-DD strings; never use toISOString (that's UTC). */

const pad = (n: number) => String(n).padStart(2, "0");

export function toDateStr(d: Date): string {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function parseDate(s: string): Date {
  const [y, m, d] = s.split("-").map(Number);
  return new Date(y, m - 1, d);
}

export function todayLocal(): string {
  return toDateStr(new Date());
}

export function addDays(date: string, n: number): string {
  const d = parseDate(date);
  d.setDate(d.getDate() + n);
  return toDateStr(d);
}

export function weekdayName(date: string): string {
  return parseDate(date).toLocaleDateString("en-US", { weekday: "long" });
}

export function longDate(date: string): string {
  return parseDate(date).toLocaleDateString(undefined, { weekday: "long", month: "long", day: "numeric" });
}

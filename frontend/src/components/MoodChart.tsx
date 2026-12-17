import { useState } from "react";
import { parseDate } from "../lib/dates";
import type { Insights } from "../types";

type Point = Insights["mood"][number];
const W = 640, H = 220, PAD = { l: 28, r: 76, t: 12, b: 26 };
const SERIES = [
  { key: "morning" as const, label: "Morning", color: "var(--series-morning)" },
  { key: "evening" as const, label: "Evening", color: "var(--series-evening)" },
];
const short = (d: string) => parseDate(d).toLocaleDateString(undefined, { month: "short", day: "numeric" });

/** Mood (1-10) by day, morning and evening as two lines. Gaps where a check-in is missing. */
export function MoodChart({ data, start, end }: { data: Point[]; start: string; end: string }) {
  const [hover, setHover] = useState<number | null>(null);
  const t0 = parseDate(start).getTime(), t1 = parseDate(end).getTime();
  const span = Math.max(t1 - t0, 1);
  const x = (d: string) => PAD.l + ((parseDate(d).getTime() - t0) / span) * (W - PAD.l - PAD.r);
  const y = (v: number) => PAD.t + ((10 - v) / 9) * (H - PAD.t - PAD.b);

  const paths = SERIES.map((s) => {
    let d = "", prevDay: number | null = null;
    data.forEach((p) => {
      const v = p[s.key];
      const day = Math.round((parseDate(p.date).getTime() - t0) / 86_400_000);
      if (v == null) { prevDay = null; return; }
      d += `${prevDay !== null && day - prevDay === 1 ? "L" : "M"}${x(p.date).toFixed(1)},${y(v).toFixed(1)}`;
      prevDay = day;
    });
    const last = [...data].reverse().find((p) => p[s.key] != null);
    return { ...s, d, last };
  });
  const h = hover !== null ? data[hover] : null;

  return (
    <figure className="chart">
      <figcaption>Mood by day, 1 to 10</figcaption>
      <ul className="legend">
        {SERIES.map((s) => <li key={s.key}><span className="swatch" style={{ background: s.color }} />{s.label}</li>)}
      </ul>
      <div className="chart-frame">
        <svg viewBox={`0 0 ${W} ${H}`} role="img" aria-label="Line chart of morning and evening mood by day">
          {[1, 5, 10].map((v) => (
            <g key={v} className="gridline">
              <line x1={PAD.l} x2={W - PAD.r} y1={y(v)} y2={y(v)} />
              <text x={PAD.l - 8} y={y(v)} dy="0.32em" textAnchor="end">{v}</text>
            </g>
          ))}
          <text className="axis" x={PAD.l} y={H - 6}>{short(start)}</text>
          <text className="axis" x={W - PAD.r} y={H - 6} textAnchor="end">{short(end)}</text>
          {h && <line className="crosshair" x1={x(h.date)} x2={x(h.date)} y1={PAD.t} y2={H - PAD.b} />}
          {paths.map((s) => (
            <g key={s.key}>
              <path d={s.d} fill="none" stroke={s.color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
              {data.map((p) => p[s.key] != null && (
                <circle key={p.date} cx={x(p.date)} cy={y(p[s.key]!)} r={hover !== null && data[hover] === p ? 5 : 3}
                  fill={s.color} stroke="var(--surface)" strokeWidth={2} />
              ))}
              {s.last && (
                <text className="end-label" x={x(s.last.date) + 10} y={y(s.last[s.key]!)} dy="0.32em">{s.label}</text>
              )}
            </g>
          ))}
          {data.map((p, i) => {
            const prev = i > 0 ? x(data[i - 1].date) : PAD.l, next = i < data.length - 1 ? x(data[i + 1].date) : W - PAD.r;
            const cx = x(p.date);
            return <rect key={p.date} className="hit" x={(prev + cx) / 2} y={0} width={Math.max((next - prev) / 2, 6)} height={H}
              onMouseEnter={() => setHover(i)} onMouseLeave={() => setHover(null)} />;
          })}
        </svg>
        {h && (
          <div className="tooltip" style={{ left: `${(x(h.date) / W) * 100}%` }} role="status">
            <strong>{short(h.date)}</strong>
            {SERIES.map((s) => (
              <span key={s.key}><span className="swatch" style={{ background: s.color }} />{s.label} {h[s.key] ?? "–"}</span>
            ))}
          </div>
        )}
      </div>
      <details className="table-view">
        <summary>Show as a table</summary>
        <table>
          <thead><tr><th scope="col">Date</th><th scope="col">Morning</th><th scope="col">Evening</th></tr></thead>
          <tbody>{data.map((p) => <tr key={p.date}><td>{p.date}</td><td>{p.morning ?? "–"}</td><td>{p.evening ?? "–"}</td></tr>)}</tbody>
        </table>
      </details>
    </figure>
  );
}

/** Single-series horizontal bars with the value written beside each bar. */
export function Bars({ title, rows }: {
  title: string;
  /** `color`: a CSS color for this row's bar (default `--bar`). */
  rows: { key: string; label: string; value: number; max: number; text: string; color?: string }[];
}) {
  return (
    <figure className="chart bars">
      <figcaption>{title}</figcaption>
      <ul>
        {rows.map((r) => (
          <li key={r.key} title={`${r.label}: ${r.text}`}>
            <span className="bar-label">{r.label}</span>
            <span className="bar-track"><span className="bar" style={{ width: `${r.max ? (r.value / r.max) * 100 : 0}%`, ...(r.color ? { background: r.color } : {}) }} /></span>
            <span className="bar-value">{r.text}</span>
          </li>
        ))}
      </ul>
    </figure>
  );
}

import type { ReactNode } from "react";

/** One numbered step of a thought record or worksheet. */
export function Step({ n, title, hint, children }: { n: number; title: string; hint?: string; children: ReactNode }) {
  return (
    <section className="step" aria-labelledby={`step-${n}`}>
      <span className="step-n" aria-hidden="true">{n}</span>
      <div className="step-body">
        <h2 id={`step-${n}`}>{title}</h2>
        {hint && <p className="field-hint">{hint}</p>}
        {children}
      </div>
    </section>
  );
}

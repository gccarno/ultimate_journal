/** A 0 to 100 rating. Until it's answered it rests at `placeholder` (or 50) and shows a dash. */
export function Slider({ label, name, value, placeholder, onChange }: {
  label: string; name: string; value: number | null; placeholder?: number; onChange: (v: number) => void;
}) {
  const id = `slider-${label.replace(/\W+/g, "-")}`;
  const shown = value ?? placeholder ?? 50;
  return (
    <div className={`slider${value == null ? " unset" : ""}`}>
      <label htmlFor={id}>{name}</label>
      {/* A click that leaves the thumb where it is fires no change event, but it is still an answer. */}
      <input id={id} type="range" min={0} max={100} step={5} value={shown} aria-label={label}
        aria-valuetext={value == null ? "Not set" : String(value)}
        onChange={(e) => onChange(Number(e.target.value))}
        onClick={(e) => { if (value == null) onChange(Number(e.currentTarget.value)); }} />
      <output htmlFor={id}>{value ?? "–"}</output>
    </div>
  );
}

interface Props { value: number | null; onChange: (v: number) => void; label?: string }

export function MoodPicker({ value, onChange, label = "How are you feeling?" }: Props) {
  return (
    <fieldset className="mood">
      <legend>{label}</legend>
      <div className="mood-scale" role="radiogroup" aria-label={label}>
        {Array.from({ length: 10 }, (_, i) => i + 1).map((n) => (
          <button
            key={n}
            type="button"
            role="radio"
            aria-checked={value === n}
            aria-label={String(n)}
            className={`mood-dot${value === n ? " on" : ""}`}
            onClick={() => onChange(n)}
          >
            {n}
          </button>
        ))}
      </div>
      <div className="mood-ends" aria-hidden="true"><span>Low</span><span>Great</span></div>
    </fieldset>
  );
}

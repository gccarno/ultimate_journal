import { useId, useRef } from "react";
import { useDictation } from "../lib/useDictation";

interface Props {
  label: string;
  value: string;
  onChange: (value: string) => void;
  onBlur?: () => void;
  multiline?: boolean;
  placeholder?: string;
  hint?: string;
}

/** A text box with a microphone. Dictated words are appended to what's there, never replacing it. */
export function DictationField({ label, value, onChange, onBlur, multiline, placeholder, hint }: Props) {
  const id = useId();
  const valueRef = useRef(value);
  valueRef.current = value;
  const { supported, listening, error, start, stop } = useDictation({
    onText: (text) => {
      const cur = valueRef.current;
      const next = cur ? `${cur.trimEnd()} ${text}` : text;
      valueRef.current = next;
      onChange(next);
    },
  });

  const common = {
    id,
    value,
    placeholder,
    onBlur,
    onChange: (e: { target: { value: string } }) => onChange(e.target.value),
  };

  return (
    <div className="field">
      <div className="field-head">
        <label htmlFor={id}>{label}</label>
        {supported && (
          <button
            type="button"
            className={`mic${listening ? " mic-on" : ""}`}
            aria-label={listening ? "Stop dictation" : "Start dictation"}
            aria-pressed={listening}
            onClick={listening ? stop : start}
          >
            <MicIcon />
            <span className="mic-text">{listening ? "Listening…" : "Dictate"}</span>
          </button>
        )}
      </div>
      {hint && <p className="field-hint">{hint}</p>}
      {multiline ? <textarea rows={4} {...common} /> : <input type="text" {...common} />}
      {error && <p className="field-error" role="alert">{error}</p>}
    </div>
  );
}

function MicIcon() {
  return (
    <svg width="14" height="14" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
      <rect x="9" y="3" width="6" height="11" rx="3" />
      <path d="M5 11a7 7 0 0 0 14 0M12 18v3" />
    </svg>
  );
}

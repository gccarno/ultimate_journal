import type { Distortion } from "../types";

interface Props { distortions: Distortion[]; selected: string[]; onChange: (ids: string[]) => void }

export function DistortionPicker({ distortions, selected, onChange }: Props) {
  const toggle = (id: string) =>
    onChange(selected.includes(id) ? selected.filter((x) => x !== id) : [...selected, id]);
  return (
    <ul className="traps">
      {distortions.map((d) => (
        <li key={d.id}>
          <button type="button" className={`trap${selected.includes(d.id) ? " on" : ""}`} aria-pressed={selected.includes(d.id)}
            aria-describedby={`trap-${d.id}`} onClick={() => toggle(d.id)}>
            {d.name}
          </button>
          <span className="trap-desc" id={`trap-${d.id}`}>{d.description}</span>
        </li>
      ))}
    </ul>
  );
}

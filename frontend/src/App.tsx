import { NavLink, Route, Routes } from "react-router-dom";
import Habits from "./pages/Habits";
import ThoughtRecord from "./pages/ThoughtRecord";
import Today from "./pages/Today";

const Placeholder = ({ name }: { name: string }) => <main className="page"><h1>{name}</h1></main>;

export const NAV = [
  { to: "/", label: "Today" },
  { to: "/habits", label: "Habits" },
  { to: "/history", label: "History" },
  { to: "/insights", label: "Insights" },
  { to: "/prompts", label: "Prompts" },
  { to: "/export", label: "Export" },
];

export default function App() {
  return (
    <div className="shell">
      <nav className="nav" aria-label="Main">
        <span className="brand">Journal</span>
        <ul>
          {NAV.map((n) => (
            <li key={n.to}>
              <NavLink to={n.to} end={n.to === "/"}>{n.label}</NavLink>
            </li>
          ))}
        </ul>
      </nav>
      <Routes>
        <Route path="/" element={<Today />} />
        <Route path="/thought/new" element={<ThoughtRecord />} />
        <Route path="/thought/:id" element={<ThoughtRecord />} />
        <Route path="/habits" element={<Habits />} />
        <Route path="/history" element={<Placeholder name="History" />} />
        <Route path="/insights" element={<Placeholder name="Insights" />} />
        <Route path="/prompts" element={<Placeholder name="Prompts" />} />
        <Route path="/export" element={<Placeholder name="Export" />} />
      </Routes>
    </div>
  );
}

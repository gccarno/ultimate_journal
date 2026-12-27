import { NavLink, Route, Routes } from "react-router-dom";
import { CloudSync } from "./components/CloudSync";
import Export from "./pages/Export";
import Habits from "./pages/Habits";
import History from "./pages/History";
import Insights from "./pages/Insights";
import Prompts from "./pages/Prompts";
import Quotes from "./pages/Quotes";
import Review from "./pages/Review";
import ThoughtRecord from "./pages/ThoughtRecord";
import Today from "./pages/Today";
import Worksheet from "./pages/Worksheet";
import Worksheets from "./pages/Worksheets";

export const NAV = [
  { to: "/", label: "Today" },
  { to: "/habits", label: "Habits" },
  { to: "/worksheets", label: "Worksheets" },
  { to: "/review", label: "Review" },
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
        <CloudSync />
      </nav>
      <Routes>
        <Route path="/" element={<Today />} />
        <Route path="/thought/new" element={<ThoughtRecord />} />
        <Route path="/thought/:id" element={<ThoughtRecord />} />
        <Route path="/worksheets" element={<Worksheets />} />
        <Route path="/worksheets/new/:templateId" element={<Worksheet />} />
        <Route path="/worksheets/:id" element={<Worksheet />} />
        <Route path="/habits" element={<Habits />} />
        <Route path="/history" element={<History />} />
        <Route path="/insights" element={<Insights />} />
        <Route path="/review" element={<Review />} />
        <Route path="/review/:week" element={<Review />} />
        <Route path="/prompts" element={<Prompts />} />
        <Route path="/quotes" element={<Quotes />} />
        <Route path="/export" element={<Export />} />
      </Routes>
    </div>
  );
}

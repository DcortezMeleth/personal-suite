import { Route, Routes, useLocation } from "react-router-dom";
import { PageLayout } from "@delfin/ui";
import { DashboardPage } from "./pages/DashboardPage";
import { EmptyPage } from "./pages/EmptyPage";

// The interface is Polish; code and paths stay English. Down the side like
// every app of the suite (docs/CONVENTIONS.md).
const NAV_GROUPS = [
  {
    label: "Trening",
    items: [
      { label: "Pulpit", href: "/" },
      { label: "Kalendarz", href: "/calendar" },
      { label: "Aktywności", href: "/activities" },
      { label: "Plan", href: "/plan" },
    ],
  },
  {
    label: "Aplikacja",
    items: [{ label: "Ustawienia", href: "/settings" }],
  },
];

export default function App() {
  const { pathname } = useLocation();

  const navGroups = NAV_GROUPS.map((group) => ({
    ...group,
    items: group.items.map((item) => ({ ...item, active: item.href === pathname })),
  }));

  return (
    <PageLayout app="cHART" navGroups={navGroups}>
      <Routes>
        <Route path="/" element={<DashboardPage />} />
        <Route
          path="/calendar"
          element={<EmptyPage title="Kalendarz" purpose="Treningi i odpoczynek, dzień po dniu." />}
        />
        <Route
          path="/activities"
          element={<EmptyPage title="Aktywności" purpose="Wszystkie aktywności ze Stravy i Garmina, każda tylko raz." />}
        />
        <Route
          path="/plan"
          element={<EmptyPage title="Plan" purpose="Plan treningowy i jego realizacja." />}
        />
        <Route
          path="/settings"
          element={<EmptyPage title="Ustawienia" purpose="Połączenia ze Stravą i Garminem oraz preferencje." />}
        />
      </Routes>
    </PageLayout>
  );
}

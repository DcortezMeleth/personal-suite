import { Route, Routes, useLocation } from "react-router-dom";
import { PageLayout } from "@delfin/ui";
import { DashboardPage } from "./pages/DashboardPage";
import { EmptyPage } from "./pages/EmptyPage";

// Down the side like every app of the suite (docs/CONVENTIONS.md).
const NAV_GROUPS = [
  {
    label: "Training",
    items: [
      { label: "Dashboard", href: "/" },
      { label: "Calendar", href: "/calendar" },
      { label: "Activities", href: "/activities" },
      { label: "Plan", href: "/plan" },
    ],
  },
  {
    label: "App",
    items: [{ label: "Settings", href: "/settings" }],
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
          element={<EmptyPage title="Calendar" purpose="Training and rest, day by day." />}
        />
        <Route
          path="/activities"
          element={<EmptyPage title="Activities" purpose="Every activity from Strava and Garmin, once." />}
        />
        <Route
          path="/plan"
          element={<EmptyPage title="Plan" purpose="The training plan, and how it is going." />}
        />
        <Route
          path="/settings"
          element={<EmptyPage title="Settings" purpose="Connections to Strava and Garmin, and preferences." />}
        />
      </Routes>
    </PageLayout>
  );
}

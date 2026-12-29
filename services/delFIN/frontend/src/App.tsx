import { Route, Routes, useLocation } from "react-router-dom";
import { PageLayout } from "@delfin/ui";
import { SpendingDashboard } from "./pages/SpendingDashboard";
import { InvestmentDashboard } from "./pages/InvestmentDashboard";
import { TransactionsPage } from "./pages/TransactionsPage";
import { RulesPage } from "./pages/RulesPage";
import { CategoriesPage } from "./pages/CategoriesPage";
import { TagsPage } from "./pages/TagsPage";

// Down the side like every app of the suite (docs/CONVENTIONS.md), grouped
// by the two halves of the app: where the money went, and where it is.
const NAV_GROUPS = [
  {
    label: "Spending",
    items: [
      { label: "Dashboard", href: "/" },
      { label: "Transactions", href: "/transactions" },
      { label: "Rules", href: "/rules" },
      { label: "Categories", href: "/categories" },
      { label: "Tags", href: "/tags" },
    ],
  },
  {
    label: "Investing",
    items: [{ label: "Portfolio", href: "/investments" }],
  },
];

export default function App() {
  const { pathname } = useLocation();

  const navGroups = NAV_GROUPS.map((group) => ({
    ...group,
    items: group.items.map((item) => ({ ...item, active: item.href === pathname })),
  }));

  return (
    <PageLayout app="delFIN" navGroups={navGroups}>
      <Routes>
        <Route path="/" element={<SpendingDashboard />} />
        <Route path="/transactions" element={<TransactionsPage />} />
        <Route path="/rules" element={<RulesPage />} />
        <Route path="/categories" element={<CategoriesPage />} />
        <Route path="/tags" element={<TagsPage />} />
        <Route path="/investments" element={<InvestmentDashboard />} />
      </Routes>
    </PageLayout>
  );
}

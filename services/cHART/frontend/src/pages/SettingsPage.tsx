import { TownCard } from "../components/TownCard";

/** The app's preferences; its connections join them as they come. */
export function SettingsPage() {
  return (
    <div className="space-y-6">
      <h1 className="text-xl font-semibold text-neutral-900">Ustawienia</h1>
      <TownCard />
    </div>
  );
}

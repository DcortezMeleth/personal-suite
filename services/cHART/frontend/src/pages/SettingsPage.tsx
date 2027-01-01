import { GarminCard } from "../components/GarminCard";

/** The app's connections; preferences join them as they come. */
export function SettingsPage() {
  return (
    <div className="space-y-6">
      <h1 className="text-xl font-semibold text-neutral-900">Ustawienia</h1>
      <GarminCard />
    </div>
  );
}

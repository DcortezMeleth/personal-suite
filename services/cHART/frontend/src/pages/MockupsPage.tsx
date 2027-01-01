import { DataCard } from "@delfin/ui";

/**
 * The proposed screens, drawn by docs/mockups and served as plain files from
 * public/mockups: each page stands alone and touches neither this app's code
 * nor its backend.
 */
const MOCKUPS = [
  { page: "dashboard", name: "Pulpit", shows: "Dzisiejszy dzień, kondycja, zmęczenie i forma, godziny w tygodniu." },
  { page: "calendar", name: "Kalendarz", shows: "Miesiąc i tydzień: plan obok wykonania. Działa też na telefonie." },
  { page: "activity", name: "Aktywność", shows: "Tętno, tempo, strefy, okrążenia i zapisy, z których powstała." },
  { page: "plan", name: "Plan", shows: "Cel, metoda, dni i ułożone tygodnie, z propozycją po opuszczonym treningu." },
  { page: "progress", name: "Postępy", shows: "Tempo przy stałym tętnie i najlepsze czasy na dystansach." },
  { page: "health", name: "Zdrowie", shows: "Sen, tętno spoczynkowe, kroki, stres, Body Battery i VO₂max." },
  { page: "settings", name: "Ustawienia", shows: "Metoda planowania, Garmin i Strava, strefy i progi." },
  { page: "today", name: "Dziś", shows: "Jeszcze nienarysowane." },
];

/** Outside the app's frame: its sidebar would take most of a phone's width. */
export function MockupsPage() {
  return (
    <main className="min-h-screen bg-neutral-100 px-4 py-6">
      <div className="mx-auto max-w-2xl">
        <DataCard title="Makiety">
          <p className="text-neutral-700">
            Propozycje ekranów do przeklikania. Wszystkie dane są zmyślone i nic się nie zapisuje.
          </p>
          <ul className="mt-4 divide-y divide-neutral-200 border-y border-neutral-200">
            {MOCKUPS.map(({ page, name, shows }) => (
              <li key={page}>
                <a href={`/mockups/${page}.html`} className="block px-1 py-3 hover:bg-neutral-50">
                  <span className="font-medium text-primary-600">{name}</span>
                  <span className="block text-sm text-neutral-500">{shows}</span>
                </a>
              </li>
            ))}
          </ul>
          <p className="mt-4 text-sm">
            <a href="/settings" className="text-primary-600 hover:underline">
              Wróć do aplikacji
            </a>
          </p>
        </DataCard>
      </div>
    </main>
  );
}

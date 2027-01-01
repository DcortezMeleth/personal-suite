import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { AlertBanner, ApiError, DataCard } from "@delfin/ui";
import { api, type Town } from "../api/client";

const message = (err: unknown) => (err instanceof ApiError ? err.message : "Serwer nie odpowiada.");

/** Region and country, which tell towns of one name apart. */
const whereabouts = (town: Town) => [town.region, town.country].filter(Boolean).join(", ");

/** The town for the weather: looked up by name, then picked from what was found. */
export function TownCard() {
  // undefined until the server has said whether there is one.
  const [town, setTown] = useState<Town | null | undefined>(undefined);
  const [name, setName] = useState("");
  const [found, setFound] = useState<Town[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api
      .town()
      .then(setTown)
      .catch((err) => setError(message(err)));
  }, []);

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (err) {
      setError(message(err));
    } finally {
      setBusy(false);
    }
  }

  function search(event: FormEvent) {
    event.preventDefault();
    setFound(null);
    void run(async () => setFound(await api.searchTowns(name.trim())));
  }

  const pick = (choice: Town) =>
    run(async () => {
      setTown(await api.saveTown(choice));
      setFound(null);
      setName("");
    });

  const clear = () =>
    run(async () => {
      await api.clearTown();
      setTown(null);
    });

  return (
    <DataCard title="Miejscowość do pogody">
      <div className="space-y-4 text-sm text-neutral-700">
        {error && <AlertBanner level="danger" message={error} />}
        {town && (
          <div className="flex flex-wrap items-center gap-3">
            <p>
              <strong>{town.name}</strong>
              {whereabouts(town) && <span className="text-neutral-500"> · {whereabouts(town)}</span>}
            </p>
            <button
              type="button"
              disabled={busy}
              onClick={clear}
              className="text-danger-500 hover:text-danger-600 disabled:opacity-50"
            >
              Usuń
            </button>
          </div>
        )}
        {town === null && <p>Nie wybrano miejscowości, więc cHART nie pokazuje pogody.</p>}

        <form onSubmit={search} className="flex flex-wrap items-end gap-2">
          <label className="block">
            <span className="mb-1 block text-neutral-500">{town ? "Zmień na" : "Nazwa miejscowości"}</span>
            <input
              value={name}
              onChange={(e) => setName(e.target.value)}
              maxLength={100}
              className="w-64 rounded border border-neutral-300 px-3 py-1.5"
            />
          </label>
          <button
            type="submit"
            disabled={busy || name.trim().length < 2}
            className="rounded bg-primary-500 px-3 py-1.5 text-white hover:bg-primary-600 disabled:cursor-not-allowed disabled:bg-neutral-300"
          >
            Szukaj
          </button>
        </form>

        {found?.length === 0 && <p>Nie znaleziono takiej miejscowości. Sprawdź pisownię.</p>}
        {found && found.length > 0 && (
          <div>
            <p className="mb-1 text-neutral-500">Wybierz właściwą:</p>
            <ul className="divide-y divide-neutral-200 rounded border border-neutral-200">
              {found.map((choice, i) => (
                <li key={i}>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => pick(choice)}
                    className="w-full px-3 py-2 text-left hover:bg-neutral-50 disabled:opacity-50"
                  >
                    {choice.name}
                    {whereabouts(choice) && <span className="text-neutral-500"> · {whereabouts(choice)}</span>}
                  </button>
                </li>
              ))}
            </ul>
          </div>
        )}

        <p className="text-xs text-neutral-500">
          Open-Meteo dostaje szukaną nazwę, a potem tylko współrzędne zaokrąglone do około 11 km. Dokładniejszych cHART
          nie zapisuje.
        </p>
      </div>
    </DataCard>
  );
}

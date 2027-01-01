import { useEffect, useState } from "react";
import { AlertBanner, ApiError, DataCard } from "@delfin/ui";
import { api, type Status } from "../api/client";
import { WeatherCard } from "../components/WeatherCard";

/**
 * Says hello, and whether the backend and its database answer. The one thing
 * worth showing before there is any data.
 */
export function DashboardPage() {
  const [status, setStatus] = useState<Status | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api
      .status()
      .then(setStatus)
      // Without an answer the message is the browser's own, in its language.
      .catch((err) => setError(err instanceof ApiError ? err.message : "Serwer nie odpowiada."));
  }, []);

  return (
    <div className="space-y-6">
      <DataCard title="Pulpit">
        <p className="text-neutral-700">
          Cześć, tu cHART. Na tej stronie pojawi się podsumowanie formy, snu i obciążenia treningowego.
        </p>
        <div className="mt-2 text-sm text-neutral-500">
          {error ? (
            <AlertBanner level="danger" message={error} />
          ) : status ? (
            <p>
              Połączono; baza danych założona{" "}
              {new Date(status.databaseSince).toLocaleDateString("pl-PL", { dateStyle: "long" })}.
            </p>
          ) : (
            <p>Łączenie…</p>
          )}
        </div>
      </DataCard>
      <WeatherCard />
    </div>
  );
}

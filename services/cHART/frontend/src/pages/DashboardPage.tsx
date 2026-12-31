import { useEffect, useState } from "react";
import { AlertBanner, DataCard } from "@delfin/ui";
import { api, type Status } from "../api/client";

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
      .catch((err) => setError(err instanceof Error ? err.message : String(err)));
  }, []);

  return (
    <DataCard title="Dashboard">
      <p className="text-neutral-700">
        Hello from cHART. Fitness, sleep and training load will be summed up here.
      </p>
      <div className="mt-2 text-sm text-neutral-500">
        {error ? (
          <AlertBanner level="danger" message={error} />
        ) : status ? (
          <p>
            Connected; database set up on{" "}
            {new Date(status.databaseSince).toLocaleDateString("en-GB", { dateStyle: "long" })}.
          </p>
        ) : (
          <p>Connecting…</p>
        )}
      </div>
    </DataCard>
  );
}

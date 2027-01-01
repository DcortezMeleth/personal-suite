import { useCallback, useEffect, useState } from "react";
import type { ReactNode } from "react";
import { AlertBanner, ApiError, DataCard } from "@delfin/ui";
import { api, type GarminState, type GarminStatus } from "../api/client";

const KEY_PAGE = "https://connect.garmin.com/app/settings/personalApiToken";

const BADGES: Record<GarminState, { label: string; style: string }> = {
  connected: { label: "✓ Połączono", style: "bg-success-50 text-success-600" },
  expiring_soon: { label: "! Klucz wkrótce wygaśnie", style: "bg-warning-50 text-warning-600" },
  refused: { label: "✕ Garmin odrzucił klucz", style: "bg-danger-50 text-danger-600" },
  unavailable: { label: "! Nie udało się sprawdzić", style: "bg-warning-50 text-warning-600" },
  not_configured: { label: "Niepołączony", style: "bg-neutral-100 text-neutral-700" },
};

let checkUnderWay: Promise<GarminStatus> | null = null;

/**
 * Asks the server, or joins the question already asked. Each one goes on to
 * Garmin, and React's StrictMode mounts the card twice in development. With
 * one at a time, an older answer cannot replace a newer one either.
 */
function checkGarmin(): Promise<GarminStatus> {
  checkUnderWay ??= api.garminStatus().finally(() => {
    checkUnderWay = null;
  });
  return checkUnderWay;
}

/** Whether the connection to Garmin works and, if not, what to do about it. */
export function GarminCard() {
  const [status, setStatus] = useState<GarminStatus | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [checking, setChecking] = useState(true);

  const load = useCallback(() => {
    checkGarmin()
      .then((answer) => {
        setStatus(answer);
        setError(null);
      })
      .catch((err) => {
        setStatus(null);
        setError(err instanceof ApiError ? err.message : "Serwer nie odpowiada.");
      })
      .finally(() => setChecking(false));
  }, []);

  useEffect(load, [load]);

  const badge = status && !checking ? BADGES[status.state] : null;

  return (
    <DataCard
      title="Garmin"
      actions={
        badge && (
          <span className={`rounded-full px-3 py-1 text-xs font-medium ${badge.style}`}>{badge.label}</span>
        )
      }
    >
      <div className="space-y-4 text-sm text-neutral-700">
        <p>Główne źródło danych: aktywności, sen, kroki i tętno.</p>
        {error && <AlertBanner level="danger" message={error} />}
        {checking ? <p className="text-neutral-500">Sprawdzanie połączenia…</p> : status && <Details status={status} />}
        <button
          type="button"
          disabled={checking}
          onClick={() => {
            setChecking(true);
            load();
          }}
          className="rounded-md border border-neutral-300 px-3 py-1.5 font-medium hover:bg-neutral-50 disabled:opacity-50"
        >
          Sprawdź ponownie
        </button>
      </div>
    </DataCard>
  );
}

function Details({ status }: { status: GarminStatus }) {
  switch (status.state) {
    case "not_configured":
      return (
        <>
          <p>cHART nie ma jeszcze klucza do Twoich danych w Garminie. Żeby go połączyć:</p>
          <KeySteps first="Utwórz klucz" />
        </>
      );
    case "connected":
      return <Expiry status={status} />;
    case "expiring_soon":
      return (status.daysLeft ?? 0) < 0 ? (
        <>
          <Expiry status={status} />
          <p>
            Ta data już minęła, a Garmin nadal przyjmuje klucz. Popraw{" "}
            <Code>CHART_GARMIN_API_KEY_EXPIRES</Code> w konfiguracji serwera na datę widoczną w Garmin Connect.
          </p>
        </>
      ) : (
        <>
          <Expiry status={status} />
          <p>Połączenie jeszcze działa. Żeby się nie przerwało, wymień klucz wcześniej:</p>
          <KeySteps first="Usuń stary klucz i utwórz nowy" />
        </>
      );
    case "refused":
      return (
        <>
          <p>
            Garmin nie przyjmuje klucza (odpowiedź {status.httpStatus}).
            {status.reason && (
              <>
                {" "}
                Podany powód: <q lang="en">{status.reason}</q>.
              </>
            )}
          </p>
          {status.expiresOn && <p>Data ważności wpisana w konfiguracji: {longDate(status.expiresOn)}.</p>}
          <p>Klucz mógł wygasnąć, zostać usunięty albo źle przepisany. Żeby połączyć Garmina ponownie:</p>
          <KeySteps first="Usuń stary klucz, jeśli tam jest, i utwórz nowy" />
        </>
      );
    case "unavailable":
      return (
        <>
          <p>
            {status.retryAt
              ? `Garmin prosi o przerwę: było za dużo zapytań. cHART nie będzie go pytać do ${dateAndTime(status.retryAt)}.`
              : status.httpStatus
                ? `Garmin odpowiedział inaczej niż zwykle (odpowiedź ${status.httpStatus}).`
                : "Garmin nie odpowiada."}{" "}
            Nie wiadomo, czy klucz działa. Nie zmieniaj go; spróbuj ponownie {status.retryAt ? "po tym czasie" : "za kilkanaście minut"}.
          </p>
          <Expiry status={status} />
        </>
      );
  }
}

function Expiry({ status }: { status: GarminStatus }) {
  if (status.expiresOn) {
    return (
      <p>
        Klucz ważny do:{" "}
        <strong>{longDate(status.expiresOn)}</strong>
        {(status.daysLeft ?? -1) >= 0 && ` (${daysLeft(status.daysLeft ?? 0)})`}
      </p>
    );
  }
  return (
    <p>
      {status.expiryUnreadable ? "Nie da się odczytać daty ważności klucza" : "Nie podano daty ważności klucza"}, więc
      cHART nie ostrzeże, zanim wygaśnie. Wpisz ją w konfiguracji serwera jako <Code>CHART_GARMIN_API_KEY_EXPIRES</Code>,
      w postaci <Code>RRRR-MM-DD</Code>.
    </p>
  );
}

/** A day, not an instant: read as local time, or it could show the day before. */
function longDate(day: string): string {
  return new Date(`${day}T00:00:00`).toLocaleDateString("pl-PL", { dateStyle: "long" });
}

function dateAndTime(instant: string): string {
  return new Date(instant).toLocaleString("pl-PL", { dateStyle: "long", timeStyle: "short" });
}

function daysLeft(days: number): string {
  if (days === 0) return "dziś";
  return days === 1 ? "został 1 dzień" : `dni do końca: ${days}`;
}

function KeySteps({ first }: { first: string }) {
  return (
    <ol className="list-decimal space-y-1 pl-5">
      <li>
        {first} na stronie{" "}
        <a href={KEY_PAGE} target="_blank" rel="noreferrer" className="text-primary-600 underline">
          Garmin Connect
        </a>
        , najlepiej ważny rok. Garmin pokazuje go tylko raz.
      </li>
      <li>
        Wpisz klucz i datę jego wygaśnięcia w pliku <Code>infra/.env</Code> na serwerze, jako{" "}
        <Code>CHART_GARMIN_API_KEY</Code> i <Code>CHART_GARMIN_API_KEY_EXPIRES</Code>.
      </li>
      <li>Uruchom cHART ponownie i wróć na tę stronę.</li>
    </ol>
  );
}

function Code({ children }: { children: ReactNode }) {
  return <code className="rounded bg-neutral-100 px-1 font-mono text-xs">{children}</code>;
}

import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { AlertBanner, ApiError, DataCard } from "@delfin/ui";
import { api, type Weather, type WeatherHour } from "../api/client";

const MINUTE = 60 * 1000;
const HOUR = 60 * MINUTE;
const HOURS_AHEAD = 5;

/**
 * The weather now, in the next hours and tomorrow, or why it is not known.
 *
 * It keeps up while the page stays open: asked for again when a new hour
 * starts, when the owner comes back to the tab, and a minute after a failure.
 * The server asks Open-Meteo at most once an hour while that answers.
 */
export function WeatherCard() {
  const [weather, setWeather] = useState<Weather | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [now, setNow] = useState(Date.now);

  useEffect(() => {
    let latest = 0;
    // The hour last asked in; null after a failure, so the next look asks again.
    let askedIn: number | null = null;

    function ask() {
      // Only the latest question counts, should an earlier answer come after it.
      const question = ++latest;
      askedIn = hourOf(Date.now());
      api
        .weather()
        .then((answer) => {
          if (question !== latest) return;
          setNow(Date.now());
          setWeather(answer);
          setError(null);
        })
        .catch((err) => {
          if (question !== latest) return;
          askedIn = null;
          setError(err instanceof ApiError ? err.message : "Serwer nie odpowiada.");
        });
    }

    function look() {
      setNow(Date.now());
      if (hourOf(Date.now()) !== askedIn) ask();
    }

    function comeBack() {
      if (document.visibilityState === "visible") ask();
    }

    ask();
    // Every minute rather than once at the full hour: a timer does not count
    // the time a laptop sleeps.
    const timer = setInterval(look, MINUTE);
    document.addEventListener("visibilitychange", comeBack);
    return () => {
      latest++;
      clearInterval(timer);
      document.removeEventListener("visibilitychange", comeBack);
    };
  }, []);

  return (
    <DataCard title={weather && weather.state !== "no_town" ? `Pogoda · ${weather.town}` : "Pogoda"}>
      <div className="space-y-4 text-sm text-neutral-700">
        {error ? (
          <AlertBanner level="danger" message={error} />
        ) : weather ? (
          <Details weather={weather} now={now} />
        ) : (
          <p className="text-neutral-500">Sprawdzanie prognozy…</p>
        )}
      </div>
    </DataCard>
  );
}

function Details({ weather, now }: { weather: Weather; now: number }) {
  switch (weather.state) {
    case "no_town":
      return (
        <p>
          Nie wiem, gdzie trenujesz. Wybierz miejscowość w{" "}
          <Link to="/settings" className="text-primary-600 underline">
            Ustawieniach
          </Link>
          .
        </p>
      );
    case "unavailable":
      return (
        <p>
          <strong>Brak prognozy.</strong> Open-Meteo nie odpowiada. Spróbuj ponownie za jakiś czas.
        </p>
      );
    case "known":
      return <Forecast weather={weather} now={now} />;
  }
}

function Forecast({ weather, now }: { weather: Extract<Weather, { state: "known" }>; now: number }) {
  const { hours, fetchedAt, stale } = weather;
  // The hour under way, then the ones after it, also past midnight.
  const current = hours.findIndex((h) => Date.parse(h.time) + HOUR > now);
  const ahead = current < 0 ? [] : hours.slice(current, current + 1 + HOURS_AHEAD);
  // After today as it is now, not as it was when the server answered: past
  // midnight, until it answers again, there is no tomorrow to show.
  const tomorrow = current < 0 ? [] : hours.filter((h) => day(h) > day(hours[current]));

  return (
    <>
      {stale && (
        <AlertBanner
          level="warning"
          message={`Open-Meteo teraz nie odpowiada. To ostatnia prognoza, z ${clock(fetchedAt)}.`}
        />
      )}
      {ahead.length > 0 && (
        <>
          <p className="flex flex-wrap items-baseline gap-x-4 gap-y-1">
            <strong className="text-2xl text-neutral-900">{degrees(ahead[0].temperature)}</strong>
            <span>odczuwalnie {degrees(ahead[0].feelsLike)}</span>
            <span>wiatr {speed(ahead[0].wind)}</span>
            <span>{ahead[0].precipitation === 0 ? "bez opadów" : `opady ${rain(ahead[0].precipitation)}`}</span>
          </p>
          <div className="overflow-x-auto">
            <table className="w-full max-w-xl text-right tabular-nums">
              <thead className="text-neutral-500">
                <tr>
                  <th className="py-1 text-left font-medium">Godzina</th>
                  <th className="py-1 pl-3 font-medium">Temp.</th>
                  <th className="py-1 pl-3 font-medium">Odczuw.</th>
                  <th className="py-1 pl-3 font-medium">Wiatr</th>
                  <th className="py-1 pl-3 font-medium">Opady</th>
                </tr>
              </thead>
              <tbody>
                {ahead.slice(1).map((h) => (
                  <tr key={h.time} className="border-t border-neutral-100">
                    <td className="py-1 text-left">{clock(h.time)}</td>
                    <td className="py-1 pl-3">{degrees(h.temperature)}</td>
                    <td className="py-1 pl-3">{degrees(h.feelsLike)}</td>
                    <td className="py-1 pl-3">{speed(h.wind)}</td>
                    <td className="py-1 pl-3">{h.precipitation === 0 ? "–" : rain(h.precipitation)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
      {tomorrow.length > 0 && <Tomorrow hours={tomorrow} />}
      <p className="text-xs text-neutral-500">
        Prognoza:{" "}
        <a href="https://open-meteo.com/" target="_blank" rel="noreferrer" className="underline">
          Open-Meteo
        </a>{" "}
        (
        <a
          href="https://creativecommons.org/licenses/by/4.0/"
          target="_blank"
          rel="noreferrer"
          className="underline"
        >
          CC BY 4.0
        </a>
        ), z {clock(fetchedAt)}.
      </p>
    </>
  );
}

/** The whole day in a line: between which temperatures, the strongest wind, all the rain. */
function Tomorrow({ hours }: { hours: WeatherHour[] }) {
  const temperatures = known(hours.map((h) => h.temperature));
  const feelsLike = known(hours.map((h) => h.feelsLike));
  const wind = known(hours.map((h) => h.wind));

  return (
    <p>
      <strong>Jutro:</strong> {range(temperatures)}, odczuwalnie {range(feelsLike)}, wiatr do{" "}
      {speed(wind.length > 0 ? Math.max(...wind) : null)},{" "}
      {wholeDaysRain(hours)}.
    </p>
  );
}

/** The day's sum. With hours missing it is only the least that will fall, and never a promise of none. */
function wholeDaysRain(hours: WeatherHour[]) {
  const falling = known(hours.map((h) => h.precipitation));
  const total = falling.reduce((sum, mm) => sum + mm, 0);
  if (falling.length < hours.length) return total > 0 ? `opady co najmniej ${rain(total)}` : `opady ${UNKNOWN}`;
  return total > 0 ? `opady ${rain(total)}` : "bez opadów";
}

const hourOf = (time: number) => Math.floor(time / HOUR);

// The server writes times as the town's clocks show them, so they are cut out
// rather than converted to the browser's zone.
const day = (h: WeatherHour) => h.time.slice(0, 10);
const clock = (time: string) => time.slice(11, 16);

const known = (values: (number | null)[]) => values.filter((v): v is number => v !== null);

const UNKNOWN = "?";

// Adding zero turns -0 into 0, which would otherwise read "-0".
const whole = (value: number) => (Math.round(value) + 0).toLocaleString("pl-PL");

const degrees = (value: number | null) => (value === null ? UNKNOWN : `${whole(value)} °C`);
const speed = (value: number | null) => (value === null ? UNKNOWN : `${whole(value)} km/h`);
const rain = (value: number | null) =>
  value === null
    ? UNKNOWN
    : `${value.toLocaleString("pl-PL", { minimumFractionDigits: 1, maximumFractionDigits: 1 })} mm`;

const range = (values: number[]) =>
  values.length === 0 ? UNKNOWN : `od ${whole(Math.min(...values))} do ${degrees(Math.max(...values))}`;

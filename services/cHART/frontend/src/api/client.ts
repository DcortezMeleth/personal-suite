// Requests go through the suite's one client (libs/ui/src/api.ts): a failed
// one throws an Error carrying the backend's {"error": "..."} message.
import { request } from "@delfin/ui";

export interface Status {
  app: string;
  /** ISO instant: when this database was set up. */
  databaseSince: string;
}

export interface Town {
  name: string;
  region: string | null;
  country: string | null;
  /** Rounded to one decimal: the server neither keeps nor sends more. */
  coordinates: { latitude: number; longitude: number };
}

export interface WeatherHour {
  /** Local time in the town, with its offset: "2026-01-02T17:00:00+01:00". */
  time: string;
  temperature: number | null;
  feelsLike: number | null;
  /** km/h */
  wind: number | null;
  /** Millimetres during this hour. */
  precipitation: number | null;
}

export type Weather =
  | { state: "no_town" }
  | { state: "unavailable"; town: string }
  | {
      state: "known";
      town: string;
      /** In the town's time, like the hours. */
      fetchedAt: string;
      /** Open-Meteo does not answer now; this is its last forecast. */
      stale: boolean;
      /** Today and tomorrow, from midnight. */
      hours: WeatherHour[];
    };

export const api = {
  status: () => request<Status>("GET", "/status"),
  weather: () => request<Weather>("GET", "/weather"),
  town: () => request<Town | null>("GET", "/settings/town"),
  searchTowns: (name: string) =>
    request<Town[]>("GET", `/settings/town/search?name=${encodeURIComponent(name)}`),
  saveTown: (town: Town) => request<Town>("PUT", "/settings/town", town),
  clearTown: () => request<void>("DELETE", "/settings/town"),
};

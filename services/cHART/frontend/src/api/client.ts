// Requests go through the suite's one client (libs/ui/src/api.ts): a failed
// one throws an Error carrying the backend's {"error": "..."} message.
import { request } from "@delfin/ui";

export interface Status {
  app: string;
  /** ISO instant: when this database was set up. */
  databaseSince: string;
}

export type GarminState = "not_configured" | "connected" | "expiring_soon" | "refused" | "unavailable";

export interface GarminStatus {
  state: GarminState;
  /** Garmin's own words, in English, when it refused the key and gave any. */
  reason: string | null;
  httpStatus: number | null;
  /** An instant: Garmin asked for a pause, and is not asked again before it. */
  retryAt: string | null;
  /** "YYYY-MM-DD", as the owner wrote it in the server's configuration. */
  expiresOn: string | null;
  /** Negative when the date has passed. */
  daysLeft: number | null;
  /** A date was written, but not as YYYY-MM-DD. */
  expiryUnreadable: boolean;
}

export const api = {
  status: () => request<Status>("GET", "/status"),
  garminStatus: () => request<GarminStatus>("GET", "/garmin/status"),
};

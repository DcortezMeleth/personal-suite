// Requests go through the suite's one client (libs/ui/src/api.ts): a failed
// one throws an Error carrying the backend's {"error": "..."} message.
import { request } from "@delfin/ui";

export interface Status {
  app: string;
  /** ISO instant: when this database was set up. */
  databaseSince: string;
}

export const api = {
  status: () => request<Status>("GET", "/status"),
};

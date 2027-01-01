// The apps of the suite, for moving between them (docs/CONVENTIONS.md has
// the slot and hostname rules these follow). Adding an app adds a line here.
export interface SuiteApp {
  /** As written: "belFER". */
  name: string;
  /** Port slot: its dev frontend is on 3000 + slot, the issue worker's on 3100 + slot. */
  slot: number;
  /** Home-lab hostname, under LAB_DOMAIN. */
  host: string;
}

export const SUITE_APPS: SuiteApp[] = [
  { name: "delFIN", slot: 0, host: "finanse" },
  { name: "belFER", slot: 1, host: "plan" },
  { name: "cHART", slot: 2, host: "trening" },
];

export const LAB_DOMAIN = "lab.piernik.dev";

/**
 * Where an app is, seen from where this page is: its home-lab name when this
 * page was reached through the home lab, otherwise the same host and the same
 * run of ports. So the issue worker's apps (3100 + slot) link to each other,
 * never to the owner's (3000 + slot), which hold real data.
 */
export function suiteAppUrl(app: SuiteApp, here: Location = window.location): string {
  if (here.hostname.endsWith(`.${LAB_DOMAIN}`)) return `https://${app.host}.${LAB_DOMAIN}/`;
  return `${here.protocol}//${here.hostname}:${portBase(Number(here.port)) + app.slot}/`;
}

/** Slot 0's port in the run `port` belongs to; 3000 if it is not a slot's port. */
function portBase(port: number): number {
  const slot = port % 100;
  return port >= 3000 && slot <= 9 ? port - slot : 3000;
}

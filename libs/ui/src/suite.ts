// The apps of the suite, for moving between them (docs/CONVENTIONS.md has
// the slot and hostname rules these follow). Adding an app adds a line here.
export interface SuiteApp {
  /** As written: "belFER". */
  name: string;
  /** Port slot: its dev frontend is on 3000 + slot. */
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
 * page was reached through the home lab, its dev server otherwise.
 */
export function suiteAppUrl(app: SuiteApp, here: Location = window.location): string {
  if (here.hostname.endsWith(`.${LAB_DOMAIN}`)) return `https://${app.host}.${LAB_DOMAIN}/`;
  return `${here.protocol}//${here.hostname}:${3000 + app.slot}/`;
}

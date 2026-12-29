import { SUITE_APPS, suiteAppUrl } from "../suite";

export interface NavItem {
  label: string;
  href: string;
  active?: boolean;
}

/**
 * A named set of pages that belong together.
 *
 * The label is a heading, not a control. Eleven items and three headings fit
 * a desktop screen without scrolling, so collapsing them would cost a click
 * to reach anything shut, hide where you are, and remove the overview that is
 * the reason for grouping in the first place. Accordions earn their keep at
 * thirty items or on a phone; this application is neither.
 */
export interface NavGroup {
  label: string;
  items: NavItem[];
}

export interface SideNavProps {
  /** The app's name as written, "belFER": its title, and which app is "here". */
  app: string;
  groups: NavGroup[];
}

/**
 * Navigation down the side rather than across the top, in every app.
 *
 * A top bar holds six comfortably and belFER grew to eleven, several of them
 * phrases rather than words — "Zajęcia międzyoddziałowe" — so the row ran out
 * of width and wrapped. Vertically there is room for every item at once, and
 * room for the labels to stay in each app's own vocabulary instead of being
 * shortened until they fit.
 *
 * The other apps of the suite sit at the foot, by name, so moving between
 * them is one click from anywhere. The names need no translating, which
 * matters with an English app beside a Polish one.
 */
export function SideNav({ app, groups }: SideNavProps) {
  const others = SUITE_APPS.filter((other) => other.name !== app);

  return (
    // Pinned to the viewport rather than as tall as the page: a long page
    // (belFER's week plan) would otherwise carry the foot, and the other
    // apps with it, out of sight, and scroll the navigation away.
    <nav className="sticky top-0 flex h-screen w-60 shrink-0 flex-col gap-6 overflow-y-auto bg-primary-900 px-4 py-6 text-white">
      <span className="px-2 text-xl font-semibold tracking-tight">{app}</span>

      {groups.map((group) => (
        <div key={group.label}>
          <h2 className="px-2 pb-1 text-xs font-semibold uppercase tracking-wider text-blue-300">
            {group.label}
          </h2>
          <ul>
            {group.items.map((item) => (
              <li key={item.href}>
                <a
                  href={item.href}
                  // The current page is marked by a filled block rather than
                  // only by colour: this sits against a dark ground where a
                  // shade of blue is easy to miss.
                  aria-current={item.active ? "page" : undefined}
                  className={`block rounded px-2 py-1.5 text-sm transition-colors ${
                    item.active
                      ? "bg-primary-700 font-medium text-white"
                      : "text-blue-200 hover:bg-primary-800 hover:text-white"
                  }`}
                >
                  {item.label}
                </a>
              </li>
            ))}
          </ul>
        </div>
      ))}

      {others.length > 0 && (
        // At the foot, away from the app's own pages: leaving the app is a
        // different kind of move from going to another of its pages.
        <ul className="mt-auto border-t border-primary-700 pt-4">
          {others.map((other) => (
            <li key={other.name}>
              <a
                href={suiteAppUrl(other)}
                className="block rounded px-2 py-1.5 text-sm font-semibold text-blue-300 transition-colors hover:bg-primary-800 hover:text-white"
              >
                {other.name}
              </a>
            </li>
          ))}
        </ul>
      )}
    </nav>
  );
}

import type { ReactNode } from "react";
import { SideNav, type NavGroup } from "./SideNav";

export interface PageLayoutProps {
  /** The app's name as written, "belFER". */
  app: string;
  navGroups: NavGroup[];
  children: ReactNode;
}

/** Every app's page: its navigation down the side, its content beside it. */
export function PageLayout({ app, navGroups, children }: PageLayoutProps) {
  return (
    <div className="flex min-h-screen bg-neutral-100">
      <SideNav app={app} groups={navGroups} />
      {/* Not centred in the remaining space: a sidebar already anchors the
          page to the left, and centring what is left of it puts the content
          somewhere different on every screen width. */}
      <main className="min-w-0 flex-1 px-4 py-8 sm:px-6 lg:px-8">{children}</main>
    </div>
  );
}

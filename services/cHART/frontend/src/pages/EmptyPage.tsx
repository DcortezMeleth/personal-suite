import { DataCard } from "@delfin/ui";

export interface EmptyPageProps {
  title: string;
  /** What the page will hold, in a sentence. */
  purpose: string;
}

/** A page of the navigation that has nothing behind it yet. */
export function EmptyPage({ title, purpose }: EmptyPageProps) {
  return (
    <DataCard title={title}>
      <p className="text-neutral-700">{purpose}</p>
      <p className="mt-2 text-sm text-neutral-500">Jeszcze nic tu nie ma.</p>
    </DataCard>
  );
}

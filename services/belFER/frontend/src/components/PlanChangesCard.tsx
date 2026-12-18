import { useEffect, useState } from "react";
import { DataCard } from "@delfin/ui";
import { api, type PlanChange, type PlanChanges } from "../api/client";
import { plural } from "../polish";

/**
 * What a re-plan moved, against the version it started from (REPLAN.md §2).
 *
 * The point of re-planning is that people's weeks stay as they were, so the
 * first question about the result is how many did not — and then, for the
 * few that did, which lessons and from where to where, because those are
 * the ones somebody has to be told about.
 */
export function PlanChangesCard({
  schoolId,
  planId,
  version = 0,
}: {
  schoolId: string;
  planId: string;
  /** Bumped when the plan changed under the same id — a hand edit — to ask again. */
  version?: number;
}) {
  const [changes, setChanges] = useState<PlanChanges | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let live = true;
    setChanges(null);
    setFailed(false);
    api
      .planChanges(schoolId, planId)
      .then((c) => live && setChanges(c))
      // The base was deleted, most likely: nothing left to compare with.
      .catch(() => live && setFailed(true));
    return () => {
      live = false;
    };
  }, [schoolId, planId, version]);

  if (failed || !changes) return null;

  const listed = changes.lessons;
  return (
    <DataCard title="Co się zmieniło">
      <p className="text-sm text-neutral-700">
        Względem „{changes.againstName}”: na swoim miejscu zostało{" "}
        <strong className="tabular-nums">{changes.stayed}</strong> z{" "}
        <span className="tabular-nums">{changes.total}</span> lekcji
        {changes.moved > 0 && (
          <>
            , przeniesiono <strong className="tabular-nums">{changes.moved}</strong>
          </>
        )}
        {changes.added > 0 && <>, {count(changes.added, "nowa", "nowe", "nowych")}</>}
        {changes.removed > 0 && <>, {count(changes.removed, "usunięta", "usunięte", "usuniętych")}</>}
        .
        {changes.roomOnly > 0 && (
          <span className="text-neutral-500">
            {" "}
            {count(changes.roomOnly, "lekcja jest", "lekcje są", "lekcji jest")} o tej samej godzinie w innej sali.
          </span>
        )}
      </p>
      {listed.length > 0 && (
        <details className="mt-3" open={listed.length <= 20}>
          <summary className="cursor-pointer text-sm text-primary-600 hover:text-primary-700">
            {count(listed.length, "zmiana", "zmiany", "zmian")} — kto musi się dowiedzieć
          </summary>
          <table className="mt-2 w-full text-sm">
            <thead>
              <tr className="border-b border-neutral-200 text-left text-neutral-500">
                <th className="py-1.5 pr-4 font-medium">Oddział</th>
                <th className="py-1.5 pr-4 font-medium">Przedmiot</th>
                <th className="py-1.5 pr-4 font-medium">Nauczyciel</th>
                <th className="py-1.5 pr-4 font-medium">Było</th>
                <th className="py-1.5 font-medium">Jest</th>
              </tr>
            </thead>
            <tbody>
              {listed.map((l, i) => (
                <tr key={i} className="border-b border-neutral-100">
                  <td className="py-1.5 pr-4">{l.classes.join(", ")}</td>
                  <td className="py-1.5 pr-4">{l.subject}</td>
                  <td className="py-1.5 pr-4 text-neutral-600">{l.teacher ?? "—"}</td>
                  <td className="py-1.5 pr-4 tabular-nums">{slot(l, "from")}</td>
                  <td className="py-1.5 tabular-nums">{slot(l, "to")}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </details>
      )}
    </DataCard>
  );
}

function count(n: number, one: string, few: string, many: string) {
  return `${n} ${plural(n, one, few, many)}`;
}

/** "wtorek, 3. lekcja", or what took its place for a lesson new or gone. */
function slot(l: PlanChange, side: "from" | "to") {
  const at = l[side];
  if (at) return `${at.day.toLowerCase()}, ${at.position}. lekcja`;
  return side === "from" ? "nowa" : "usunięta";
}

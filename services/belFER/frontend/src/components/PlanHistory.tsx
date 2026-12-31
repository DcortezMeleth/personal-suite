import { useState, type ReactNode } from "react";
import { DataCard } from "@delfin/ui";
import type { PlanSummary } from "../api/client";

/**
 * Every plan the school has saved, newest first (ROADMAP 4.5).
 *
 * Each run that keeps the rules is saved and becomes the school's plan, so the
 * earlier ones pile up here: last week's variant, the one before the teacher
 * availability went in. They are worth keeping only if they can be looked at,
 * named, brought back or thrown away — which is everything this offers. The
 * lessons themselves are never edited here.
 */
export function PlanHistory({
  plans,
  shownId,
  busy,
  running,
  locked,
  onShow,
  onMakeCurrent,
  onRename,
  onDelete,
  onReplan,
}: {
  plans: PlanSummary[];
  /** The plan on screen above, so its row can say so. */
  shownId: string | null;
  busy: boolean;
  /** A generation or re-plan is going; another cannot start. */
  running: boolean;
  /** The plans could not be refreshed: they can be shown, not changed. */
  locked: boolean;
  onShow: (plan: PlanSummary) => void;
  onMakeCurrent: (plan: PlanSummary) => void;
  onRename: (plan: PlanSummary, name: string) => Promise<boolean>;
  onDelete: (plan: PlanSummary) => void;
  /** Fit this version to today's school, moving as little as it can (REPLAN.md). */
  onReplan: (plan: PlanSummary) => void;
}) {
  const [editing, setEditing] = useState<string | null>(null);
  const [draft, setDraft] = useState("");

  const save = async (plan: PlanSummary) => {
    if (draft.trim() === plan.name) {
      setEditing(null);
      return;
    }
    if (await onRename(plan, draft)) setEditing(null);
  };

  return (
    <DataCard title={`Wersje planu (${plans.length})`}>
      <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead>
            <tr className="border-b border-neutral-200 text-left text-neutral-500">
              <th className="py-2 pr-4 font-medium">Nazwa</th>
              <th className="py-2 pr-4 font-medium">Ułożony</th>
              <th className="py-2 pr-4 font-medium">Czas układania</th>
              <th className="py-2 pr-4 font-medium">Znalazł</th>
              <th className="py-2 pr-4 font-medium">Reguły</th>
              <th className="py-2 font-medium" />
            </tr>
          </thead>
          <tbody>
            {plans.map((plan) => {
              const shown = plan.id === shownId;
              const kept = plan.rulesKept ?? 0;
              const total = plan.rulesTotal ?? 0;
              return (
                <tr
                  key={plan.id}
                  className={[
                    "border-b border-neutral-100 align-middle",
                    shown ? "bg-primary-50" : "",
                  ].join(" ")}
                >
                  <td className="py-2 pr-4">
                    {editing === plan.id ? (
                      <form
                        className="flex items-center gap-2"
                        onSubmit={(event) => {
                          event.preventDefault();
                          void save(plan);
                        }}
                      >
                        <input
                          aria-label="Nazwa planu"
                          value={draft}
                          maxLength={120}
                          autoFocus
                          onChange={(event) => setDraft(event.target.value)}
                          onKeyDown={(event) => {
                            if (event.key === "Escape") setEditing(null);
                          }}
                          className="w-64 rounded border border-neutral-300 px-2 py-1"
                        />
                        <button
                          type="submit"
                          disabled={busy || locked || draft.trim() === ""}
                          className="rounded bg-primary-500 px-2 py-1 text-white hover:bg-primary-600 disabled:opacity-60"
                        >
                          Zapisz
                        </button>
                        <button
                          type="button"
                          onClick={() => setEditing(null)}
                          className="px-2 py-1 text-neutral-600 hover:text-neutral-900"
                        >
                          Anuluj
                        </button>
                      </form>
                    ) : (
                      <span className="flex flex-wrap items-center gap-2">
                        <span className={shown ? "font-medium" : ""}>{plan.name}</span>
                        {plan.current && (
                          <span className="rounded bg-emerald-100 px-1.5 py-0.5 text-xs text-emerald-800">
                            obecny
                          </span>
                        )}
                        {shown && !plan.current && (
                          <span className="rounded bg-neutral-200 px-1.5 py-0.5 text-xs text-neutral-700">
                            wyświetlany
                          </span>
                        )}
                      </span>
                    )}
                  </td>
                  <td className="py-2 pr-4 tabular-nums text-neutral-600">
                    {new Date(plan.createdAt).toLocaleString("pl-PL")}
                  </td>
                  <td className="py-2 pr-4 tabular-nums text-neutral-600">
                    {plan.tookMillis != null ? minutes(plan.tookMillis) : "—"}
                  </td>
                  <td className="py-2 pr-4 text-neutral-600">{plan.madeOn ?? "—"}</td>
                  <td
                    className={[
                      "py-2 pr-4 tabular-nums",
                      total === 0 ? "text-neutral-400" : kept === total ? "text-emerald-700" : "text-danger-600",
                    ].join(" ")}
                  >
                    {total > 0 ? `${kept}/${total}` : "—"}
                  </td>
                  <td className="py-2 text-right whitespace-nowrap">
                    {!shown && (
                      <RowButton onClick={() => onShow(plan)} disabled={busy}>
                        Pokaż
                      </RowButton>
                    )}
                    {!plan.current && (
                      <RowButton onClick={() => onMakeCurrent(plan)} disabled={busy || locked}>
                        Ustaw jako obecny
                      </RowButton>
                    )}
                    <RowButton onClick={() => onReplan(plan)} disabled={busy || running || locked}>
                      Zmień plan od tej wersji
                    </RowButton>
                    {editing !== plan.id && (
                      <RowButton
                        onClick={() => {
                          setDraft(plan.name);
                          setEditing(plan.id);
                        }}
                        disabled={busy || locked}
                      >
                        Zmień nazwę
                      </RowButton>
                    )}
                    {/* The current plan cannot be deleted — the school would be
                        left with none. Another has to be made current first. */}
                    {!plan.current && (
                      <RowButton onClick={() => onDelete(plan)} disabled={busy || locked} danger>
                        Usuń
                      </RowButton>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </DataCard>
  );
}

function RowButton({
  onClick,
  disabled,
  danger,
  children,
}: {
  onClick: () => void;
  disabled: boolean;
  danger?: boolean;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      className={[
        "ml-3 text-sm disabled:opacity-50",
        danger ? "text-danger-600 hover:text-danger-700" : "text-primary-600 hover:text-primary-700",
      ].join(" ")}
    >
      {children}
    </button>
  );
}

/** "4 min 39 s" — a run is minutes long, and the list is read, not timed. */
function minutes(millis: number): string {
  const seconds = Math.round(millis / 1000);
  const m = Math.floor(seconds / 60);
  return m > 0 ? `${m} min ${seconds % 60} s` : `${seconds} s`;
}

import type { EditDone, EditLevel, PlanEntry, RoomChoice } from "../api/client";

/**
 * Editing a week by hand (MANUAL_EDITS.md): what is picked, where it can go,
 * and what the last change did.
 *
 * Above the grid rather than beside it, so that what a target would break is
 * read a few centimetres from where the pointer is.
 */
export interface PlanEditPanelProps {
  planName: string;
  baseName: string | null;
  picked: PlanEntry | null;
  /** True while the hours for the picked lesson are being judged. */
  judging: boolean;
  /** What the pointed-at target would do, once judged. */
  hovered: { level: EditLevel; problems: string[]; what: string } | null;
  rooms: RoomChoice[] | null;
  last: EditDone | null;
  /** The last change was an undo. */
  lastUndone: boolean;
  canUndo: boolean;
  busy: boolean;
  /** The plan shown could not be refreshed: no change until it is. */
  locked: boolean;
  onRoom: (roomId: string) => void;
  onUndo: () => void;
  onFinish: () => void;
}

const LEVEL_TEXT: Record<EditLevel, string> = {
  ok: "nic się nie psuje",
  warn: "przybywa okienek albo dzień się wydłuża",
  bad: "konflikt",
};

const LEVEL_BOX: Record<EditLevel, string> = {
  ok: "border-emerald-300 bg-emerald-50 text-emerald-900",
  warn: "border-amber-300 bg-amber-50 text-amber-900",
  bad: "border-red-300 bg-red-50 text-red-900",
};

export function PlanEditPanel({
  planName,
  baseName,
  picked,
  judging,
  hovered,
  rooms,
  last,
  lastUndone,
  canUndo,
  busy,
  locked,
  onRoom,
  onUndo,
  onFinish,
}: PlanEditPanelProps) {
  const currentRoom = picked && rooms?.find((r) => r.number === picked.room);

  return (
    <div className="mb-3 space-y-2 rounded-md border border-sky-300 bg-sky-50 px-4 py-3 text-sm text-sky-950">
      <div className="flex flex-wrap items-center gap-3">
        <span className="flex-1">
          Edytujesz „{planName}”. Każda zmiana zapisuje się od razu
          {baseName ? <>; „{baseName}” zostaje na liście wersji.</> : "."}
        </span>
        <button
          type="button"
          disabled={!canUndo || busy || locked}
          onClick={onUndo}
          className="rounded border border-sky-400 px-2 py-1 hover:bg-sky-100 disabled:opacity-50"
        >
          Cofnij
        </button>
        <button
          type="button"
          disabled={busy}
          onClick={onFinish}
          className="rounded bg-sky-700 px-2 py-1 text-white hover:bg-sky-800 disabled:opacity-50"
        >
          Zakończ edycję
        </button>
      </div>

      {/* One line either way, so picking a lesson does not move the grid. */}
      <div className="flex h-8 items-center gap-x-4 overflow-hidden whitespace-nowrap">
        {locked ? (
          <span className="text-xs text-sky-800">
            Edycja wstrzymana, dopóki plan nie wczyta się ponownie.
          </span>
        ) : !picked ? (
          <span className="text-xs text-sky-800">
            Kliknij albo przeciągnij lekcję. Upuść na inną lekcję — zamiana; na pasek pod lekcjami —
            przeniesienie. Esc odkłada.
          </span>
        ) : (
          <>
            <span className="truncate">
              Wybrana: <strong>{picked.subject}</strong>
              {picked.half ? `/${picked.half}` : ""} — {picked.teachers.join(", ")}
            </span>
            {rooms && (
              <label className="flex shrink-0 items-center gap-2">
                Sala:
                <select
                  value={currentRoom ? currentRoom.id : ""}
                  disabled={busy}
                  onChange={(event) => event.target.value && onRoom(event.target.value)}
                  className="w-64 rounded border border-sky-300 bg-white px-2 py-0.5"
                >
                  {!currentRoom && <option value="">—</option>}
                  {rooms.map((room) => (
                    <option key={room.id} value={room.id}>
                      {room.number}
                      {room.id === currentRoom?.id
                        ? " (obecna)"
                        : room.takenBy
                          ? ` — zajęta: ${room.takenBy}`
                          : " — wolna"}
                      {room.suitable ? "" : " — nie pasuje do przedmiotu"}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {judging ? (
              <span className="shrink-0 text-xs text-sky-800">Sprawdzam, gdzie może pójść…</span>
            ) : (
              <span className="flex shrink-0 gap-x-3 text-xs">
                <span><span className="mr-1 inline-block h-3 w-3 rounded-sm bg-emerald-200 align-middle" />{LEVEL_TEXT.ok}</span>
                <span><span className="mr-1 inline-block h-3 w-3 rounded-sm bg-amber-200 align-middle" />{LEVEL_TEXT.warn}</span>
                <span><span className="mr-1 inline-block h-3 w-3 rounded-sm bg-red-200 align-middle" />{LEVEL_TEXT.bad}</span>
              </span>
            )}
          </>
        )}
      </div>

      {/*
        A fixed height, whatever is in it: what the pointed-at place would do,
        or else what the last change did. A box that grew and shrank as the
        pointer moved pushed the grid down under it, and a click meant for
        one hour landed on the next.
      */}
      <div
        className={`h-28 overflow-y-auto rounded border px-3 py-2 text-xs ${
          hovered
            ? LEVEL_BOX[hovered.level]
            : last
              ? LEVEL_BOX[last.level]
              : "border-sky-200 bg-white/60 text-sky-800"
        }`}
      >
        {hovered ? (
          <>
            <div className="font-medium">{hovered.what}</div>
            {hovered.problems.length === 0 ? (
              <div>Nic się nie psuje.</div>
            ) : (
              <ul className="list-disc pl-4">
                {hovered.problems.map((p) => (
                  <li key={p}>{p}</li>
                ))}
              </ul>
            )}
          </>
        ) : last ? (
          <>
            <div className="font-medium">
              {lastUndone ? "Cofnięto." : "Zapisano."}{" "}
              {lastUndone
                ? ""
                : last.level === "ok"
                  ? "Ostatnia zmiana niczego nie zepsuła."
                  : "Ostatnia zmiana:"}{" "}
              <span className="font-normal">
                (reguły tej wersji: {last.rulesKept}/{last.rulesTotal})
              </span>
            </div>
            {!lastUndone && last.level !== "ok" && (
              <ul className="list-disc pl-4">
                {last.conflicts.map((c) => (
                  <li key={c}>{c}</li>
                ))}
                {last.worse.map((r) => (
                  <li key={r.code}>
                    {r.what}
                    {r.detail ? ` (${r.detail})` : ""}
                  </li>
                ))}
              </ul>
            )}
          </>
        ) : (
          <div>
            {picked
              ? "Wskaż miejsce, a tu pojawi się, co by się zepsuło."
              : "Tu pojawi się, co zepsuła zmiana — albo co zepsułaby, zanim ją zrobisz."}
          </div>
        )}
      </div>
    </div>
  );
}

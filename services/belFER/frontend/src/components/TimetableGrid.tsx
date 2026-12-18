import type { EditLevel, PlanEntry } from "../api/client";

/**
 * One week, as a grid: hours down the side, days across.
 *
 * All four views the school asked for are this same table over a different
 * slice of the same lessons — a class's week, a teacher's, a room's. What
 * differs is only which lessons reach it and what each cell needs to say, so
 * that is what the props are.
 */
export interface TimetableGridProps {
  days: string[];
  slotsPerDay: number;
  entries: PlanEntry[];
  /** What to show under the subject. The room, usually; the class, sometimes. */
  caption: (entry: PlanEntry) => string;
  /** Highlight a lesson, when one is worth pointing at. */
  isHighlighted?: (entry: PlanEntry) => boolean;
  /** Moving lessons by hand (MANUAL_EDITS.md); absent, the grid is read-only. */
  editing?: GridEditing;
}

/** Where the pointer is while a lesson is picked: an hour to move to, or a lesson to swap with. */
export type EditTarget = { day: number; position: number } | { entry: PlanEntry };

/**
 * The grid's side of editing. The page decides what a target means; the grid
 * only says which was clicked, dropped on or pointed at.
 *
 * A lesson is a swap target and the strip under the lessons of an hour is a
 * move target. Every hour of a full week has a lesson in it, so without the
 * strip there would be nowhere to drop a lesson that is meant to sit beside
 * another — one half of a class beside the other.
 */
export interface GridEditing {
  picked: string | null;
  /**
   * Whether the targets below have been worked out yet. Until they have,
   * every hour and lesson takes a drop: judging takes a second or two, and a
   * quick drag would otherwise land on nothing. The server still refuses
   * what cannot be done.
   */
  judged: boolean;
  /** Moving the picked lesson to start here, judged; undefined when it cannot go there. */
  moveLevel: (day: number, position: number) => EditLevel | undefined;
  /** Swapping the picked lesson with this one, judged; undefined when they cannot swap. */
  swapLevel: (entry: PlanEntry) => EditLevel | undefined;
  onPick: (entry: PlanEntry) => void;
  onMove: (day: number, position: number) => void;
  onSwap: (entry: PlanEntry) => void;
  onHover: (target: EditTarget | null) => void;
}

const CELL_LEVEL: Record<EditLevel, string> = {
  ok: "bg-emerald-100",
  warn: "bg-amber-100",
  bad: "bg-red-100",
};

const ENTRY_LEVEL: Record<EditLevel, string> = {
  ok: "ring-2 ring-inset ring-emerald-500",
  warn: "ring-2 ring-inset ring-amber-500",
  bad: "ring-2 ring-inset ring-red-400",
};

// A lesson that only half a class attends is marked rather than described: the
// planner knows what /1 and /2 mean, and a colour down the left edge is read
// faster than a word.
const HALF_EDGE: Record<number, string> = {
  1: "border-l-4 border-l-emerald-400",
  2: "border-l-4 border-l-violet-400",
};

/**
 * One hour of one lesson, and how far into it we are.
 *
 * A double block fills two rows and has to appear in both, or the second hour
 * looks free. Printing it twice identically is what it used to do, and that
 * makes a double indistinguishable from two single lessons back to back —
 * which matters, because they are different things: a subject may be taught
 * once a day per group, and a double is that one time.
 */
interface Hour {
  entry: PlanEntry;
  /** 0 for the hour the lesson starts, 1 for the next, and so on. */
  into: number;
}

export function TimetableGrid({
  days,
  slotsPerDay,
  entries,
  caption,
  isHighlighted,
  editing,
}: TimetableGridProps) {
  const at = new Map<string, Hour[]>();
  for (const entry of entries) {
    for (let into = 0; into < Math.max(1, entry.length); into += 1) {
      const key = `${entry.day}:${entry.position + into}`;
      const cell = at.get(key);
      if (cell) cell.push({ entry, into });
      else at.set(key, [{ entry, into }]);
    }
  }

  const hours = Array.from({ length: slotsPerDay }, (_, i) => i);

  return (
    <div className="overflow-x-auto">
      <table className="w-full border-collapse text-sm">
        <thead>
          <tr>
            <th className="w-10 border border-neutral-200 bg-neutral-50 p-1" />
            {days.map((day) => (
              <th
                key={day}
                className="border border-neutral-200 bg-neutral-50 p-2 text-left font-medium text-neutral-700"
              >
                {day}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {hours.map((hour) => (
            <tr key={hour}>
              <td className="border border-neutral-200 bg-neutral-50 p-1 text-center align-middle text-xs font-medium text-neutral-500">
                {hour + 1}
              </td>
              {days.map((day, dayIndex) => {
                const here = at.get(`${dayIndex}:${hour}`) ?? [];
                const moveLevel = editing?.picked ? editing.moveLevel(dayIndex, hour) : undefined;
                const canMove = !!editing?.picked && (!editing.judged || !!moveLevel);
                return (
                  <td
                    key={day}
                    className={[
                      "h-12 border border-neutral-200 p-0 align-top",
                      // The strip a lesson is moved onto, coloured by what moving there does.
                      editing ? "pb-3" : "",
                      editing && moveLevel ? `cursor-pointer ${CELL_LEVEL[moveLevel]}` : "",
                    ].join(" ")}
                    onClick={() => canMove && editing?.onMove(dayIndex, hour)}
                    onMouseOver={() => editing?.onHover({ day: dayIndex, position: hour })}
                    onMouseLeave={() => editing?.onHover(null)}
                    onDragOver={(event) => {
                      if (canMove) event.preventDefault();
                    }}
                    onDrop={(event) => {
                      event.preventDefault();
                      if (canMove) editing?.onMove(dayIndex, hour);
                    }}
                  >
                    {here.map(({ entry, into }, i) => {
                      const picked = editing?.picked === entry.lesson;
                      const swapLevel =
                        editing?.picked && !picked ? editing.swapLevel(entry) : undefined;
                      const canSwap =
                        !!editing?.picked && !picked && !entry.individual && (!editing.judged || !!swapLevel);
                      return (
                      <div
                        key={`${entry.lesson}-${i}`}
                        draggable={!!editing && !entry.individual}
                        onDragStart={(event) => {
                          if (!editing) return;
                          event.dataTransfer.setData("text/plain", entry.lesson);
                          event.dataTransfer.effectAllowed = "move";
                          if (!picked) editing.onPick(entry);
                        }}
                        onDragOver={(event) => {
                          if (canSwap) {
                            event.preventDefault();
                            event.stopPropagation();
                          }
                        }}
                        onDrop={(event) => {
                          if (!editing) return;
                          event.preventDefault();
                          event.stopPropagation();
                          if (canSwap) editing.onSwap(entry);
                        }}
                        onClick={(event) => {
                          if (!editing || entry.individual) return;
                          event.stopPropagation();
                          if (canSwap) editing.onSwap(entry);
                          else editing.onPick(entry);
                        }}
                        onMouseOver={(event) => {
                          if (!editing) return;
                          event.stopPropagation();
                          editing.onHover({ entry });
                        }}
                        className={[
                          "px-2 py-1",
                          entry.half ? HALF_EDGE[entry.half] : "",
                          editing && picked ? "cursor-pointer bg-sky-100 ring-2 ring-inset ring-sky-500" : "",
                          editing && !picked ? "cursor-pointer bg-white" : "",
                          swapLevel ? ENTRY_LEVEL[swapLevel] : "",
                          isHighlighted?.(entry) ? "bg-amber-50" : "",
                          entry.individual ? "italic text-neutral-600" : "",
                          // A continued hour is drawn as the tail of the one
                          // above rather than as a lesson of its own.
                          into > 0 ? "border-t border-dashed border-neutral-200" : "",
                        ]
                          .filter(Boolean)
                          .join(" ")}
                      >
                        <div
                          className={
                            into > 0
                              ? "leading-tight text-neutral-400"
                              : "font-medium leading-tight text-neutral-900"
                          }
                        >
                          {entry.subject}
                          {entry.half ? (
                            <span className="text-neutral-500">/{entry.half}</span>
                          ) : null}
                        </div>
                        {/* The room and the names belong to the block, not to
                            each of its hours, so they are said once. */}
                        {into === 0 && caption(entry) && (
                          <div className="text-xs leading-tight text-neutral-500">
                            {caption(entry)}
                          </div>
                        )}
                      </div>
                      );
                    })}
                  </td>
                );
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

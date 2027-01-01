import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AlertBanner, ApiError, DataCard } from "@delfin/ui";
import {
  api,
  MADE_BY_HAND,
  type EditDone,
  type EditPreview,
  type Generation,
  type PlanEdit,
  type PlanEntry,
  type PlanSummary,
  type RoomChoice,
  type Timetable,
} from "../api/client";
import { useSchool } from "../hooks/useSchool";
import { NoSchool } from "../components/NoSchool";
import { TimetableGrid, type EditTarget } from "../components/TimetableGrid";
import { PlanEditPanel } from "../components/PlanEditPanel";
import { PlanChangesCard } from "../components/PlanChangesCard";
import { PlanHistory } from "../components/PlanHistory";
import { plural } from "../polish";
import { useConfirm } from "../hooks/useConfirm";

/**
 * The plan, to be looked at.
 *
 * Four ways of reading one week — by class, by teacher, by room, and all of it
 * at once. The school asked for every one of them, and they are the same
 * lessons sliced differently, so the page is a picker and a grid rather than
 * four pages.
 */

type View = "oddzial" | "nauczyciel" | "sala" | "szkola";

/**
 * Seconds as hh:mm:ss.
 *
 * A raw count of seconds is fine while a run takes ninety of them and
 * unreadable by the time it takes twelve hundred — and asking FET for few
 * teacher windows puts it there routinely. Always both colons, even under a
 * minute, so the width never changes and the button does not twitch once a
 * second while somebody is watching it.
 */
function asClock(seconds: number): string {
  const whole = Math.max(0, Math.floor(seconds));
  const parts = [Math.floor(whole / 3600), Math.floor((whole % 3600) / 60), whole % 60];
  return parts.map((n) => String(n).padStart(2, "0")).join(":");
}

const VIEWS: { id: View; label: string }[] = [
  { id: "oddzial", label: "Oddziały" },
  { id: "nauczyciel", label: "Nauczyciele" },
  { id: "sala", label: "Sale" },
  { id: "szkola", label: "Cała szkoła" },
];

/** The backend answered, and the answer was that there is no such plan. */
const notFound = (err: unknown) => err instanceof ApiError && err.status === 404;

export function PlanPage() {
  const [plan, setPlan] = useState<Timetable | null>(null);
  const [view, setView] = useState<View>("oddzial");
  const [who, setWho] = useState<string>("");
  const [missing, setMissing] = useState(false);
  const [run, setRun] = useState<Generation | null>(null);
  const [elapsed, setElapsed] = useState(0);
  const [plans, setPlans] = useState<PlanSummary[]>([]);
  // An earlier plan being looked at instead of the current one; null means
  // the current plan. A ref rather than state: it is read by the reload that
  // always follows a change, and the grid re-renders from what that loads.
  const shownRef = useRef<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [confirmDialog, confirm] = useConfirm();

  // Editing by hand (MANUAL_EDITS.md). A session is one copy: editingId is
  // it, and the page edits only while that copy is the one shown.
  const [editingId, setEditingId] = useState<string | null>(null);
  const [picked, setPicked] = useState<PlanEntry | null>(null);
  const [preview, setPreview] = useState<EditPreview | null>(null);
  const [roomChoices, setRoomChoices] = useState<RoomChoice[] | null>(null);
  const [hover, setHover] = useState<EditTarget | null>(null);
  const [undos, setUndos] = useState<PlanEdit[]>([]);
  const [lastDone, setLastDone] = useState<EditDone | null>(null);
  const [lastUndone, setLastUndone] = useState(false);
  const [editsMade, setEditsMade] = useState(0);
  // The lesson whose preview is wanted: answers for an earlier pick are dropped.
  const pickedRef = useRef<string | null>(null);

  const show = (id: string | null) => {
    shownRef.current = id;
  };

  const { school, loading, error, setError, loadError, reload, gate } = useSchool({
    title: "Plan lekcji",
    load: async (school) => {
      setPlans(await api.listPlans(school.id));
      // Only "not found" means there is no plan. Any other failure, an empty
      // answer included (see `load` in api/client.ts), says nothing about it,
      // so it goes to useSchool as the load's error.
      const orNull = (err: unknown) => {
        if (notFound(err)) return null;
        throw err;
      };
      const wanted = shownRef.current;
      let found = wanted ? await api.plan(school.id, wanted).catch(orNull) : null;
      if (!found) {
        // Deleted meanwhile, or never there: fall back to the current one.
        if (wanted) show(null);
        found = await api.currentPlan(school.id).catch(orNull);
      }
      // No plan yet is an ordinary state, not a failure: the school has
      // simply not generated one.
      setPlan(found);
      setMissing(!found);
    },
  });

  // The plan on screen is one the last load failed to refresh, so it may no
  // longer be the server's. It can be read, but nothing that changes a plan or
  // starts a run is offered until a load succeeds.
  const stale = !!plan && !!loadError;

  // Everything the history list does goes through here: one at a time, the
  // error where the page shows errors, and the page reloaded afterwards so the
  // list, the "obecny" mark and the grid all agree.
  const act = useCallback(
    async (what: () => Promise<void>): Promise<boolean> => {
      setBusy(true);
      try {
        await what();
        setError(null);
        await reload();
        return true;
      } catch (err) {
        setError(err instanceof Error ? err.message : String(err));
        return false;
      } finally {
        setBusy(false);
      }
    },
    [reload, setError],
  );

  const running = run?.status === "running";

  // Ask once, so a page opened — or reloaded — while a run is going finds it
  // rather than losing it.
  useEffect(() => {
    if (!school) return;
    let live = true;
    api
      .generationStatus(school.id)
      .then((latest) => {
        if (live) setRun(latest);
      })
      // No run has ever been started for this school, which is not news.
      .catch(() => {});
    return () => {
      live = false;
    };
  }, [school]);

  // Poll only while something is actually running. Keyed on the status rather
  // than started and stopped by hand, so there is no state in which a timer
  // outlives what it was watching — a school that has never generated must
  // not end up asking after a run that does not exist, every two seconds,
  // forever.
  useEffect(() => {
    if (!school || run?.status !== "running") return;
    let live = true;
    const timer = window.setInterval(async () => {
      try {
        const latest = await api.generationStatus(school.id);
        if (live) setRun(latest);
      } catch {
        // A blip while it works is not worth abandoning the run over.
      }
    }, 2000);
    return () => {
      live = false;
      window.clearInterval(timer);
    };
  }, [school, run?.status]);

  // A plain second counter while it works, because a minute of nothing
  // happening looks the same as a minute of being broken.
  useEffect(() => {
    if (!running || !run) return;
    const started = new Date(run.startedAt).getTime();
    const tick = () => setElapsed(Math.max(0, Math.round((Date.now() - started) / 1000)));
    tick();
    const timer = window.setInterval(tick, 1000);
    return () => window.clearInterval(timer);
  }, [running, run]);

  // A finished run that saved a plan is the current one, so the grid below
  // has to catch up with it.
  const settled = run && run.status !== "running" ? run.finishedAt : null;
  useEffect(() => {
    // A saved run is the new current plan, whatever was being looked at.
    if (settled && run?.status === "saved") {
      show(null);
      void reload();
    }
  }, [settled, run?.status, reload]);

  const generate = useCallback(async () => {
    if (!school) return;
    try {
      // The answer is the run, already "running", which is what starts the
      // polling effect above.
      setRun(await api.startGeneration(school.id));
      setError(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  }, [school, setError]);

  // A re-plan runs exactly as a generation does — the same status, progress
  // and stop — so starting one only differs in what is asked for.
  const replan = useCallback(
    async (base: PlanSummary) => {
      if (!school) return;
      try {
        setRun(await api.replanPlan(school.id, base.id));
        setError(null);
      } catch (err) {
        setError(err instanceof Error ? err.message : String(err));
      }
    },
    [school, setError],
  );

  const stop = useCallback(async () => {
    if (!school) return;
    try {
      setRun(await api.cancelGeneration(school.id));
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  }, [school, setError]);

  const generateButton = (
    <button
      type="button"
      onClick={generate}
      disabled={running || stale}
      className="rounded bg-primary-500 px-4 py-2 tabular-nums text-white hover:bg-primary-600 disabled:opacity-60"
    >
      {running
        ? `${run?.basedOn ? "Zmieniam plan" : "Układanie"}… ${asClock(elapsed)}`
        : plan ? "Ułóż plan na nowo" : "Ułóż plan"}
    </button>
  );

  // Offered only while something is running, because that is the only time it
  // means anything. A stopped run keeps the plan the school already has.
  // "432 z 1331" is worth more than the clock beside it: FET places activities
  // in its own difficulty order and this is how far it has ever got, so a
  // number that climbs is a search working and a number sitting still for an
  // hour is a search wedged. The two read very differently and used to look
  // identical.
  // Who is searching: the server's own searches and any laptop that has
  // joined (ADR 0007), so a run that suddenly finishes faster is explained.
  const searchers = running && run && run.searchers.length > 0 && (
    <p className="mt-1 text-xs text-neutral-500">
      Szukają:{" "}
      {run.searchers
        .map((s) => {
          const searches = `${s.searches} ${plural(s.searches, "wyszukiwanie", "wyszukiwania", "wyszukiwań")}`;
          return s.placed != null ? `${s.where} (${searches}, doszedł do ${s.placed})` : `${s.where} (${searches})`;
        })
        .join(", ")}
    </p>
  );

  const replanBase = run?.basedOn ? plans.find((p) => p.id === run.basedOn) : undefined;
  const progress = running && (
    <>
      {replanBase && (
        <p className="mt-2 text-sm text-neutral-600">
          Zmieniam plan z „{replanBase.name}” — lekcje zostają na swoich miejscach, przesuwane są
          tylko te, które muszą.
        </p>
      )}
      {run?.placedSoFar != null && run.activities != null && (
        <p className="mt-2 text-sm tabular-nums text-neutral-600">
          Umieszczono {run.placedSoFar} z {run.activities} zajęć
          <span className="ml-1 text-neutral-400">
            ({Math.round((run.placedSoFar / run.activities) * 100)}%)
          </span>
        </p>
      )}
      {searchers}
    </>
  );

  const stopButton = running && (
    <button
      type="button"
      onClick={stop}
      className="ml-2 rounded border border-neutral-300 px-3 py-2 text-sm text-neutral-700 hover:bg-neutral-50"
    >
      Przerwij
    </button>
  );

  const outcomeBanner = (() => {
    if (!run || run.status === "running") return null;
    const took = asClock((run.tookMillis ?? 0) / 1000);
    if (run.status === "saved")
      return (
        <AlertBanner
          level="success"
          message={`${run.basedOn ? "Zmieniono plan" : "Ułożono"} w ${took} — ${run.placed} zajęć, ` +
            `${run.rulesKept} z ${run.rulesTotal} reguł spełnionych` +
            (run.foundOn && run.foundOn !== "serwer" ? ` (znalazł: ${run.foundOn}).` : ".") +
            (run.basedOn ? " Co się zmieniło — poniżej." : "")}
          onDismiss={() => setRun(null)}
        />
      );
    // Stopping a stuck run is how you find out why it was stuck: FET says
    // how far it got and which lesson defeated it. Shown as information
    // rather than as a failure, because stopping it was the right call.
    if (run.status === "stopped")
      return (
        <AlertBanner
          level="info"
          message={`${run.message ?? "Układanie przerwane."} Plan szkoły pozostał bez zmian.`}
          onDismiss={() => setRun(null)}
        />
      );
    if (run.status === "cancelled")
      return (
        <AlertBanner
          level="info"
          message="Układanie przerwane. Plan szkoły pozostał bez zmian."
          onDismiss={() => setRun(null)}
        />
      );
    if (run.status === "failed")
      return (
        <AlertBanner
          level="danger"
          message={`Nie udało się ułożyć planu: ${run.message ?? "nieznany błąd"}`}
          onDismiss={() => setRun(null)}
        />
      );
    return (
      <AlertBanner
        level="danger"
        message={
          `Ułożony plan łamie reguły, więc go nie zapisano: ` +
          run.broken.map((r) => `${r.code} ${r.what}${r.detail ? ` (${r.detail})` : ""}`).join("; ") +
          ((run.unplaced ?? 0) > 0 ? ` — ${run.unplaced} zajęć bez godziny.` : ".")
        }
        onDismiss={() => setRun(null)}
      />
    );
  })();

  // Whoever the view is about: a class, a teacher, a room. Kept valid as the
  // view changes, so switching never lands on an empty grid.
  const subjects = useMemo(() => {
    if (!plan) return [];
    if (view === "oddzial") return plan.classes;
    if (view === "nauczyciel") return plan.teachers;
    if (view === "sala") return plan.rooms;
    return [];
  }, [plan, view]);

  useEffect(() => {
    if (subjects.length > 0 && !subjects.includes(who)) setWho(subjects[0]);
  }, [subjects, who]);

  const shown = useMemo<PlanEntry[]>(() => {
    if (!plan) return [];
    if (view === "oddzial") return plan.entries.filter((e) => e.classes.includes(who));
    if (view === "nauczyciel") return plan.entries.filter((e) => e.teachers.includes(who));
    if (view === "sala") return plan.entries.filter((e) => e.room === who);
    return plan.entries;
  }, [plan, view, who]);

  const caption = useCallback(
    (entry: PlanEntry) => {
      if (view === "oddzial")
        return [entry.teachers.join(", "), entry.room].filter(Boolean).join(" · ");
      if (view === "nauczyciel")
        return [entry.individual ? "nauczanie indywidualne" : entry.classes.join(", "), entry.room]
          .filter(Boolean)
          .join(" · ");
      if (view === "sala")
        return [entry.classes.join(", "), entry.teachers.join(", ")].filter(Boolean).join(" · ");
      return [entry.classes.join(", "), entry.room].filter(Boolean).join(" · ");
    },
    [view],
  );

  const editing =
    !!plan && editingId === plan.planId && plan.madeBy === MADE_BY_HAND && view === "oddzial";

  const putDown = useCallback(() => {
    pickedRef.current = null;
    setPicked(null);
    setPreview(null);
    setRoomChoices(null);
    setHover(null);
  }, []);

  // A pick belongs to the class it was made in, and to a plan that is still
  // the server's.
  useEffect(() => putDown(), [who, view, editingId, stale, putDown]);

  useEffect(() => {
    if (!picked) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") putDown();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [picked, putDown]);

  const pick = useCallback(
    (entry: PlanEntry) => {
      if (!school || !plan) return;
      if (pickedRef.current === entry.lesson) {
        putDown();
        return;
      }
      pickedRef.current = entry.lesson;
      setPicked(entry);
      setPreview(null);
      setRoomChoices(null);
      api
        .previewEdit(school.id, plan.planId, entry.lesson)
        .then((p) => pickedRef.current === entry.lesson && setPreview(p))
        .catch((err) => setError(err instanceof Error ? err.message : String(err)));
      api
        .roomsFor(school.id, plan.planId, entry.lesson)
        .then((r) => pickedRef.current === entry.lesson && setRoomChoices(r))
        .catch(() => {});
    },
    [school, plan, putDown, setError],
  );

  // Every change goes through here: saved, its undo kept (or used up), the
  // week reloaded so the grid shows what is now stored.
  const edit = useCallback(
    async (change: PlanEdit, undoing = false) => {
      if (!school || !plan) return;
      setBusy(true);
      try {
        const done = await api.editPlan(school.id, plan.planId, change);
        setUndos((stack) => (undoing ? stack.slice(0, -1) : [...stack, done.undo]));
        setLastDone(done);
        setLastUndone(undoing);
        setError(null);
        putDown();
        await reload();
        setEditsMade((n) => n + 1);
      } catch (err) {
        setError(err instanceof Error ? err.message : String(err));
      } finally {
        setBusy(false);
      }
    },
    [school, plan, putDown, reload, setError],
  );

  if (gate) return gate;
  if (!school) return <NoSchool title="Plan lekcji" />;

  // The last load failed: say so and offer to try again, never to generate.
  // A plan loaded earlier stays below it, since it is still worth reading.
  const loadFailure = loadError && (
    <DataCard title={plan ? "Nie odświeżono planu" : "Plan lekcji"}>
      <AlertBanner
        level="danger"
        message={
          `Nie udało się wczytać planu: ${loadError}` +
          (plan ? " — poniżej ostatnio wczytany, może być nieaktualny. Zmiany będą możliwe, gdy uda się go wczytać." : "")
        }
      />
      <button
        type="button"
        onClick={() => void reload()}
        disabled={loading}
        className="mt-4 rounded bg-primary-500 px-4 py-2 text-white hover:bg-primary-600 disabled:opacity-60"
      >
        Spróbuj ponownie
      </button>
      {!plan && stopButton}
      {!plan && progress}
    </DataCard>
  );
  // The same words are already in that card.
  const errorBanner = error && error !== loadError && (
    <AlertBanner level="danger" message={error} onDismiss={() => setError(null)} />
  );

  // Before "no plan yet", which may be left over from an earlier load.
  if (loadFailure && !plan)
    return (
      <div className="space-y-4">
        {errorBanner}
        {outcomeBanner}
        {loadFailure}
      </div>
    );

  if (missing)
    return (
      <div className="space-y-4">
        {errorBanner}
        {outcomeBanner}
        <DataCard title="Plan lekcji">
          <p className="mb-4 text-neutral-700">
            Nie ma jeszcze ułożonego planu.
          </p>
          {generateButton}
          {stopButton}
          {progress}
          <p className="mt-3 text-xs text-neutral-500">
            Plan jest sprawdzany względem reguł, zanim zostanie zapisany. Taki,
            który je łamie, zostanie pokazany, ale nie stanie się planem szkoły.
          </p>
        </DataCard>
      </div>
    );

  if (!plan) return null;

  const kept = plan.rulesKept ?? 0;
  const total = plan.rulesTotal ?? 0;
  const current = plans.find((p) => p.current) ?? null;
  const shownSummary = plans.find((p) => p.id === plan.planId);

  // Asked first: it changes the plan the whole school sees.
  const makeCurrent = (id: string, name: string) =>
    confirm(
      `Ustawić „${name}” jako obecny plan szkoły? Dotychczasowy zostanie na liście wersji.`,
      () =>
        void act(async () => {
          await api.makePlanCurrent(school.id, id);
          show(null);
        }),
      { title: "Zmienić obecny plan?", confirmLabel: "Ustaw jako obecny" },
    );

  // A session starts with a copy, made current — said before it happens,
  // because it changes the plan the school sees.
  const startEditing = () => {
    // A hand-made version the school is running is a session already: it
    // goes on rather than being copied again, so a reloaded page does not
    // leave a trail of copies of copies.
    if (plan.madeBy === MADE_BY_HAND && current?.id === plan.planId) {
      setEditingId(plan.planId);
      setUndos([]);
      setLastDone(null);
      return;
    }
    confirm(
      `Zmiany zapiszą się w nowej wersji „Zmiany ręczne w „${plan.name}””, która od razu stanie się ` +
        `obecnym planem szkoły. „${plan.name}” zostanie na liście wersji bez zmian.`,
      () =>
        void act(async () => {
          const copy = await api.startEditing(school.id, plan.planId);
          show(null);
          setEditingId(copy.id);
          setUndos([]);
          setLastDone(null);
        }),
      { title: "Edytować plan?", confirmLabel: "Edytuj" },
    );
  };

  const finishEditing = () => {
    setEditingId(null);
    setUndos([]);
    setLastDone(null);
  };

  const editButton = view === "oddzial" && !editing && (
    <button
      type="button"
      disabled={busy || running || stale}
      onClick={startEditing}
      className="rounded border border-neutral-300 px-3 py-1 text-sm text-neutral-700 hover:bg-neutral-50 disabled:opacity-60"
    >
      Edytuj plan
    </button>
  );

  const moveAt = (day: number, position: number) =>
    preview?.moves.find((m) => m.day === day && m.position === position);
  const swapWith = (entry: PlanEntry) => preview?.swaps.find((x) => x.lesson === entry.lesson);

  const hovered = (() => {
    if (!picked || !preview || !hover) return null;
    if ("entry" in hover) {
      if (hover.entry.lesson === picked.lesson) return null;
      const option = swapWith(hover.entry);
      if (!option) return null;
      const e = hover.entry;
      return {
        level: option.level,
        problems: option.problems,
        what: `Zamiana z: ${e.subject}${e.half ? `/${e.half}` : ""} (${plan.days[e.day]}, lekcja ${e.position + 1})`,
      };
    }
    const option = moveAt(hover.day, hover.position);
    if (!option) return null;
    return {
      level: option.level,
      problems: option.problems,
      what: `Przeniesienie na: ${plan.days[hover.day]}, lekcja ${hover.position + 1}`,
    };
  })();

  const baseName = shownSummary?.basedOn
    ? (plans.find((p) => p.id === shownSummary.basedOn)?.name ?? null)
    : null;

  return (
    <div className="space-y-4">
      {errorBanner}
      {loadFailure}

      {plan.unresolved > 0 && (
        <AlertBanner
          level="warning"
          message={`${plan.unresolved} zajęć z tego planu odnosi się do przydziałów, których już nie ma — nie widać ich poniżej. Ułóż plan ponownie.`}
        />
      )}

      {outcomeBanner}

      {/* Looking at history must never be mistaken for the plan in force. */}
      {current && current.id !== plan.planId && (
        <div className="flex flex-wrap items-center gap-3 rounded-md border border-amber-300 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          <span>
            To wcześniejsza wersja planu — obecny plan szkoły to „{current.name}”.
          </span>
          <button
            type="button"
            disabled={busy}
            onClick={() => void act(async () => show(null))}
            className="rounded border border-amber-400 px-2 py-1 hover:bg-amber-100 disabled:opacity-60"
          >
            Wróć do obecnego
          </button>
          <button
            type="button"
            disabled={busy || stale}
            onClick={() => makeCurrent(plan.planId, plan.name)}
            className="rounded bg-amber-600 px-2 py-1 text-white hover:bg-amber-700 disabled:opacity-60"
          >
            Ustaw ten jako obecny
          </button>
        </div>
      )}

      <DataCard title={plan.name} actions={<>{generateButton}{stopButton}</>}>
        {progress}
        <div className="flex flex-wrap items-center gap-x-6 gap-y-2 text-sm text-neutral-600">
          <span>{plan.entries.length} zajęć</span>
          {total > 0 && (
            <span className={kept === total ? "text-emerald-700" : "text-danger-600"}>
              {kept === total ? "spełnia wszystkie reguły" : `reguły: ${kept}/${total}`}
            </span>
          )}
          <span>ułożony {new Date(plan.createdAt).toLocaleString("pl-PL")}</span>
          {/* FET's search is seeded; the same seed and the same data give back
              the same week. Shown small because it matters rarely and matters
              a lot when it does. */}
          {plan.randomSeed && (
            <span
              className="font-mono text-xs text-neutral-400"
              title="Losowanie FET — te same dane i to samo ziarno dają ten sam plan"
            >
              ziarno {plan.randomSeed}
            </span>
          )}
        </div>
      </DataCard>

      {shownSummary?.basedOn && (
        <PlanChangesCard schoolId={school.id} planId={plan.planId} version={editsMade} />
      )}

      <div className="flex flex-wrap items-center gap-3">
        {/* The four views, as tabs: switching between them is the main thing
            anybody does on this page. */}
        <div className="flex gap-1 rounded-md bg-neutral-100 p-1">
          {VIEWS.map((item) => (
            <button
              key={item.id}
              type="button"
              onClick={() => setView(item.id)}
              className={[
                "rounded px-3 py-1 text-sm",
                view === item.id
                  ? "bg-white font-medium text-neutral-900 shadow-sm"
                  : "text-neutral-600 hover:text-neutral-900",
              ].join(" ")}
            >
              {item.label}
            </button>
          ))}
        </div>

        {subjects.length > 0 && (
          <select
            value={who}
            onChange={(event) => setWho(event.target.value)}
            className="rounded-md border border-neutral-300 px-3 py-1.5 text-sm"
          >
            {subjects.map((name) => (
              <option key={name} value={name}>
                {name}
              </option>
            ))}
          </select>
        )}
      </div>

      <DataCard title={view === "szkola" ? "Cała szkoła" : who} actions={editButton || undefined}>
        {editing && (
          <PlanEditPanel
            planName={plan.name}
            baseName={baseName}
            picked={picked}
            judging={!!picked && !preview}
            hovered={hovered}
            rooms={roomChoices}
            last={lastDone}
            lastUndone={lastUndone}
            canUndo={undos.length > 0}
            busy={busy}
            locked={stale}
            onRoom={(room) => picked && void edit({ kind: "room", lesson: picked.lesson, room })}
            onUndo={() => undos.length > 0 && void edit(undos[undos.length - 1], true)}
            onFinish={finishEditing}
          />
        )}
        {shown.length === 0 ? (
          <p className="text-sm text-neutral-500">Nic tu nie ma w tym tygodniu.</p>
        ) : (
          <TimetableGrid
            days={plan.days}
            slotsPerDay={plan.slotsPerDay}
            entries={shown}
            caption={caption}
            editing={
              editing && !stale
                ? {
                    picked: picked?.lesson ?? null,
                    judged: !!preview,
                    moveLevel: (day, position) => moveAt(day, position)?.level,
                    swapLevel: (entry) => swapWith(entry)?.level,
                    onPick: pick,
                    onMove: (day, position) =>
                      picked && !busy && void edit({ kind: "move", lesson: picked.lesson, day, position }),
                    onSwap: (entry) =>
                      picked && !busy && void edit({ kind: "swap", lesson: picked.lesson, other: entry.lesson }),
                    onHover: setHover,
                  }
                : undefined
            }
          />
        )}
      </DataCard>

      <p className="text-xs text-neutral-500">
        Zielony pasek po lewej to pierwsza grupa, fioletowy — druga. Kursywą zaznaczone jest
        nauczanie indywidualne, które nie zajmuje oddziału.
      </p>

      {plans.length > 0 && (
        <PlanHistory
          plans={plans}
          shownId={plan.planId}
          busy={busy}
          running={running}
          locked={stale}
          onShow={(p) => void act(async () => show(p.current ? null : p.id))}
          onMakeCurrent={(p) => makeCurrent(p.id, p.name)}
          onRename={(p, name) => act(() => api.renamePlan(school.id, p.id, name))}
          onReplan={(p) =>
            confirm(
              `Dopasować plan „${p.name}” do obecnych danych szkoły? Lekcje zostaną tam, gdzie są, ` +
                "a przesunięte zostaną tylko te, które muszą — na przykład po zmianie dostępności " +
                "nauczyciela. Wynik zapisze się jako nowa wersja i stanie się obecnym planem; " +
                `„${p.name}” zostanie na liście. Żeby ułożyć wszystko od nowa, użyj „Ułóż plan na nowo”.`,
              () => void replan(p),
              { title: "Zmienić plan od tej wersji?", confirmLabel: "Zmień plan" },
            )
          }
          onDelete={(p) =>
            confirm(
              `Usunąć plan „${p.name}” z ${new Date(p.createdAt).toLocaleString("pl-PL")}? ` +
                "Nie da się go potem przywrócić.",
              () =>
                void act(async () => {
                  await api.deletePlan(school.id, p.id);
                  if (shownRef.current === p.id) show(null);
                }),
              { title: "Usunąć plan?", confirmLabel: "Usuń plan" },
            )
          }
        />
      )}
      {/* A question asked before the plan went stale is about a plan that may
          have changed since: it waits for the reload too. */}
      {!stale && confirmDialog}
    </div>
  );
}

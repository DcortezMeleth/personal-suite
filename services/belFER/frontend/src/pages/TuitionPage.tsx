import { Fragment, useMemo, useState } from "react";
import { AlertBanner, DataCard } from "@delfin/ui";
import {
  api,
  type SchoolClass,
  type Subject,
  type Teacher,
  type TuitionKind,
  type TuitionLesson,
  type TuitionLessonInput,
  type TuitionPlan,
  type TuitionSummary,
} from "../api/client";
import { useSchool } from "../hooks/useSchool";
import { useConfirm } from "../hooks/useConfirm";
import { NoSchool } from "../components/NoSchool";

/**
 * Nauczanie indywidualne, as a list somebody can check.
 *
 * These hours were imported, planned around and verified from the beginning
 * with nowhere to look at them: they reached a screen only as italic entries
 * on a teacher's week, and only once a plan existed. A school that has just
 * imported a hundred and twenty-one of them needs to hold that against the
 * arkusz, and that is what this is for — grouped the way the arkusz groups
 * them, so the two can be read side by side.
 *
 * A plan is a class and an ordinal within it, never a name: the hours are the
 * school's business and the student is not. Pupils and their lessons can be
 * added, changed and removed here (since 2026-12-16, INDIVIDUAL_TUITION.md
 * §6.5), because the arkusz is sometimes wrong and re-importing it replaces
 * everything else too. A new pupil is a class and the next number in it, which
 * is all an import records either.
 *
 * The kind of pupil, and for a mixed pupil the half of the class they are in,
 * are set here as well, because the arkusz does not carry them and the week
 * cannot be laid out without them (RULES S9). Saved as soon as chosen; a
 * lesson row is saved with its button, as on the allocation page.
 */

const KINDS: { value: TuitionKind; label: string }[] = [
  { value: "ON_SITE", label: "stacjonarnie" },
  { value: "REMOTE", label: "zdalnie" },
  { value: "MIXED", label: "mieszane — część lekcji z oddziałem" },
];

const select = "rounded border border-neutral-300 px-2 py-1 text-sm font-normal";
const field = "w-full rounded border border-neutral-300 px-2 py-1 text-sm";
const linkButton = "text-sm text-primary-500 hover:text-primary-600";
const dangerLink = "text-sm text-danger-500 hover:text-danger-600";

// Hours as a shape, as on the allocation page: "1, 1, 2" is four hours as two
// singles and a double.
const parseBlocks = (text: string): number[] =>
  text.split(/[,\s]+/).map((p) => Number(p)).filter((n) => Number.isFinite(n) && n > 0);
const formatBlocks = (blocks: number[]) => blocks.join(", ");
const teacherLabel = (t: Teacher) => `${t.lastName} ${t.firstName} (${t.code})`;

/** The kind and half of one pupil, as two selects. */
function KindPicker(props: {
  plan: TuitionPlan;
  onChange: (kind: TuitionKind | null, half: 1 | 2 | null) => void;
}) {
  const { plan } = props;
  const label = `${plan.className} / ${plan.ordinal}`;
  return (
    <span className="ml-4 inline-flex flex-wrap items-center gap-2">
      <select
        aria-label={`Rodzaj nauczania: ${label}`}
        className={`${select} ${plan.kind === null ? "border-danger-500 text-danger-700" : ""}`}
        value={plan.kind ?? ""}
        onChange={(e) => {
          const kind = (e.target.value || null) as TuitionKind | null;
          // A half belongs only to a mixed pupil; changing away drops it.
          props.onChange(kind, kind === "MIXED" ? plan.half : null);
        }}
      >
        <option value="">— wybierz rodzaj —</option>
        {KINDS.map((k) => (
          <option key={k.value} value={k.value}>
            {k.label}
          </option>
        ))}
      </select>
      {plan.kind === "MIXED" && (
        <select
          aria-label={`Grupa w oddziale: ${label}`}
          className={`${select} ${plan.half === null && plan.classSplit ? "border-danger-500 text-danger-700" : ""}`}
          value={plan.half ?? ""}
          onChange={(e) =>
            props.onChange("MIXED", e.target.value === "" ? null : (Number(e.target.value) as 1 | 2))
          }
        >
          <option value="">— grupa —</option>
          <option value="1">grupa 1</option>
          <option value="2">grupa 2</option>
        </select>
      )}
    </span>
  );
}
/**
 * One lesson's subject, teacher and blocks, as editable fields. Used both for
 * an existing row, saved with "Zapisz", and for a new one, added with "Dodaj".
 */
function LessonFields(props: {
  initial: TuitionLessonInput;
  subjects: Subject[];
  teachers: Teacher[];
  /** Shown while the draft differs from `initial`; a new row always shows it. */
  saveLabel: string;
  alwaysSavable?: boolean;
  /** Resolves to the reason it was refused, or null once saved. */
  onSave: (input: TuitionLessonInput) => Promise<string | null>;
  /** The row's second action: delete an existing lesson, or cancel a new one. */
  other: { label: string; danger: boolean; onClick: () => void };
  label: string;
}) {
  const [draft, setDraft] = useState<TuitionLessonInput>(props.initial);
  const [blockText, setBlockText] = useState(formatBlocks(props.initial.blocks));
  // Shown under the row rather than at the top of the page: with two dozen
  // pupils the banner up there is usually scrolled out of sight.
  const [refused, setRefused] = useState<string | null>(null);
  const dirty = JSON.stringify(draft) !== JSON.stringify(props.initial);
  const complete = draft.subjectId !== "" && draft.blocks.length > 0;

  return (
    <>
      <tr className="text-neutral-700">
        <td className="py-1 pr-2 pl-4">
          <select
            aria-label={`Przedmiot: ${props.label}`}
            className={field}
            value={draft.subjectId}
            onChange={(e) => setDraft({ ...draft, subjectId: e.target.value })}
          >
            {draft.subjectId === "" && <option value="">— przedmiot —</option>}
            {props.subjects.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </td>
        <td className="py-1 pr-2">
          <select
            aria-label={`Nauczyciel: ${props.label}`}
            className={`${field} ${draft.teacherId === null ? "text-warning-700" : ""}`}
            value={draft.teacherId ?? ""}
            onChange={(e) => setDraft({ ...draft, teacherId: e.target.value || null })}
          >
            <option value="">brak nauczyciela</option>
            {props.teachers.map((t) => (
              <option key={t.id} value={t.id}>
                {teacherLabel(t)}
              </option>
            ))}
          </select>
        </td>
        <td className="w-28 py-1 pr-2">
          <input
            aria-label={`Bloki: ${props.label}`}
            className={`${field} text-right`}
            value={blockText}
            placeholder="1, 1, 2"
            onChange={(e) => {
              setBlockText(e.target.value);
              setDraft({ ...draft, blocks: parseBlocks(e.target.value) });
            }}
          />
        </td>
        <td className="py-1 text-right">{draft.blocks.reduce((a, b) => a + b, 0)}</td>
        <td className="py-1 pl-3 text-right whitespace-nowrap">
          {(dirty || props.alwaysSavable) && (
            <button
              className={`mr-3 ${linkButton} disabled:text-neutral-400`}
              disabled={!complete}
              onClick={async () => setRefused(await props.onSave(draft))}
            >
              {props.saveLabel}
            </button>
          )}
          <button
            className={props.other.danger ? dangerLink : "text-sm text-neutral-500 hover:text-neutral-700"}
            onClick={props.other.onClick}
          >
            {props.other.label}
          </button>
        </td>
      </tr>
      {refused && (
        <tr>
          <td colSpan={5} className="pb-1 pl-4 text-sm text-danger-600">
            {refused}
          </td>
        </tr>
      )}
    </>
  );
}

const toInput = (l: TuitionLesson): TuitionLessonInput => ({
  subjectId: l.subjectId,
  teacherId: l.teacherId,
  blocks: l.blocks,
});

/** A class picker and a button: a new pupil, numbered after the class's last one. */
function AddPupil(props: { classes: SchoolClass[]; onAdd: (classId: string) => void }) {
  const [classId, setClassId] = useState("");
  return (
    <span className="inline-flex items-center gap-2">
      <select
        aria-label="Oddział nowego ucznia"
        className={select}
        value={classId}
        onChange={(e) => setClassId(e.target.value)}
      >
        <option value="">— oddział —</option>
        {props.classes.map((c) => (
          <option key={c.id} value={c.id}>
            {c.name}
          </option>
        ))}
      </select>
      <button
        className="rounded border border-neutral-300 px-3 py-1 text-sm hover:bg-neutral-50 disabled:text-neutral-400"
        disabled={classId === ""}
        onClick={() => {
          props.onAdd(classId);
          setClassId("");
        }}
      >
        Dodaj ucznia
      </button>
    </span>
  );
}

export function TuitionPage() {
  const [tuition, setTuition] = useState<TuitionSummary | null>(null);
  const [classes, setClasses] = useState<SchoolClass[]>([]);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [teachers, setTeachers] = useState<Teacher[]>([]);
  const [filter, setFilter] = useState("");
  /** The plan a new lesson is being entered into, if any. */
  const [adding, setAdding] = useState<string | null>(null);
  const [confirmDialog, confirm] = useConfirm();

  const { school, error, setError, reload, gate } = useSchool({
    title: "Nauczanie indywidualne",
    load: async (school) => {
      const [t, c, s, te] = await Promise.all([
        api.individualPlans(school.id),
        api.listClasses(school.id),
        api.listSubjects(school.id),
        api.listTeachers(school.id),
      ]);
      setTuition(t);
      setClasses([...c].sort((a, b) => a.name.localeCompare(b.name, "pl")));
      setSubjects([...s].sort((a, b) => a.name.localeCompare(b.name, "pl")));
      setTeachers([...te].sort((a, b) => teacherLabel(a).localeCompare(teacherLabel(b), "pl")));
    },
  });

  // Matches a plan if anything in it matches: a class, a subject or a
  // teacher. Checking an arkusz means looking things up by all three.
  const visible = useMemo(() => {
    if (!tuition) return [];
    const needle = filter.trim().toLowerCase();
    if (!needle) return tuition.byClass;
    return tuition.byClass.filter((plan) =>
      `${plan.className} ${plan.lessons
        .map((l) => `${l.subject} ${l.teacher ?? ""}`)
        .join(" ")}`
        .toLowerCase()
        .includes(needle),
    );
  }, [tuition, filter]);

  if (gate) return gate;
  if (!school) return <NoSchool title="Nauczanie indywidualne" />;
  if (!tuition) return null;

  const current = school;

  /** Runs a change, then shows the school as it now is; an error stays on screen. */
  async function run(action: () => Promise<unknown>): Promise<boolean> {
    try {
      await action();
      setError(null);
      await reload();
      return true;
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
      return false;
    }
  }

  /** A lesson row's save: the refusal goes back to the row, not the page. */
  async function saveLesson(action: () => Promise<unknown>): Promise<string | null> {
    try {
      await action();
      await reload();
      return null;
    } catch (err) {
      return err instanceof Error ? err.message : String(err);
    }
  }

  const setKind = (plan: TuitionPlan, kind: TuitionKind | null, half: 1 | 2 | null) =>
    run(() => api.setTuitionKind(current.id, plan.id, { kind, half }));

  async function addPupil(classId: string) {
    let id: string | null = null;
    const ok = await run(async () => {
      id = (await api.addTuitionPupil(current.id, classId)).id;
    });
    // A new pupil has nothing yet, so the next thing is its first lesson.
    if (ok && id) {
      setFilter("");
      setAdding(id);
    }
  }

  const unset = tuition.byClass.filter(
    (p) => p.kind === null || (p.kind === "MIXED" && p.half === null && p.classSplit),
  ).length;

  // Hours, as the banner says: a lesson of 1, 1, 2 without a teacher is four
  // hours nobody's week is blocked for, not one.
  const withoutTeacher = tuition.byClass
    .flatMap((p) => p.lessons)
    .filter((l) => l.teacher === null)
    .reduce((sum, l) => sum + l.hours, 0);

  return (
    <div className="space-y-4">
      {confirmDialog}
      {error && <AlertBanner level="danger" message={error} onDismiss={() => setError(null)} />}

      {withoutTeacher > 0 && (
        <AlertBanner
          level="warning"
          message={`${withoutTeacher} godz. nauczania indywidualnego nie ma przypisanego nauczyciela —
                    te godziny nie zablokują nikomu czasu przy układaniu planu.`}
        />
      )}

      {unset > 0 && (
        <AlertBanner
          level="warning"
          message={`U ${unset} uczniów nie wybrano rodzaju nauczania (albo grupy ucznia mieszanego).
                    Do tego czasu taki uczeń jest planowany jak stacjonarny — bez lekcji z oddziałem.`}
        />
      )}

      <DataCard
        title={`Nauczanie indywidualne (${tuition.plans})`}
        actions={
          <span className="inline-flex flex-wrap items-center gap-3">
            <AddPupil classes={classes} onAdd={addPupil} />
            <input
              value={filter}
              onChange={(e) => setFilter(e.target.value)}
              placeholder="Szukaj: oddział, przedmiot, nauczyciel"
              className="w-72 rounded border border-neutral-300 px-2 py-1 text-sm"
            />
          </span>
        }
      >
        <div className="mb-3 flex flex-wrap gap-x-6 gap-y-1 text-sm text-neutral-600">
          <span>
            <strong>{tuition.hours}</strong> godz. tygodniowo
          </span>
          <span>
            u <strong>{tuition.teachers}</strong> nauczycieli
          </span>
        </div>

        <p className="mb-4 max-w-3xl text-sm text-neutral-500">
          Jeden uczeń uczony osobno. Uczeń nie jest tu zapisany — plan rozpoznajemy po
          oddziale i kolejnym numerze w tym oddziale, bo godziny są sprawą szkoły, a uczeń
          nie. Te godziny zajmują nauczyciela tak samo jak każda inna lekcja, więc ktoś
          z pięcioma godzinami nauczania indywidualnego ma o pięć mniej na wszystko inne.
          Oddział nie jest w tym czasie zajęty.
        </p>

        {visible.length === 0 ? (
          <p className="text-neutral-500">
            {tuition.plans === 0
              ? "Nie ma uczniów z nauczaniem indywidualnym. Dodaj ucznia powyżej albo zaimportuj arkusz."
              : "Nic nie pasuje do wyszukiwania."}
          </p>
        ) : (
          <table className="w-full text-left text-sm">
            <thead className="text-neutral-500">
              <tr>
                <th className="pb-2">Przedmiot</th>
                <th className="pb-2">Nauczyciel</th>
                <th className="pr-2 pb-2 text-right">Bloki</th>
                <th className="pb-2 pl-2 text-right">Godz.</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {visible.map((plan) => {
                const label = `${plan.className} / ${plan.ordinal}`;
                return (
                  // A heading row per plan rather than a card each: twenty-four
                  // cards is a page of scrolling, and the arkusz reads as a list.
                  // The key belongs on the fragment, not the first row inside
                  // it: React counts the fragment as the list item.
                  <Fragment key={plan.id}>
                    <tr className="border-t border-neutral-300">
                      <td colSpan={3} className="pt-3 pb-1 font-medium text-neutral-800">
                        {plan.className}
                        <span className="ml-1 text-neutral-400">/ {plan.ordinal}</span>
                        <KindPicker
                          plan={plan}
                          onChange={(kind, half) => setKind(plan, kind, half)}
                        />
                      </td>
                      <td className="pt-3 pb-1 text-right font-medium text-neutral-800">
                        {plan.hours}
                      </td>
                      <td className="pt-3 pb-1 pl-3 text-right whitespace-nowrap">
                        <button
                          className={dangerLink}
                          onClick={() =>
                            confirm(
                              plan.lessons.length === 0
                                ? `Usunąć ucznia ${label}?`
                                : `Usunąć ucznia ${label} razem z jego zajęciami (${plan.hours} godz.)?`,
                              () => run(() => api.deleteTuitionPupil(current.id, plan.id)),
                              { title: "Usunąć ucznia?", confirmLabel: "Usuń ucznia" },
                            )
                          }
                        >
                          Usuń ucznia
                        </button>
                      </td>
                    </tr>
                    {plan.lessons.length === 0 && adding !== plan.id && (
                      <tr>
                        <td colSpan={5} className="py-1 pl-4 text-neutral-400 italic">
                          brak zajęć
                        </td>
                      </tr>
                    )}
                    {plan.lessons.map((lesson) => (
                      <LessonFields
                        key={lesson.id}
                        label={`${label}, ${lesson.subject}`}
                        initial={toInput(lesson)}
                        subjects={subjects}
                        teachers={teachers}
                        saveLabel="Zapisz"
                        onSave={(input) =>
                          saveLesson(() => api.updateTuitionLesson(current.id, lesson.id, input))
                        }
                        other={{
                          label: "Usuń",
                          danger: true,
                          onClick: () =>
                            confirm(`Usunąć zajęcia „${lesson.subject}” ucznia ${label}?`, () =>
                              run(() => api.deleteTuitionLesson(current.id, lesson.id)),
                            ),
                        }}
                      />
                    ))}
                    {adding === plan.id ? (
                      <LessonFields
                        label={`${label}, nowe zajęcia`}
                        initial={{ subjectId: "", teacherId: null, blocks: [1] }}
                        subjects={subjects}
                        teachers={teachers}
                        saveLabel="Dodaj"
                        alwaysSavable
                        onSave={async (input) => {
                          const refused = await saveLesson(() =>
                            api.addTuitionLesson(current.id, plan.id, input),
                          );
                          if (refused === null) setAdding(null);
                          return refused;
                        }}
                        other={{ label: "Anuluj", danger: false, onClick: () => setAdding(null) }}
                      />
                    ) : (
                      <tr>
                        <td colSpan={5} className="pb-1 pl-4">
                          <button className={linkButton} onClick={() => setAdding(plan.id)}>
                            + dodaj zajęcia
                          </button>
                        </td>
                      </tr>
                    )}
                  </Fragment>
                );
              })}
            </tbody>
          </table>
        )}
      </DataCard>

      <p className="text-xs text-neutral-500">
        Zmiany wprowadzone tutaj — uczniowie, zajęcia, rodzaj nauczania i grupa — zostaną
        zastąpione przy ponownym imporcie arkusza, tak jak przydziały oddziałów.
      </p>
    </div>
  );
}
